package com.cruceelmilagro.app.data.imagenes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Escaleras de compresión de la decisión 0032 (fotos más nítidas). */
class EscaleraCompresionTest {

    @Test fun losTopesSonLosDeLasReglas() {
        assertEquals(60_000, EscaleraCompresion.MINIATURA.tope)
        assertEquals(40_000, EscaleraCompresion.AVATAR.tope)
        assertEquals(300_000, EscaleraCompresion.COMPLETA.tope)
    }

    @Test fun cadaTipoEmpiezaConSuLadoYSuCalidadDeDiseno() {
        assertEquals(480 to 75, EscaleraCompresion.MINIATURA.intentos(4000).first())
        assertEquals(320 to 80, EscaleraCompresion.AVATAR.intentos(4000).first())
        assertEquals(1080 to 80, EscaleraCompresion.COMPLETA.intentos(4000).first())
    }

    @Test fun laCompletaBajaPrimeroLaCalidadYDespuesElLado() {
        val i = EscaleraCompresion.COMPLETA.intentos(4000)
        assertEquals(listOf(1080 to 80, 1080 to 70, 1080 to 60, 1080 to 50), i.take(4))
        assertEquals(960 to 80, i[4])
        assertEquals(800 to 80, i[8])
        // los tres escalones oficiales llegan hasta calidad 50
        assertTrue((1080 to 50) in i && (960 to 50) in i && (800 to 50) in i)
    }

    @Test fun nuncaAgrandaUnaFotoChica() {
        val i = EscaleraCompresion.COMPLETA.intentos(700)
        assertTrue(i.all { it.first <= 700 })
        assertEquals(700 to 80, i.first())
        // el escalón de 700 no se repite por cada lado mayor que el original
        assertEquals(1, i.map { it.first }.distinct().count { it == 700 })
        assertTrue(EscaleraCompresion.MINIATURA.intentos(100).all { it.first == 100 })
    }

    @Test fun losEscalonesNoSeRepitenYNuncaSeSubeLaCalidad() {
        for (e in listOf(EscaleraCompresion.MINIATURA, EscaleraCompresion.AVATAR, EscaleraCompresion.COMPLETA)) {
            val i = e.intentos(5000)
            assertEquals(i.size, i.distinct().size)
            assertTrue(i.zipWithNext().all { (a, b) -> b.first <= a.first })
        }
    }
}
