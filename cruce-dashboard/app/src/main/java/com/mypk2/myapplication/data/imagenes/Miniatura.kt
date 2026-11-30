package com.mypk2.myapplication.data.imagenes

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.mypk2.myapplication.data.membresia.ImagenTope

/**
 * Spec 022 + decisión 0032 · miniatura de una foto (≈ 480 px de lado mayor, JPEG q 75; si pasa de 60 000 caracteres de base64 se baja la calidad y luego el tamaño).
 * Solo se usa al PUBLICAR un anuncio (la miniatura de la foto que subió el vendedor): el móvil no sube fotos por su cuenta (decisión 0027, punto 5).
 * La lógica del bucle ([ImagenTope.elegir]) es pura y ya tiene pruebas; esto solo la conecta con `Bitmap`.
 */
object Miniatura {
    /** Lado mayor de la miniatura antes de empezar a comprimir. */
    const val LADO = 480

    /** Calidades JPEG de la miniatura, de mayor a menor (empieza en 75, como Android y el panel web). */
    val CALIDADES = intArrayOf(75, 70, 60, 50, 40)

    /** Resultado: la miniatura en base64 SIN prefijo, o por qué no se pudo (mensaje en español). */
    sealed interface Resultado {
        data class Lista(val base64: String) : Resultado
        data class Fallo(val mensaje: String) : Resultado
    }

    /** Decodifica un base64 (con o sin prefijo `data:`) a bitmap, o `null` si está roto. */
    fun decodificar(base64: String): Bitmap? = runCatching {
        val bytes = Base64.decode(ContratoImagenes.quitarPrefijo(base64).replace(Regex("\\s"), ""), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    /** Miniatura de `completo`: lado mayor ≈ [LADO], JPEG hasta ≤ [ContratoImagenes.TOPE_MINIATURA] caracteres. */
    fun generar(completo: Bitmap): Resultado {
        val lado = maxOf(completo.width, completo.height)
        val base = if (lado <= LADO) completo else {
            val f = LADO.toFloat() / lado
            Bitmap.createScaledBitmap(completo, (completo.width * f).toInt().coerceAtLeast(1), (completo.height * f).toInt().coerceAtLeast(1), true)
        }
        return when (val r = ImagenTope.comprimirHastaTope(base, ContratoImagenes.TOPE_MINIATURA, CALIDADES)) {
            is ImagenTope.Resultado.Listo -> Resultado.Lista(r.base64)
            ImagenTope.Resultado.NoCabe -> Resultado.Fallo("No se pudo preparar la miniatura de la foto: es demasiado pesada. No se publicó nada.")
        }
    }
}
