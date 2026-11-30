package com.cruceelmilagro.app.data.imagenes

import android.content.Context
import android.net.Uri
import com.cruceelmilagro.app.data.imagenes.PlanImagenes.Resultado
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Sube imágenes con la forma nueva (spec 022): miniatura + completas + versión, **en un solo lote**. Si algo no entra en su tope o no se pudo leer,
 * **no se escribe nada** (nunca un documento a medias). El principal se toca **solo con `update`** y solo en los campos de imagen
 * (decisión 0027, punto 6: nada de `set` del documento entero en productos ni publicaciones).
 *
 * Los usos (`EditarPerfilFragment`, `PerfilComunidadFragment`, `ChoferPanelFragment`, `PanelAgregarProductoFragment`, `CrearPostBottomSheet`)
 * crean los documentos nuevos con [subirDocumentoNuevo]: el principal se escribe sin imágenes y el mismo lote le suma sus campos de imagen.
 */
class ImagenesUploader(private val contexto: Context, private val db: FirebaseFirestore) {

    sealed class Resultado2 {
        /** [version] = la versión nueva de las imágenes (`null` si no había). */
        data class Ok(val version: String? = null) : Resultado2()
        /** La foto no se pudo leer o no cabe en su tope. [que] dice cuál. */
        data class NoCabe(val que: String) : Resultado2()
        object SinFoto : Resultado2()
        object SinConfirmar : Resultado2()
    }

    /** Miniatura de listas y tarjetas (`mini`): 480 px, calidad 75, ≤ 60 000 caracteres (decisión 0032). */
    private suspend fun miniatura(uri: Uri): String? = withContext(Dispatchers.IO) {
        ImageHelper.uriToBase64(contexto, uri, EscaleraCompresion.MINIATURA)
    }

    /** Avatar de la cabecera del perfil: 320 px, calidad 80, ≤ 40 000 caracteres (decisión 0032). */
    private suspend fun avatar(uri: Uri): String? = withContext(Dispatchers.IO) {
        ImageHelper.uriToBase64(contexto, uri, EscaleraCompresion.AVATAR)
    }

    /** Foto completa del detalle: 1080 → 960 → 800 px, calidad 80 → 50, ≤ 300 000 caracteres (decisión 0032). */
    private suspend fun completa(uri: Uri): String? = withContext(Dispatchers.IO) {
        ImageHelper.uriToBase64(contexto, uri, EscaleraCompresion.COMPLETA)
    }

    private fun aResultado(r: Resultado, escribir: (Resultado.Ok) -> Unit): Resultado2? = when (r) {
        is Resultado.Ok -> { escribir(r); null }
        is Resultado.ExcedeTope -> Resultado2.NoCabe(r.que)
        Resultado.SinImagen -> Resultado2.SinFoto
    }

    /** Avatar (320 px) y foto grande de `users/{uid}`; la versión va en el mismo lote. */
    suspend fun subirAvatar(uid: String, uri: Uri): Resultado2 {
        val avatar = avatar(uri) ?: return Resultado2.NoCabe("avatar")
        val perfil = completa(uri) ?: return Resultado2.NoCabe("perfil")
        val plan = PlanImagenes.usuario(avatar, perfil)
        return escribir(db.collection("users").document(uid), plan)
    }

    /** `portada` (Comunidad) o `chofer` (panel del chofer): una imagen completa con su propia versión. */
    suspend fun subirUnica(uid: String, uri: Uri, id: String, campoVersion: String): Resultado2 {
        val data = completa(uri) ?: return Resultado2.NoCabe(id)
        return escribir(db.collection("users").document(uid), PlanImagenes.unica(id, campoVersion, data))
    }

    /**
     * Cambia las fotos de un documento **que ya existe** (producto, publicación…): miniatura + completas + versión + `numImagenes` en un lote;
     * [anteriores] = cuántas completas tenía (las que sobren se borran en el mismo lote). Usa `update` del principal.
     */
    suspend fun cambiarFotos(coleccion: String, id: String, uris: List<Uri>, maximo: Int, anteriores: Int): Resultado2 {
        val plan = planDeDocumento(uris, maximo, anteriores) ?: return Resultado2.NoCabe("foto")
        return escribir(db.collection(coleccion).document(id), plan)
    }

    /**
     * Crea un documento nuevo con sus fotos **en un solo lote**: el principal ([datos], sin campos de imagen) y los campos de imagen + subdocumentos.
     * (Las reglas piden que el subdocumento y la versión del principal lleguen juntos.)
     */
    suspend fun subirDocumentoNuevo(coleccion: String, ref: DocumentReference, datos: Map<String, Any?>, uris: List<Uri>, maximo: Int): Resultado2 {
        val plan = if (uris.isEmpty()) null else (planDeDocumento(uris, maximo, 0) ?: return Resultado2.NoCabe("foto"))
        val lote = db.batch()
        lote.set(ref, datos + (plan?.principal.orEmpty()))
        plan?.subdocumentos?.forEach { (sid, m) -> lote.set(ref.collection("imagenes").document(sid), m) }
        return confirmar(lote, plan?.version)
    }

    private suspend fun planDeDocumento(uris: List<Uri>, maximo: Int, anteriores: Int): Resultado.Ok? {
        if (uris.isEmpty()) return null
        val mini = miniatura(uris.first()) ?: return null
        val completas = uris.take(maximo).map { completa(it) ?: return null }
        return PlanImagenes.documento(mini, completas, maximo, anteriores) as? Resultado.Ok
    }

    /** `update` del principal (solo campos de imagen) + `set` de los subdocumentos + borrado de los que sobran, todo en un lote. */
    private suspend fun escribir(principal: DocumentReference, plan: Resultado): Resultado2 {
        var ok: Resultado.Ok? = null
        aResultado(plan) { ok = it }?.let { return it }
        val p = ok!!
        val lote = db.batch()
        lote.update(principal, p.principal.mapValues { (_, v) -> v ?: FieldValue.delete() })
        p.subdocumentos.forEach { (id, m) -> lote.set(principal.collection("imagenes").document(id), m) }
        p.borrar.forEach { lote.delete(principal.collection("imagenes").document(it)) }
        return confirmar(lote, p.version)
    }

    private suspend fun confirmar(lote: com.google.firebase.firestore.WriteBatch, version: String?): Resultado2 =
        try {
            withTimeout(TIEMPO_MS) { lote.commit().await() }
            Resultado2.Ok(version)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Resultado2.SinConfirmar
        }

    companion object {
        const val LADO_AVATAR = 320
        const val LADO_MINI = 480
        const val LADO_COMPLETA = 1080
        private const val TIEMPO_MS = 30_000L
    }
}
