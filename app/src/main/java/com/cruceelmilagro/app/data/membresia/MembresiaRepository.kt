package com.cruceelmilagro.app.data.membresia

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Lo del perfil público (`users/{uid}`) que importa a la membresía. Los vencimientos solo los escribe el admin. */
data class PerfilMembresia(
    val uid: String,
    val nombre: String,
    val esVendedor: Boolean,
    val esChofer: Boolean,
    val venceTiendaMs: Long,
    val venceTaxiMs: Long
) {
    fun venceMs(rol: RolMembresia): Long = if (rol == RolMembresia.TIENDA) venceTiendaMs else venceTaxiMs
    fun tieneRol(rol: RolMembresia): Boolean = if (rol == RolMembresia.TIENDA) esVendedor else esChofer
}

/**
 * Configuración de la membresía (`appConfig/membresia`) y vencimientos del usuario (`users/{uid}`), en vivo (spec 023, T3.1/T3.5).
 * Al cambiar `venceTienda`/`venceTaxi` (porque el admin aprobó un pago) todo lo que observe [estado] se actualiza solo:
 * tarjeta, tienda y chofer se reactivan sin cerrar sesión. Si no hay configuración, nadie está suspendido.
 */
@Singleton
class MembresiaRepository @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val _config = MutableStateFlow<MembresiaConfig?>(null)
    /** Configuración global; `null` mientras no se haya leído o si el documento no existe. */
    val config: StateFlow<MembresiaConfig?> = _config.asStateFlow()

    private val _perfil = MutableStateFlow<PerfilMembresia?>(null)
    val perfil: StateFlow<PerfilMembresia?> = _perfil.asStateFlow()

    private val alcance = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private var regConfig: ListenerRegistration? = null
    private var regPerfil: ListenerRegistration? = null

    init {
        auth.addAuthStateListener { a ->
            val uid = a.currentUser?.uid
            regConfig?.remove(); regPerfil?.remove()
            regConfig = null; regPerfil = null
            if (uid == null) {
                _config.value = null
                _perfil.value = null
            } else {
                escuchar(uid)
            }
        }
    }

    private fun escuchar(uid: String) {
        regConfig = db.collection("appConfig").document("membresia").addSnapshotListener { snap, err ->
            if (err != null) return@addSnapshotListener
            _config.value = snap?.takeIf { it.exists() }?.let(::leerConfig)
        }
        regPerfil = db.collection("users").document(uid).addSnapshotListener { snap, err ->
            if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
            val nuevo = PerfilMembresia(
                uid = uid,
                nombre = snap.getString("nombre").orEmpty(),
                esVendedor = snap.getBoolean("esVendedor") == true,
                esChofer = snap.getBoolean("esChofer") == true,
                venceTiendaMs = snap.getTimestamp("venceTienda")?.toDate()?.time ?: 0L,
                venceTaxiMs = snap.getTimestamp("venceTaxi")?.toDate()?.time ?: 0L
            )
            val anterior = _perfil.value
            _perfil.value = nuevo
            // Reactivación inmediata (T3.5): al cambiar el vencimiento (el admin aprobó un pago) o al abrir la sesión, se
            // sincronizan los datos copiados (productos y chofer activo) con el perfil; la UI ya se actualiza sola por [estado].
            if (anterior == null || anterior.venceTiendaMs != nuevo.venceTiendaMs || anterior.venceTaxiMs != nuevo.venceTaxiMs) {
                alcance.launch { sincronizarCopias(nuevo) }
            }
        }
    }

    /**
     * Autocorrección (contrato §4–5): las reglas solo dejan al dueño poner en sus productos `vendedorVenceEl` y en su chofer
     * activo `venceEl` IGUALES al vencimiento de su perfil. Si un lote del panel quedó a medias, la app lo completa.
     * Busca en el servidor solo los desfasados (filtro por valor), para no leer todos sus productos con imagen.
     */
    private suspend fun sincronizarCopias(p: PerfilMembresia) {
        try {
            if (p.esVendedor) {
                val destino = com.google.firebase.Timestamp(java.util.Date(p.venceTiendaMs))
                val productos = db.collection("productos")
                val desfasados = listOf(
                    productos.whereEqualTo("uidVendedor", p.uid).whereLessThan("vendedorVenceEl", destino),
                    productos.whereEqualTo("uidVendedor", p.uid).whereGreaterThan("vendedorVenceEl", destino)
                ).flatMap { consulta ->
                    try { consulta.get().await().documents } catch (e: Exception) { emptyList() }
                }
                desfasados.chunked(400).forEach { grupo ->
                    val lote = db.batch()
                    grupo.forEach { lote.update(it.reference, "vendedorVenceEl", destino) }
                    lote.commit().await()
                }
            }
            if (p.esChofer) {
                val ref = db.collection("choferes_activos").document(p.uid)
                val doc = ref.get().await()
                val actual = doc.getTimestamp("venceEl")?.toDate()?.time
                if (doc.exists() && actual != p.venceTaxiMs) {
                    ref.update("venceEl", com.google.firebase.Timestamp(java.util.Date(p.venceTaxiMs))).await()
                }
            }
        } catch (e: Exception) {
            // Sin red o sin permiso: se reintenta en la próxima apertura o cambio de vencimiento
        }
    }

    private fun leerConfig(d: DocumentSnapshot) = MembresiaConfig(
        habilitada = d.getBoolean("habilitada") == true,
        cobroDesdeMs = d.getTimestamp("cobroDesde")?.toDate()?.time ?: 0L,
        precioTienda = d.getDouble("precioTienda") ?: 0.0,
        precioTaxi = d.getDouble("precioTaxi") ?: 0.0,
        duracionDias = (d.getLong("duracionDias") ?: 30L).toInt(),
        graciaDias = (d.getLong("graciaDias") ?: 0L).toInt(),
        diasGratisNuevas = (d.getLong("diasGratisNuevas") ?: 7L).toInt()
    )

    /** Estado del rol en tiempo real (se recalcula cada minuto por si pasa la hora de un vencimiento). `null` si no se tiene ese rol. */
    fun estado(rol: RolMembresia): Flow<EstadoMembresia?> =
        combine(_config, _perfil, ticker()) { cfg, perfil, ahora ->
            if (perfil == null || !perfil.tieneRol(rol)) null
            else MembresiaLogica.estado(rol, cfg, perfil.venceMs(rol), ahora)
        }

    /** Estado puntual con los últimos datos conocidos. */
    fun estadoAhora(rol: RolMembresia): EstadoMembresia? {
        val perfil = _perfil.value ?: return null
        if (!perfil.tieneRol(rol)) return null
        return MembresiaLogica.estado(rol, _config.value, perfil.venceMs(rol), System.currentTimeMillis())
    }

    /** ¿Puede operar con ese rol ahora? Sin datos aún, se asume que sí (las reglas son la barrera real). */
    fun vigente(rol: RolMembresia): Boolean {
        val perfil = _perfil.value ?: return true
        return MembresiaLogica.vigente(_config.value, perfil.venceMs(rol), System.currentTimeMillis())
    }

    private fun ticker(): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            kotlinx.coroutines.delay(60_000L)
        }
    }

    /** Solo los estados no nulos, útil para la tarjeta de Perfil (puede haber dos roles). */
    fun estados(): Flow<List<EstadoMembresia>> =
        combine(estado(RolMembresia.TIENDA), estado(RolMembresia.TAXI)) { a, b -> listOfNotNull(a, b) }.map { it }
}

/** Margen de reloj de las consultas de vecinos (contrato §4): 10 min y, ante `permission-denied`, reintento a 1 h y a 24 h. */
val MARGENES_RELOJ_MS = listOf(MARGEN_RELOJ_MS, 60L * 60 * 1000, 24L * 60 * 60 * 1000)

/** Configuración lista para consultar: la última conocida o, si aún no llegó, una lectura puntual. `null` = sin configuración (nadie suspendido). */
suspend fun MembresiaRepository.configLista(db: FirebaseFirestore): MembresiaConfig? {
    config.value?.let { return it }
    return try {
        val d = db.collection("appConfig").document("membresia").get().await()
        if (!d.exists()) null else configDesde(d)
    } catch (e: Exception) {
        null
    }
}

/**
 * Consulta de listado de un vecino con la regla de vigencia (spec 023, contrato §4 y §5):
 *  · mientras el cobro no esté activo (`libre`), la consulta va SIN filtro (`limite == null`);
 *  · con el cobro activo lleva `where(vencimiento > ahora − gracia + margen)` (el motor de reglas exige el filtro);
 *  · ante `permission-denied` (reloj del teléfono atrasado o configuración cambiada) relee la configuración y reintenta
 *    con margen de 1 h y luego de 24 h.
 * `armar(limite)` construye la consulta completa (filtro de vencimiento incluido cuando `limite != null`).
 */
suspend fun MembresiaRepository.leerVigentes(
    db: FirebaseFirestore,
    armar: (limite: com.google.firebase.Timestamp?) -> com.google.firebase.firestore.Query
): com.google.firebase.firestore.QuerySnapshot {
    var cfg = configLista(db)
    var ultimo: Exception? = null
    for (margen in MARGENES_RELOJ_MS) {
        val ahora = System.currentTimeMillis()
        val limite = if (cfg == null || cfg.libre(ahora)) null
        else com.google.firebase.Timestamp(java.util.Date(MembresiaLogica.limiteFiltroMs(cfg, ahora, margen)))
        try {
            return armar(limite).get().await()
        } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
            if (e.code != com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
            ultimo = e
            cfg = try {
                db.collection("appConfig").document("membresia").get().await().let { d -> if (d.exists()) configDesde(d) else null }
            } catch (x: Exception) { cfg }
        }
    }
    throw ultimo ?: IllegalStateException("consulta de membresía sin resultado")
}

/** Lee `appConfig/membresia` (contrato §1). */
fun configDesde(d: DocumentSnapshot) = MembresiaConfig(
    habilitada = d.getBoolean("habilitada") == true,
    cobroDesdeMs = d.getTimestamp("cobroDesde")?.toDate()?.time ?: 0L,
    precioTienda = d.getDouble("precioTienda") ?: 0.0,
    precioTaxi = d.getDouble("precioTaxi") ?: 0.0,
    duracionDias = (d.getLong("duracionDias") ?: 30L).toInt(),
    graciaDias = (d.getLong("graciaDias") ?: 0L).toInt(),
    diasGratisNuevas = (d.getLong("diasGratisNuevas") ?: 7L).toInt()
)

/**
 * Límite del filtro de vigencia para una ESCUCHA en vivo (las listas de choferes), con el margen del nivel de reintento
 * (0 = 10 min, 1 = 1 h, 2 = 24 h). `null` = cobro inactivo: se escucha sin filtro. Si la escucha falla con `permission-denied`
 * (reloj atrasado o configuración cambiada), el llamador vuelve a llamar con el nivel siguiente.
 */
suspend fun MembresiaRepository.limiteVigente(db: FirebaseFirestore, nivel: Int = 0): com.google.firebase.Timestamp? {
    val cfg = if (nivel == 0) configLista(db) else try {
        db.collection("appConfig").document("membresia").get().await().let { d -> if (d.exists()) configDesde(d) else null }
    } catch (e: Exception) { config.value }
    val ahora = System.currentTimeMillis()
    if (cfg == null || cfg.libre(ahora)) return null
    val margen = MARGENES_RELOJ_MS[nivel.coerceIn(0, MARGENES_RELOJ_MS.lastIndex)]
    return com.google.firebase.Timestamp(java.util.Date(MembresiaLogica.limiteFiltroMs(cfg, ahora, margen)))
}
