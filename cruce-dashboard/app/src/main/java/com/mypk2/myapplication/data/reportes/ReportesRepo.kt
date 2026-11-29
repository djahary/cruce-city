package com.mypk2.myapplication.data.reportes

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.mypk2.myapplication.data.auditoria.AccionAuditoria
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.EntradaAuditoria
import com.mypk2.myapplication.data.auditoria.FalloAccion
import com.mypk2.myapplication.data.auditoria.Pedido
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.membresia.sinPrefijoBase64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** Resultado de una operación de la bandeja: el valor, o un fallo con un mensaje listo para mostrar (y un código estable). */
sealed interface ResultadoReportes<out T> {
    data class Hecho<T>(val valor: T) : ResultadoReportes<T>
    data class Fallo(val mensaje: String, val codigo: String = "error") : ResultadoReportes<Nothing>
}

/**
 * Acceso a Firestore de la bandeja de **Reportes de la app** (spec 025; contrato: `plan-seguridad.md` §1 y §1.5). Solo el
 * administrador lee y cambia `reportes_app`. El listado NUNCA toca `adjuntos` (la captura se lee aparte, al abrir el detalle).
 *
 * Todo se lee del SERVIDOR (`Source.SERVER`): en una bandeja de triaje, la copia sin conexión mostraría reportes viejos como si
 * fueran nuevos. Sin red falla con «Sin conexión» y **Reintentar**. Las escrituras son transacciones: no se encolan.
 */
object ReportesRepo {
    private const val TAG = "ReportesRepo"
    const val COL = "reportes_app"
    const val PAGINA = 20
    private const val ESPERA_MS = 20_000L

    /** Una página de la bandeja: los reportes, el cursor para pedir la siguiente y si hay más. */
    data class Pagina(val reportes: List<ReporteApp>, val cursor: DocumentSnapshot?, val hayMas: Boolean)

    private class FalloReportes(val codigo: String, mensaje: String) : Exception(mensaje)

    /** Cualquier error → texto en español, sin códigos técnicos. */
    fun mensajeDeError(e: Throwable): String {
        val codigo = (e as? FirebaseFirestoreException)?.code
        return when {
            e is FalloReportes -> e.message.orEmpty()
            e is FalloAccion -> e.message.orEmpty()
            e is TimeoutCancellationException -> "No se pudo confirmar a tiempo. Revisa tu internet y vuelve a intentar."
            codigo == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Tu cuenta no puede leer o cambiar los reportes, o las reglas del servidor todavía no lo permiten."
            codigo == FirebaseFirestoreException.Code.UNAVAILABLE || codigo == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Sin conexión: revisa tu internet y vuelve a intentar."
            codigo == FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
                "Falta preparar el servidor para este filtro (índice de Firestore). Avisa a quien administra el proyecto."
            else -> "No se pudo completar la operación. Vuelve a intentar."
        }
    }

    internal suspend fun <T> paso(bloque: suspend () -> T): ResultadoReportes<T> = try {
        ResultadoReportes.Hecho(bloque())
    } catch (e: TimeoutCancellationException) {
        ResultadoReportes.Fallo(mensajeDeError(e), "tiempo")
    } catch (e: CancellationException) {
        throw e // la pantalla se cerró: no es un fallo del servidor
    } catch (e: Exception) {
        Log.w(TAG, "Operación rechazada: ${(e as? FirebaseFirestoreException)?.code ?: e.javaClass.simpleName}")
        ResultadoReportes.Fallo(mensajeDeError(e), (e as? FalloReportes)?.codigo ?: (e as? FalloAccion)?.codigo ?: (e as? FirebaseFirestoreException)?.code?.name?.lowercase() ?: "error")
    }

    internal fun falla(codigo: String, mensaje: String): Nothing = throw FalloReportes(codigo, mensaje)

    internal fun uidAdmin(): String? = FirebaseAuth.getInstance().currentUser?.uid

    internal fun serverTimestamp(): Any = FieldValue.serverTimestamp()

    /**
     * Una página de la bandeja (la más reciente primero) con los filtros dados. Se piden 21 para saber si hay otra página
     * (`hayMas`). `cursor` es el último documento de la página anterior. No toca `adjuntos`.
     */
    suspend fun leerReportes(filtros: FiltrosReportes, cursor: DocumentSnapshot?): ResultadoReportes<Pagina> = paso {
        var q: Query = db.collection(COL)
        for ((campo, valor) in filtros.consulta().donde) q = q.whereEqualTo(campo, valor)
        q = q.orderBy("creadoEn", Query.Direction.DESCENDING)
        if (cursor != null) q = q.startAfter(cursor)
        val snap = withTimeout(ESPERA_MS) { q.limit(PAGINA + 1L).get(Source.SERVER).await() }
        val docs = snap.documents.take(PAGINA)
        Pagina(docs.map(ReporteApp::from), docs.lastOrNull(), snap.size() > PAGINA)
    }

    /** Cuántos reportes están en `nuevo` (agregación en el servidor: no baja documentos; 1 lectura por cada 1 000 contados). */
    suspend fun contarNuevos(): ResultadoReportes<Int> = paso {
        withTimeout(ESPERA_MS) {
            db.collection(COL).whereEqualTo("estado", EstadoReporte.NUEVO.codigo).count().get(AggregateSource.SERVER).await().count.toInt()
        }
    }

    /** El reporte tal como está ahora en el servidor (o nulo si ya no existe). */
    suspend fun leerReporte(id: String): ResultadoReportes<ReporteApp?> = paso {
        val s = withTimeout(ESPERA_MS) { db.collection(COL).document(id).get(Source.SERVER).await() }
        if (s.exists()) ReporteApp.from(s) else null
    }

    /**
     * La captura (`reportes_app/{id}/adjuntos/captura`): el base64 SIN prefijo (se tolera el prefijo `data:` por si algún dato antiguo
     * lo trae) o nulo si no existe. 1 lectura (+ 1 de las reglas: el reporte padre).
     */
    suspend fun leerCaptura(id: String): ResultadoReportes<String?> = paso {
        val s = withTimeout(ESPERA_MS) { db.collection(COL).document(id).collection("adjuntos").document("captura").get(Source.SERVER).await() }
        (s.getString("captura"))?.let(::sinPrefijoBase64)?.takeIf { it.isNotBlank() }
    }
}

/** Cambios de estado de la bandeja: una transacción por cambio. */
object ReportesOperaciones {
    /**
     * Cambia el estado en UNA transacción: relee el reporte y rechaza si ya no está en el estado que se vio (otra persona lo cambió) o
     * si la transición no es válida; escribe exactamente `estado`, `actualizadoEn` (hora del servidor) y `actualizadoPor` (uid del
     * administrador); y, al **resolver**, borra `adjuntos/captura` en la misma transacción (decisión 0018 §3): todo o nada.
     * `reporte` es el que se vio (su `estado` y su `tieneCaptura`). Devuelve el nuevo estado.
     */
    suspend fun cambiarEstado(reporte: ReporteApp, nuevo: EstadoReporte): ResultadoReportes<EstadoReporte> = ReportesRepo.paso {
        val uid = ReportesRepo.uidAdmin() ?: ReportesRepo.falla("sin-sesion", "No hay una sesión de administrador abierta.")
        if (nuevo !in EstadoReporte.siguientesDe(reporte.estado)) ReportesRepo.falla("transicion", "Ese cambio de estado no es posible.")
        val ref = db.collection(ReportesRepo.COL).document(reporte.id)
        val refCaptura = ref.collection("adjuntos").document("captura")
        val visto = reporte.estado
        // Spec 030: al RESOLVER se suma la entrada `reporte_resuelto` (el «visto» no se audita: ni lee el contador ni escribe entrada).
        // La transacción devuelve un código si no escribió: así no depende de excepciones que Firestore envuelve.
        val resultado = AuditoriaRepo.ejecutarConAuditoria(auditar = nuevo == EstadoReporte.RESUELTO) { tx ->
            val actual = tx.get(ref)
            if (!actual.exists()) return@ejecutarConAuditoria Pedido.Escribir(null, "no-existe")
            if (actual.getString("estado") != visto) return@ejecutarConAuditoria Pedido.Escribir(null, "conflicto")
            tx.update(ref, EstadoReporte.cambioDeEstado(nuevo, uid, ReportesRepo.serverTimestamp()))
            if (nuevo == EstadoReporte.RESUELTO && actual.getBoolean("tieneCaptura") == true) tx.delete(refCaptura)
            val entrada = if (nuevo == EstadoReporte.RESUELTO) {
                val a = AccionAuditoria.REPORTE_RESUELTO
                EntradaAuditoria.Datos(a.codigo, "${ReportesRepo.COL}/${reporte.id}", actual.getString("uid").orEmpty(), EntradaAuditoria.resumenDe(a.codigo))
            } else null
            Pedido.Escribir(entrada, "ok")
        }
        when (resultado) {
            "ok" -> nuevo
            "no-existe" -> ReportesRepo.falla("no-existe", "Este reporte ya no existe. Actualiza la pantalla.")
            else -> ReportesRepo.falla("conflicto", "Otra persona cambió este reporte mientras lo tenías abierto. Se actualizó la pantalla; no se cambió nada.")
        }
    }
}
