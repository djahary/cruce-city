package com.cruceelmilagro.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Autoridad del Directorio con celular opcional (decisión 0033). */
class AutoridadTest {

    @Test fun sinCelularSeLeeConVacioYNoSeMuestra() {
        val a = Autoridad(cargo = "Presidente", nombreApellido = "Ana Pérez")
        assertEquals("", a.celular)
        assertFalse(a.tieneCelular())
    }

    @Test fun conUnCelularValidoSeMuestraYSePuedeLlamar() {
        assertTrue(Autoridad("Teniente gobernador", "Luis Ríos", "987654321").tieneCelular())
        assertTrue(Autoridad("Teniente gobernador", "Luis Ríos", " 987654321 ").tieneCelular())   // espacios sobrantes: se ignoran
    }

    @Test fun losCelularesConFormatoMaloSeTratanComoSiNoExistieran() {
        assertFalse(Autoridad("A", "B", "88765432").tieneCelular())     // 8 dígitos
        assertFalse(Autoridad("A", "B", "887654321").tieneCelular())    // empieza con 8
        assertFalse(Autoridad("A", "B", "9876543210").tieneCelular())   // 10 dígitos
        assertFalse(Autoridad("A", "B", "98765432a").tieneCelular())    // letra
        assertFalse(Autoridad("A", "B", "").tieneCelular())
    }

    @Test fun elFormatoEsElDeLosLideres() {
        assertTrue(Autoridad.celularValido("912345678"))
        assertFalse(Autoridad.celularValido(null))
    }
}
