package com.cruceelmilagro.app.data.auth

import com.cruceelmilagro.app.data.auth.PerfilInicialLogica.Campo
import com.cruceelmilagro.app.data.auth.PerfilInicialLogica.Motivo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfilInicialLogicaTest {
    private fun v(n: String = "Ana Quispe", d: String = "11111111", t: String = "999111222", ok: Boolean = true) =
        PerfilInicialLogica.validar(n, d, t, ok)

    @Test fun datosCorrectosSonValidos() {
        val r = v()
        assertTrue(r.valido)
        assertEquals("Ana Quispe", r.nombre); assertEquals("11111111", r.dni); assertEquals("999111222", r.telefono)
    }

    @Test fun elNombreSeRecortaYSeJuntanLosEspacios() {
        assertEquals("Ana María", v(n = "  Ana    María  ").nombre)
        assertTrue(v(n = "  Ana    María  ").valido)
    }

    @Test fun limitesDelNombre_2a80() {
        assertEquals(Motivo.VACIO, v(n = "   ").errores[Campo.NOMBRE])
        assertEquals(Motivo.MUY_CORTO, v(n = "A").errores[Campo.NOMBRE])
        assertNull(v(n = "Al").errores[Campo.NOMBRE])
        assertNull(v(n = "a".repeat(80)).errores[Campo.NOMBRE])
        assertEquals(Motivo.MUY_LARGO, v(n = "a".repeat(81)).errores[Campo.NOMBRE])
    }

    @Test fun elNombreCuentaPuntosDeCodigo_noUnidadesUtf16() {
        // un emoji son 2 unidades UTF-16 pero 1 carácter para el vecino (y para `size()` de las reglas)
        assertNull(v(n = "😀".repeat(80)).errores[Campo.NOMBRE])
        assertEquals(Motivo.MUY_LARGO, v(n = "😀".repeat(81)).errores[Campo.NOMBRE])
    }

    @Test fun elDniSonOchoDigitos() {
        assertEquals(Motivo.VACIO, v(d = "").errores[Campo.DNI])
        assertEquals(Motivo.FORMATO, v(d = "1234567").errores[Campo.DNI])
        assertEquals(Motivo.FORMATO, v(d = "123456789").errores[Campo.DNI])
        assertEquals(Motivo.FORMATO, v(d = "1234567a").errores[Campo.DNI])
        assertEquals(Motivo.FORMATO, v(d = "١٢٣٤٥٦٧٨").errores[Campo.DNI])   // dígitos árabes: las reglas piden [0-9]
        assertNull(v(d = "12345678").errores[Campo.DNI])
        assertNull(v(d = " 1234 5678 ").errores[Campo.DNI])
    }

    @Test fun elTelefonoEmpiezaPor9_yTiene9Digitos() {
        assertEquals(Motivo.VACIO, v(t = "").errores[Campo.TELEFONO])
        assertEquals(Motivo.FORMATO, v(t = "899111222").errores[Campo.TELEFONO])
        assertEquals(Motivo.FORMATO, v(t = "99911122").errores[Campo.TELEFONO])
        assertEquals(Motivo.FORMATO, v(t = "9991112223").errores[Campo.TELEFONO])
        assertEquals(Motivo.FORMATO, v(t = "99911122a").errores[Campo.TELEFONO])
        assertNull(v(t = "999111222").errores[Campo.TELEFONO])
    }

    @Test fun elTelefonoAceptaEspaciosGuionesYMasCincuentaYUno() {
        assertEquals("999111222", v(t = "999 111 222").telefono)
        assertEquals("999111222", v(t = "999-111-222").telefono)
        assertEquals("999111222", v(t = "+51 999 111 222").telefono)
        // «51» sin «+» NO se descarta: 11 dígitos serían inválidos
        assertEquals(Motivo.FORMATO, v(t = "51999111222").errores[Campo.TELEFONO])
    }

    @Test fun sinMarcarElAvisoNoSeEnvia() {
        val r = v(ok = false)
        assertFalse(r.valido)
        assertEquals(Motivo.SIN_MARCAR, r.errores[Campo.AVISO])
        assertEquals(1, r.errores.size)
    }

    @Test fun variosErroresALaVez_unoPorCampo() {
        val r = PerfilInicialLogica.validar("", "12", "5", false)
        assertEquals(setOf(Campo.NOMBRE, Campo.DNI, Campo.TELEFONO, Campo.AVISO), r.errores.keys)
    }

    @Test fun editarPerfil_telefonoONulo() {
        assertEquals("999111222", PerfilInicialLogica.telefonoONulo(" 999 111 222 "))
        assertNull(PerfilInicialLogica.telefonoONulo("12345"))
        assertNull(PerfilInicialLogica.telefonoONulo(""))
    }

    @Test fun laVersionDelAvisoEsUnEnteroPositivo() {
        assertEquals(1, PerfilInicialLogica.AVISO_VERSION)
    }

    @Test fun decisionDePerfil() {
        assertEquals(DecisionPerfil.ENTRAR, DecisionPerfil.de(existe = true, vieneDeCache = false))
        assertEquals(DecisionPerfil.ENTRAR, DecisionPerfil.de(existe = true, vieneDeCache = true))
        assertEquals(DecisionPerfil.COMPLETAR_PERFIL, DecisionPerfil.de(existe = false, vieneDeCache = false))
        // la caché sin perfil puede estar desactualizada: no se manda a «completar» sin la palabra del servidor
        assertEquals(DecisionPerfil.ESPERAR, DecisionPerfil.de(existe = false, vieneDeCache = true))
    }
}
