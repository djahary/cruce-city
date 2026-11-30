package com.cruceelmilagro.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.cruceelmilagro.app.data.imagenes.EscaleraCompresion
import android.util.Base64
import android.widget.ImageView
import com.bumptech.glide.Glide
import java.io.ByteArrayOutputStream
import java.io.InputStream

object ImageHelper {

    /**
     * Tope único de caracteres base64 por imagen (spec 021; el mismo número va en `firestore.rules`).
     * 300 000 caracteres ≈ 225 KB. La app produce como máximo ~272 000 (600×600 con ruido puro, medido por Seguridad en la 010);
     * tres imágenes por documento (p. ej. DNI, licencia, vehículo) suman < 1 MiB.
     */
    const val MAX_BASE64_CHARS = 300_000

    /** Tope de un adjunto de chat (video, documento, audio): 600 KiB crudos. */
    const val MAX_ADJUNTO_BYTES = 600 * 1024

    /**
     * Su base64 con `NO_WRAP` mide ⌈600 KiB · 4/3⌉ = 819 200 caracteres (≈ 0,78 MiB): cabe en un documento de 1 MiB junto al resto
     * de los campos del mensaje. Con `DEFAULT` (saltos de línea cada 76 caracteres) serían ~830 000.
     */
    const val MAX_ADJUNTO_CHARS = 819_200

    /**
     * Tope de la captura de un reporte de problemas (spec 025, decisión 0018 §2; el mismo número va en `firestore.rules`):
     * 200 000 caracteres ≈ 150 KB. Menor que el de la constancia de pago (300 000), que no cambia.
     */
    const val MAX_CAPTURA_REPORTE_CHARS = 200_000

    /** Lado mayor con el que se parte una captura de pantalla de un reporte (legible; luego baja si no cabe en el tope). */
    const val LADO_MAYOR_CAPTURA_REPORTE = 1280

    /**
     * Codifica el bitmap como JPEG en base64 **sin pasar de [tope]** (por defecto [MAX_BASE64_CHARS]): empieza con calidad 70 y,
     * si se pasa, baja la calidad (60, 50, 40, 30) y después reduce el tamaño un 20 % por vuelta (hasta 5 veces).
     * Devuelve `null` si ni así cabe (la pantalla debe avisar «La imagen es demasiado pesada»).
     */
    fun codificarConTope(bitmap: Bitmap, tope: Int = MAX_BASE64_CHARS): String? {
        var actual = bitmap
        var escala = 0
        while (true) {
            for (calidad in intArrayOf(70, 60, 50, 40, 30)) {
                val salida = ByteArrayOutputStream()
                actual.compress(Bitmap.CompressFormat.JPEG, calidad, salida)
                val base64 = Base64.encodeToString(salida.toByteArray(), Base64.NO_WRAP)
                if (base64.length <= tope) return base64
            }
            if (++escala > 5) return null
            actual = Bitmap.createScaledBitmap(
                actual, (actual.width * 0.8f).toInt().coerceAtLeast(1), (actual.height * 0.8f).toInt().coerceAtLeast(1), true
            )
        }
    }

    /**
     * Recorta un Bitmap al centro con una relación de aspecto específica.
     */
    fun cropBitmapToRatio(bitmap: Bitmap, aspectRatioWidth: Int, aspectRatioHeight: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        
        val targetRatio = aspectRatioWidth.toFloat() / aspectRatioHeight.toFloat()
        val currentRatio = width.toFloat() / height.toFloat()
        
        var cropWidth = width
        var cropHeight = height
        var startX = 0
        var startY = 0
        
        if (currentRatio > targetRatio) {
            // La imagen es más ancha que la relación objetivo - recortar los lados
            cropWidth = (height * targetRatio).toInt()
            startX = (width - cropWidth) / 2
        } else {
            // La imagen es más alta que la relación objetivo - recortar arriba/abajo
            cropHeight = (width / targetRatio).toInt()
            startY = (height - cropHeight) / 2
        }
        
        return Bitmap.createBitmap(bitmap, startX, startY, cropWidth, cropHeight)
    }

    /**
     * Convierte una Uri de imagen local en un String Base64 comprimido y encuadrado a una relación de aspecto específica.
     */
    fun uriToBase64(context: Context, uri: Uri, cropRatioWidth: Int, cropRatioHeight: Int): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            // Recortar la imagen con la relación de aspecto indicada
            val croppedBitmap = cropBitmapToRatio(originalBitmap, cropRatioWidth, cropRatioHeight)

            // Redimensionar la imagen a un máximo de 600px
            val maxDimension = 600
            val width = croppedBitmap.width
            val height = croppedBitmap.height
            val (newWidth, newHeight) = if (width > height) {
                val ratio = width.toFloat() / height.toFloat()
                maxDimension to (maxDimension / ratio).toInt()
            } else {
                val ratio = height.toFloat() / width.toFloat()
                (maxDimension / ratio).toInt() to maxDimension
            }

            val scaledBitmap = Bitmap.createScaledBitmap(croppedBitmap, newWidth, newHeight, true)
            codificarConTope(scaledBitmap)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Convierte una Uri de imagen local en un String Base64 comprimido conservando su aspecto original.
     */
    fun uriToBase64(
        context: Context,
        uri: Uri,
        ladoMayor: Int = 600,
        tope: Int = MAX_BASE64_CHARS,
        soloReducir: Boolean = false
    ): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            // Redimensionar la imagen a un máximo de [ladoMayor] px sin recortar (por defecto 600, como siempre;
            // con [soloReducir] una imagen más chica no se agranda)
            val width = originalBitmap.width
            val height = originalBitmap.height
            val maxDimension = if (soloReducir) minOf(ladoMayor, maxOf(width, height)) else ladoMayor
            val (newWidth, newHeight) = if (width > height) {
                val ratio = width.toFloat() / height.toFloat()
                maxDimension to (maxDimension / ratio).toInt().coerceAtLeast(1)
            } else {
                val ratio = height.toFloat() / width.toFloat()
                (maxDimension / ratio).toInt().coerceAtLeast(1) to maxDimension
            }

            val scaledBitmap = Bitmap.createScaledBitmap(originalBitmap, newWidth, newHeight, true)
            codificarConTope(scaledBitmap, tope)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Convierte una Uri en base64 con una [EscaleraCompresion] (decisión 0032): empieza por su lado y su calidad de diseño y solo baja si no
     * cabe en su tope (primero la calidad, después el lado). Nunca agranda. Conserva el aspecto. `null` si ni en el último escalón cabe.
     */
    fun uriToBase64(context: Context, uri: Uri, escalera: EscaleraCompresion): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val original = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()
            if (original == null) return null

            val ladoOriginal = maxOf(original.width, original.height)
            var bitmap = original
            var ladoActual = ladoOriginal
            for ((lado, calidad) in escalera.intentos(ladoOriginal)) {
                if (lado != ladoActual) {
                    val ratio = lado.toFloat() / ladoOriginal
                    val nuevo = Bitmap.createScaledBitmap(
                        original, (original.width * ratio).toInt().coerceAtLeast(1), (original.height * ratio).toInt().coerceAtLeast(1), true
                    )
                    if (bitmap !== original) bitmap.recycle()
                    bitmap = nuevo
                    ladoActual = lado
                }
                val salida = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, calidad, salida)
                val base64 = Base64.encodeToString(salida.toByteArray(), Base64.NO_WRAP)
                if (base64.length <= escalera.tope) return base64
            }
            null
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Carga una imagen en un ImageView, detectando si es una URL estándar o un string Base64.
     */
    fun loadImage(imageView: ImageView, imageSource: String?) {
        if (imageSource.isNullOrBlank()) {
            imageView.setImageDrawable(null)
            return
        }

        if (imageSource.startsWith("http://") || imageSource.startsWith("https://")) {
            // Es una URL estándar de internet, la cargamos con Glide
            Glide.with(imageView.context)
                .load(imageSource)
                .into(imageView)
        } else {
            // Es una imagen encriptada en Base64, removemos cabecera web si existe y la cargamos como Bitmap
            try {
                val cleanBase64 = if (imageSource.contains(",")) imageSource.substringAfter(",") else imageSource
                val decodedString = Base64.decode(cleanBase64, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(decodedString, 0, decodedString.size)
                if (bitmap != null) {
                    imageView.setImageBitmap(bitmap)
                } else {
                    imageView.setImageDrawable(null)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                imageView.setImageDrawable(null)
            }
        }
    }

    fun blurBitmap(sentBitmap: Bitmap, radius: Int): Bitmap {
        if (radius < 1) return sentBitmap
        val bitmap = sentBitmap.copy(sentBitmap.config, true)
        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)
        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1
        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        var rsum: Int
        var gsum: Int
        var bsum: Int
        var x: Int
        var y: Int
        var i: Int
        var p: Int
        var yp: Int
        var yi: Int
        var yw: Int
        val vmin = IntArray(Math.max(w, h))
        var divsum = div + 1 shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        i = 0
        while (i < 256 * divsum) {
            dv[i] = i / divsum
            i++
        }
        yw = 0
        var yi_index = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int
        var stackstart: Int
        var sir: IntArray
        var rbs: Int
        val r1 = radius + 1
        var routsum: Int
        var goutsum: Int
        var boutsum: Int
        var rinsum: Int
        var ginsum: Int
        var binsum: Int
        y = 0
        while (y < h) {
            rinsum = 0
            ginsum = rinsum
            binsum = ginsum
            routsum = binsum
            goutsum = routsum
            boutsum = goutsum
            rsum = boutsum
            gsum = rsum
            bsum = gsum
            i = -radius
            while (i <= radius) {
                p = pix[yi_index + Math.min(wm, Math.max(i, 0))]
                sir = stack[i + radius]
                sir[0] = p and 0xff0000 shr 16
                sir[1] = p and 0x00ff00 shr 8
                sir[2] = p and 0x0000ff
                rbs = r1 - Math.abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
                i++
            }
            stackpointer = radius
            x = 0
            while (x < w) {
                r[yi_index] = dv[rsum]
                g[yi_index] = dv[gsum]
                b[yi_index] = dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (y == 0) {
                    vmin[x] = Math.min(x + radius + 1, wm)
                }
                p = pix[yw + vmin[x]]
                sir[0] = p and 0xff0000 shr 16
                sir[1] = p and 0x00ff00 shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi_index++
                x++
            }
            yw += w
            y++
        }
        x = 0
        while (x < w) {
            rinsum = 0
            ginsum = rinsum
            binsum = ginsum
            routsum = binsum
            goutsum = routsum
            boutsum = goutsum
            rsum = boutsum
            gsum = rsum
            bsum = gsum
            yp = -radius * w
            i = -radius
            while (i <= radius) {
                yi = Math.max(0, yp) + x
                sir = stack[i + radius]
                sir[0] = r[yi]
                sir[1] = g[yi]
                sir[2] = b[yi]
                rbs = r1 - Math.abs(i)
                rsum += r[yi] * rbs
                gsum += g[yi] * rbs
                bsum += b[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
                if (i < hm) {
                    yp += w
                }
                i++
            }
            yi_index = x
            stackpointer = radius
            y = 0
            while (y < h) {
                pix[yi_index] = -0x1000000 and pix[yi_index] or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (x == 0) {
                    vmin[y] = Math.min(y + r1, hm) * w
                }
                p = x + vmin[y]
                sir[0] = r[p]
                sir[1] = g[p]
                sir[2] = b[p]
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi_index += w
                y++
            }
            x++
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
        return bitmap
    }

    fun loadBlurredImage(imageView: ImageView, imageSource: String?, blurRadius: Int) {
        if (imageSource.isNullOrBlank()) {
            imageView.setImageDrawable(null)
            return
        }
        try {
            val cleanBase64 = if (imageSource.contains(",")) imageSource.substringAfter(",") else imageSource
            val decodedString = Base64.decode(cleanBase64, Base64.DEFAULT)
            var bitmap = BitmapFactory.decodeByteArray(decodedString, 0, decodedString.size)
            if (bitmap != null) {
                if (blurRadius > 0) {
                    if (bitmap.width > 300) {
                        val ratio = bitmap.height.toFloat() / bitmap.width.toFloat()
                        bitmap = Bitmap.createScaledBitmap(bitmap, 300, (300 * ratio).toInt(), true)
                    }
                    bitmap = blurBitmap(bitmap, blurRadius)
                }
                imageView.setImageBitmap(bitmap)
            } else {
                imageView.setImageDrawable(null)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            imageView.setImageDrawable(null)
        }
    }
}
