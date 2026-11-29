package com.cruceelmilagro.app.ui.chofer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Filtro de la posición del chofer (prompt 33, cuota de Spark): 20 m o 15 s, nunca más de una vez cada 5 s. */
class FiltroPosicionTest {

    // 0,0002° de latitud ≈ 22 m; 0,00015° ≈ 17 m
    private val lat0 = -5.1000
    private val lng0 = -80.6000

    private fun filtroConPrimera(): FiltroPosicion {
        val f = FiltroPosicion()
        assertTrue(f.toca(lat0, lng0, 0))
        f.registrar(lat0, lng0, 0)
        return f
    }

    @Test fun laPrimeraPosicionSiempreSeEscribe() {
        assertTrue(FiltroPosicion().toca(lat0, lng0, 123_456))
    }

    @Test fun nuncaMasDeUnaVezCadaCincoSegundosAunqueSeMuevaMucho() {
        val f = filtroConPrimera()
        assertFalse(f.toca(lat0 + 0.01, lng0, 1_000))     // 1,1 km en 1 s
        assertFalse(f.toca(lat0 + 0.01, lng0, 4_999))
        assertTrue(f.toca(lat0 + 0.01, lng0, 5_000))
    }

    @Test fun conMovimientoDeVeinteMetrosOMasEscribePasadosLosCincoSegundos() {
        val f = filtroConPrimera()
        assertTrue(f.toca(lat0 + 0.0002, lng0, 5_000))    // ≈ 22 m
    }

    @Test fun conMenosDeVeinteMetrosNoEscribeAntesDelLatido() {
        val f = filtroConPrimera()
        assertFalse(f.toca(lat0 + 0.00015, lng0, 5_000))  // ≈ 17 m
        assertFalse(f.toca(lat0 + 0.00015, lng0, 14_999))
    }

    @Test fun elLatidoEscribeAlosQuinceSegundosAunQuieto() {
        val f = filtroConPrimera()
        assertFalse(f.toca(lat0, lng0, 14_999))
        assertTrue(f.toca(lat0, lng0, 15_000))
    }

    @Test fun registrarReiniciaLaCuentaDeMovimientoYDeLatido() {
        val f = filtroConPrimera()
        assertTrue(f.toca(lat0 + 0.0002, lng0, 6_000))
        f.registrar(lat0 + 0.0002, lng0, 6_000)
        // desde el nuevo punto: quieto, hay que esperar otros 15 s
        assertFalse(f.toca(lat0 + 0.0002, lng0, 20_999))
        assertTrue(f.toca(lat0 + 0.0002, lng0, 21_000))
    }

    @Test fun consultarSinRegistrarNoCambiaElEstado() {
        val f = filtroConPrimera()
        assertTrue(f.toca(lat0 + 0.0002, lng0, 6_000))
        assertTrue(f.toca(lat0 + 0.0002, lng0, 6_100))    // no se registró: sigue tocando
    }

    @Test fun elRelojQueRetrocedeNoDejaCalladoAlChofer() {
        val f = filtroConPrimera()
        f.registrar(lat0, lng0, 100_000)
        assertTrue(f.toca(lat0, lng0, 50_000))
    }

    @Test fun reiniciarHaceQueLaSiguientePosicionSeEscribaSiempre() {
        val f = filtroConPrimera()
        assertFalse(f.toca(lat0, lng0, 1_000))
        f.reiniciar()
        assertTrue(f.toca(lat0, lng0, 1_000))
    }

    @Test fun laDistanciaHaversineEsRazonable() {
        val d = FiltroPosicion.distanciaM(lat0, lng0, lat0 + 0.0002, lng0)
        assertEquals(22.2, d, 0.5)
        assertEquals(0.0, FiltroPosicion.distanciaM(lat0, lng0, lat0, lng0), 0.0001)
    }

    @Test fun losValoresPorOmisionSonLosAprobados() {
        assertEquals(20.0, FiltroPosicion.MIN_MOVIMIENTO_M, 0.0)
        assertEquals(15_000L, FiltroPosicion.MAX_SILENCIO_MS)
        assertEquals(5_000L, FiltroPosicion.MIN_INTERVALO_MS)
    }
}
