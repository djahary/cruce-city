package com.cruceelmilagro.app.data.reportes

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.cruceelmilagro.app.data.membresia.MembresiaRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton

/** Nombres de campo del contrato (`plan-seguridad.md` §1), en un solo sitio. */
object CamposReporte {
    const val COLECCION = "reportes_app"
    const val SUB_ADJUNTOS = "adjuntos"
    const val DOC_CAPTURA = "captura"
    const val COLECCION_LIMITE = "reportes_app_limite"

    const val UID = "uid"
    const val NOMBRE = "nombre"
    const val CATEGORIA = "categoria"
    const val DESCRIPCION = "descripcion"
    const val APP_VERSION_NAME = "appVersionName"
    const val APP_VERSION_CODE = "appVersionCode"
    const val ANDROID_SDK = "androidSdk"
    const val MODELO = "modelo"
    const val TIENE_CAPTURA = "tieneCaptura"
    const val ESTADO = "estado"
    const val CREADO_EN = "creadoEn"

    const val CAPTURA = "captura"

    const val ULTIMO_EN = "ultimoEn"
    const val DESDE = "desde"
    const val N = "n"
}

/** Un reporte tal como se lista en «Mis reportes» (v1: sin captura ni respuesta del admin, decisión 0018 §6). */
data class ReporteApp(
    val id: String,
    val categoria: Categoria?,
    val descripcion: String,
    val estado: EstadoReporte,
    /** `null` mientras el servidor aún no pone la hora. */
    val creadoEnMs: Long?
) {
    companion object {
        fun desde(d: DocumentSnapshot): ReporteApp = ReporteApp(
            id = d.id,
            categoria = Categoria.desde(d.getString(CamposReporte.CATEGORIA)),
            descripcion = d.getString(CamposReporte.DESCRIPCION).orEmpty(),
            estado = EstadoReporte.desde(d.getString(CamposReporte.ESTADO)),
            creadoEnMs = d.getTimestamp(CamposReporte.CREADO_EN)?.toDate()?.time
        )
    }
}

data class PaginaReportes(val reportes: List<ReporteApp>, val ultimo: DocumentSnapshot?, val hayMas: Boolean)

sealed class ResultadoLista {
    data class Ok(val pagina: PaginaReportes) : ResultadoLista()
    object SinRed : ResultadoLista()
    object Error : ResultadoLista()
}

sealed class ResultadoEnvio {
    object Enviado : ResultadoEnvio()
    object SinRed : ResultadoEnvio()
    /** Menos de 10 minutos desde el último reporte. */
    data class Espera(val minutos: Int) : ResultadoEnvio()
    /** Ya van 5 en 24 h: se puede de nuevo a partir de [hastaMs] (`desde + 24 h`, en hora del teléfono). */
    data class LlenoHasta(val hastaMs: Long) : ResultadoEnvio()
    data class Invalido(val motivo: ResultadoTexto) : ResultadoEnvio()
    /** El perfil aún no cargó o el nombre no cumple (1–80). Las reglas exigen que sea idéntico al del perfil. */
    object SinNombre : ResultadoEnvio()
    /** Las reglas lo rechazaron (también tras el reintento con la otra rama). No dicen el motivo. */
    object Rechazado : ResultadoEnvio()
    /** Se agotó el tiempo: puede haber llegado o no. Se avisa de mirar «Mis reportes» antes de reintentar. */
    object SinConfirmar : ResultadoEnvio()
    object Error : ResultadoEnvio()
}

/**
 * Envío y lista de reportes de problemas (spec 025; contrato en `sdd/specs/025-reportes-de-problemas/plan-seguridad.md` §1).
 *
 * Un reporte es **un lote** (todo o nada): `reportes_app/{id}` + `reportes_app_limite/{uid}` + (si hay captura)
 * `reportes_app/{id}/adjuntos/captura`. Las reglas no dicen el motivo de un rechazo: la app valida antes y lee su documento de límite.
 */
@Singleton
class ReportesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val membresia: MembresiaRepository
) {
    private companion object {
        const val TIEMPO_LECTURA_MS = 15_000L
        const val TIEMPO_ESCRITURA_MS = 20_000L
        const val PAGINA = 20L
        /** Pausa antes del último intento cuando fallan los dos primeros: cubre la franja de ~100 ms del borde de las 24 h (R7). */
        const val PAUSA_ULTIMO_INTENTO_MS = 2_000L
    }

    /** Id nuevo para un intento de formulario. Se conserva si el envío falla, para que un reintento no duplique. */
    fun idNuevo(): String = db.collection(CamposReporte.COLECCION).document().id

    fun hayRed(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Lo leído de `reportes_app_limite/{uid}`: el valor numérico y el `Timestamp` **original** de `desde` (hay que copiarlo exacto). */
    private class LimiteLeido(val limite: LimiteReportes, val desde: Timestamp)

    private suspend fun leerLimite(uid: String): LimiteLeido? {
        val d = withTimeout(TIEMPO_LECTURA_MS) {
            db.collection(CamposReporte.COLECCION_LIMITE).document(uid).get(Source.SERVER).await()
        }
        if (!d.exists()) return null
        val ultimo = d.getTimestamp(CamposReporte.ULTIMO_EN) ?: return null
        val desde = d.getTimestamp(CamposReporte.DESDE) ?: return null
        val n = d.getLong(CamposReporte.N)?.toInt() ?: return null
        return LimiteLeido(LimiteReportes(ultimo.toDate().time, desde.toDate().time, n), desde)
    }

    /**
     * Envía el reporte. [idIntento] sale de [idNuevo] y se reutiliza si hay que reintentar tras un fallo.
     * [captura] es base64 sin prefijo, ya comprimida a ≤ [com.cruceelmilagro.app.utils.ImageHelper.MAX_CAPTURA_REPORTE_CHARS].
     */
    suspend fun enviar(
        idIntento: String,
        categoria: Categoria,
        descripcion: String,
        datos: ReporteLogica.DatosTecnicos,
        captura: String?,
        ahoraMs: () -> Long = System::currentTimeMillis,
        pausaUltimoIntentoMs: Long = PAUSA_ULTIMO_INTENTO_MS
    ): ResultadoEnvio {
        val texto = descripcion.trim()
        val valido = ReporteLogica.validarDescripcion(texto)
        if (valido != ResultadoTexto.OK) return ResultadoEnvio.Invalido(valido)
        val uid = auth.currentUser?.uid ?: return ResultadoEnvio.Error
        val nombre = membresia.perfil.value?.nombre?.takeIf { it.isNotBlank() && it.length <= ReporteLogica.NOMBRE_MAX }
            ?: return ResultadoEnvio.SinNombre
        if (!hayRed()) return ResultadoEnvio.SinRed

        return try {
            val leido = try { leerLimite(uid) } catch (e: TimeoutCancellationException) { return ResultadoEnvio.SinRed }
            when (val d = LimiteLogica.decidir(leido?.limite, ahoraMs())) {
                is DecisionLimite.Espera -> ResultadoEnvio.Espera(d.minutos)
                is DecisionLimite.LlenoHasta -> ResultadoEnvio.LlenoHasta(d.hastaMs)
                is DecisionLimite.Enviar -> {
                    val primero = confirmar(idIntento, uid, nombre, categoria, texto, datos, captura, d.rama, leido)
                    if (primero != IntentoLote.RECHAZADO) return primero.aResultado()
                    // Las reglas dicen «no» sin decir por qué. Cerca del borde de las 24 h el reloj del teléfono y el del servidor
                    // pueden discrepar: se relee y se reintenta UNA vez con la otra rama.
                    val releido = leerLimite(uid)
                    val otra = LimiteLogica.ramaDeReintento(d.rama, releido?.limite, ahoraMs())
                    if (otra == null) {
                        when (val d2 = LimiteLogica.decidir(releido?.limite, ahoraMs())) {
                            is DecisionLimite.Espera -> ResultadoEnvio.Espera(d2.minutos)
                            is DecisionLimite.LlenoHasta -> ResultadoEnvio.LlenoHasta(d2.hastaMs)
                            is DecisionLimite.Enviar -> ResultadoEnvio.Rechazado
                        }
                    } else {
                        val segundo = confirmar(idIntento, uid, nombre, categoria, texto, datos, captura, otra, releido)
                        if (segundo != IntentoLote.RECHAZADO) return segundo.aResultado()
                        // Último intento (R7): una pausa corta, otra lectura y la rama que decida `decidir` con el reloj de ahora
                        delay(pausaUltimoIntentoMs)
                        val ultimoLeido = leerLimite(uid)
                        val ramaFinal = LimiteLogica.ramaDelUltimoIntento(ultimoLeido?.limite, ahoraMs())
                        if (ramaFinal == null) {
                            when (val d3 = LimiteLogica.decidir(ultimoLeido?.limite, ahoraMs())) {
                                is DecisionLimite.Espera -> ResultadoEnvio.Espera(d3.minutos)
                                is DecisionLimite.LlenoHasta -> ResultadoEnvio.LlenoHasta(d3.hastaMs)
                                is DecisionLimite.Enviar -> ResultadoEnvio.Rechazado
                            }
                        } else {
                            val tercero = confirmar(idIntento, uid, nombre, categoria, texto, datos, captura, ramaFinal, ultimoLeido)
                            if (tercero == IntentoLote.RECHAZADO) ResultadoEnvio.Rechazado else tercero.aResultado()
                        }
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            ResultadoEnvio.SinConfirmar
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) ResultadoEnvio.SinRed else ResultadoEnvio.Error
        } catch (e: Exception) {
            ResultadoEnvio.Error
        }
    }

    private enum class IntentoLote {
        ENVIADO, RECHAZADO, SIN_CONFIRMAR;

        fun aResultado(): ResultadoEnvio = when (this) {
            ENVIADO -> ResultadoEnvio.Enviado
            SIN_CONFIRMAR -> ResultadoEnvio.SinConfirmar
            RECHAZADO -> ResultadoEnvio.Rechazado
        }
    }

    /** Escribe el lote. Con tiempo agotado comprueba si el reporte llegó (por su id) antes de decir «sin confirmar». */
    private suspend fun confirmar(
        id: String, uid: String, nombre: String, categoria: Categoria, texto: String, datos: ReporteLogica.DatosTecnicos,
        captura: String?, rama: Rama, leido: LimiteLeido?
    ): IntentoLote {
        if (com.cruceelmilagro.app.BuildConfig.DEBUG) {
            android.util.Log.d("ReportesLote", "rama=$rama n=${LimiteLogica.nSiguiente(rama, leido?.limite)} desdeLeido=${leido?.limite?.desdeMs} ahoraTelefono=${System.currentTimeMillis()}")
        }
        val reporte = db.collection(CamposReporte.COLECCION).document(id)
        val lote = db.batch()
        lote.set(
            reporte, mapOf(
                CamposReporte.UID to uid,
                CamposReporte.NOMBRE to nombre,
                CamposReporte.CATEGORIA to categoria.id,
                CamposReporte.DESCRIPCION to texto,
                CamposReporte.APP_VERSION_NAME to datos.appVersionName,
                CamposReporte.APP_VERSION_CODE to datos.appVersionCode,
                CamposReporte.ANDROID_SDK to datos.androidSdk,
                CamposReporte.MODELO to datos.modelo,
                CamposReporte.TIENE_CAPTURA to (captura != null),
                CamposReporte.ESTADO to "nuevo",
                CamposReporte.CREADO_EN to FieldValue.serverTimestamp()
            )
        )
        lote.set(
            db.collection(CamposReporte.COLECCION_LIMITE).document(uid), mapOf(
                CamposReporte.ULTIMO_EN to FieldValue.serverTimestamp(),
                // «dentro»: el mismo `desde` leído, exacto (con sus nanosegundos); «nueva»: lo pone el servidor
                CamposReporte.DESDE to (if (rama == Rama.DENTRO && leido != null) leido.desde else FieldValue.serverTimestamp()),
                CamposReporte.N to LimiteLogica.nSiguiente(rama, leido?.limite)
            )
        )
        if (captura != null) {
            lote.set(reporte.collection(CamposReporte.SUB_ADJUNTOS).document(CamposReporte.DOC_CAPTURA), mapOf(CamposReporte.CAPTURA to captura))
        }
        return try {
            withTimeout(TIEMPO_ESCRITURA_MS) { lote.commit().await() }
            IntentoLote.ENVIADO
        } catch (e: TimeoutCancellationException) {
            // Sin red Firestore deja el lote en cola y `await()` no termina: ¿llegó?
            if (existe(reporte)) IntentoLote.ENVIADO else IntentoLote.SIN_CONFIRMAR
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) IntentoLote.RECHAZADO else throw e
        }
    }

    private suspend fun existe(ref: com.google.firebase.firestore.DocumentReference): Boolean = try {
        withTimeout(TIEMPO_LECTURA_MS) { ref.get(Source.SERVER).await().exists() }
    } catch (e: Exception) {
        false
    }

    /**
     * «Mis reportes»: los míos, del más nuevo al más viejo, de 20 en 20. Lectura puntual (`get`), no un oyente.
     * Pide el índice compuesto `uid ASC, creadoEn DESC` (ya declarado en `firestore.indexes.json`; el emulador no lo necesita).
     */
    suspend fun misReportes(despuesDe: DocumentSnapshot? = null): ResultadoLista {
        val uid = auth.currentUser?.uid ?: return ResultadoLista.Error
        if (!hayRed()) return ResultadoLista.SinRed
        return try {
            var q: Query = db.collection(CamposReporte.COLECCION)
                .whereEqualTo(CamposReporte.UID, uid)
                .orderBy(CamposReporte.CREADO_EN, Query.Direction.DESCENDING)
                .limit(PAGINA)
            if (despuesDe != null) q = q.startAfter(despuesDe)
            val s = withTimeout(TIEMPO_LECTURA_MS) { q.get(Source.SERVER).await() }
            ResultadoLista.Ok(PaginaReportes(s.documents.map(ReporteApp::desde), s.documents.lastOrNull(), s.size() >= PAGINA))
        } catch (e: TimeoutCancellationException) {
            ResultadoLista.SinRed
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) ResultadoLista.SinRed else ResultadoLista.Error
        } catch (e: Exception) {
            ResultadoLista.Error
        }
    }
}
