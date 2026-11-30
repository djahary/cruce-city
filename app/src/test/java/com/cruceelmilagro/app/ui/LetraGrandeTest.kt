package com.cruceelmilagro.app.ui

import com.cruceelmilagro.app.ui.components.LetraGrande
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Con letra grande las filas de dos columnas se apilan (0033, punto 2); a tamaño normal y al 130 % no cambia nada. */
class LetraGrandeTest {
    @Test fun aTamanoNormalYAl130PorCientoNoSeApila() {
        assertFalse(LetraGrande.pideApilar(1.0f))
        assertFalse(LetraGrande.pideApilar(1.15f))
        assertFalse(LetraGrande.pideApilar(1.3f))
    }

    @Test fun conLetraMuyGrandeSeApila() {
        assertTrue(LetraGrande.pideApilar(1.5f))
        assertTrue(LetraGrande.pideApilar(2.0f))
        assertTrue(LetraGrande.pideApilar(LetraGrande.ESCALA_PARA_APILAR))
    }
}
