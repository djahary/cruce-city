package com.cruceelmilagro.app.data.membresia

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

/**
 * Lógica de la membresía (spec 023, contrato de campos). Es la MISMA fórmula que las reglas y los paneles; la barrera real
 * son las reglas de Firestore, esto solo informa y decide qué mostrar. Todo en milisegundos (epoch) para poder probarla.
 *
 *   libre   = !habilitada || ahora < cobroDesde             → nadie suspendido
 *   vigente = libre || venceRol > ahora − gracia
 *   vencimiento efectivo = max(cobroDesde, venceRol)         (para avisos y pantallas)
 */
enum class RolMembresia(val id: String, val campo: String, val etiqueta: String) {
    TIENDA("tienda", "venceTienda", "tienda"),
    TAXI("taxi", "venceTaxi", "iTaxi")
}

data class MembresiaConfig(
    val habilitada: Boolean = false,
    val cobroDesdeMs: Long = 0L,
    val precioTienda: Double = 0.0,
    val precioTaxi: Double = 0.0,
    val duracionDias: Int = 30,
    val graciaDias: Int = 0,
    val diasGratisNuevas: Int = 7
) {
    fun precio(rol: RolMembresia): Double = if (rol == RolMembresia.TIENDA) precioTienda else precioTaxi
    fun libre(ahoraMs: Long): Boolean = !habilitada || ahoraMs < cobroDesdeMs
    val graciaMs: Long get() = graciaDias * DIA_MS
}

const val DIA_MS = 24L * 60 * 60 * 1000
const val MARGEN_RELOJ_MS = 10L * 60 * 1000

enum class TipoEstado { SIN_COBRO, GRATIS, VIGENTE, VENCIDA }

/** Lo que se muestra en la tarjeta: estado, fecha de referencia y, si procede, la franja de aviso. */
data class EstadoMembresia(
    val rol: RolMembresia,
    val tipo: TipoEstado,
    /** Gratis/Vigente: fecha hasta la que vale. Vencida: fecha en que venció. Sin cobro: null. */
    val fechaMs: Long?,
    val vigente: Boolean,
    val diasRestantes: Int?,
    val precio: Double
) {
    /** «Gratis hasta el 24 de diciembre» · «Vigente hasta el 24 de diciembre» · «Vencida el 24 de noviembre». */
    fun titulo(): String = when (tipo) {
        TipoEstado.SIN_COBRO -> "Sin cobro por ahora"
        TipoEstado.GRATIS -> "Gratis hasta el ${MembresiaLogica.fechaLarga(fechaMs!!)}"
        TipoEstado.VIGENTE -> "Vigente hasta el ${MembresiaLogica.fechaLarga(fechaMs!!)}"
        TipoEstado.VENCIDA -> if (fechaMs != null && fechaMs > 0) "Vencida el ${MembresiaLogica.fechaLarga(fechaMs)}" else "Vencida: aún no has pagado"
    }

    /** Franja de aviso a 7 días o menos del vencimiento (solo con cobro activo y vigente). */
    fun aviso(): String? {
        val d = diasRestantes ?: return null
        if (tipo == TipoEstado.VENCIDA || tipo == TipoEstado.SIN_COBRO || d > 7) return null
        return when {
            d <= 0 -> "Tu membresía vence hoy. Renueva ahora."
            d == 1 -> "Tu membresía vence mañana. Renueva ahora."
            else -> "Tu membresía vence en $d días. Renueva ahora."
        }
    }
}

object MembresiaLogica {
    /** Días antes del vencimiento desde los que se avisa (la misma ventana que la franja `aviso()` y el aviso de 7 días). */
    const val DIAS_AVISO_PANEL = 7

    /**
     * ¿Se muestra la tarjeta de membresía en los paneles (chofer y tienda)? Solo cuando hace falta: **vencida** (hay que pagar) o **vigente / gratis a 7 días o
     * menos** del vencimiento. Con «sin cobro» y con más de 7 días de margen, la tarjeta no ocupa lugar. Perfil y Membresía la muestran siempre.
     */
    fun mostrarEnPanel(estado: EstadoMembresia): Boolean = when (estado.tipo) {
        TipoEstado.VENCIDA -> true
        TipoEstado.SIN_COBRO -> false
        TipoEstado.VIGENTE, TipoEstado.GRATIS -> (estado.diasRestantes ?: Int.MAX_VALUE) <= DIAS_AVISO_PANEL
    }

    private val LIMA: ZoneId = ZoneId.of("America/Lima")
    private val FORMATO = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale("es", "PE"))
    private val FORMATO_CON_ANIO = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale("es", "PE"))
    private val FORMATO_CORTO = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale("es", "PE"))

    fun fechaLarga(ms: Long): String = FORMATO.format(Instant.ofEpochMilli(ms).atZone(LIMA))
    fun fechaConAnio(ms: Long): String = FORMATO_CON_ANIO.format(Instant.ofEpochMilli(ms).atZone(LIMA))
    fun fechaCorta(ms: Long): String = FORMATO_CORTO.format(Instant.ofEpochMilli(ms).atZone(LIMA))

    /** Vigencia según el contrato (igual que las reglas). Sin vencimiento en el perfil = 0. */
    fun vigente(config: MembresiaConfig?, venceRolMs: Long, ahoraMs: Long): Boolean {
        if (config == null || config.libre(ahoraMs)) return true
        return venceRolMs > ahoraMs - config.graciaMs
    }

    /** Vencimiento efectivo = max(cobroDesde, venceRol). */
    fun efectivoMs(config: MembresiaConfig?, venceRolMs: Long): Long = maxOf(config?.cobroDesdeMs ?: 0L, venceRolMs)

    fun estado(rol: RolMembresia, config: MembresiaConfig?, venceRolMs: Long, ahoraMs: Long): EstadoMembresia {
        val precio = config?.precio(rol) ?: 0.0
        if (config == null || !config.habilitada) {
            return EstadoMembresia(rol, TipoEstado.SIN_COBRO, null, true, null, precio)
        }
        val efectivo = efectivoMs(config, venceRolMs)
        if (ahoraMs < config.cobroDesdeMs) {
            return EstadoMembresia(rol, TipoEstado.GRATIS, efectivo, true, diasHasta(efectivo, ahoraMs), precio)
        }
        return if (venceRolMs > ahoraMs - config.graciaMs) {
            EstadoMembresia(rol, TipoEstado.VIGENTE, venceRolMs, true, diasHasta(venceRolMs, ahoraMs), precio)
        } else {
            EstadoMembresia(rol, TipoEstado.VENCIDA, venceRolMs.takeIf { it > 0 }, false, null, precio)
        }
    }

    /** Días enteros que faltan (redondeo hacia arriba): 0 = vence hoy. */
    fun diasHasta(finMs: Long, ahoraMs: Long): Int = ceil((finMs - ahoraMs).toDouble() / DIA_MS).toInt().coerceAtLeast(0)

    /**
     * Límite del filtro de las consultas de vecinos con el cobro activo: `vencimiento > ahora − gracia + margen`.
     * `margenMs` es el margen del reintento escalonado (10 min → 1 h → 24 h).
     */
    fun limiteFiltroMs(config: MembresiaConfig, ahoraMs: Long, margenMs: Long = MARGEN_RELOJ_MS): Long =
        ahoraMs - config.graciaMs + margenMs

    /** Número de recibo como se muestra: `R-000123`. */
    fun reciboTexto(n: Long): String = "R-" + n.toString().padStart(6, '0')

    /** Código de referencia `CC-XXXXX` (5 mayúsculas o dígitos), sin caracteres que se confundan (0/O, 1/I). */
    fun codigoNuevo(azar: java.util.Random = java.util.Random()): String {
        val alfabeto = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return "CC-" + (1..5).map { alfabeto[azar.nextInt(alfabeto.length)] }.joinToString("")
    }

    private val OPERACION = Regex("^[0-9]{8}$")

    /** Número de operación de Yape: exactamente 8 dígitos, guardado como texto. */
    fun operacionValida(s: String): Boolean = OPERACION.matches(s)

    /** Ids de los avisos (contrato §9): `venc7_{rol}_{ms}` / `venc3_{rol}_{ms}` con los ms del vencimiento efectivo. */
    fun idAviso(dias: Int, rol: RolMembresia, efectivoMs: Long): String = "venc${dias}_${rol.id}_$efectivoMs"

    /** ¿Toca crear el aviso de 7 o de 3 días? (solo con cobro habilitado, antes del vencimiento y dentro de la ventana). */
    fun avisosPendientes(config: MembresiaConfig?, venceRolMs: Long, ahoraMs: Long): List<Int> {
        if (config == null || !config.habilitada) return emptyList()
        val efectivo = efectivoMs(config, venceRolMs)
        if (ahoraMs >= efectivo) return emptyList()
        return listOf(7, 3).filter { ahoraMs >= efectivo - it * DIA_MS }
    }
}
