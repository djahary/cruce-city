package com.cruceelmilagro.app.data.imagenes

import com.cruceelmilagro.app.data.imagenes.PlanImagenes.Resultado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanImagenesTest {
    private fun ok(r: Resultado) = r as Resultado.Ok
    private val mini = "m".repeat(9_000)
    private val grande = "g".repeat(120_000)

    @Test fun usuarioConAvatarYPerfil() {
        val p = ok(PlanImagenes.usuario("a".repeat(5_000), "p".repeat(80_000)))
        assertEquals(setOf("avatar", "perfil"), p.subdocumentos.keys)
        val v = VersionImagen.de("a".repeat(5_000), "p".repeat(80_000))
        assertEquals(mapOf("fotoVersion" to v), p.principal)
        assertEquals(v, p.subdocumentos["avatar"]!!["version"]); assertEquals(v, p.subdocumentos["perfil"]!!["version"])
        assertEquals(emptyList<String>(), p.borrar)
    }

    @Test fun usuarioSoloConAvatarBorraElPerfilAnterior() {
        val p = ok(PlanImagenes.usuario("a".repeat(5_000), null))
        assertEquals(setOf("avatar"), p.subdocumentos.keys)
        assertEquals(VersionImagen.de("a".repeat(5_000)), p.version)
        assertEquals(listOf("perfil"), p.borrar)
    }

    @Test fun losTopesDeAvatarYPerfil_40000y300000() {
        assertTrue(PlanImagenes.usuario("a".repeat(40_000), "p".repeat(300_000)) is Resultado.Ok)
        assertEquals("avatar", (PlanImagenes.usuario("a".repeat(40_001), null) as Resultado.ExcedeTope).que)
        assertEquals("perfil", (PlanImagenes.usuario("a", "p".repeat(300_001)) as Resultado.ExcedeTope).que)
        assertTrue(PlanImagenes.usuario("", null) is Resultado.SinImagen)
    }

    @Test fun portadaYChoferTienenSuPropiaVersionSobreSuData() {
        val p = ok(PlanImagenes.unica("portada", "portadaVersion", grande))
        assertEquals(mapOf("portadaVersion" to VersionImagen.de(grande)), p.principal)
        assertEquals(setOf("portada"), p.subdocumentos.keys)
        assertTrue(ok(PlanImagenes.unica("chofer", "choferVersion", grande)).principal.containsKey("choferVersion"))
        assertTrue(PlanImagenes.unica("portada", "portadaVersion", "x".repeat(300_001)) is Resultado.ExcedeTope)
    }

    @Test fun productoConTresFotos() {
        val c = listOf("1".repeat(1000), "2".repeat(2000), "3".repeat(3000))
        val p = ok(PlanImagenes.documento(mini, c, Imagenes.MAX_PRODUCTO))
        assertEquals(setOf("mini", "1", "2", "3"), p.subdocumentos.keys)
        val v = VersionImagen.de(listOf(mini) + c)
        assertEquals(mapOf("imagenesVersion" to v, "numImagenes" to 3), p.principal)
        assertTrue(p.subdocumentos.values.all { it["version"] == v })
        assertEquals(c[1], p.subdocumentos["2"]!!["data"])
    }

    @Test fun alBajarDeTresAUnaFotoSeBorranLasQueSobran() {
        val p = ok(PlanImagenes.documento(mini, listOf(grande), 3, anteriores = 3))
        assertEquals(listOf("2", "3"), p.borrar)
        assertEquals(1, p.principal["numImagenes"])
        // si antes había menos, no se borra lo que no existe
        assertEquals(emptyList<String>(), ok(PlanImagenes.documento(mini, listOf(grande), 3, anteriores = 1)).borrar)
    }

    @Test fun laMiniaturaAdmiteHasta60000Caracteres() {
        assertTrue(PlanImagenes.documento("m".repeat(60_000), listOf(grande), 3) is Resultado.Ok)
    }

    @Test fun nadaSeEscribeSiAlgoNoEntra() {
        assertEquals("mini", (PlanImagenes.documento("m".repeat(60_001), listOf(grande), 3) as Resultado.ExcedeTope).que)
        assertEquals("imagen 2", (PlanImagenes.documento(mini, listOf(grande, "x".repeat(300_001)), 3) as Resultado.ExcedeTope).que)
        assertTrue(PlanImagenes.documento(mini, listOf(grande, grande, grande, grande), 3) is Resultado.ExcedeTope)
        assertTrue(PlanImagenes.documento(mini, listOf(grande, grande), Imagenes.MAX_NOTICIA) is Resultado.ExcedeTope)
        assertTrue(PlanImagenes.documento("", listOf(grande), 3) is Resultado.ExcedeTope)
        assertTrue(PlanImagenes.documento("", emptyList(), 3) is Resultado.SinImagen)
    }

    @Test fun quitarLaImagenQuitaLaVersionYBorraLosSubdocumentos() {
        val p = PlanImagenes.quitar(listOf("mini", "1", "2"))
        assertTrue(p.principal.containsKey("imagenesVersion")); assertNull(p.principal["imagenesVersion"])
        assertEquals(0, p.principal["numImagenes"])
        assertEquals(listOf("mini", "1", "2"), p.borrar)
        assertEquals(emptyMap<String, Map<String, String>>(), p.subdocumentos)
        assertNull(PlanImagenes.quitar(listOf("avatar"), "fotoVersion").principal["fotoVersion"])
    }

    /** Decisión 0027, punto 6: el principal que sale de un plan nunca lleva el documento entero, solo campos de imagen (para `update`/`merge`). */
    @Test fun elPrincipalDeUnPlanSoloTocaCamposDeImagen_nuncaElDocumentoEntero() {
        val planes = listOf(
            ok(PlanImagenes.usuario("a", "p")), ok(PlanImagenes.usuario("a", null)), ok(PlanImagenes.unica("chofer", "choferVersion", "x")),
            ok(PlanImagenes.documento(mini, listOf(grande), 3)), ok(PlanImagenes.documento(mini, emptyList(), 3)),
            PlanImagenes.quitar(listOf("mini")), PlanImagenes.quitar(listOf("avatar"), "fotoVersion")
        )
        for (p in planes) assertTrue("campos no permitidos: ${p.principal.keys}", PlanImagenes.CAMPOS_PRINCIPAL.containsAll(p.principal.keys))
        // y ningún subdocumento lleva más que version y data
        planes.flatMap { it.subdocumentos.values }.forEach { assertEquals(setOf("version", "data"), it.keys) }
    }

    @Test fun lasMiniaturasYLasCompletasLlevanLaMismaVersionQueElPrincipal() {
        val p = ok(PlanImagenes.documento(mini, listOf(grande, grande), 3))
        assertEquals(p.principal["imagenesVersion"], p.version)
        assertTrue(p.subdocumentos.values.all { it["version"] == p.version })
    }
}
