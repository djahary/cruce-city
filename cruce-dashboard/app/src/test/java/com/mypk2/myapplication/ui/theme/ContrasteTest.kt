package com.mypk2.myapplication.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * Contraste WCAG de los tokens reales del tema, en claro y oscuro (constitución, principio 4):
 * texto normal ≥ 4.5:1 · bordes de controles y gráficos ≥ 3:1.
 * Mismos criterios que `sdd/tools/contraste.py`.
 */
class ContrasteTest {

    private fun lin(v: Float): Double {
        val c = v.toDouble()
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)

    private fun ratio(a: Color, b: Color): Double {
        val l1 = lum(a)
        val l2 = lum(b)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private class Par(val nombre: String, val fg: Color, val bg: Color, val minimo: Double)

    private fun pares(s: androidx.compose.material3.ColorScheme, c: CruceColors): List<Par> {
        val t = 4.5   // texto normal
        val ctl = 3.0 // controles y gráficos
        return listOf(
            Par("texto / fondo", s.onBackground, s.background, t),
            Par("texto / superficie", s.onSurface, s.surface, t),
            Par("texto secundario / fondo", s.onSurfaceVariant, s.background, t),
            Par("texto secundario / superficie", s.onSurfaceVariant, s.surface, t),
            Par("texto secundario / surfaceVariant", s.onSurfaceVariant, s.surfaceVariant, t),
            Par("texto secundario / acento suave", s.onSurfaceVariant, c.accentContainer, t),
            Par("texto / acento suave", s.onSurface, c.accentContainer, t),
            Par("pista / superficie", c.textHint, s.surface, t),
            Par("pista / fondo", c.textHint, s.background, t),
            Par("pista / surfaceVariant (campos)", c.textHint, s.surfaceVariant, t),
            Par("onPrimary / primary (botón, tarjeta Destacado)", s.onPrimary, s.primary, t),
            Par("primary / superficie (enlaces, 'Ver todo')", s.primary, s.surface, t),
            Par("primary / fondo", s.primary, s.background, t),
            Par("onPrimaryContainer / primaryContainer", s.onPrimaryContainer, s.primaryContainer, t),
            Par("onAccent / accent", c.onAccent, c.accent, t),
            Par("error / superficie", s.error, s.surface, t),
            Par("onError / error", s.onError, s.error, t),
            Par("success / superficie", c.success, s.surface, t),
            Par("warning / superficie", c.warning, s.surface, t),
            Par("info / superficie", c.info, s.surface, t),
            Par("onSuccess / success", c.onSuccess, c.success, t),
            Par("onWarning / warning", c.onWarning, c.warning, t),
            Par("onInfo / info", c.onInfo, c.info, t),
            Par("insignia éxito", c.onSuccessContainer, c.successContainer, t),
            Par("insignia pendiente", c.onWarningContainer, c.warningContainer, t),
            Par("insignia información", c.onInfoContainer, c.infoContainer, t),
            Par("insignia error", c.onErrorContainer, c.errorContainer, t),
            Par("insignia en ejecución", c.onWarningContainer, c.accentContainer, t),
            Par("insignia neutra", s.onSurfaceVariant, s.surfaceVariant, t),
            Par("borde de control / fondo", s.outline, s.background, ctl),
            Par("borde de control / superficie", s.outline, s.surface, ctl),
            Par("gráfico 1 / superficie", c.chart1, s.surface, ctl),
            Par("gráfico 2 / superficie", c.chart2, s.surface, ctl),
            Par("gráfico 3 / superficie", c.chart3, s.surface, ctl),
            Par("gráfico 4 / superficie", c.chart4, s.surface, ctl),
            Par("gráfico 5 / superficie", c.chart5, s.surface, ctl),
        )
    }

    private fun verificar(modo: String, s: androidx.compose.material3.ColorScheme, c: CruceColors) {
        val fallos = pares(s, c).filter { ratio(it.fg, it.bg) < it.minimo }
            .joinToString("\n") { "  [$modo] ${it.nombre}: %.2f:1 (mínimo ${it.minimo})".format(ratio(it.fg, it.bg)) }
        assertTrue("Contraste insuficiente:\n$fallos", fallos.isEmpty())
    }

    @Test fun modoClaro() = verificar("claro", LightColorScheme, LightCruceColors)

    @Test fun modoOscuro() = verificar("oscuro", DarkColorScheme, DarkCruceColors)
}
