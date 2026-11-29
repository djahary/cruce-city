package com.cruceelmilagro.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Topes de tamaño de la spec 021. Seguridad los compara con `firestore.rules` en su prueba de contrato. */
class TopesImagenTest {
    @Test fun topeDeImagenEs300000Caracteres() {
        assertEquals(300_000, ImageHelper.MAX_BASE64_CHARS)
    }

    @Test fun topeDeAdjuntoEs600KiBCrudos() {
        assertEquals(600 * 1024, ImageHelper.MAX_ADJUNTO_BYTES)
    }

    @Test fun losCaracteresDelAdjuntoSonSuBase64SinSaltosDeLinea() {
        // base64 = 4 caracteres por cada 3 bytes (con relleno), sin saltos de línea (NO_WRAP)
        val esperado = ((ImageHelper.MAX_ADJUNTO_BYTES + 2) / 3) * 4
        assertEquals(esperado, ImageHelper.MAX_ADJUNTO_CHARS)
        assertEquals(819_200, ImageHelper.MAX_ADJUNTO_CHARS)
    }

    @Test fun unAdjuntoDeTopeCabeEnUnDocumentoDeUnMiB() {
        // Deja margen para el resto de los campos del mensaje
        assertTrue(ImageHelper.MAX_ADJUNTO_CHARS < 1_048_576 - 100_000)
    }

    @Test fun tresImagenesCabenEnUnDocumento() {
        assertTrue(3 * ImageHelper.MAX_BASE64_CHARS < 1_048_576)
    }

    @Test fun topeDeCapturaDeReporteEs200000YLaConstanciaSigueEn300000() {
        // Spec 025 (decisión 0018 §2): Seguridad lo compara con `firestore.rules`
        assertEquals(200_000, ImageHelper.MAX_CAPTURA_REPORTE_CHARS)
        assertEquals(300_000, ImageHelper.MAX_BASE64_CHARS)
        assertTrue(ImageHelper.MAX_CAPTURA_REPORTE_CHARS < ImageHelper.MAX_BASE64_CHARS)
    }
}
