package com.mypk2.myapplication.data.membresia

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spec 023, bloque 5: el bucle de compresión del QR (sin Android) y las consecuencias de guardar la configuración. */
class ImagenYConfigTest {
    // ---------- bucle de compresión ----------
    @Test fun largoBase64() {
        assertEquals(0, ImagenTope.largoBase64(0))
        assertEquals(4, ImagenTope.largoBase64(1))
        assertEquals(4, ImagenTope.largoBase64(3))
        assertEquals(8, ImagenTope.largoBase64(4))
        assertEquals(300_000, ImagenTope.largoBase64(225_000))
    }

    @Test fun siCabeALaPrimeraSeConservaTamanoYCalidadMaxima() {
        val e = ImagenTope.elegir(TOPE_IMAGEN) { _, _ -> 1000 }!!
        assertEquals(1f, e.escala)
        assertEquals(90, e.calidad)
        assertEquals(1000, e.largo)
    }

    @Test fun primeroBajaLaCalidadYSoloDespuesElTamano() {
        val visitas = mutableListOf<Pair<Float, Int>>()
        // Cabe solo con calidad ≤ 60 al tamaño completo.
        val e = ImagenTope.elegir(TOPE_IMAGEN) { escala, calidad -> visitas += escala to calidad; if (calidad <= 60) 250_000 else 400_000 }!!
        assertEquals(1f, e.escala)
        assertEquals(60, e.calidad)
        assertEquals(listOf(1f to 90, 1f to 80, 1f to 70, 1f to 60), visitas)
    }

    @Test fun siNoCabeConNingunaCalidadReduceElTamanoYVuelveAEmpezarPorLaCalidadAlta() {
        val visitas = mutableListOf<Pair<Float, Int>>()
        // Cabe solo desde el 70 % de tamaño (cualquier calidad).
        val e = ImagenTope.elegir(TOPE_IMAGEN) { escala, calidad -> visitas += escala to calidad; if (escala <= 0.7f) 200_000 else 900_000 }!!
        assertEquals(0.7f, e.escala)
        assertEquals(90, e.calidad)
        assertEquals(ImagenTope.CALIDADES.size * 2 + 1, visitas.size)
        assertEquals(0.85f to 90, visitas[ImagenTope.CALIDADES.size])
    }

    @Test fun limiteExactoSiCabeYUnoMasNo() {
        assertEquals(90, ImagenTope.elegir(TOPE_IMAGEN) { _, _ -> TOPE_IMAGEN }!!.calidad)
        assertNull(ImagenTope.elegir(TOPE_IMAGEN) { _, _ -> TOPE_IMAGEN + 1 })
    }

    @Test fun laMiniaturaEmpiezaEnCalidad75ConTopeDe60000() {
        val m = com.mypk2.myapplication.data.imagenes.Miniatura
        assertEquals(480, m.LADO)
        assertEquals(60_000, com.mypk2.myapplication.data.imagenes.ContratoImagenes.TOPE_MINIATURA)
        assertEquals(75, ImagenTope.elegir(60_000, m.CALIDADES) { _, _ -> 60_000 }!!.calidad)
        assertNull(ImagenTope.elegir(60_000, m.CALIDADES) { _, _ -> 60_001 })
    }

    @Test fun ningunaCombinacionCabeDaNulo() {
        var intentos = 0
        assertNull(ImagenTope.elegir(1000) { _, _ -> intentos++; 5_000 })
        assertEquals(ImagenTope.ESCALAS.size * ImagenTope.CALIDADES.size, intentos)
    }

    // ---------- consecuencias de guardar ----------
    private val ahora = Instant.parse("2026-11-24T17:00:00Z").toEpochMilli()
    private val dia = Vigencia.DIA_MS
    private fun cfg(
        habilitada: Boolean = true, cobroDesde: Long? = ahora - 5 * dia, pt: Double = 10.0, px: Double = 8.0, gracia: Int = 0,
    ) = MembresiaConfig(habilitada, cobroDesde, pt, px, 30, gracia, 7)

    private val cuentas = listOf(
        CuentaMembresia("a", "Ana", "", RolMembresia.TIENDA, ahora + 10 * dia),
        CuentaMembresia("b", "Beto", "", RolMembresia.TIENDA, ahora - 2 * dia),
        CuentaMembresia("c", "Cata", "", RolMembresia.TAXI, 0),
    )

    @Test fun sinCambiosNoHayNadaQueConfirmar() {
        assertTrue(ConsecuenciasConfig.textos(cfg(), cfg(), cuentas, ahora).isEmpty())
        assertTrue("primer uso apagado", ConsecuenciasConfig.textos(null, cfg(habilitada = false), cuentas, ahora).isEmpty())
    }

    @Test fun encenderCuentaCuantasQuedanVencidas() {
        val t = ConsecuenciasConfig.textos(cfg(habilitada = false), cfg(), cuentas, ahora)
        assertEquals(1, t.size)
        assertTrue(t[0], t[0].contains("2 cuenta(s) quedarán vencidas"))
    }

    @Test fun encenderConInicioFuturoNadieQuedaSuspendido() {
        val t = ConsecuenciasConfig.textos(cfg(habilitada = false), cfg(cobroDesde = ahora + 10 * dia), cuentas, ahora)
        assertTrue(t[0], t[0].contains("nadie queda suspendido hasta el 4 de diciembre de 2026"))
    }

    @Test fun encenderSinVencidas() {
        val t = ConsecuenciasConfig.textos(cfg(habilitada = false), cfg(), cuentas.take(1), ahora)
        assertTrue(t[0], t[0].contains("ninguna cuenta queda vencida"))
    }

    @Test fun apagarElCobro() {
        val t = ConsecuenciasConfig.textos(cfg(), cfg(habilitada = false), cuentas, ahora)
        assertTrue(t[0], t[0].contains("nadie queda suspendido"))
    }

    @Test fun lamismaFechaConOtraHoraNoEsUnCambio() {
        // La semilla guarda `cobroDesde` con horas; el formulario elige un día (medianoche de Lima): mismo día = sin aviso.
        val conHoras = cfg(cobroDesde = Instant.parse("2026-11-21T00:56:27.611Z").toEpochMilli())
        val aMedianoche = cfg(cobroDesde = Vigencia.medianocheLima("2026-11-20"))
        assertTrue(ConsecuenciasConfig.textos(conHoras, aMedianoche, cuentas, ahora).isEmpty())
        assertEquals(1, ConsecuenciasConfig.textos(conHoras, cfg(cobroDesde = Vigencia.medianocheLima("2026-11-22")), cuentas, ahora).size)
    }

    @Test fun cambiarFechaDeInicioPreciosYGracia() {
        val t = ConsecuenciasConfig.textos(cfg(), cfg(cobroDesde = ahora + 3 * dia, pt = 12.0, gracia = 2), cuentas, ahora)
        assertEquals(3, t.size)
        assertTrue(t[0].contains("fecha de inicio"))
        assertTrue(t[1].contains("S/ 12.00"))
        assertTrue(t[2].contains("de 0 a 2"))
    }
}
