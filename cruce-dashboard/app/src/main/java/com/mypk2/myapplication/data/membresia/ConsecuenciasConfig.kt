package com.mypk2.myapplication.data.membresia

/**
 * Qué cambia de verdad al guardar la configuración (spec 023, T5.3): se muestra en una confirmación antes de guardar cuando se
 * enciende o apaga el cobro, se cambia la fecha de inicio o se cambian los precios. Sin Android: se prueba con JVM.
 */
object ConsecuenciasConfig {
    private fun soles(x: Double): String = "S/ " + String.format(java.util.Locale.US, "%.2f", x)

    /** ¿Las dos fechas caen el mismo día de Lima? (el formulario elige un día, no una hora) */
    private fun mismoDia(a: Long?, b: Long?): Boolean =
        if (a == null || b == null) a == b else Vigencia.aFechaInputLima(a) == Vigencia.aFechaInputLima(b)

    /** Los textos de las consecuencias (vacío = nada que confirmar). `anterior` es nulo en el primer uso. */
    fun textos(anterior: MembresiaConfig?, nueva: MembresiaConfig, cuentas: List<CuentaMembresia>, ahora: Long): List<String> = buildList {
        val estabaEncendido = anterior?.habilitada == true
        if (nueva.habilitada && !estabaEncendido) {
            val vencidas = Vigencia.clasificarCuentas(cuentas, nueva, ahora).vencidas
            val empieza = nueva.cobroDesde
            if (empieza != null && empieza > ahora) {
                add("Al encender el cobro, nadie queda suspendido hasta el ${Vigencia.fechaLima(empieza)}: hasta entonces todos los vendedores y choferes están vigentes.")
            } else if (vencidas.isEmpty()) {
                add("Al encender el cobro empieza a correr ya: ninguna cuenta queda vencida en este momento.")
            } else {
                add(
                    "Al encender el cobro empieza a correr ya: ${vencidas.size} cuenta(s) quedarán vencidas " +
                        "(sus productos y choferes dejarán de verse) hasta que paguen."
                )
            }
        } else if (!nueva.habilitada && estabaEncendido) {
            add("Al apagar el cobro, nadie queda suspendido: todas las tiendas y choferes vuelven a verse.")
        }
        if (anterior != null && nueva.habilitada && mismoDia(anterior.cobroDesde, nueva.cobroDesde).not() && estabaEncendido && nueva.cobroDesde != null) {
            add("Cambias la fecha de inicio del cobro al ${Vigencia.fechaLima(nueva.cobroDesde)}. " +
                if (nueva.cobroDesde > ahora) "Hasta entonces nadie queda suspendido." else "El cobro ya corre desde esa fecha.")
        }
        if (anterior != null && (anterior.precioTienda != nueva.precioTienda || anterior.precioTaxi != nueva.precioTaxi)) {
            add(
                "Los precios nuevos (Tienda ${soles(nueva.precioTienda)}, Taxi ${soles(nueva.precioTaxi)}) valen para los pagos que lleguen desde ahora; " +
                    "los pagos pendientes con el precio anterior saldrán con un aviso."
            )
        }
        if (anterior != null && anterior.graciaDias != nueva.graciaDias) {
            add("Los días de gracia pasan de ${anterior.graciaDias} a ${nueva.graciaDias}: cambia quién se considera vencido.")
        }
    }
}
