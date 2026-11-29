package com.mypk2.myapplication.data.usuarios

import com.mypk2.myapplication.data.usuarios.Baja.EstadoDeBaja
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec 028 · cuentas con baja atascada y «Completar baja», con LOS MISMOS vectores que `cruce-dashboard/src/usuarios/baja.test.js`
 * (incluida la constancia, decisión 0027 punto 4).
 */
class BajaTest {
    private val hora = 60L * 60 * 1000
    private val ahora = 1_700_000_000_000L

    @Test fun bajaDeLaMarcaOSinMarca() {
        assertEquals(5L, Baja.bajaDe(5))
        assertNull(Baja.bajaDe(0))
        assertNull(Baja.bajaDe(-1))
    }

    @Test fun estadoDeBajaNingunaEnProcesoYAtascada() {
        assertEquals(hora, Baja.UMBRAL_ATASCADA_MS)
        assertEquals(EstadoDeBaja.NINGUNA, Baja.estadoDeBaja(0, ahora))
        assertEquals(EstadoDeBaja.EN_PROCESO, Baja.estadoDeBaja(ahora - 5 * 60_000, ahora))
        assertEquals("justo 1 h todavía no", EstadoDeBaja.EN_PROCESO, Baja.estadoDeBaja(ahora - hora, ahora))
        assertEquals(EstadoDeBaja.ATASCADA, Baja.estadoDeBaja(ahora - hora - 1, ahora))
        assertEquals("reloj atrasado: no se da por atascada", EstadoDeBaja.EN_PROCESO, Baja.estadoDeBaja(ahora + 5000, ahora))
    }

    @Test fun puedeCompletarBajaSoloLasAtascadas() {
        assertTrue(Baja.puedeCompletarBaja(ahora - 2 * hora, ahora))
        assertFalse(Baja.puedeCompletarBaja(ahora - 60_000, ahora))
        assertFalse(Baja.puedeCompletarBaja(0, ahora))
    }

    @Test fun antiguedadDe() {
        assertEquals("hace menos de 1 min", Baja.antiguedadDe(ahora - 10_000, ahora))
        assertEquals("hace 5 min", Baja.antiguedadDe(ahora - 5 * 60_000, ahora))
        assertEquals("hace 3 h", Baja.antiguedadDe(ahora - 3 * hora, ahora))
        assertEquals("hace 1 día", Baja.antiguedadDe(ahora - 24 * hora, ahora))
        assertEquals("hace 3 días", Baja.antiguedadDe(ahora - 72 * hora, ahora))
        assertEquals("hace menos de 1 min", Baja.antiguedadDe(ahora + 1000, ahora))
    }

    @Test fun documentosDeLaBajaDatosDniSiEsValidoYPerfilAlFinal() {
        assertEquals(listOf("users/u1/privado/datos", "dnis/12345678", "users/u1"), Baja.documentosDeLaBaja("u1", "12345678"))
        assertEquals(listOf("users/u1/privado/datos", "users/u1"), Baja.documentosDeLaBaja("u1", ""))
        assertEquals(listOf("users/u1/privado/datos", "users/u1"), Baja.documentosDeLaBaja("u1", "123"))
        assertEquals(listOf("users/u1/privado/datos", "users/u1"), Baja.documentosDeLaBaja("u1", null))
        assertEquals(listOf("users/u1/privado/datos", "users/u1"), Baja.documentosDeLaBaja("u1", "1234567a"))
    }

    @Test fun constanciaDeBajaSoloAvisoVersionYAvisoEnSinDniTelefonoCorreoNiNombre() {
        val datos = mapOf<String, Any?>("dni" to "12345678", "telefono" to "987654321", "correo" to "a@b.c", "nombre" to "Ana", "avisoVersion" to "2026-11", "avisoEn" to 1L)
        val c = Baja.constanciaDeBaja(datos)
        assertNotNull(c)
        assertEquals(setOf("avisoEn", "avisoVersion"), c!!.keys)
        assertEquals("2026-11", c["avisoVersion"])
        assertEquals(mapOf("avisoVersion" to "v1", "avisoEn" to null), Baja.constanciaDeBaja(mapOf("avisoVersion" to "v1")))
        assertNull(Baja.constanciaDeBaja(emptyMap()))
        assertNull(Baja.constanciaDeBaja(mapOf("dni" to "12345678")))
        assertNull(Baja.constanciaDeBaja(null))
        assertFalse(Regex("\\d{9}|@").containsMatchIn(c.toString()))
    }
}
