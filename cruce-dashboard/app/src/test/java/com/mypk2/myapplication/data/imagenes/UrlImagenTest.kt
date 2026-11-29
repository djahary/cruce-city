package com.mypk2.myapplication.data.imagenes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec 022 · validar la URL de la foto ANTES de guardar (las reglas rechazan lo demás sin explicar), y qué poner en el campo al editar
 * (una foto antigua en base64 no cabe en un campo de texto ni se puede guardar de nuevo).
 */
class UrlImagenTest {
    @Test fun httpsValeYVacioTambien() {
        assertNull(UrlImagen.validar("https://ejemplo.com/foto.jpg"))
        assertNull(UrlImagen.validar("  https://ejemplo.com/foto.jpg  "))
        assertNull(UrlImagen.validar(""))
        assertNull(UrlImagen.validar(null))
    }

    @Test fun httpDataEspaciosYOtrosNoVan() {
        for (malo in listOf("http://ejemplo.com/a.jpg", "data:image/png;base64,AAAA", "ftp://x/y", "ejemplo.com/a.jpg", "https://con espacio.com/a.jpg", "https://")) {
            assertEquals(malo, UrlImagen.MENSAJE, UrlImagen.validar(malo))
        }
    }

    @Test fun limiteDe500Caracteres() {
        val base = "https://ejemplo.com/"
        assertNull(UrlImagen.validar(base + "a".repeat(500 - base.length)))        // 500
        assertEquals(UrlImagen.MENSAJE_LARGA, UrlImagen.validar(base + "a".repeat(501 - base.length)))  // 501
    }

    @Test fun elMensajeEstaEnEspanolYDiceQueHacer() {
        assertTrue(UrlImagen.MENSAJE.contains("https://"))
        assertTrue(UrlImagen.MENSAJE_LARGA.contains("500"))
        assertNotNull(UrlImagen.validar("data:foo"))
    }

    @Test fun valorInicialDelCampoAlEditar() {
        assertEquals("https://ejemplo.com/a.jpg", UrlImagen.valorInicialDelCampo("https://ejemplo.com/a.jpg"))
        assertEquals("", UrlImagen.valorInicialDelCampo("/9j/4AAQSkZJRgABAQ" + "A".repeat(2000)))   // base64 antiguo
        assertEquals("", UrlImagen.valorInicialDelCampo("data:image/png;base64,AAAA"))
        assertEquals("", UrlImagen.valorInicialDelCampo(null))
        assertEquals("", UrlImagen.valorInicialDelCampo(""))
    }

    @Test fun fotoAntiguaSoloSiHayTextoQueNoEsEnlace() {
        assertTrue(UrlImagen.esFotoAntigua("/9j/4AAQSkZJRgABAQ"))
        assertFalse(UrlImagen.esFotoAntigua("https://ejemplo.com/a.jpg"))
        assertFalse(UrlImagen.esFotoAntigua(""))
        assertFalse(UrlImagen.esFotoAntigua("   "))
        assertFalse(UrlImagen.esFotoAntigua(null))
    }

    @Test fun elCampoInicialNuncaEsInvalido() {
        // Lo que se pone en el campo al editar siempre pasa la validación: un documento viejo no bloquea el guardado.
        for (g in listOf("https://ejemplo.com/a.jpg", "/9j/4AAQ", "data:image/png;base64,AAAA", "", "http://x/y")) {
            assertNull(g, UrlImagen.validar(UrlImagen.valorInicialDelCampo(g)))
        }
    }
}
