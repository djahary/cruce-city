package com.cruceelmilagro.app.data.imagenes

/**
 * Escaleras de compresión de las imágenes de la 022 (decisión 0032, fotos más nítidas). Cada tipo de imagen empieza con su lado y su calidad
 * «de diseño» y, **solo si no cabe en su tope**, baja primero la calidad y después el lado. Lógica pura: se prueba en JVM.
 *
 * | tipo | lado | calidad | tope |
 * |---|---|---|---|
 * | miniatura (`mini`) | 480 px | 75 | 60 000 car. |
 * | avatar | 320 px | 80 | 40 000 car. |
 * | completa | 1080 → 960 → 800 px | 80 → 50 | 300 000 car. |
 *
 * Después del último escalón «oficial» se agregan lados más chicos con la calidad más baja, para no devolver `null` por una foto muy cargada
 * (con la escalera de antes, fotos así acababan reducidas igual).
 */
class EscaleraCompresion(val lados: IntArray, val calidades: IntArray, val tope: Int) {

    /**
     * Los intentos `(lado, calidad)` en orden, para una imagen cuyo lado mayor es [ladoOriginal]: nunca se agranda (un lado mayor que el
     * original se recorta al original y no se repite).
     */
    fun intentos(ladoOriginal: Int): List<Pair<Int, Int>> {
        val salida = ArrayList<Pair<Int, Int>>()
        var anterior = -1
        for (lado in lados) {
            val real = minOf(lado, ladoOriginal).coerceAtLeast(1)
            if (real == anterior) continue            // el original ya es más chico que este escalón: mismo tamaño, no se repite
            anterior = real
            for (calidad in calidades) salida += real to calidad
        }
        return salida
    }

    companion object {
        val MINIATURA = EscaleraCompresion(intArrayOf(480, 400, 320, 240), intArrayOf(75, 65, 55, 45), Imagenes.MINIATURA_MAX_CHARS)
        val AVATAR = EscaleraCompresion(intArrayOf(320, 280, 240, 160), intArrayOf(80, 70, 60, 50), Imagenes.AVATAR_MAX_CHARS)
        val COMPLETA = EscaleraCompresion(intArrayOf(1080, 960, 800, 640, 480), intArrayOf(80, 70, 60, 50), Imagenes.COMPLETA_MAX_CHARS)
    }
}
