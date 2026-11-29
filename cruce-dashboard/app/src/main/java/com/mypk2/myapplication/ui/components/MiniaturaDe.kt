package com.mypk2.myapplication.ui.components

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.imagenes.ImagenesRepo
import com.mypk2.myapplication.data.imagenes.LecturaImagenes
import com.mypk2.myapplication.ui.screens.membresia.decodificarImagen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Spec 022 · caché de las miniaturas ya decodificadas, **solo en memoria** y solo de la sesión (no se guarda nada en el teléfono).
 * LRU de ≈ 60 bitmaps pequeños (~200 px). La clave es `ruta#versión`: si el documento cambia de foto, la clave cambia y se vuelve a leer.
 */
object MiniaturaCache {
    const val CAPACIDAD = 60
    private val lru = LruCache<String, ImageBitmap>(CAPACIDAD)

    fun get(clave: String): ImageBitmap? = lru.get(clave)
    fun put(clave: String, imagen: ImageBitmap) { lru.put(clave, imagen) }
}

/**
 * Spec 022 · la foto de una fila de una lista (Noticias, Obras, Banners, Anuncios, Comunidad).
 *  - Si el documento trae una foto subida (`version` no vacía): lee **solo** `…/imagenes/mini` (1 lectura, solo de las filas visibles porque
 *    las listas son `LazyColumn`) y la guarda en [MiniaturaCache]; la 2.ª vez que se abre la lista no vuelve a leer.
 *  - Si no: pinta la URL o el dato antiguo con [RemoteImage]. Si la miniatura falta o está rota: cae a la URL; si tampoco hay, el recuadro vacío.
 * Nunca lee `imagenes/1…3`. Los estados llevan texto para lectores de pantalla.
 */
@Composable
fun MiniaturaDe(
    coleccion: String,
    id: String,
    version: String,
    urlRespaldo: String,
    modifier: Modifier = Modifier,
    descripcion: String = "Foto",
    cornerRadius: Dp = 8.dp,
) {
    if (version.isBlank()) {
        RemoteImage(urlRespaldo, modifier, cornerRadius = cornerRadius, contentDescription = if (urlRespaldo.isBlank()) null else descripcion)
        return
    }
    val clave = LecturaImagenes.claveDeCache(LecturaImagenes.rutaDeImagen(coleccion, id, "mini"), version)
    var imagen by remember(clave) { mutableStateOf(MiniaturaCache.get(clave)) }
    var fallo by remember(clave) { mutableStateOf(false) }
    LaunchedEffect(clave) {
        if (imagen != null) return@LaunchedEffect
        try {
            val leida = ImagenesRepo.leerMini(coleccion, id, version)
            val bitmap = leida?.let { withContext(Dispatchers.Default) { decodificarImagen(it.data) } }
            if (bitmap != null) { MiniaturaCache.put(clave, bitmap); imagen = bitmap } else fallo = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fallo = true
        }
    }
    val bitmap = imagen
    when {
        bitmap != null -> Image(
            bitmap = bitmap, contentDescription = descripcion, contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(cornerRadius))
        )
        fallo -> RemoteImage(urlRespaldo, modifier, cornerRadius = cornerRadius, contentDescription = if (urlRespaldo.isBlank()) null else descripcion)
        else -> Box(modifier.semantics { contentDescription = "Cargando la foto" }) { RemoteImage("", Modifier.fillMaxSize(), cornerRadius = cornerRadius) }
    }
}
