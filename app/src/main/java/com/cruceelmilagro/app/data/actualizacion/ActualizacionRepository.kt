package com.cruceelmilagro.app.data.actualizacion

import android.content.Context
import com.cruceelmilagro.app.BuildConfig
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Lo que la app ofrece ahora: el tipo de oferta y los datos de la versión (null si no hay). */
data class OfertaActual(val oferta: Oferta, val info: InfoVersion?) {
    companion object { val NINGUNA = OfertaActual(Oferta.NINGUNA, null) }
}

/**
 * Lee `appConfig/version` (1 lectura) y decide qué se ofrece (spec 024). Comprobación al abrir y, como mucho, cada 24 h; la última
 * respuesta válida se guarda en el teléfono para que una **obligatoria ya conocida siga bloqueando sin red**. Si nunca se pudo leer,
 * **no se bloquea** (decisión 0015 §7).
 */
@Singleton
class ActualizacionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore
) {
    private val prefs = context.getSharedPreferences("actualizacion_prefs", Context.MODE_PRIVATE)
    private val _oferta = MutableStateFlow(OfertaActual.NINGUNA)
    val oferta: StateFlow<OfertaActual> = _oferta.asStateFlow()

    private val _disponible = MutableStateFlow<InfoVersion?>(null)
    /** Versión más nueva que la instalada, **aunque la oferta esté aplazada** (la tarjeta de Perfil sigue mostrándola). */
    val disponible: StateFlow<InfoVersion?> = _disponible.asStateFlow()

    private val instalada: Long get() = BuildConfig.VERSION_CODE.toLong()
    private val leyendo = Mutex()

    /** Con `forzar` se lee aunque no hayan pasado 24 h (botón «Buscar actualización»). Devuelve true si se pudo leer el documento. */
    suspend fun comprobar(forzar: Boolean = false, ahoraMs: Long = System.currentTimeMillis()): Boolean {
        var leido = false
        // Una sola lectura a la vez (apertura + volver a primer plano pueden coincidir)
        if (leyendo.tryLock()) {
            try {
                val obligatoriaGuardada =
                    VersionLogica.oferta(leerGuardado(), instalada, ahoraMs) == Oferta.OBLIGATORIA
                if (forzar || VersionLogica.tocaComprobar(prefs.getLong("ultima_comprobacion", 0L), ahoraMs, obligatoriaGuardada)) {
                    try {
                        // Del servidor, no de la caché: si no hay red falla y se conserva lo último conocido
                        val doc = db.collection("appConfig").document("version").get(Source.SERVER).await()
                        // Documento ausente = no hay versión publicada; presente pero mal formado también se ignora (deja de bloquear)
                        val info = if (doc.exists()) VersionLogica.interpretar(doc.data, BuildConfig.DEBUG) else null
                        guardar(info)
                        prefs.edit().putLong("ultima_comprobacion", ahoraMs).apply()
                        leido = true
                    } catch (e: Exception) {
                        // Sin red o sin permiso: se usa lo último conocido (una obligatoria conocida sigue bloqueando)
                    }
                }
            } finally {
                leyendo.unlock()
            }
        }
        publicar(ahoraMs)
        return leido
    }

    /** «Más tarde»: esa versión no vuelve a ofrecerse en 24 h (la obligatoria no se puede aplazar). */
    fun aplazar(versionCode: Long, ahoraMs: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("aplazada_version", versionCode).putLong("aplazada_hasta", ahoraMs + VersionLogica.APLAZAR_MS).apply()
        publicar(ahoraMs)
    }

    /** Vuelve a calcular la oferta con lo guardado (p. ej. tras instalar con éxito, cuando la versión instalada ya cambió). */
    fun recalcular(ahoraMs: Long = System.currentTimeMillis()) = publicar(ahoraMs)

    private fun publicar(ahoraMs: Long) {
        val info = leerGuardado()
        _disponible.value = info?.takeIf { it.versionCode > instalada }
        val oferta = VersionLogica.oferta(
            info, instalada, ahoraMs,
            prefs.getLong("aplazada_version", 0L), prefs.getLong("aplazada_hasta", 0L)
        )
        _oferta.value = if (oferta == Oferta.NINGUNA) OfertaActual.NINGUNA else OfertaActual(oferta, info)
    }

    private fun guardar(info: InfoVersion?) {
        val e = prefs.edit()
        if (info == null) {
            e.remove("v_codigo")
        } else {
            e.putLong("v_codigo", info.versionCode).putString("v_nombre", info.versionName).putString("v_url", info.apkUrl)
                .putString("v_sha", info.sha256).putLong("v_minima", info.minimaVersionCode).putString("v_notas", info.notas)
                .putLong("v_tam", info.tamanoBytes ?: 0L)
        }
        e.apply()
    }

    private fun leerGuardado(): InfoVersion? {
        val codigo = prefs.getLong("v_codigo", 0L)
        if (codigo <= 0) return null
        return InfoVersion(
            versionCode = codigo,
            versionName = prefs.getString("v_nombre", null) ?: codigo.toString(),
            apkUrl = prefs.getString("v_url", null) ?: return null,
            sha256 = prefs.getString("v_sha", null) ?: return null,
            minimaVersionCode = prefs.getLong("v_minima", 0L),
            notas = prefs.getString("v_notas", null).orEmpty(),
            tamanoBytes = prefs.getLong("v_tam", 0L).takeIf { it > 0 }
        )
    }

    /** «Actualizada a la versión X» una sola vez tras reiniciar con la versión nueva. Devuelve el nombre o null. */
    fun versionRecienActualizada(): String? {
        val vista = prefs.getLong("version_vista", 0L)
        prefs.edit().putLong("version_vista", instalada).apply()
        return if (vista in 1 until instalada) BuildConfig.VERSION_NAME else null
    }
}
