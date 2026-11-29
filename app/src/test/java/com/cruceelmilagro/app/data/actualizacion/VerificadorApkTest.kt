package com.cruceelmilagro.app.data.actualizacion

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class VerificadorApkTest {
    @Test fun sha256DeTextosConocidos() {
        // Vectores estándar de SHA-256
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", VerificadorApk.sha256(ByteArrayInputStream(ByteArray(0))))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", VerificadorApk.sha256(ByteArrayInputStream("abc".toByteArray())))
    }

    @Test fun sha256DeUnArchivoGrandeEnBloques() {
        val datos = ByteArray(300_000) { (it % 251).toByte() }
        val esperado = java.security.MessageDigest.getInstance("SHA-256").digest(datos).joinToString("") { "%02x".format(it) }
        assertEquals(esperado, VerificadorApk.sha256(ByteArrayInputStream(datos)))
    }
}
