package com.cruceelmilagro.app.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/** Mismos casos que el admin móvil (`DatoDelDiaTest`) para garantizar el mismo resultado en los tres clientes. */
class DatoDelDiaTest {
    private fun ms(utc: String) = Instant.parse(utc).toEpochMilli()

    @Test fun primerDiaDelAnioEnLimaEsElIndiceCero() {
        // 2026-01-01 05:00 UTC = 2026-01-01 00:00 en Lima
        assertEquals(1, DatoDelDia.diaDelAnio(ms("2026-01-01T05:00:00Z")))
        assertEquals(0, DatoDelDia.indice(7, ms("2026-01-01T05:00:00Z")))
    }

    @Test fun antesDeMedianocheEnLimaSigueSiendoElDiaAnterior() {
        // 2026-01-01 04:59:59 UTC = 2025-12-31 23:59:59 en Lima (día 365)
        assertEquals(365, DatoDelDia.diaDelAnio(ms("2026-01-01T04:59:59Z")))
    }

    @Test fun usaLaZonaDeLimaNoLaDelTelefono() {
        // 2026-03-01 03:00 UTC sigue siendo 28 de febrero en Lima (día 59)
        assertEquals(59, DatoDelDia.diaDelAnio(ms("2026-03-01T03:00:00Z")))
        assertEquals(58 % 5, DatoDelDia.indice(5, ms("2026-03-01T03:00:00Z")))
    }

    @Test fun anioBisiestoLlegaA366() {
        assertEquals(366, DatoDelDia.diaDelAnio(ms("2028-12-31T12:00:00Z")))
        // 1-mar-2028 es el día 61 (bisiesto)
        assertEquals(61, DatoDelDia.diaDelAnio(ms("2028-03-01T12:00:00Z")))
    }

    @Test fun elIndiceDaLaVueltaALaLista() {
        assertEquals(0, DatoDelDia.indice(3, ms("2026-01-04T12:00:00Z"))) // día 4 → (4-1) mod 3 = 0
        assertEquals(1, DatoDelDia.indice(3, ms("2026-01-05T12:00:00Z")))
    }

    @Test fun listaVaciaNoDaDato() {
        assertEquals(-1, DatoDelDia.indice(0))
        assertNull(DatoDelDia.de(emptyList()))
    }

    @Test fun devuelveElElementoDeEsaPosicion() {
        assertEquals("b", DatoDelDia.de(listOf("a", "b", "c"), ms("2026-01-02T12:00:00Z")))
    }

    @Test fun tresListasYTresFechas() {
        val a = listOf("x")
        val b = listOf("x", "y")
        val c = listOf("x", "y", "z", "w")
        // 22-nov-2026 = día 326 → (326-1) mod n
        val hoy = ms("2026-11-22T17:00:00Z")
        assertEquals("x", DatoDelDia.de(a, hoy))
        assertEquals("y", DatoDelDia.de(b, hoy))   // 325 mod 2 = 1
        assertEquals("y", DatoDelDia.de(c, hoy))   // 325 mod 4 = 1
    }
}
