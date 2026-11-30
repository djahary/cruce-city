package com.cruceelmilagro.app.data.cartel

import com.cruceelmilagro.app.data.model.Cartel
import java.time.Instant
import java.time.ZoneId

/**
 * Qué carteles se muestran al abrir la app (decisión 0034). Lógica pura: se prueba en JVM con un reloj inyectable.
 *  · solo los **activos y vigentes hoy** (hoy entre `desde` y `hasta`) y que tengan imagen;
 *  · **una vez al día por cartel**: `vistosHoy` trae, por cartel, el día en que ya se mostró;
 *  · **como máximo 3**, ordenados por `desde` (el más antiguo primero; a igual fecha, por id para que el orden no cambie).
 *
 * @param reloj milisegundos «de ahora» (inyectable; en la app es `System::currentTimeMillis`)
 * @param zona zona horaria que define «el día» del vecino
 */
class SeleccionCarteles(
    private val reloj: () -> Long = System::currentTimeMillis,
    private val zona: ZoneId = ZoneId.systemDefault()
) {
    /** El día de [ms] como texto `AAAA-MM-DD` en la zona del vecino. */
    fun dia(ms: Long = reloj()): String = Instant.ofEpochMilli(ms).atZone(zona).toLocalDate().toString()

    /** [vistos] = id del cartel → día (`AAAA-MM-DD`) en que ya se le mostró. */
    fun elegir(carteles: List<Cartel>, vistos: Map<String, String>): List<Cartel> {
        val ahora = reloj()
        val hoy = dia(ahora)
        return carteles
            .filter { it.vigente(ahora) && it.imagen() != null && vistos[it.id] != hoy }
            .sortedWith(compareBy<Cartel>({ it.desde }, { it.id }))
            .take(MAXIMO)
    }

    companion object {
        const val MAXIMO = 3
    }
}
