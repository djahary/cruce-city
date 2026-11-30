package com.mypk2.myapplication.data.membresia

import android.graphics.Bitmap
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * Compresión del QR de Yape hasta el tope del contrato (≤ 300 000 caracteres de base64, **sin prefijo** `data:`), spec 023 §5.
 *
 * La lógica del bucle ([elegir]) es pura para probarla con JVM; [comprimirHastaTope] solo la conecta con `Bitmap.compress`.
 * Orden de los intentos: primero se conserva el tamaño y se baja la calidad (JPEG 90 → 40); si aun así no cabe, se reduce el
 * tamaño (100 % → 30 %) y se vuelve a empezar por la calidad más alta. Así un QR (que se lee bien con calidad media) conserva su resolución.
 */
object ImagenTope {
    /** Calidades JPEG que se prueban en cada tamaño, de mayor a menor. */
    val CALIDADES = intArrayOf(90, 80, 70, 60, 50, 40)

    /** Factores de tamaño, de mayor a menor. */
    val ESCALAS = floatArrayOf(1f, 0.85f, 0.7f, 0.55f, 0.4f, 0.3f)

    /** Lado mayor máximo en píxeles antes de empezar (un QR no necesita más). */
    const val LADO_MAX = 1024

    /** La combinación que cabe: su factor de tamaño, su calidad y los caracteres de base64 que resultan. */
    data class Eleccion(val escala: Float, val calidad: Int, val largo: Int)

    /** Caracteres de base64 (con relleno, sin saltos de línea) de `bytes` bytes. */
    fun largoBase64(bytes: Int): Int = 4 * ((bytes + 2) / 3)

    /**
     * La primera combinación (tamaño de mayor a menor y, dentro de cada tamaño, calidad de mayor a menor) cuyo largo en base64
     * es ≤ `tope`; nulo si ninguna cabe. `largo(escala, calidad)` comprime de verdad y devuelve los caracteres resultantes.
     */
    fun elegir(tope: Int, calidades: IntArray = CALIDADES, escalas: FloatArray = ESCALAS, largo: (escala: Float, calidad: Int) -> Int): Eleccion? {
        for (escala in escalas) {
            for (calidad in calidades) {
                val n = largo(escala, calidad)
                if (n <= tope) return Eleccion(escala, calidad, n)
            }
        }
        return null
    }

    /** Resultado de comprimir: el base64 listo para guardar, o por qué no se pudo. */
    sealed interface Resultado {
        data class Listo(val base64: String, val eleccion: Eleccion) : Resultado
        object NoCabe : Resultado
    }

    /** Reduce el bitmap para que su lado mayor no pase de [LADO_MAX]. */
    private fun limitado(b: Bitmap, ladoMax: Int = LADO_MAX): Bitmap {
        val lado = maxOf(b.width, b.height)
        if (lado <= ladoMax) return b
        val f = ladoMax.toFloat() / lado
        return Bitmap.createScaledBitmap(b, (b.width * f).toInt().coerceAtLeast(1), (b.height * f).toInt().coerceAtLeast(1), true)
    }

    /** Comprime con JPEG hasta que el base64 (sin prefijo) mida ≤ `tope` caracteres, o devuelve [Resultado.NoCabe]. */
    fun comprimirHastaTope(bitmap: Bitmap, tope: Int = TOPE_IMAGEN, calidades: IntArray = CALIDADES, ladoMax: Int = LADO_MAX): Resultado {
        val base = limitado(bitmap, ladoMax)
        var ultimo: ByteArray? = null
        val e = elegir(tope, calidades) { escala, calidad ->
            val b = if (escala == 1f) base else Bitmap.createScaledBitmap(
                base, (base.width * escala).toInt().coerceAtLeast(1), (base.height * escala).toInt().coerceAtLeast(1), true
            )
            val salida = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, calidad, salida)
            val bytes = salida.toByteArray()
            ultimo = bytes
            largoBase64(bytes.size)
        } ?: return Resultado.NoCabe
        // `ultimo` es justo la combinación elegida (el bucle se detiene en ella).
        val texto = Base64.encodeToString(ultimo, Base64.NO_WRAP)
        return Resultado.Listo(texto, e)
    }
}
