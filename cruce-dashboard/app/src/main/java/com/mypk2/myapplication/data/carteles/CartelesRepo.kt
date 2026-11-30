package com.mypk2.myapplication.data.carteles

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.FalloAccion
import com.mypk2.myapplication.data.auditoria.Pedido
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.imagenes.ContratoImagenes
import com.mypk2.myapplication.data.imagenes.LecturaImagenes
import com.mypk2.myapplication.data.imagenes.VersionImagen
import java.util.Date
import kotlinx.coroutines.withTimeout

/**
 * Decisión 0034 · lo que el panel móvil lee y escribe del cartel de Inicio.
 *  - `carteles/{id}`: `titulo`, `desde`, `hasta` (timestamps), `activo`, `imagenVersion`, `destino`; ningún otro campo.
 *  - `carteles/{id}/imagenes/completa` = `{version, data}` (sin miniatura), con `version` = `imagenVersion` (SHA-256 de la imagen, 16 hex).
 * Crear, editar y borrar son UNA transacción cada una (documento + imagen): todo o nada, sin cola sin conexión. NO llevan entrada de
 * auditoría (las reglas no la piden: son avisos de la directiva, como noticias, obras, banners y anuncios; ver el comentario de `carteles` en `firestore.rules`).
 */
object CartelesRepo {
    private const val TAG = "CartelesRepo"
    const val COL = "carteles"
    private const val ESPERA_MS = 20_000L

    /** Escucha toda la colección (son pocos documentos y NO lleva imágenes). Quien llama debe hacer `remove()` al salir. */
    fun escuchar(onLista: (List<Cartel>) -> Unit, onError: () -> Unit): ListenerRegistration =
        db.collection(COL).addSnapshotListener { snap, e ->
            if (e != null || snap == null) {
                Log.w(TAG, "No se pudieron leer los carteles: ${e?.code}")
                onError()
                return@addSnapshotListener
            }
            onLista(snap.documents.map { Cartel.from(it) })
        }

    /** La imagen `completa` de un cartel (1 lectura del servidor o la caché), o `null` si falta, está mal formada o su versión no es la esperada. */
    suspend fun leerImagen(id: String, versionEsperada: String): LecturaImagenes.ImagenLeida? {
        val s = withTimeout(ESPERA_MS) { db.collection(COL).document(id).collection("imagenes").document("completa").get(Source.DEFAULT).await() }
        val img = if (s.exists()) LecturaImagenes.imagenDe(s.data) else null
        return img?.takeIf { it.version == versionEsperada }
    }

    private fun hora(ms: Long) = Timestamp(Date(ms))

    /** Valida la imagen ya comprimida (base64 sin prefijo, ≤ 300 000) y devuelve su versión. Lanza un fallo en español si no sirve. */
    private fun versionDe(base64: String): String {
        if (!ContratoImagenes.esBase64(base64)) throw FalloAccion("imagen", "La imagen no se pudo leer. Elige otra. No se guardó nada.")
        if (base64.length > CartelReglas.TOPE_IMAGEN) throw FalloAccion("imagen", "La imagen pesa demasiado. Elige otra. No se guardó nada.")
        return VersionImagen.de(listOf(base64))
    }

    /** Crea un cartel con su imagen en UNA transacción . Devuelve el id. */
    suspend fun crear(v: CartelReglas.Valido, activo: Boolean, imagenBase64: String): ResultadoAccion<String> = AuditoriaRepo.paso {
        val version = versionDe(imagenBase64)
        val ref = db.collection(COL).document()
        AuditoriaRepo.ejecutarConAuditoria(auditar = false) { tx ->
            tx.set(
                ref,
                mapOf(
                    "titulo" to v.titulo, "desde" to hora(v.desde), "hasta" to hora(v.hasta),
                    "activo" to activo, "imagenVersion" to version, "destino" to v.destino,
                )
            )
            tx.set(ref.collection("imagenes").document("completa"), mapOf("version" to version, "data" to imagenBase64))
            Pedido.Escribir(null, ref.id)
        }
    }

    /**
     * Edita un cartel con `update` y SOLO los campos que cambiaron respecto de `actual` (si no cambió nada, no escribe nada). Con una imagen
     * nueva escribe `imagenes/completa` y el `imagenVersion` nuevo en la misma transacción.
     */
    suspend fun editar(actual: Cartel, v: CartelReglas.Valido, activo: Boolean, imagenNueva: String?): ResultadoAccion<Unit> = AuditoriaRepo.paso {
        val version = imagenNueva?.let { versionDe(it) }
        val cambios = linkedMapOf<String, Any>()
        if (v.titulo != actual.titulo) cambios["titulo"] = v.titulo
        if (v.desde != actual.desde) cambios["desde"] = hora(v.desde)
        if (v.hasta != actual.hasta) cambios["hasta"] = hora(v.hasta)
        if (activo != actual.activo) cambios["activo"] = activo
        if (v.destino != actual.destino) cambios["destino"] = v.destino
        if (version != null && version != actual.imagenVersion) cambios["imagenVersion"] = version
        val ref = db.collection(COL).document(actual.id)
        AuditoriaRepo.ejecutarConAuditoria(auditar = false) { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) return@ejecutarConAuditoria Pedido.Nada("no-existe", "Este cartel ya no existe. Actualiza la lista; no se cambió nada.")
            if (cambios.isEmpty() && imagenNueva == null) return@ejecutarConAuditoria Pedido.Escribir(null, Unit)
            if (cambios.isNotEmpty()) tx.update(ref, cambios)
            if (imagenNueva != null) tx.set(ref.collection("imagenes").document("completa"), mapOf("version" to version!!, "data" to imagenNueva))
            Pedido.Escribir(null, Unit)
        }
    }

    /** Borra el cartel Y su imagen en la misma transacción (sin subdocumento huérfano). */
    suspend fun borrar(c: Cartel): ResultadoAccion<Unit> = AuditoriaRepo.paso {
        val ref = db.collection(COL).document(c.id)
        AuditoriaRepo.ejecutarConAuditoria(auditar = false) { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) return@ejecutarConAuditoria Pedido.Nada("no-existe", "Este cartel ya no existe. Actualiza la lista.")
            tx.delete(ref.collection("imagenes").document("completa"))
            tx.delete(ref)
            Pedido.Escribir(null, Unit)
        }
    }
}
