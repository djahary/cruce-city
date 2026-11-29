package com.cruceelmilagro.app.data.membresia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MembresiaLogicaTest {
    private val ahora = 1_800_000_000_000L
    private val cobro = ahora - 40 * DIA_MS
    private val activa = MembresiaConfig(habilitada = true, cobroDesdeMs = cobro, precioTienda = 10.0, precioTaxi = 8.0)

    @Test fun apagadaNadieSuspendido() {
        val e = MembresiaLogica.estado(RolMembresia.TIENDA, activa.copy(habilitada = false), 0, ahora)
        assertEquals(TipoEstado.SIN_COBRO, e.tipo); assertTrue(e.vigente)
    }

    @Test fun sinConfiguracionNadieSuspendido() {
        assertTrue(MembresiaLogica.vigente(null, 0, ahora))
    }

    @Test fun mesGratisGlobalAntesDeCobroDesde() {
        val futura = activa.copy(cobroDesdeMs = ahora + 10 * DIA_MS)
        val e = MembresiaLogica.estado(RolMembresia.TIENDA, futura, 0, ahora)
        assertEquals(TipoEstado.GRATIS, e.tipo); assertEquals(futura.cobroDesdeMs, e.fechaMs); assertEquals(10, e.diasRestantes)
        assertTrue(e.titulo().startsWith("Gratis hasta el "))
    }

    @Test fun vigenteYVencida() {
        val vig = MembresiaLogica.estado(RolMembresia.TAXI, activa, ahora + 5 * DIA_MS, ahora)
        assertEquals(TipoEstado.VIGENTE, vig.tipo); assertEquals(5, vig.diasRestantes)
        assertEquals("Tu membresía vence en 5 días. Renueva ahora.", vig.aviso())
        val venc = MembresiaLogica.estado(RolMembresia.TAXI, activa, ahora - DIA_MS, ahora)
        assertEquals(TipoEstado.VENCIDA, venc.tipo); assertFalse(venc.vigente); assertNull(venc.aviso())
        val nunca = MembresiaLogica.estado(RolMembresia.TAXI, activa, 0, ahora)
        assertEquals("Vencida: aún no has pagado", nunca.titulo())
    }

    @Test fun laGraciaAmpliaLaVigencia() {
        val g = activa.copy(graciaDias = 3)
        assertTrue(MembresiaLogica.vigente(g, ahora - 2 * DIA_MS, ahora))
        assertFalse(MembresiaLogica.vigente(g, ahora - 4 * DIA_MS, ahora))
    }

    @Test fun avisoLejanoNoSale() {
        assertNull(MembresiaLogica.estado(RolMembresia.TIENDA, activa, ahora + 20 * DIA_MS, ahora).aviso())
        assertEquals(
            "Tu membresía vence mañana. Renueva ahora.",
            MembresiaLogica.estado(RolMembresia.TIENDA, activa, ahora + DIA_MS - 1000, ahora).aviso()
        )
    }

    @Test fun avisosA7Y3DiasSegunElVencimientoEfectivo() {
        assertEquals(emptyList<Int>(), MembresiaLogica.avisosPendientes(activa, ahora + 10 * DIA_MS, ahora))
        assertEquals(listOf(7), MembresiaLogica.avisosPendientes(activa, ahora + 5 * DIA_MS, ahora))
        assertEquals(listOf(7, 3), MembresiaLogica.avisosPendientes(activa, ahora + 2 * DIA_MS, ahora))
        assertEquals(emptyList<Int>(), MembresiaLogica.avisosPendientes(activa, ahora - DIA_MS, ahora))
        assertEquals(emptyList<Int>(), MembresiaLogica.avisosPendientes(activa.copy(habilitada = false), ahora + 2 * DIA_MS, ahora))
        // durante el mes gratis el efectivo es cobroDesde
        val futura = activa.copy(cobroDesdeMs = ahora + 2 * DIA_MS)
        assertEquals(listOf(7, 3), MembresiaLogica.avisosPendientes(futura, 0, ahora))
    }

    @Test fun idsDeAvisoYRecibo() {
        assertEquals("venc3_taxi_123", MembresiaLogica.idAviso(3, RolMembresia.TAXI, 123))
        assertEquals("R-000123", MembresiaLogica.reciboTexto(123))
        assertEquals("R-1234567", MembresiaLogica.reciboTexto(1234567))
    }

    @Test fun operacionDe8DigitosComoTextoYCodigo() {
        assertTrue(MembresiaLogica.operacionValida("01234567"))
        for (mala in listOf("1234567", "123456789", "1234567a", "1234 567", "1234-567", "")) assertFalse(mala, MembresiaLogica.operacionValida(mala))
        assertTrue(Regex("^CC-[A-Z0-9]{5}$").matches(MembresiaLogica.codigoNuevo()))
    }

    @Test fun limiteDelFiltroConMargen() {
        val g = activa.copy(graciaDias = 1)
        assertEquals(ahora - DIA_MS + MARGEN_RELOJ_MS, MembresiaLogica.limiteFiltroMs(g, ahora))
        assertEquals(ahora - DIA_MS + 3_600_000L, MembresiaLogica.limiteFiltroMs(g, ahora, 3_600_000L))
    }

    // ───── Aviso de membresía en los paneles (prompt 27): solo vencida o a 7 días o menos ─────
    private fun panel(tipo: TipoEstado, dias: Int?, fecha: Long? = ahora + (dias ?: 0) * DIA_MS) =
        EstadoMembresia(RolMembresia.TIENDA, tipo, fecha, tipo != TipoEstado.VENCIDA, dias, 10.0)

    @Test fun sinCobroNuncaSeMuestraEnElPanel() {
        assertFalse(MembresiaLogica.mostrarEnPanel(MembresiaLogica.estado(RolMembresia.TIENDA, activa.copy(habilitada = false), 0, ahora)))
        assertFalse(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.SIN_COBRO, null, null)))
    }

    @Test fun gratisSoloEnLosUltimos7Dias() {
        assertFalse(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.GRATIS, 8)))
        assertTrue(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.GRATIS, 7)))
        assertTrue(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.GRATIS, 1)))
    }

    @Test fun vigenteSoloEnLosUltimos7Dias() {
        assertFalse(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.VIGENTE, 8)))
        assertTrue(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.VIGENTE, 7)))
        assertTrue(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.VIGENTE, 1)))
        assertTrue(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.VIGENTE, 0)))
    }

    @Test fun vencidaSiempreSeMuestraAunqueNuncaHayaPagado() {
        assertTrue(MembresiaLogica.mostrarEnPanel(panel(TipoEstado.VENCIDA, null, ahora - DIA_MS)))
        assertTrue(MembresiaLogica.mostrarEnPanel(MembresiaLogica.estado(RolMembresia.TAXI, activa, 0, ahora)))   // «Vencida: aún no has pagado»
    }

    @Test fun laVentanaDelPanelEsLaMismaQueLaFranjaDeAviso() {
        // Con los estados reales: se muestra en el panel exactamente cuando hay franja de aviso (vigente) o está vencida
        for (dias in 0..12) {
            val e = MembresiaLogica.estado(RolMembresia.TAXI, activa, ahora + dias * DIA_MS, ahora)
            assertEquals("a $dias días", e.aviso() != null || e.tipo == TipoEstado.VENCIDA, MembresiaLogica.mostrarEnPanel(e))
        }
    }
}
