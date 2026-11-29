package com.mypk2.myapplication.data.membresia

import android.util.Log
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.mypk2.myapplication.data.Usuario
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db

/**
 * Acceso a Firestore de la pantalla Membresías (spec 023, contrato en `sdd/specs/023-membresia/spec.md`).
 * Solo el administrador lee y escribe esto. Las fechas del contrato son `Timestamp`: aquí se convierten a milisegundos al leer
 * (los modelos de [Membresia.kt]) y SOLO este archivo las vuelve a convertir al escribir.
 *
 * Lecturas: al abrir se piden la configuración, el cobro, los pagos `Pendiente` (en vivo, con un único `addSnapshotListener` que
 * se suelta al salir) y las cuentas con rol (`users where esVendedor == true` y `where esChofer == true`: igualdad de un solo campo,
 * sin índice compuesto). El historial y la búsqueda se piden bajo demanda.
 */
object MembresiaRepo {
    private const val TAG = "MembresiaRepo"
    const val COL_PAGOS = "membresia_pagos"
    const val COL_AJUSTES = "membresia_ajustes"

    /** `appConfig/membresia` (nula si el documento no existe: primer uso) y `membresia_cobro/actual` (nulo si no existe). */
    data class Configuracion(val config: MembresiaConfig?, val cobro: MembresiaCobro?)

    /** Perfil de quien paga: si todavía tiene el rol y cuándo vence su membresía hoy. */
    data class PerfilDePago(val existe: Boolean, val tieneRol: Boolean, val venceX: Long)

    suspend fun leerConfig(): Configuracion {
        val cfg = db.collection("appConfig").document("membresia").get().await()
        val cobro = db.collection("membresia_cobro").document("actual").get().await()
        return Configuracion(
            config = if (cfg.exists()) MembresiaConfig.desde(cfg.data) else null,
            cobro = if (cobro.exists()) MembresiaCobro.desde(cobro.data) else null,
        )
    }

    /**
     * Pagos `Pendiente` en vivo: un pago nuevo de la app de vecinos aparece sin recargar. Quien la llama debe hacer `remove()` al
     * salir. Una lista vacía que viene solo de la caché del teléfono no prueba que no haya pendientes: no se da por `listo` hasta
     * que el servidor responda (`MetadataChanges.INCLUDE`).
     */
    fun escucharPendientes(alDatos: (List<PagoMembresia>, desdeServidor: Boolean) -> Unit, alError: () -> Unit): ListenerRegistration =
        db.collection(COL_PAGOS).whereEqualTo("estado", EstadoPago.PENDIENTE)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, e ->
                if (e != null || snap == null) {
                    Log.w(TAG, "No se pudieron leer los pagos pendientes: ${e?.code}")
                    alError()
                    return@addSnapshotListener
                }
                alDatos(snap.documents.map(PagoMembresia::from).sortedBy { it.creadoEn }, !(snap.isEmpty && snap.metadata.isFromCache))
            }

    /** Perfil de quien paga, para mostrar su vencimiento actual y si todavía tiene el rol. */
    suspend fun leerPerfilDePago(uid: String, rol: RolMembresia): PerfilDePago {
        val s = db.collection("users").document(uid).get().await()
        if (!s.exists()) return PerfilDePago(existe = false, tieneRol = false, venceX = 0L)
        val tieneRol = if (rol == RolMembresia.TIENDA) s.getBoolean("esVendedor") == true else s.getBoolean("esChofer") == true
        return PerfilDePago(existe = true, tieneRol = tieneRol, venceX = aMs(s.get(rol.campoVence)))
    }

    /** Cuántos pagos están `Pendiente` (agregación en el servidor: no baja las capturas). Lo usa el Dashboard. */
    suspend fun contarPendientes(): Long =
        db.collection(COL_PAGOS).whereEqualTo("estado", EstadoPago.PENDIENTE).count().get(AggregateSource.SERVER).await().count

    /** ¿Cuántos pagos aprobados hay con ese código? Agregación en el servidor: no baja las capturas. */
    suspend fun contarAprobadosConCodigo(codigo: String): Long =
        db.collection(COL_PAGOS).whereEqualTo("codigo", codigo).whereEqualTo("estado", EstadoPago.APROBADO)
            .count().get(AggregateSource.SERVER).await().count

    /** Cuentas con rol: dos consultas de igualdad (sin índice compuesto), sin repetir a quien tiene los dos roles. */
    suspend fun leerCuentasConRol(): List<Usuario> {
        val vendedores = db.collection("users").whereEqualTo("esVendedor", true).get().await()
        val choferes = db.collection("users").whereEqualTo("esChofer", true).get().await()
        val porId = LinkedHashMap<String, Usuario>()
        for (d in vendedores.documents + choferes.documents) porId.getOrPut(d.id) { Usuario.from(d) }
        return porId.values.toList()
    }

    // ---------- Historial y búsqueda ----------
    /** Cada pago trae su captura (hasta 300 000 caracteres): se piden de 10 en 10 para no gastar los datos móviles. */
    const val TAMANO_PAGINA = 10

    /** Una página del historial: los documentos, el cursor para pedir la siguiente y si puede haber más. */
    data class Pagina<T>(val items: List<T>, val cursor: DocumentSnapshot?, val hayMas: Boolean)

    /** Pagos del más reciente al más antiguo (índice de un solo campo). `cursor` es el último documento de la página anterior. */
    suspend fun leerHistorialPagos(cursor: DocumentSnapshot?): Pagina<PagoMembresia> {
        var q = db.collection(COL_PAGOS).orderBy("creadoEn", Query.Direction.DESCENDING)
        if (cursor != null) q = q.startAfter(cursor)
        val snap = q.limit(TAMANO_PAGINA.toLong()).get().await()
        return Pagina(snap.documents.map(PagoMembresia::from), snap.documents.lastOrNull(), snap.size() == TAMANO_PAGINA)
    }

    /** Ajustes manuales y regalos, del más reciente al más antiguo. */
    suspend fun leerHistorialAjustes(cursor: DocumentSnapshot?): Pagina<AjusteMembresia> {
        var q = db.collection(COL_AJUSTES).orderBy("fecha", Query.Direction.DESCENDING)
        if (cursor != null) q = q.startAfter(cursor)
        val snap = q.limit(TAMANO_PAGINA.toLong()).get().await()
        return Pagina(snap.documents.map(AjusteMembresia::from), snap.documents.lastOrNull(), snap.size() == TAMANO_PAGINA)
    }

    /**
     * Búsqueda exacta en el servidor: operación (por id del documento), código o número de recibo. Devuelve pagos de cualquier estado.
     * El nombre no se busca aquí: se filtra en pantalla sobre lo que ya está cargado.
     */
    suspend fun buscarPagos(b: Vigencia.Busqueda): List<PagoMembresia> = when (b) {
        is Vigencia.Busqueda.Operacion -> {
            val s = db.collection(COL_PAGOS).document(b.texto).get().await()
            if (s.exists()) listOf(PagoMembresia.from(s)) else emptyList()
        }
        is Vigencia.Busqueda.Codigo ->
            db.collection(COL_PAGOS).whereEqualTo("codigo", b.texto).get().await().documents.map(PagoMembresia::from)
        is Vigencia.Busqueda.Recibo ->
            db.collection(COL_PAGOS).whereEqualTo("reciboNumero", b.numero).get().await().documents.map(PagoMembresia::from)
        else -> emptyList()
    }
}
