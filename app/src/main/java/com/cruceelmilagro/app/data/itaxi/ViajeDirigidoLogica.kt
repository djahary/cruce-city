package com.cruceelmilagro.app.data.itaxi

/**
 * Lógica pura del viaje dirigido a un chofer y de la hoja del chofer en el mapa (spec 029). Sin Android: se prueba en JVM.
 *
 * **Los 60 segundos los cuenta la app del pasajero, no las reglas** (`029/plan-seguridad.md`, decisión 1): las reglas solo garantizan que, mientras hay un
 * chofer preferido, solo ese chofer ve y acepta el viaje, y que solo el pasajero cambia `choferPreferido`.
 */
object ViajeDirigidoLogica {
    const val ESPERA_MS = 60_000L

    sealed class Estado {
        /** Faltan [segundos] (redondeados hacia arriba, 1..60) para que la app pregunte. */
        data class Esperando(val segundos: Int) : Estado()
        /** Pasaron los 60 s: «¿Enviar a todos los choferes cercanos?» */
        object Preguntar : Estado()
    }

    /**
     * [inicioMs]: cuándo empezó la espera (se guarda en el teléfono: sobrevive al giro, al cierre y a reabrir). Si el reloj retrocede ([ahoraMs] < [inicioMs])
     * se cuenta como recién empezada (nunca más de 60 s de espera).
     */
    fun estado(inicioMs: Long, ahoraMs: Long): Estado {
        val pasado = (ahoraMs - inicioMs).coerceAtLeast(0L)
        if (pasado >= ESPERA_MS) return Estado.Preguntar
        return Estado.Esperando(((ESPERA_MS - pasado + 999) / 1000).toInt().coerceIn(1, 60))
    }

    /** Un viaje es «dirigido y esperando» si tiene chofer preferido, nadie lo aceptó todavía y sigue `Solicitado`. */
    fun esperandoAlPreferido(choferPreferido: String, uidChofer: String, estado: String): Boolean =
        choferPreferido.isNotBlank() && uidChofer.isBlank() && estado == "Solicitado"

    /** La calificación se muestra solo con 3 o más opiniones (con menos, un promedio engaña). `null` = no se muestra. */
    fun promedioVisible(cantidad: Int, suma: Double): Double? = if (cantidad >= 3) suma / cantidad else null

    /** Tope de marcadores con foto en el mapa (rendimiento): los más cercanos con foto y el resto con el pin de siempre. */
    const val TOPE_MARCADORES_CON_FOTO = 30

    /** De [distanciasMetros] (una por chofer), los índices de los que llevan foto: los [tope] más cercanos. */
    fun conFoto(distanciasMetros: List<Double>, tope: Int = TOPE_MARCADORES_CON_FOTO): Set<Int> =
        distanciasMetros.withIndex().sortedBy { it.value }.take(tope).map { it.index }.toSet()
}
