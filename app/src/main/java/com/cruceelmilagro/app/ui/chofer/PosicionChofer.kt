package com.cruceelmilagro.app.ui.chofer

import com.google.firebase.firestore.FirebaseFirestoreException

enum class ModoEscritura { SET, UPDATE }

/** Por qué falló una escritura de posición, en lo único que importa para decidir si se respalda con `set()`. */
enum class FalloEscritura { NO_EXISTE, SIN_PERMISO, OTRO }

/**
 * Plan de escritura de la posición del chofer en `choferes_activos/{uid}` (spec 023 T1.8; adenda del 2026-11-25):
 *  · la **primera escritura de cada arranque** es `set()` (crea o repone el documento con todos sus campos y deja que las reglas
 *    revaliden la vigencia); las siguientes son `update()` (las reglas no leen de más);
 *  · si un `update()` falla con **NOT_FOUND** (el admin borró el documento por vencimiento) o **PERMISSION_DENIED**, se hace **un**
 *    `set()` de respaldo; cualquier otro fallo (red, etc.) no se respalda;
 *  · si el `set()` (primero o de respaldo) también falla, **se pausa** [pausaMs] antes de volver a escribir, para no mandar
 *    escrituras rechazadas cada 3–5 s (un chofer sin membresía vigente).
 * Una instancia por arranque del servicio o de la pantalla. Lógica pura: se prueba en JVM.
 *
 * @param primeraEsSet `false` para quien **no es dueño de la creación** del documento (la pantalla de iTaxi solo manda lat/lng/hora y
 *   un `set()` completo le borraría nombre y placa que puso el servicio): su primera escritura es `update()`.
 */
class PlanEscrituraPosicion(primeraEsSet: Boolean = true, private val pausaMs: Long = PAUSA_TRAS_FALLO_MS) {
    private var primeraHecha = !primeraEsSet
    private var pausaHasta = 0L
    private var setEnVuelo = false

    /** Qué escribir ahora; `null` = no escribir (en pausa o esperando el `set()` anterior). */
    fun elegir(ahoraMs: Long): ModoEscritura? {
        if (ahoraMs < pausaHasta) return null
        if (!primeraHecha) {
            if (setEnVuelo) return null
            setEnVuelo = true
            return ModoEscritura.SET
        }
        return ModoEscritura.UPDATE
    }

    fun terminoSet(ok: Boolean, ahoraMs: Long) {
        setEnVuelo = false
        if (ok) primeraHecha = true else pausaHasta = ahoraMs + pausaMs
    }

    /** Un `update()` falló: `true` si toca hacer **un** `set()` de respaldo (y avisar con [terminoRespaldo]). */
    fun fallaUpdate(fallo: FalloEscritura): Boolean {
        if (fallo == FalloEscritura.OTRO || setEnVuelo) return false
        setEnVuelo = true
        return true
    }

    fun terminoRespaldo(ok: Boolean, ahoraMs: Long) {
        setEnVuelo = false
        if (!ok) pausaHasta = ahoraMs + pausaMs
    }

    companion object {
        const val PAUSA_TRAS_FALLO_MS = 30_000L
    }
}

/**
 * Filtro de la posición del chofer (0030, añadido del prompt 33; cuota de Spark, 021): cada escritura de `choferes_activos/{uid}` es una
 * escritura facturable **y** una lectura para cada mapa abierto, así que no se escribe cada posición del GPS (3–5 s) sino solo cuando hace falta:
 *  · se escribe si el chofer se movió **[MIN_MOVIMIENTO_M] metros o más** desde la última escritura;
 *  · o si pasaron **[MAX_SILENCIO_MS]** desde la última (el latido: así el documento sigue «en línea» y fresco con el chofer quieto);
 *  · **nunca más de una vez cada [MIN_INTERVALO_MS]**, aunque se mueva rápido.
 * La primera posición siempre se escribe. Una instancia por arranque del servicio o de la pantalla (igual que [PlanEscrituraPosicion]).
 * Lógica pura: se prueba en JVM.
 */
class FiltroPosicion(
    private val minMovimientoM: Double = MIN_MOVIMIENTO_M,
    private val maxSilencioMs: Long = MAX_SILENCIO_MS,
    private val minIntervaloMs: Long = MIN_INTERVALO_MS
) {
    private var ultimaLat = 0.0
    private var ultimaLng = 0.0
    private var ultimaMs = Long.MIN_VALUE

    /** ¿Toca escribir esta posición? Solo consulta: se confirma con [registrar] cuando de verdad se escribe. */
    @Synchronized
    fun toca(lat: Double, lng: Double, ahoraMs: Long): Boolean {
        if (ultimaMs == Long.MIN_VALUE) return true
        val dt = ahoraMs - ultimaMs
        if (dt < 0) return true                 // el reloj del teléfono retrocedió: no quedarse callado
        if (dt < minIntervaloMs) return false
        if (dt >= maxSilencioMs) return true
        return distanciaM(ultimaLat, ultimaLng, lat, lng) >= minMovimientoM
    }

    /** Anota que esta posición se escribió. */
    @Synchronized
    fun registrar(lat: Double, lng: Double, ahoraMs: Long) {
        ultimaLat = lat; ultimaLng = lng; ultimaMs = ahoraMs
    }

    /** Vuelve al estado inicial: la siguiente posición se escribe siempre (nuevo arranque del servicio). */
    @Synchronized
    fun reiniciar() { ultimaMs = Long.MIN_VALUE }

    companion object {
        /**
         * El servicio del chofer y la pantalla de iTaxi (modo chofer) escriben el mismo documento: comparten el filtro para no sumar
         * sus escrituras (cada uno con el suyo duplicaría el costo). El servicio lo [reiniciar] en cada arranque.
         */
        val compartido = FiltroPosicion()

        const val MIN_MOVIMIENTO_M = 20.0
        const val MAX_SILENCIO_MS = 15_000L
        const val MIN_INTERVALO_MS = 5_000L

        /** Distancia en metros entre dos puntos (haversine; sobra precisión para 20 m). */
        fun distanciaM(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = 6_371_000.0
            val f1 = Math.toRadians(lat1); val f2 = Math.toRadians(lat2)
            val df = f2 - f1; val dl = Math.toRadians(lng2 - lng1)
            val h = Math.sin(df / 2) * Math.sin(df / 2) + Math.cos(f1) * Math.cos(f2) * Math.sin(dl / 2) * Math.sin(dl / 2)
            return 2 * r * Math.asin(Math.min(1.0, Math.sqrt(h)))
        }
    }
}

/** Campos de la posición y clasificación de errores. */
object PosicionChofer {

    /** Campos que se envían en cada posición (los mismos para `update()` y `set()`). */
    fun campos(
        venceEl: Any,
        uid: String,
        nombre: String,
        placa: String,
        latitud: Double,
        longitud: Double,
        ahoraMs: Long
    ): HashMap<String, Any> = hashMapOf(
        "venceEl" to venceEl,
        "uid" to uid,
        "nombre" to nombre,
        "placa" to placa,
        "latitude" to latitud,
        "longitude" to longitud,
        "online" to true,
        "updatedAt" to ahoraMs
    )

    /** Clasifica un fallo de Firestore. (El enum `Code` necesita Android: esta parte no se prueba en JVM.) */
    fun clasificar(error: Throwable?): FalloEscritura {
        if (error !is FirebaseFirestoreException) return FalloEscritura.OTRO
        return when (error.code) {
            FirebaseFirestoreException.Code.NOT_FOUND -> FalloEscritura.NO_EXISTE
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> FalloEscritura.SIN_PERMISO
            else -> FalloEscritura.OTRO
        }
    }
}
