package com.mypk2.myapplication.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminAuthTest {
    @Test fun dniDeOchoDigitosSeConvierteEnCorreo() {
        assertEquals(AdminAuth.Usuario.Correo("12345678@cruceapp.pe"), AdminAuth.aCorreo("12345678"))
        assertEquals(AdminAuth.Usuario.Correo("12345678@cruceapp.pe"), AdminAuth.aCorreo("  12345678 "))
    }

    @Test fun unCorreoNormalSeDejaIgual() {
        assertEquals(AdminAuth.Usuario.Correo("persona@ejemplo.com"), AdminAuth.aCorreo(" persona@ejemplo.com "))
    }

    @Test fun dniConOtraLongitudEsInvalido() {
        assertTrue(AdminAuth.aCorreo("1234567") is AdminAuth.Usuario.Invalido)
        assertTrue(AdminAuth.aCorreo("123456789") is AdminAuth.Usuario.Invalido)
    }

    @Test fun vacioOMalFormadoEsInvalido() {
        assertTrue(AdminAuth.aCorreo("") is AdminAuth.Usuario.Invalido)
        assertTrue(AdminAuth.aCorreo("abc") is AdminAuth.Usuario.Invalido)
        assertTrue(AdminAuth.aCorreo("a@b") is AdminAuth.Usuario.Invalido)
        assertTrue(AdminAuth.aCorreo("a b@c.com") is AdminAuth.Usuario.Invalido)
    }
}
