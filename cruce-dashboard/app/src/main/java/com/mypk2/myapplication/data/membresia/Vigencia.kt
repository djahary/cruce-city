package com.mypk2.myapplication.data.membresia

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Fórmulas de la membresía (spec 023). Sin Android: se prueba con JVM. Es la COPIA de `cruce-dashboard/src/membresia/vigencia.js`
 * (fuente única del contrato en el panel web) y debe dar los mismos resultados con los mismos vectores. Si una fórmula cambia,
 * se pide en `spec.md` y se cambia en las dos.
 *
 *     libre              = !habilitada || ahora < cobroDesde              → nadie suspendido
 *     vigente            = libre || venceX > ahora − gracia               (sin venceX = 0, es decir 1970)
 *     vencimiento efect. = max(cobroDesde, venceX)                        (en el mes gratis: «Gratis hasta…»)
 *     pago aprobado      : desde = max(venceX, cobroDesde, ahora); hasta = desde + duracionDias
 *     regalo             : venceX = max(venceX, ahora) + diasGratisNuevas (solo con el cobro activo, una vez por cuenta y rol)
 *     ajuste manual      : suma  → max(cobroDesde, venceX, ahora) + días  (decisión 0015 §6)
 *                          resta → max(venceX + días, 0)
 *
 * Todo en milisegundos. Lima es UTC−5 todo el año (sin horario de verano): se usa ese desfase fijo, igual que el panel web.
 */
object Vigencia {
    const val DIA_MS = 86_400_000L

    /** `9999-12-31`: vencimiento de lo que no está ligado a una tienda (banners generales). */
    const val SENTINELA_MS = 253_402_214_400_000L
    const val DIAS_VENCE_PRONTO = 7

    /** Diferencia máxima aceptada entre el reloj del teléfono y el del servidor al aprobar (plan §5.2). */
    const val TOLERANCIA_RELOJ_MS = 10 * 60_000L

    private val LIMA = ZoneOffset.ofHours(-5)
    private val MESES = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )
    private val MESES_CORTOS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "set", "oct", "nov", "dic")

    // ---------- Vigencia ----------
    private fun cobroDesdeO(cfg: MembresiaConfig?, porDefecto: Long): Long = cfg?.cobroDesde ?: porDefecto

    /** Sin configuración, con el interruptor apagado o antes de `cobroDesde`: nadie queda suspendido. */
    fun libre(cfg: MembresiaConfig?, ahora: Long): Boolean =
        cfg == null || !cfg.habilitada || ahora < cobroDesdeO(cfg, SENTINELA_MS)

    fun cobroActivo(cfg: MembresiaConfig?, ahora: Long): Boolean = !libre(cfg, ahora)

    fun graciaMs(cfg: MembresiaConfig?): Long = (cfg?.graciaDias ?: 0) * DIA_MS

    /** max(cobroDesde, venceX): lo que se muestra y lo que usan los avisos. */
    fun vencimientoEfectivo(venceX: Long, cfg: MembresiaConfig?): Long = maxOf(cobroDesdeO(cfg, 0L), venceX)

    /** ¿Está vigente? Igual que las reglas: `libre || venceX > ahora − gracia`. */
    fun estaVigente(venceX: Long, cfg: MembresiaConfig?, ahora: Long): Boolean =
        libre(cfg, ahora) || venceX > ahora - graciaMs(cfg)

    /** Vencida de verdad: el cobro corre y su vigencia terminó. Con el cobro apagado nadie está vencido. */
    fun estaVencida(venceX: Long, cfg: MembresiaConfig?, ahora: Long): Boolean = !estaVigente(venceX, cfg, ahora)

    /** ¿Su vencimiento efectivo cae dentro de los próximos `dias` días? (incluye a quienes están en el mes gratis) */
    fun vencePronto(venceX: Long, cfg: MembresiaConfig?, ahora: Long, dias: Int = DIAS_VENCE_PRONTO): Boolean {
        val ef = vencimientoEfectivo(venceX, cfg)
        return ef > ahora && ef <= ahora + dias * DIA_MS
    }

    /** Días enteros que faltan (redondeado hacia arriba); negativo o 0 si ya pasó. */
    fun diasRestantes(ms: Long, ahora: Long): Long = -Math.floorDiv(-(ms - ahora), DIA_MS)

    // ---------- Fechas en hora de Lima ----------
    private fun fechaDe(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atOffset(LIMA).toLocalDate()

    /** «24 de diciembre de 2026» en hora de Lima. El sentinela o la falta de fecha se muestran como «sin fecha». */
    fun fechaLima(ms: Long): String {
        if (ms <= 0L || ms >= SENTINELA_MS) return "sin fecha"
        val f = fechaDe(ms)
        return "${f.dayOfMonth} de ${MESES[f.monthValue - 1]} de ${f.year}"
    }

    /** «24 nov 2026, 3:05 p. m.» en hora de Lima, para fechas con hora (envío de un pago). */
    fun fechaHoraLima(ms: Long): String {
        if (ms <= 0L) return "—"
        val t = Instant.ofEpochMilli(ms).atOffset(LIMA)
        val h12 = if (t.hour % 12 == 0) 12 else t.hour % 12
        val sufijo = if (t.hour < 12) "a. m." else "p. m."
        return "${t.dayOfMonth} ${MESES_CORTOS[t.monthValue - 1]} ${t.year}, $h12:${"%02d".format(t.minute)} $sufijo"
    }

    /** 'AAAA-MM-DD' (campo de fecha) → medianoche de Lima en milisegundos; nulo si no es una fecha que exista. */
    fun medianocheLima(aaaammdd: String?): Long? {
        val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").find(aaaammdd.orEmpty()) ?: return null
        val (y, mes, d) = m.destructured
        return try {
            LocalDate.of(y.toInt(), mes.toInt(), d.toInt()).atStartOfDay().toInstant(LIMA).toEpochMilli()
        } catch (e: java.time.DateTimeException) {
            null // 31 de febrero, mes 13…
        }
    }

    /** Milisegundos → 'AAAA-MM-DD' en hora de Lima (para mostrar en el campo de fecha); vacío si no hay fecha. */
    fun aFechaInputLima(ms: Long): String = if (ms in 1 until SENTINELA_MS) fechaDe(ms).toString() else ""

    fun mismoDiaLima(a: Long, b: Long): Boolean = fechaDe(a) == fechaDe(b)

    // ---------- Estado de una cuenta ----------
    enum class Clave { LIBRE, GRATIS, VIGENTE, VENCE_HOY, GRACIA, VENCIDA, SIN_MEMBRESIA }
    enum class Tono { SUCCESS, INFO, WARNING, ERROR, NEUTRAL }

    data class Estado(val clave: Clave, val texto: String, val tono: Tono, val hasta: Long?)

    /** Estado de una cuenta para mostrar, siempre con fecha y en lenguaje simple. */
    fun estadoDeCuenta(venceX: Long, cfg: MembresiaConfig?, ahora: Long): Estado {
        val ef = vencimientoEfectivo(venceX, cfg)
        val gracia = graciaMs(cfg)
        if (libre(cfg, ahora)) {
            val enMesGratis = cfg != null && cfg.habilitada && ahora < cobroDesdeO(cfg, SENTINELA_MS)
            if (enMesGratis) {
                return if (venceX > cobroDesdeO(cfg, 0L)) {
                    Estado(Clave.VIGENTE, "Vigente hasta el ${fechaLima(venceX)}", Tono.SUCCESS, venceX)
                } else {
                    Estado(Clave.GRATIS, "Gratis hasta el ${fechaLima(ef)}", Tono.INFO, ef)
                }
            }
            return if (venceX > ahora) {
                Estado(Clave.VIGENTE, "Vigente hasta el ${fechaLima(venceX)}", Tono.SUCCESS, venceX)
            } else {
                Estado(Clave.LIBRE, "Cobro apagado: sin suspensión", Tono.NEUTRAL, venceX.takeIf { it > 0 })
            }
        }
        if (venceX > ahora) {
            return if (mismoDiaLima(venceX, ahora)) Estado(Clave.VENCE_HOY, "Vence hoy", Tono.WARNING, venceX)
            else Estado(Clave.VIGENTE, "Vigente hasta el ${fechaLima(venceX)}", Tono.SUCCESS, venceX)
        }
        if (venceX > ahora - gracia) return Estado(Clave.GRACIA, "En gracia: venció el ${fechaLima(venceX)}", Tono.WARNING, venceX)
        if (venceX == 0L) return Estado(Clave.SIN_MEMBRESIA, "Sin membresía", Tono.ERROR, null)
        return Estado(Clave.VENCIDA, "Vencida el ${fechaLima(venceX)}", Tono.ERROR, venceX)
    }

    // ---------- Pagos, regalo y ajustes ----------
    data class Periodo(val desde: Long, val hasta: Long)

    /** Periodo que cubre un pago aprobado. Renovar antes de vencer suma al final; durante el mes gratis cuenta desde `cobroDesde`. */
    fun periodoDePago(venceX: Long, cfg: MembresiaConfig, ahora: Long): Periodo {
        val desde = maxOf(venceX, cobroDesdeO(cfg, 0L), ahora)
        return Periodo(desde, desde + cfg.duracionDias * DIA_MS)
    }

    data class Regalo(val aplica: Boolean, val dias: Int, val venceAnterior: Long, val venceNuevo: Long)

    /** Regalo de bienvenida. Solo se concede con el cobro activo y con días gratis > 0. */
    fun regaloDeBienvenida(venceX: Long, cfg: MembresiaConfig?, ahora: Long): Regalo {
        if (cfg == null || !cobroActivo(cfg, ahora) || cfg.diasGratisNuevas <= 0) return Regalo(false, 0, venceX, venceX)
        return Regalo(true, cfg.diasGratisNuevas, venceX, maxOf(venceX, ahora) + cfg.diasGratisNuevas * DIA_MS)
    }

    data class Ajuste(val venceAnterior: Long, val venceNuevo: Long)

    /** Ajuste manual (decisión 0015 §6): suma desde el vencimiento efectivo y hoy; resta del vencimiento actual, mínimo 0. */
    fun ajusteManual(venceX: Long, dias: Int, cfg: MembresiaConfig?, ahora: Long): Ajuste {
        val nuevo = if (dias > 0) maxOf(cobroDesdeO(cfg, 0L), venceX, ahora) + dias * DIA_MS
        else maxOf(venceX + dias * DIA_MS, 0L)
        return Ajuste(venceX, nuevo)
    }

    /** vendedorVenceEl de un banner o anuncio: ligado a una tienda → su vencimiento (también 0); no ligado → 9999-12-31. */
    fun vencimientoDeBanner(venceTiendaDestino: Long?): Long = venceTiendaDestino ?: SENTINELA_MS

    /**
     * ¿Se ofrece «Reaplicar» sobre este pago? Solo si es el último aprobado de la cuenta y rol, el perfil no llegó al fin del
     * periodo y NO hay ajustes manuales posteriores (reaplicar con `max` no debe deshacer un ajuste negativo).
     */
    fun debeReaplicar(pago: PagoMembresia?, esUltimoAprobado: Boolean, venceX: Long, hayAjustesPosteriores: Boolean): Boolean =
        pago != null && pago.estado == EstadoPago.APROBADO && esUltimoAprobado && !hayAjustesPosteriores &&
            pago.periodoHasta > 0 && venceX < pago.periodoHasta

    /** Guarda de reloj (plan §5.2): ¿el teléfono difiere del servidor más de 10 minutos? */
    fun relojDesfasado(telefonoMs: Long, servidorMs: Long): Boolean =
        Math.abs(telefonoMs - servidorMs) > TOLERANCIA_RELOJ_MS

    // ---------- Recibo y búsqueda ----------
    /** 123 → «R-000123». Pasado el millón crece sin romperse. Vacío si no es un entero ≥ 1. */
    fun reciboTexto(n: Long?): String = if (n != null && n >= 1) "R-${n.toString().padStart(6, '0')}" else ""

    sealed class Busqueda {
        object Vacia : Busqueda()
        data class Recibo(val numero: Long) : Busqueda()
        data class Operacion(val texto: String) : Busqueda()
        data class Codigo(val texto: String) : Busqueda()
        data class Nombre(val texto: String) : Busqueda()
    }

    private val RE_RECIBO = Regex("^r-?(\\d{1,9})$", RegexOption.IGNORE_CASE)
    private val RE_OPERACION = Regex("^\\d{8}$")
    private val RE_RECIBO_CORTO = Regex("^\\d{1,7}$")
    private val RE_CODIGO = Regex("^cc-?([A-Z0-9]{5})$", RegexOption.IGNORE_CASE)

    /**
     * Qué se está buscando: recibo («R-000123», «r-123» o hasta 7 dígitos), operación (8 dígitos, siempre como TEXTO),
     * código («CC-7K3M9») o nombre.
     */
    fun leerBusqueda(texto: String?): Busqueda {
        val t = texto.orEmpty().trim()
        if (t.isEmpty()) return Busqueda.Vacia
        RE_RECIBO.find(t)?.let { m ->
            val n = m.groupValues[1].toLong()
            if (n >= 1) return Busqueda.Recibo(n)
        }
        if (RE_OPERACION.matches(t)) return Busqueda.Operacion(t)
        if (RE_RECIBO_CORTO.matches(t) && t.toLong() >= 1) return Busqueda.Recibo(t.toLong())
        RE_CODIGO.find(t)?.let { return Busqueda.Codigo("CC-${it.groupValues[1].uppercase()}") }
        return Busqueda.Nombre(t)
    }

    // ---------- Listas de cuentas ----------
    data class CuentaConEstado(val cuenta: CuentaMembresia, val estado: Estado, val efectivo: Long)

    data class Clasificadas(val pronto: List<CuentaConEstado>, val vencidas: List<CuentaConEstado>)

    /** Reparte las cuentas en «vencen pronto» (más cercano primero) y «vencidas» (la que venció más reciente primero). */
    fun clasificarCuentas(filas: List<CuentaMembresia>, cfg: MembresiaConfig?, ahora: Long): Clasificadas {
        val todas = filas.map { CuentaConEstado(it, estadoDeCuenta(it.venceX, cfg, ahora), vencimientoEfectivo(it.venceX, cfg)) }
        return Clasificadas(
            pronto = todas.filter { vencePronto(it.cuenta.venceX, cfg, ahora) }.sortedBy { it.efectivo },
            vencidas = todas.filter { estaVencida(it.cuenta.venceX, cfg, ahora) }.sortedByDescending { it.cuenta.venceX },
        )
    }

    enum class ClaveCobro { SIN_CONFIGURAR, APAGADO, POR_EMPEZAR, ACTIVO }

    data class ResumenCobro(val clave: ClaveCobro, val valor: String, val texto: String)

    /** Resumen del interruptor general para el tile del encabezado. */
    fun resumenCobro(cfg: MembresiaConfig?, ahora: Long): ResumenCobro {
        if (cfg == null) return ResumenCobro(ClaveCobro.SIN_CONFIGURAR, "Sin configurar", "Nadie queda suspendido")
        if (!cfg.habilitada) return ResumenCobro(ClaveCobro.APAGADO, "Apagado", "Nadie queda suspendido")
        val desde = cobroDesdeO(cfg, SENTINELA_MS)
        if (ahora < desde) return ResumenCobro(ClaveCobro.POR_EMPEZAR, "Por empezar", "El cobro empieza el ${fechaLima(desde)}")
        return ResumenCobro(ClaveCobro.ACTIVO, "Activo", "Cobrando desde el ${fechaLima(desde)}")
    }
}
