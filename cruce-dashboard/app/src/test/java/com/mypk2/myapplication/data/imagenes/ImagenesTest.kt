package com.mypk2.myapplication.data.imagenes

import com.mypk2.myapplication.data.imagenes.ContratoImagenes.TIPOS
import com.mypk2.myapplication.data.imagenes.LecturaImagenes.Fuente
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Spec 022, bloque 1: las imágenes fuera del principal, con LOS MISMOS vectores que `cruce-dashboard/src/imagenes/imagenes.test.js` del
 * web y los 3 casos de `sdd/specs/022-miniaturas-y-salida-de-datos/vectores-version.json` (compartidos con Android y el panel web).
 */
class ImagenesTest {
    private val mini = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
    private val completa = "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAMCAgMCAgMDAwMEAwMEBQgFBQQEBQoHBwYIDAoMDAsKCwsNDhIQDQ4RDgsLEBYQERMUFRUVDA8XGBYUGBIUFRT/"
    private val dos = "UklGRiQAAABXRUJQVlA4IBgAAAAwAQCdASoBAAEAAUAmJaQAA3AA/vuUAAA="
    private val tres = "R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"
    private val avatar = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVR4nGNgAAIAAAUAAXpeqz8="
    private val perfil = "/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wgALCAABAAEBAREA/8QAFBABAAAAAAAAAAAAAAAAAAAAAP/aAAgBAQABPxA="

    // ---------- vectores compartidos ----------
    @Test fun versionDeLosTresVectoresCompartidos() {
        assertEquals("una imagen (mini y 1)", "8fbf04e77ccb0b53", VersionImagen.de(listOf(mini, completa)))
        assertEquals("tres imágenes (mini, 1, 2 y 3)", "9ffdea29e20ce0df", VersionImagen.de(listOf(mini, completa, dos, tres)))
        assertEquals("usuario con avatar y perfil", "20044ef745200ad5", VersionImagen.de(listOf(avatar, perfil)))
        assertEquals("$mini|$completa", VersionImagen.cadenaDeVersion(listOf(mini, completa)))
    }

    @Test fun elArchivoDeVectoresDelRepositorioCoincideConLosCasosIncrustados() {
        val f = File("../../sdd/specs/022-miniaturas-y-salida-de-datos/vectores-version.json")
        assumeTrue("no está vectores-version.json en este equipo; no verificado", f.exists())
        val json = f.readText()
        val versiones = Regex("\"version\": \"([0-9a-f]{16})\"").findAll(json).map { it.groupValues[1] }.toList()
        assertEquals(listOf("8fbf04e77ccb0b53", "9ffdea29e20ce0df", "20044ef745200ad5"), versiones)
        assertTrue(json.contains(mini) && json.contains(completa) && json.contains(dos) && json.contains(tres) && json.contains(avatar) && json.contains(perfil))
    }

    @Test fun versionSha256DeAbcEsElVectorDeLaNormaFips180() {
        assertEquals("ba7816bf8f01cfea", VersionImagen.de(listOf("abc")))
        assertEquals("a|b|c", VersionImagen.cadenaDeVersion(listOf("a", "b", "c")))
        assertEquals(VersionImagen.de(listOf("a", "b")), VersionImagen.de(listOf("a|b")))
    }

    @Test fun versionUtf8YElOrdenImportan() {
        assertTrue(VersionImagen.de(listOf("a", "b")) != VersionImagen.de(listOf("b", "a")))
        assertTrue(VersionImagen.de(listOf("á")) != VersionImagen.de(listOf("a")))
        assertTrue(ContratoImagenes.PATRON_VERSION.matches(VersionImagen.de(listOf("ñandú"))))
    }

    @Test fun versionDeDocumentoYDePerfilSiguenElOrdenDelContrato() {
        assertEquals(VersionImagen.de(listOf(mini, completa)), VersionImagen.deDocumento(mini, listOf(completa)))
        assertEquals(VersionImagen.de(listOf(mini)), VersionImagen.deDocumento(mini))
        assertEquals(VersionImagen.de(listOf("AV", "PE")), VersionImagen.dePerfil("AV", "PE"))
        assertEquals(VersionImagen.de(listOf("AV")), VersionImagen.dePerfil("AV"))
    }

    @Test fun esVersionValida16HexEnMinusculas() {
        assertTrue(VersionImagen.esVersionValida("0123456789abcdef"))
        for (mala in listOf("0123456789abcde", "0123456789abcdef0", "0123456789ABCDEF", "0123456789abcdeg", "", null)) assertFalse(mala.toString(), VersionImagen.esVersionValida(mala))
    }

    // ---------- contrato ----------
    @Test fun topesDelContrato60000LaMiniaturaY300000LaCompleta() {
        assertEquals(60_000, ContratoImagenes.TOPE_MINIATURA)
        assertEquals(300_000, ContratoImagenes.TOPE_COMPLETA)
        assertEquals(500, ContratoImagenes.TOPE_URL)
    }

    @Test fun tiposObrasEntraComoNoticiasProductosYPublicacionesAdmiten3() {
        assertEquals(1, TIPOS.getValue("obras").max)
        assertEquals("las obras guardan su URL en imageUrl", "imageUrl", TIPOS.getValue("obras").campoUrl)
        assertEquals(1, TIPOS.getValue("noticias").max)
        assertEquals(1, TIPOS.getValue("promociones").max)
        assertEquals(1, TIPOS.getValue("publicidad").max)
        assertEquals(3, TIPOS.getValue("productos").max)
        assertEquals(3, TIPOS.getValue("publicaciones").max)
        assertNull("el perfil no lo sube el panel", TIPOS["users"])
        assertEquals(6, TIPOS.size)
    }

    @Test fun idsDeMiniY1AlMaxUnTipoDesconocidoNinguno() {
        assertEquals(listOf("mini", "1"), ContratoImagenes.idsDe("noticias"))
        assertEquals(listOf("mini", "1", "2", "3"), ContratoImagenes.idsDe("productos"))
        assertEquals(emptyList<String>(), ContratoImagenes.idsDe("avatar"))
        assertFalse("avatar" in ContratoImagenes.idsDe("productos"))
        assertFalse("4" in ContratoImagenes.idsDe("productos"))
        assertFalse("2" in ContratoImagenes.idsDe("noticias"))
    }

    @Test fun esUrlRemotaHttpsSinEspaciosHasta500() {
        assertTrue(ContratoImagenes.esUrlRemota("https://ejemplo.com/a.jpg"))
        assertTrue(ContratoImagenes.esUrlRemota("https://" + "a".repeat(492)))
        for (mala in listOf("http://x.com/a.jpg", "data:image/jpeg;base64,AAAA", "https://x.com/a b.jpg", "https://" + "a".repeat(493), "", null)) {
            assertFalse(mala.toString().take(30), ContratoImagenes.esUrlRemota(mala))
        }
    }

    @Test fun quitarPrefijoYEsBase64() {
        assertEquals("AAAA", ContratoImagenes.quitarPrefijo("data:image/jpeg;base64,AAAA"))
        assertEquals("AAAA", ContratoImagenes.quitarPrefijo("DATA:IMAGE/PNG;BASE64,AAAA"))
        assertEquals("AAAA", ContratoImagenes.quitarPrefijo("AAAA"))
        assertEquals("", ContratoImagenes.quitarPrefijo(null))
        assertTrue(ContratoImagenes.esBase64("AAAA"))
        assertTrue(ContratoImagenes.esBase64("AA/+=="))
        for (mala in listOf("", "no es base64!", "<b>", null)) assertFalse(mala.toString(), ContratoImagenes.esBase64(mala))
    }

    // ---------- plan de escritura (publicar un anuncio) ----------
    @Test fun planMiniaturaYUnaCompletaConLaMismaVersionEnElPrincipalYEnCadaSubdocumento() {
        val p = PlanImagenes.planDeEscritura("publicidad", mini, listOf(completa))
        assertTrue(p.ok)
        assertEquals(1, p.numImagenes)
        assertTrue(ContratoImagenes.PATRON_VERSION.matches(p.imagenesVersion))
        assertEquals(listOf("mini", "1"), p.subdocumentos.map { it.id })
        for (s in p.subdocumentos) {
            assertEquals(setOf("data", "version"), s.campos().keys)
            assertEquals(p.imagenesVersion, s.version)
        }
        assertEquals(mini, p.subdocumentos[0].data)
        assertEquals(VersionImagen.de(listOf(mini, completa)), p.imagenesVersion)
        assertEquals("8fbf04e77ccb0b53", p.imagenesVersion)
        assertEquals(mapOf("imagenesVersion" to "8fbf04e77ccb0b53", "numImagenes" to 1), p.principal())
    }

    @Test fun planProductoConTresCompletasYSoloMiniatura() {
        val tresC = PlanImagenes.planDeEscritura("productos", mini, listOf(completa, dos, tres))
        assertTrue(tresC.ok)
        assertEquals(listOf("mini", "1", "2", "3"), tresC.subdocumentos.map { it.id })
        assertEquals(3, tresC.numImagenes)
        assertEquals("9ffdea29e20ce0df", tresC.imagenesVersion)
        val cero = PlanImagenes.planDeEscritura("productos", mini)
        assertTrue(cero.ok)
        assertEquals(0, cero.numImagenes)
        assertEquals(listOf("mini"), cero.subdocumentos.map { it.id })
    }

    @Test fun planTopes60000y60001Y300000y300001YMaximoPorTipo() {
        assertTrue(PlanImagenes.planDeEscritura("noticias", "A".repeat(60_000)).ok)
        assertFalse(PlanImagenes.planDeEscritura("noticias", "A".repeat(60_001)).ok)
        assertTrue(PlanImagenes.planDeEscritura("noticias", mini, listOf("A".repeat(300_000))).ok)
        assertFalse(PlanImagenes.planDeEscritura("noticias", mini, listOf("A".repeat(300_001))).ok)
        assertFalse("noticias admite 1", PlanImagenes.planDeEscritura("noticias", mini, listOf(completa, completa)).ok)
        assertFalse("productos admite 3", PlanImagenes.planDeEscritura("productos", mini, listOf(completa, completa, completa, completa)).ok)
    }

    @Test fun planEntradasMalasSeRechazanConMensajeEnEspanolYSinEscribirNada() {
        for ((m, c) in listOf("" to emptyList(), "no es base64!" to emptyList(), "data:image/jpeg;base64,AAAA" to emptyList(), mini to listOf("<b>"))) {
            val p = PlanImagenes.planDeEscritura("noticias", m, c)
            assertFalse(m.take(20), p.ok)
            assertTrue(p.errores[0].any { it.isLetter() })
            assertTrue(p.subdocumentos.isEmpty())
        }
        assertFalse(PlanImagenes.planDeEscritura("noticias", null).ok)
        assertFalse(PlanImagenes.planDeEscritura("perfiles", mini).ok)
    }

    @Test fun planElMismoContenidoDaLaMismaVersionYOtroContenidoOtra() {
        val a = PlanImagenes.planDeEscritura("noticias", mini, listOf(completa))
        val b = PlanImagenes.planDeEscritura("noticias", mini, listOf(completa))
        val c = PlanImagenes.planDeEscritura("noticias", mini, listOf(dos))
        assertEquals(a.imagenesVersion, b.imagenesVersion)
        assertTrue(a.imagenesVersion != c.imagenesVersion)
    }

    // ---------- borrar sin huérfanos ----------
    @Test fun idsABorrarMiniYLasCompletasQueTeniaElDocumento() {
        assertEquals(listOf("mini"), PlanImagenes.idsABorrar("noticias", 0))
        assertEquals(listOf("mini", "1"), PlanImagenes.idsABorrar("noticias", 1))
        assertEquals(listOf("mini", "1", "2"), PlanImagenes.idsABorrar("productos", 2))
        assertEquals(listOf("mini", "1", "2", "3"), PlanImagenes.idsABorrar("publicaciones", 3))
        assertEquals("un número que no cabe se limita al tipo", listOf("mini", "1"), PlanImagenes.idsABorrar("obras", 9))
        assertEquals(listOf("mini"), PlanImagenes.idsABorrar("noticias", -4))
        assertEquals(emptyList<String>(), PlanImagenes.idsABorrar("users", 2))
    }

    @Test fun camposViejosYCamposAQuitarAlGuardarUnDocumentoViejo() {
        assertEquals(emptyList<String>(), PlanImagenes.camposViejos("noticias", mapOf("imagenUrl" to "https://x.com/a.jpg")))
        assertEquals(listOf("imagenUrl"), PlanImagenes.camposViejos("noticias", mapOf("imagenUrl" to "data:image/jpeg;base64,AAAA")))
        assertEquals(listOf("imagenUrl"), PlanImagenes.camposViejos("publicaciones", mapOf("imagenUrl" to "AAAA")))
        assertEquals(listOf("imageUrl"), PlanImagenes.camposViejos("obras", mapOf("imageUrl" to "http://x.com/a.jpg")))
        assertEquals(listOf("imagen"), PlanImagenes.camposViejos("promociones", mapOf("imagen" to "AAAA")))
        assertEquals(listOf("imagenes"), PlanImagenes.camposViejos("productos", mapOf("imagenes" to listOf("AAAA"))))
        assertEquals(emptyList<String>(), PlanImagenes.camposViejos("noticias", mapOf("imagenUrl" to "")))
        assertEquals(emptyList<String>(), PlanImagenes.camposViejos("desconocido", mapOf("imagen" to "AAAA")))
        assertEquals(listOf("imagenesVersion", "numImagenes", "imagenUrl"), PlanImagenes.camposAQuitar("noticias", mapOf("imagenUrl" to "AAAA")))
        assertEquals(listOf("imagenesVersion", "numImagenes"), PlanImagenes.camposAQuitar("noticias", emptyMap()))
    }

    // ---------- lectura ----------
    @Test fun imagenDeTolerantePeroExigeLaFormaDelContrato() {
        assertEquals(LecturaImagenes.ImagenLeida("8fbf04e77ccb0b53", "AAAA"), LecturaImagenes.imagenDe(mapOf("version" to "8fbf04e77ccb0b53", "data" to "AAAA")))
        assertNull(LecturaImagenes.imagenDe(null))
        assertNull(LecturaImagenes.imagenDe(mapOf("version" to "corta", "data" to "AAAA")))
        assertNull(LecturaImagenes.imagenDe(mapOf("version" to "8fbf04e77ccb0b53", "data" to "")))
        assertNull(LecturaImagenes.imagenDe(mapOf("version" to "8fbf04e77ccb0b53", "data" to 5)))
    }

    @Test fun claveDeCacheRutaYImagenesDelPrincipal() {
        assertEquals("noticias/n1/imagenes/mini#8fbf04e77ccb0b53", LecturaImagenes.claveDeCache(LecturaImagenes.rutaDeImagen("noticias", "n1", "mini"), "8fbf04e77ccb0b53"))
        assertEquals(LecturaImagenes.ImagenesDelPrincipal("8fbf04e77ccb0b53", 1), LecturaImagenes.imagenesDelPrincipal(mapOf("imagenesVersion" to "8fbf04e77ccb0b53", "numImagenes" to 1L)))
        assertEquals(1, LecturaImagenes.imagenesDelPrincipal(mapOf("imagenesVersion" to "8fbf04e77ccb0b53", "numImagenes" to 1.0))!!.numImagenes)
        assertEquals(0, LecturaImagenes.imagenesDelPrincipal(mapOf("imagenesVersion" to "8fbf04e77ccb0b53", "numImagenes" to "x"))!!.numImagenes)
        assertEquals(0, LecturaImagenes.imagenesDelPrincipal(mapOf("imagenesVersion" to "8fbf04e77ccb0b53", "numImagenes" to -2L))!!.numImagenes)
        assertNull(LecturaImagenes.imagenesDelPrincipal(mapOf("imagenesVersion" to "mala")))
        assertNull(LecturaImagenes.imagenesDelPrincipal(null))
    }

    @Test fun fuenteDeLaSubidaMandaSobreLaUrlYLaUrlSobreNada() {
        val subida = mapOf("imagenesVersion" to "8fbf04e77ccb0b53", "numImagenes" to 1L, "imagenUrl" to "https://x.com/a.jpg")
        assertEquals(Fuente.MINIATURA, LecturaImagenes.fuenteDe(subida, "imagenUrl"))
        assertEquals(Fuente.URL, LecturaImagenes.fuenteDe(mapOf("imagenUrl" to "https://x.com/a.jpg"), "imagenUrl"))
        assertEquals(Fuente.NADA, LecturaImagenes.fuenteDe(mapOf("imagenUrl" to "data:image/png;base64,AAAA"), "imagenUrl"))
        assertEquals(Fuente.NADA, LecturaImagenes.fuenteDe(emptyMap(), "imagenUrl"))
        assertEquals(Fuente.NADA, LecturaImagenes.fuenteDe(mapOf("imagen" to "https://x.com/a.jpg"), null))
        assertEquals(Fuente.NADA, LecturaImagenes.fuenteDe(null, "imagenUrl"))
    }

    // ---------- paridad con las reglas (solo lectura; se omite visiblemente si el archivo no está) ----------
    @Test fun losTopesYElPatronDeVersionCoincidenConLasReglas() {
        val f = listOf("../../firestore.rules", "../../sdd/specs/026-registro-con-google/firestore.rules.candidata").map { File(it) }.firstOrNull { it.exists() }
        assumeTrue("no está firestore.rules en este equipo; no verificado", f != null)
        val reglas = f!!.readText()
        assumeTrue("estas reglas todavía no traen la 022 (paso A sin aplicar); no verificado", reglas.contains("imagenesVersion"))
        // decisión 0032: mini 60000 y avatar 40000; con las reglas de antes (15000) esta prueba se omite
        assumeTrue("estas reglas todavía son las de antes de la 0032; no verificado", reglas.contains("60000"))
        assertNotNull(Regex("60000").find(reglas))
        assertNotNull(Regex("300000").find(reglas))
        assertNotNull("patrón de versión de 16 hex", Regex("\\[0-9a-f\\]\\{16\\}").find(reglas))
    }
}
