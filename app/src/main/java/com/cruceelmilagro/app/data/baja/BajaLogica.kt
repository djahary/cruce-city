package com.cruceelmilagro.app.data.baja

/**
 * Lógica pura de «Eliminar mi cuenta» (spec 028; contrato: `028/plan-seguridad.md` §2 y §11–13, y el orden real de `functions/test/baja.test.js`).
 * Sin Android ni red: se prueba en JVM. El orquestador (`BajaCuentaRepository`) ejecuta estas fases con Firestore.
 */

/**
 * Las fases de la baja, **en el orden del contrato** (primero los hijos y después el padre; el perfil siempre al final). Cada fase es
 * **idempotente**: busca lo que queda y lo borra, y repetirla cuando ya no queda nada no hace nada. Por eso reanudar es empezar otra vez
 * desde la primera fase pendiente (la marca `enBaja` prueba que la persona lo pidió).
 */
enum class Fase(val numero: Int) {
    /** Reingreso con Google y marca `users/{uid}.enBaja` (se salta si ya la tiene). */
    MARCA(1),
    /** Sacar de circulación: `choferes_activos`, productos, banners y anuncios de su tienda (primero sus `imagenes/(todas)`, luego el documento). */
    TIENDA(2),
    /** Contenido propio: publicaciones con sus comentarios e imágenes; comentarios propios en las ajenas (consulta de grupo); reseñas, compartidos, ratings. */
    CONTENIDO(3),
    /** Relaciones: amistades con su espejo, solicitudes de amistad, guardados, notificaciones, invitaciones, y **sus** mensajes de cada chat. */
    RELACIONES(4),
    /** Con otras personas: anonimizar su parte en pedidos y viajes ajenos y borrar su propio viaje. */
    CON_OTROS(5),
    /** Dinero: pagos no aprobados fuera, aprobados anonimizados; solicitudes de publicidad. */
    DINERO(6),
    /** Reportes: la captura **antes** que el reporte, el freno y las denuncias propias. */
    REPORTES(7),
    /** Solicitudes de rol: `documentos/(todos)` por id conocido (`identidad`, `direccion`) y luego el principal. */
    SOLICITUDES(8),
    /** `dispositivo/fcm` e imágenes del perfil (`avatar`, `perfil`, `portada`, `chofer`). */
    DISPOSITIVO(9),
    /** **Lote final** de 4 escrituras en una transacción: borra `users/{uid}`, `privado/datos` y `dnis/{dni}` y crea `consentimientos/{uid}`. */
    LOTE_FINAL(10);

    val esUltima: Boolean get() = this == LOTE_FINAL
}

object PlanDeBaja {
    /** Cuántas escrituras como máximo en un lote de borrado (el tope de Firestore es 500; se deja margen). */
    const val TAMANO_LOTE = 400

    /** Pausa corta entre lotes, para no saturar la cuota de escrituras (Spark). */
    const val PAUSA_ENTRE_LOTES_MS = 300L

    /** Todas las fases, en orden. El perfil (`LOTE_FINAL`) es siempre la última y la marca (`MARCA`) siempre la primera. */
    val fases: List<Fase> = Fase.values().sortedBy { it.numero }

    /** La primera fase que falta, o `null` si ya terminaron todas. [hechas] es lo ya cumplido en **esta** ejecución. */
    fun siguiente(hechas: Set<Fase>): Fase? = fases.firstOrNull { it !in hechas }

    /** Dónde se empieza: sin marca, en la 1; con la marca ya puesta (reanudar), en la 2. */
    fun faseInicial(tieneMarca: Boolean): Set<Fase> = if (tieneMarca) setOf(Fase.MARCA) else emptySet()

    /** Parte [rutas] en lotes de como máximo [tam] (las rutas ya vienen ordenadas hijos-antes-que-padre y no se reordenan). */
    fun <T> troceado(rutas: List<T>, tam: Int = TAMANO_LOTE): List<List<T>> {
        require(tam >= 1) { "El tamaño de lote debe ser al menos 1" }
        return rutas.chunked(tam)
    }

    /** `true` si el borrado de esta fase debe esperar a la marca: todo borrado ajeno al perfil la exige (las reglas lo rechazan sin ella). */
    fun exigeMarca(fase: Fase): Boolean = fase != Fase.MARCA
}

/**
 * Guarda de **ejecución única** de la baja en este proceso. Poner la marca `enBaja` hace que la puerta de `MainActivity` quiera abrir la pantalla
 * de baja para «reanudar»; sin esta guarda arrancaría una segunda ejecución en paralelo (hallazgo del humo de la 028: la segunda intentaba borrar
 * un documento ya borrado y las reglas la rechazaban). Mientras [activa], la puerta no reabre la pantalla y el ViewModel no arranca otra.
 */
object BajaEnCurso {
    @Volatile var activa: Boolean = false
        private set

    /** `true` si se pudo tomar (nadie la tenía). Quien la toma debe llamar a [soltar] al terminar, falle o se cancele. */
    @Synchronized fun tomar(): Boolean {
        if (activa) return false
        activa = true
        return true
    }

    @Synchronized fun soltar() { activa = false }

    /** La baja terminó en este proceso: la puerta de `MainActivity` no debe mandar a «Completa tu perfil» al ver que el perfil ya no existe. */
    @Volatile var completada: Boolean = false
        private set

    fun marcarCompletada() { completada = true }

    /** ¿La puerta debe quedarse quieta? (baja corriendo o ya terminada). */
    val puertaEnPausa: Boolean get() = activa || completada
}

/** Cómo va la baja, para la pantalla. */
sealed class EstadoBaja {
    object NoIniciada : EstadoBaja()
    data class EnCurso(val fase: Fase, val hechos: Int, val total: Int) : EstadoBaja()
    object Terminada : EstadoBaja()
    data class Fallida(val causa: ErrorBaja, val fase: Fase?) : EstadoBaja()
    /** La cuenta está suspendida: no puede darse de baja sola; lo completa un administrador (0026 punto 4). */
    object Suspendida : EstadoBaja()

    /** Progreso global (0–100) para la barra: cada fase pesa lo mismo; dentro de la fase, `hechos/total`. */
    fun porcentaje(): Int = when (this) {
        NoIniciada, is Fallida, Suspendida -> 0
        Terminada -> 100
        is EnCurso -> {
            val base = (fase.numero - 1) * 100
            val dentro = if (total <= 0) 0 else (hechos.coerceIn(0, total) * 100) / total
            ((base + dentro) / PlanDeBaja.fases.size).coerceIn(0, 99)
        }
    }
}

/** Qué puede salir mal y qué se le dice al vecino (cada uno tiene su texto `baja_error_*` en `strings.xml`). */
enum class ErrorBaja {
    SIN_RED,
    /** Cuota de escrituras de Spark agotada: «inténtalo mañana». */
    CUOTA,
    /** La sesión es antigua (más de 10 min): hay que volver a entrar con Google. */
    SESION_ANTIGUA,
    SIN_PERMISO,
    /** La cuenta está suspendida (las reglas no dejan poner la marca). */
    SUSPENDIDA,
    OTRO;

    /** Se puede reintentar sin hacer nada más (la baja es reanudable). */
    val sePuedeReintentar: Boolean get() = this != SUSPENDIDA

    companion object {
        /** [codigo] = el nombre del código de `FirebaseFirestoreException.Code` (p. ej. «UNAVAILABLE») o de `FirebaseAuthException.errorCode`. */
        fun desdeCodigo(codigo: String?): ErrorBaja = when (codigo?.uppercase()) {
            "UNAVAILABLE", "DEADLINE_EXCEEDED", "ERROR_NETWORK_REQUEST_FAILED", "NETWORK_ERROR" -> SIN_RED
            "RESOURCE_EXHAUSTED" -> CUOTA
            "ERROR_REQUIRES_RECENT_LOGIN", "REQUIRES_RECENT_LOGIN" -> SESION_ANTIGUA
            "PERMISSION_DENIED", "UNAUTHENTICATED" -> SIN_PERMISO
            else -> OTRO
        }
    }
}

/** ¿La sesión es lo bastante reciente (≤ 10 min) para poner la marca? Las reglas lo comprueban con `auth_time`; la app lo comprueba antes. */
object ReingresoReciente {
    const val MAXIMO_MS = 10L * 60 * 1000

    fun esReciente(authTimeMs: Long?, ahoraMs: Long): Boolean = authTimeMs != null && ahoraMs - authTimeMs in 0..MAXIMO_MS
}
