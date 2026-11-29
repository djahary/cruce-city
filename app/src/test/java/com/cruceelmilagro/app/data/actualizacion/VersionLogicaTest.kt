package com.cruceelmilagro.app.data.actualizacion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionLogicaTest {
    private val sha = "a".repeat(64)

    private fun doc(vararg extra: Pair<String, Any?>): Map<String, Any?> = mapOf<String, Any?>(
        "versionCode" to 26112502L, "versionName" to "1.2", "apkUrl" to "https://ejemplo.pe/cruce.apk",
        "sha256" to sha, "minimaVersionCode" to 26112501L, "notas" to "Mejoras", "tamanoBytes" to 7_202_699L
    ) + extra

    @Test fun interpretaUnDocumentoValido() {
        val i = VersionLogica.interpretar(doc(), false)!!
        assertEquals(26112502L, i.versionCode); assertEquals("1.2", i.versionName); assertEquals(7_202_699L, i.tamanoBytes)
    }

    @Test fun normalizaElSha256YAceptaNumerosDeTipoDouble() {
        val i = VersionLogica.interpretar(doc("sha256" to sha.uppercase(), "versionCode" to 26112502.0), false)
        assertNotNull(i); assertEquals(sha, i!!.sha256); assertEquals(26112502L, i.versionCode)
    }

    @Test fun documentoMalFormadoNoOfreceNada() {
        assertNull(VersionLogica.interpretar(null, false))
        assertNull(VersionLogica.interpretar(emptyMap(), false))
        assertNull(VersionLogica.interpretar(doc("versionCode" to "26112502"), false))   // texto, no número
        assertNull(VersionLogica.interpretar(doc("versionCode" to 0L), false))
        assertNull(VersionLogica.interpretar(doc("sha256" to "xyz"), false))
        assertNull(VersionLogica.interpretar(doc("sha256" to "a".repeat(63)), false))
        assertNull(VersionLogica.interpretar(doc("apkUrl" to ""), false))
    }

    @Test fun soloHttpsSalvoEnDebug() {
        assertNull(VersionLogica.interpretar(doc("apkUrl" to "http://10.0.2.2:8000/cruce.apk"), false))
        assertNotNull(VersionLogica.interpretar(doc("apkUrl" to "http://10.0.2.2:8000/cruce.apk"), true))
        assertNull(VersionLogica.interpretar(doc("apkUrl" to "ftp://x.pe/a.apk"), true))
        assertNull(VersionLogica.interpretar(doc("apkUrl" to "javascript:alert(1)"), true))
    }

    @Test fun faltanOpcionalesNoRompe() {
        val i = VersionLogica.interpretar(mapOf("versionCode" to 5L, "apkUrl" to "https://x.pe/a.apk", "sha256" to sha), false)!!
        assertEquals("5", i.versionName); assertEquals(0L, i.minimaVersionCode); assertNull(i.tamanoBytes); assertEquals("", i.notas)
    }

    @Test fun ofertaOpcionalObligatoriaYNinguna() {
        val i = VersionLogica.interpretar(doc(), false)!!
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(i, 26112502L, 0))
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(i, 26112600L, 0))
        assertEquals(Oferta.OPCIONAL, VersionLogica.oferta(i, 26112501L, 0))   // instalada = mínima
        assertEquals(Oferta.OBLIGATORIA, VersionLogica.oferta(i, 26112500L, 0)) // instalada < mínima
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(null, 1, 0))
    }

    @Test fun aplazarSoloEsaVersion24Horas() {
        val i = VersionLogica.interpretar(doc(), false)!!
        val ahora = 1_000_000L
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(i, 26112501L, ahora, 26112502L, ahora + VersionLogica.APLAZAR_MS))
        assertEquals(Oferta.OPCIONAL, VersionLogica.oferta(i, 26112501L, ahora + VersionLogica.APLAZAR_MS + 1, 26112502L, ahora + VersionLogica.APLAZAR_MS))
        assertEquals(Oferta.OPCIONAL, VersionLogica.oferta(i, 26112501L, ahora, 26112400L, ahora + VersionLogica.APLAZAR_MS)) // otra versión aplazada
        // la obligatoria nunca se aplaza
        assertEquals(Oferta.OBLIGATORIA, VersionLogica.oferta(i, 1L, ahora, 26112502L, ahora + VersionLogica.APLAZAR_MS))
    }

    @Test fun comprobacionComoMuchoCada24Horas() {
        val h = 60L * 60 * 1000
        assertTrue(VersionLogica.tocaComprobar(0, 1000))
        assertFalse(VersionLogica.tocaComprobar(1000, 1000 + 23 * h))
        assertTrue(VersionLogica.tocaComprobar(1000, 1000 + 24 * h))
        assertTrue(VersionLogica.tocaComprobar(5000, 1000))   // reloj atrasado
    }

    @Test fun conObligatoriaGuardadaSeRelleeEnCadaAperturaSinEsperar24Horas() {
        val h = 60L * 60 * 1000
        // Sin obligatoria: sigue esperando 24 h
        assertFalse(VersionLogica.tocaComprobar(1000, 1000 + 5 * h, obligatoriaGuardada = false))
        // Con obligatoria: lee de nuevo a los pocos segundos...
        assertTrue(VersionLogica.tocaComprobar(1000, 1000 + VersionLogica.ENTRE_LECTURAS_OBLIGATORIA_MS, obligatoriaGuardada = true))
        assertTrue(VersionLogica.tocaComprobar(1000, 1000 + 5 * h, obligatoriaGuardada = true))
        // ...pero no en lecturas pegadas (apertura + onResume)
        assertFalse(VersionLogica.tocaComprobar(1000, 1000 + 2_000, obligatoriaGuardada = true))
        // Nunca leída o reloj atrasado: siempre
        assertTrue(VersionLogica.tocaComprobar(0, 1000, obligatoriaGuardada = true))
        assertTrue(VersionLogica.tocaComprobar(5000, 1000, obligatoriaGuardada = true))
    }

    @Test fun laObligatoriaDejaDeBloquearSiLaLecturaYaNoLoEs() {
        val instalada = 26112501L
        val obligatoria = VersionLogica.interpretar(doc("versionCode" to 26112502L, "minimaVersionCode" to 26112502L), false)
        assertEquals(Oferta.OBLIGATORIA, VersionLogica.oferta(obligatoria, instalada, 0))
        // El admin la baja a opcional
        val opcional = VersionLogica.interpretar(doc("versionCode" to 26112502L, "minimaVersionCode" to 26112501L), false)
        assertEquals(Oferta.OPCIONAL, VersionLogica.oferta(opcional, instalada, 0))
        // Documento ausente (null) o mal formado (sha roto, url http, sin versionCode): no bloquea ni ofrece
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(null, instalada, 0))
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(VersionLogica.interpretar(doc("sha256" to "xyz"), false), instalada, 0))
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(VersionLogica.interpretar(doc("apkUrl" to "http://x.pe/a.apk"), false), instalada, 0))
        assertEquals(Oferta.NINGUNA, VersionLogica.oferta(VersionLogica.interpretar(mapOf("minimaVersionCode" to 99L), false), instalada, 0))
    }

    @Test fun elAplazamientoNuncaSalvaALaObligatoria() {
        val i = VersionLogica.interpretar(doc("versionCode" to 26112502L, "minimaVersionCode" to 26112502L), false)
        assertEquals(Oferta.OBLIGATORIA, VersionLogica.oferta(i, 26112501L, 100, aplazadaVersion = 26112502L, aplazadaHastaMs = 10_000_000))
    }

    @Test fun avisoDeDatosMovilesSoloSinWifiYMasDe10Mb() {
        val mb = 1024L * 1024
        assertTrue(VersionLogica.avisarDatosMoviles(false, 11 * mb))
        assertFalse(VersionLogica.avisarDatosMoviles(false, 10 * mb))
        assertFalse(VersionLogica.avisarDatosMoviles(true, 200 * mb))
        assertFalse(VersionLogica.avisarDatosMoviles(false, null))
    }

    @Test fun formatosYEspacio() {
        assertEquals("6,9 MB", VersionLogica.formatoTamano(7_202_699L))
        assertEquals("7,4 GB", VersionLogica.formatoTamano(7_966_000_000L))
        assertEquals("7 MB", VersionLogica.formatoTamano(7L * 1024 * 1024))
        assertEquals("512 KB", VersionLogica.formatoTamano(512L * 1024))
        assertEquals(14_405_398L, VersionLogica.espacioNecesario(7_202_699L))
        assertEquals(0, VersionLogica.porcentaje(5, 0)); assertEquals(50, VersionLogica.porcentaje(50, 100)); assertEquals(100, VersionLogica.porcentaje(200, 100))
    }

    @Test fun mensajesDeInstalacionEnEspanol() {
        assertTrue(MensajesActualizacion.esCancelacion(3)); assertFalse(MensajesActualizacion.esCancelacion(2))
        assertEquals(MensajesActualizacion.CANCELADO_USUARIO, MensajesActualizacion.fallaInstalacion(3))
        assertEquals(MensajesActualizacion.BLOQUEADO, MensajesActualizacion.fallaInstalacion(2))
        assertEquals(MensajesActualizacion.ARCHIVO_DANADO, MensajesActualizacion.fallaInstalacion(4))
        assertEquals(MensajesActualizacion.FIRMA_DISTINTA, MensajesActualizacion.fallaInstalacion(7))
        assertTrue(MensajesActualizacion.fallaInstalacion(6).contains("espacio"))
        assertTrue(MensajesActualizacion.fallaInstalacion(1).contains("código 1"))
        assertTrue(MensajesActualizacion.sinEspacio(300_000_000L).contains("MB"))
        assertTrue(MensajesActualizacion.fallaDescarga(1006).contains("espacio"))
        assertEquals(MensajesActualizacion.DESCARGA_FALLIDA, MensajesActualizacion.fallaDescarga(1000))
    }
}
