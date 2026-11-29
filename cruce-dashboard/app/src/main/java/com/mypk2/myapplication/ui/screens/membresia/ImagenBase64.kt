package com.mypk2.myapplication.ui.screens.membresia

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.mypk2.myapplication.data.membresia.sinPrefijoBase64

/** Base64 (con o sin prefijo `data:`) → imagen; nulo si no se puede decodificar. */
fun decodificarImagen(base64: String?): ImageBitmap? {
    if (base64.isNullOrBlank()) return null
    return runCatching {
        val limpio = sinPrefijoBase64(base64).replace("\\s".toRegex(), "")
        val bytes = Base64.decode(limpio, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

/** Zoom máximo de la captura (pellizco); a 1× se ve entera. */
private const val ZOOM_MAX = 6f
private const val ZOOM_DOBLE_TOQUE = 2.5f

/**
 * Imagen con zoom por pellizco y arrastre; el doble toque alterna entre «ajustar» y un acercamiento. Ocupa todo el espacio que le dan.
 * Al volver a 1× la imagen se recentra sola.
 */
@Composable
fun ImagenConZoom(imagen: ImageBitmap, descripcion: String, modifier: Modifier = Modifier) {
    var escala by remember { mutableFloatStateOf(1f) }
    var desplazamiento by remember { mutableStateOf(Offset.Zero) }
    var tamano by remember { mutableStateOf(IntSize.Zero) }

    // Con zoom `e`, la imagen puede moverse como mucho (e − 1) / 2 del tamaño del recuadro a cada lado.
    fun limitar(o: Offset, e: Float): Offset {
        val maxX = tamano.width * (e - 1f) / 2f
        val maxY = tamano.height * (e - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier
            .onSizeChanged { tamano = it }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nueva = (escala * zoom).coerceIn(1f, ZOOM_MAX)
                    desplazamiento = if (nueva <= 1f) Offset.Zero else limitar(desplazamiento + pan * nueva, nueva)
                    escala = nueva
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (escala > 1f) { escala = 1f; desplazamiento = Offset.Zero } else escala = ZOOM_DOBLE_TOQUE
                })
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = imagen,
            contentDescription = descripcion,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = escala; scaleY = escala
                translationX = desplazamiento.x; translationY = desplazamiento.y
            }
        )
    }
}
