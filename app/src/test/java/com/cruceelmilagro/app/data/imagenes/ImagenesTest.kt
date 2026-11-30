package com.cruceelmilagro.app.data.imagenes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagenesTest {

    /** Los 3 casos de `vectores-version.json` (Admin web): la misma versión que calculan los paneles. */
    @Test fun laVersionCoincideConLosVectoresCompartidos() {
        val json = javaClass.classLoader!!.getResourceAsStream("vectores-version.json")!!.bufferedReader(Charsets.UTF_8).readText()
        val unidas = Regex("\"cadenaUnida\"\\s*:\\s*\"([^\"]*)\"").findAll(json).map { it.groupValues[1] }.toList()
        val versiones = Regex("\"version\"\\s*:\\s*\"([0-9a-f]{16})\"").findAll(json).map { it.groupValues[1] }.toList()
        assertEquals(3, unidas.size)
        assertEquals(unidas.size, versiones.size)
        unidas.indices.forEach { assertEquals("caso ${it + 1}", versiones[it], VersionImagen.de(unidas[it].split("|"))) }
    }

    @Test fun elOrdenYElSeparadorImportan() {
        assertNotEquals(VersionImagen.de("a", "b"), VersionImagen.de("b", "a"))
        assertNotEquals(VersionImagen.de("ab"), VersionImagen.de("a", "b"))   // «ab» ≠ «a|b»
        assertEquals(VersionImagen.de("a", "b"), VersionImagen.de("a|b"))
    }

    @Test fun laVersionSonDieciseisHexMinusculas() {
        val v = VersionImagen.de("hola")
        assertEquals(16, v.length)
        assertTrue(VersionImagen.esValida(v))
        assertFalse(VersionImagen.esValida(v.uppercase()))
        assertFalse(VersionImagen.esValida(v.take(15)))
        assertFalse(VersionImagen.esValida(v + "0"))
        assertFalse(VersionImagen.esValida(""))
        assertFalse(VersionImagen.esValida(null))
        assertFalse(VersionImagen.esValida("g".repeat(16)))
    }

    @Test fun elSha256DeHolaEsElConocido() {
        // SHA-256("hola") = b221d9dbb083a7f33428d7c2a3c3198ae925614d70210e28716ccaa7cd4ddb79
        assertEquals("b221d9dbb083a7f3", VersionImagen.de("hola"))
    }

    @Test fun laClaveDeCacheEsRutaMasVersion() {
        val i = ImagenRemota("users/ana/imagenes/avatar", "0123456789abcdef")
        assertEquals("users/ana/imagenes/avatar#0123456789abcdef", i.clave)
        assertNotEquals(i.clave, i.copy(version = "fedcba9876543210").clave)
        assertEquals(i, ImagenRemota("users/ana/imagenes/avatar", "0123456789abcdef"))
    }

    @Test fun sinVersionValidaNoHayImagen() {
        assertNull(Imagenes.avatar("ana", null))
        assertNull(Imagenes.avatar("ana", ""))
        assertNull(Imagenes.mini("productos", "p1", "MAYUSCULAS000000"))
        assertEquals("users/ana/imagenes/avatar", Imagenes.avatar("ana", "0123456789abcdef")!!.ruta)
        assertEquals("productos/p1/imagenes/mini", Imagenes.mini("productos", "p1", "0123456789abcdef")!!.ruta)
    }

    @Test fun lasCompletasSonExactamenteLasQueDiceNumImagenes() {
        val v = "0123456789abcdef"
        assertEquals(emptyList<ImagenRemota>(), Imagenes.completas("productos", "p1", v, 0, Imagenes.MAX_PRODUCTO))
        assertEquals(listOf("1"), Imagenes.completas("productos", "p1", v, 1, 3).map { it.ruta.substringAfterLast('/') })
        assertEquals(listOf("1", "2", "3"), Imagenes.completas("productos", "p1", v, 3, 3).map { it.ruta.substringAfterLast('/') })
        // acotado al máximo: nunca se pide un id que no puede existir
        assertEquals(3, Imagenes.completas("productos", "p1", v, 9, Imagenes.MAX_PRODUCTO).size)
        assertEquals(1, Imagenes.completas("noticias", "n1", v, 5, Imagenes.MAX_NOTICIA).size)
        assertEquals(0, Imagenes.completas("productos", "p1", v, -2, 3).size)
        // sin versión válida no hay nada que pedir
        assertEquals(0, Imagenes.completas("productos", "p1", null, 3, 3).size)
        assertTrue(Imagenes.completas("productos", "p1", v, 2, 3).all { it.version == v })
    }

    @Test fun losTopesSonLosDelContrato() {
        assertEquals(60_000, Imagenes.MINIATURA_MAX_CHARS)
        assertEquals(40_000, Imagenes.AVATAR_MAX_CHARS)
        assertEquals(300_000, Imagenes.COMPLETA_MAX_CHARS)
        assertEquals(3, Imagenes.MAX_PRODUCTO)
        assertEquals(3, Imagenes.MAX_PUBLICACION)
        assertEquals(1, Imagenes.MAX_NOTICIA)
    }
}
