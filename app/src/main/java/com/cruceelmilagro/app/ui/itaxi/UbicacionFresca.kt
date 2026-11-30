package com.cruceelmilagro.app.ui.itaxi

/**
 * Cuándo una posición del GPS sirve como **punto de partida** del viaje (0033, punto 3). `lastLocation` devuelve la última posición que Android tenía
 * guardada, que puede ser de hace horas o de otra casa: en el teléfono del dueño el mapa arrancó en su dirección anterior. Solo se acepta una posición
 * reciente y precisa; si no, se espera la posición fresca (`getCurrentLocation`) y mientras tanto no se usa ninguna como origen.
 * Lógica pura: se prueba en JVM.
 */
object UbicacionFresca {
    /** Edad máxima de una posición guardada para usarla de entrada: ~2 minutos. */
    const val EDAD_MAX_NS = 120L * 1_000_000_000L

    /** Peor precisión aceptada (radio de error, en metros) para usarla como origen. */
    const val PRECISION_MAX_M = 100f

    /**
     * @param edadNs `SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos` (no usa el reloj de pared: no se deja engañar por cambios de hora).
     * @param precisionM `location.accuracy`; `0` o negativa = el sistema no la informa (se rechaza: no se puede confiar).
     */
    fun esUtil(edadNs: Long, precisionM: Float): Boolean =
        edadNs in 0..EDAD_MAX_NS && precisionM > 0f && precisionM <= PRECISION_MAX_M
}
