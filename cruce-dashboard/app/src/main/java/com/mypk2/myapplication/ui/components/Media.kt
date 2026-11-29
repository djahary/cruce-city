package com.mypk2.myapplication.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/**
 * Muestra una imagen desde: URL http(s), data URI base64, o base64 crudo (sin prefijo,
 * como guarda la app de vecinos). Equivale a la función imgSrc() del web.
 */
@Composable
fun RemoteImage(
    data: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    cornerRadius: Dp = 8.dp,
    contentDescription: String? = null
) {
    val shaped = modifier.clip(RoundedCornerShape(cornerRadius))
    if (data.isNullOrBlank()) {
        ImagePlaceholder(shaped)
        return
    }
    when {
        data.startsWith("http") -> {
            AsyncImage(model = data, contentDescription = contentDescription, modifier = shaped, contentScale = contentScale)
        }
        else -> {
            val bitmap = remember(data) {
                runCatching {
                    val clean = if (data.startsWith("data:")) data.substringAfter(",") else data.replace("\\s".toRegex(), "")
                    val bytes = Base64.decode(clean, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
            if (bitmap != null) {
                Image(bitmap = bitmap, contentDescription = contentDescription, modifier = shaped, contentScale = contentScale)
            } else {
                ImagePlaceholder(shaped)
            }
        }
    }
}

@Composable
private fun ImagePlaceholder(modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Photo, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
    }
}

@Composable
fun rememberToast(): (String) -> Unit {
    val ctx = LocalContext.current
    return remember { { msg: String -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() } }
}

@Composable
fun LoadingBox(text: String = "Cargando...") {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
