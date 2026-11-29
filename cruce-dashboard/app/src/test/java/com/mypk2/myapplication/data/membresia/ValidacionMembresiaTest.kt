package com.mypk2.myapplication.data.membresia

import com.mypk2.myapplication.data.membresia.ValidacionMembresia.FormularioConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spec 023, bloque 1: validación con los mismos vectores que `cruce-dashboard/src/membresia/validacion.test.js`. */
class ValidacionMembresiaTest {
    private val v = ValidacionMembresia

    private fun form(
        habilitada: Boolean = false, cobroDesde: String = "2026-12-01", precioTienda: String = "10", precioTaxi: String = "8,50",
        duracionDias: String = "30", graciaDias: String = "0", diasGratisNuevas: String = "7", beneficiario: String = "Cruce City",
        instrucciones: String = "Paga con Yape y escribe el número de operación.", qrYape: String = "AAAA",
    ) = FormularioConfig(habilitada, cobroDesde, precioTienda, precioTaxi, duracionDias, graciaDias, diasGratisNuevas, beneficiario, instrucciones, qrYape)

    @Test fun telefonoNueveOMasDigitosSeguidos() {
        assertTrue(v.sinTelefono("Paga al QR"))
        assertTrue(v.sinTelefono("Operación de 8 dígitos"))
        assertTrue("8 dígitos no es teléfono", v.sinTelefono("12345678"))
        assertFalse(v.sinTelefono("987654321"))
        assertFalse(v.sinTelefono("987 654 321"))
        assertFalse(v.sinTelefono("987-654-321"))
        assertFalse(v.sinTelefono("llama al 9 8765 4321"))
        assertTrue(v.sinTelefono(""))
        assertTrue(v.sinTelefono(null))
    }

    @Test fun operacionExactamente8DigitosComoTexto() {
        assertTrue(v.validarOperacion("10000001"))
        assertTrue(v.validarOperacion("00000001"))
        for (malo in listOf("1234567", "123456789", "1234567a", "1234 567", "12345-67", "", " 12345678", null)) assertFalse(malo, v.validarOperacion(malo))
    }

    @Test fun codigoCCmasCinco() {
        assertTrue(v.validarCodigo("CC-7K3M9"))
        for (malo in listOf("cc-7k3m9", "CC-7K3M", "CC-7K3M9X", "CC7K3M9", "CC-7K3M!", "", null)) assertFalse(malo, v.validarCodigo(malo))
    }

    @Test fun motivo3a200SinTelefono() {
        assertFalse(v.validarMotivo("ok").ok)
        assertFalse(v.validarMotivo("   ").ok)
        assertFalse("2 letras tras recortar", v.validarMotivo(" sí ").ok)
        assertEquals("Pago duplicado", v.validarMotivo("  Pago duplicado  ").valor)
        assertTrue(v.validarMotivo("a".repeat(200)).ok)
        assertFalse(v.validarMotivo("a".repeat(201)).ok)
        assertFalse(v.validarMotivo("Llámame al 987654321").ok)
        assertEquals("Escribe el motivo.", v.validarMotivo("").errores[""])
    }

    @Test fun configValidaTiposYValores() {
        val r = v.validarConfig(form())
        assertTrue(r.ok)
        assertEquals(
            MembresiaConfig(false, Vigencia.medianocheLima("2026-12-01"), 10.0, 8.5, 30, 0, 7),
            r.valor!!.config,
        )
        assertEquals(MembresiaCobro("AAAA", "Cruce City", "Paga con Yape y escribe el número de operación."), r.valor!!.cobro)
    }

    private fun errorDe(campo: String, f: FormularioConfig): String? = v.validarConfig(f).errores[campo]

    @Test fun configFechaYPrecios() {
        assertNotNull(errorDe("cobroDesde", form(cobroDesde = "")))
        assertNotNull(errorDe("cobroDesde", form(cobroDesde = "2026-02-31")))
        assertNotNull(errorDe("precioTienda", form(precioTienda = "")))
        assertNotNull(errorDe("precioTienda", form(precioTienda = "diez")))
        assertNotNull(errorDe("precioTienda", form(precioTienda = "-1")))
        assertNotNull("máximo 2 decimales", errorDe("precioTienda", form(precioTienda = "10.999")))
        assertNotNull(errorDe("precioTaxi", form(precioTaxi = "10000")))
        assertTrue("gratis es válido", v.validarConfig(form(precioTienda = "0")).ok)
        assertTrue(v.validarConfig(form(precioTienda = "9999.99")).ok)
    }

    @Test fun configDuracionGraciaYDiasGratis() {
        assertNotNull(errorDe("duracionDias", form(duracionDias = "0")))
        assertNotNull(errorDe("duracionDias", form(duracionDias = "366")))
        assertNotNull(errorDe("duracionDias", form(duracionDias = "30.5")))
        assertTrue(v.validarConfig(form(duracionDias = "365")).ok)
        assertNotNull(errorDe("graciaDias", form(graciaDias = "31")))
        assertNotNull(errorDe("graciaDias", form(graciaDias = "-1")))
        assertNotNull(errorDe("diasGratisNuevas", form(diasGratisNuevas = "91")))
        assertTrue(v.validarConfig(form(diasGratisNuevas = "0")).ok)
        assertNotNull(errorDe("beneficiario", form(beneficiario = "A")))
        assertNotNull(errorDe("beneficiario", form(beneficiario = "a".repeat(81))))
    }

    @Test fun configSinTelefonosEnBeneficiarioNiInstrucciones() {
        assertNotNull(errorDe("beneficiario", form(beneficiario = "Cruce City 987654321")))
        assertNotNull(errorDe("instrucciones", form(instrucciones = "Yapea al 987 654 321")))
        assertTrue("las instrucciones son opcionales", v.validarConfig(form(instrucciones = "")).ok)
        assertNotNull(errorDe("instrucciones", form(instrucciones = "a".repeat(501))))
    }

    @Test fun configQrRespetaElTopeYEsObligatorioParaEncender() {
        assertTrue("límite exacto", v.validarConfig(form(qrYape = "a".repeat(TOPE_IMAGEN))).ok)
        assertNotNull("límite + 1", errorDe("qrYape", form(qrYape = "a".repeat(TOPE_IMAGEN + 1))))
        assertTrue("apagado: se puede guardar sin QR", v.validarConfig(form(habilitada = false, qrYape = "")).ok)
        assertNotNull("encendido: exige QR", errorDe("qrYape", form(habilitada = true, qrYape = "")))
        assertTrue(v.validarConfig(form(habilitada = true)).valor!!.config.habilitada)
    }

    @Test fun configQuitaElPrefijoDelQr() {
        assertEquals("AAAA", v.validarConfig(form(qrYape = "data:image/png;base64,AAAA")).valor!!.cobro.qrYape)
    }

    @Test fun configJuntaTodosLosErrores() {
        val r = v.validarConfig(form(cobroDesde = "", precioTienda = "x", beneficiario = ""))
        assertNull(r.valor)
        assertEquals(setOf("cobroDesde", "precioTienda", "beneficiario"), r.errores.keys)
    }

    @Test fun ajusteDiasYMotivo() {
        val a = v.validarAjuste("5", "Cortesía")
        assertEquals(ValidacionMembresia.AjusteValido(5, "Cortesía"), a.valor)
        assertEquals(-3, v.validarAjuste("-3", "Corrección").valor!!.dias)
        assertTrue(v.validarAjuste("365", "Año").ok)
        assertTrue(v.validarAjuste("-365", "Año").ok)
        for (malo in listOf("", "0", "366", "-366", "1.5", "cinco", "5 días", "+", "99999999999999999999"))
            assertNotNull("días $malo", v.validarAjuste(malo, "Motivo").errores["dias"])
        assertNotNull(v.validarAjuste("5", "no").errores["motivo"])
        assertNotNull(v.validarAjuste("5", "").errores["motivo"])
        assertEquals(setOf("dias", "motivo"), v.validarAjuste("0", "").errores.keys)
    }
}
