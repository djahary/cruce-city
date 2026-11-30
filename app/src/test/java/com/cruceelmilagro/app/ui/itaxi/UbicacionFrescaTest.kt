package com.cruceelmilagro.app.ui.itaxi

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Una posición guardada solo sirve de origen si es reciente (≤ 2 min) y precisa (≤ 100 m): 0033, punto 3. */
class UbicacionFrescaTest {
    private val seg = 1_000_000_000L

    @Test fun unaPosicionDeHaceUnosSegundosYPrecisaSirve() {
        assertTrue(UbicacionFresca.esUtil(5 * seg, 12f))
        assertTrue(UbicacionFresca.esUtil(0, 30f))
    }

    @Test fun enElLimiteDeDosMinutosSirveYUnSegundoMasNo() {
        assertTrue(UbicacionFresca.esUtil(120 * seg, 20f))
        assertFalse(UbicacionFresca.esUtil(121 * seg, 20f))
    }

    @Test fun unaPosicionDeHaceHorasNoSirve() {
        assertFalse(UbicacionFresca.esUtil(3 * 3600 * seg, 10f))
    }

    @Test fun laPrecisionMalaONoInformadaNoSirve() {
        assertTrue(UbicacionFresca.esUtil(10 * seg, 100f))
        assertFalse(UbicacionFresca.esUtil(10 * seg, 100.1f))
        assertFalse(UbicacionFresca.esUtil(10 * seg, 0f))
        assertFalse(UbicacionFresca.esUtil(10 * seg, -1f))
    }

    @Test fun unaEdadNegativaEsUnaPosicionDelFuturoYNoSirve() {
        assertFalse(UbicacionFresca.esUtil(-1, 10f))
    }
}
