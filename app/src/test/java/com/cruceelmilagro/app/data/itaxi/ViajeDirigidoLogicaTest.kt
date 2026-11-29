package com.cruceelmilagro.app.data.itaxi

import com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.Estado
import com.cruceelmilagro.app.data.model.Viaje
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViajeDirigidoLogicaTest {
    private val t0 = 1_000_000L

    @Test fun enLosPrimerosSegundosFaltan60() {
        assertEquals(Estado.Esperando(60), ViajeDirigidoLogica.estado(t0, t0))
        assertEquals(Estado.Esperando(60), ViajeDirigidoLogica.estado(t0, t0 + 1))
    }

    @Test fun lasCuentasRedondeanHaciaArribaYNuncaPasanDe60OBajanDe1() {
        assertEquals(Estado.Esperando(59), ViajeDirigidoLogica.estado(t0, t0 + 1_000))
        assertEquals(Estado.Esperando(30), ViajeDirigidoLogica.estado(t0, t0 + 30_000))
        assertEquals(Estado.Esperando(1), ViajeDirigidoLogica.estado(t0, t0 + 59_000))
        assertEquals(Estado.Esperando(1), ViajeDirigidoLogica.estado(t0, t0 + 59_999))
    }

    @Test fun alos60SegundosSePregunta() {
        assertEquals(Estado.Preguntar, ViajeDirigidoLogica.estado(t0, t0 + 60_000))
        assertEquals(Estado.Preguntar, ViajeDirigidoLogica.estado(t0, t0 + 3_600_000))   // al reabrir mucho después, se pregunta de inmediato
    }

    @Test fun conElRelojAtrasadoNuncaSeEsperaMasDe60() {
        assertEquals(Estado.Esperando(60), ViajeDirigidoLogica.estado(t0, t0 - 5_000))
    }

    @Test fun esperarMasReiniciaElContador() {
        val nuevoInicio = t0 + 70_000      // «Esperar más» guarda la hora de ahora como nuevo inicio
        assertEquals(Estado.Preguntar, ViajeDirigidoLogica.estado(t0, nuevoInicio))
        assertEquals(Estado.Esperando(60), ViajeDirigidoLogica.estado(nuevoInicio, nuevoInicio))
    }

    @Test fun soloSeEsperaSiEsDirigidoSinChoferYSolicitado() {
        assertTrue(ViajeDirigidoLogica.esperandoAlPreferido("diego", "", "Solicitado"))
        assertFalse(ViajeDirigidoLogica.esperandoAlPreferido("", "", "Solicitado"))          // abierto a todos
        assertFalse(ViajeDirigidoLogica.esperandoAlPreferido("diego", "diego", "Aceptado"))  // ya lo aceptó
        assertFalse(ViajeDirigidoLogica.esperandoAlPreferido("diego", "", "Cancelado"))
        assertFalse(ViajeDirigidoLogica.esperandoAlPreferido("diego", "", "ContraofertaChofer"))
    }

    @Test fun laCalificacionSeMuestraConTresOMasOpiniones() {
        assertNull(ViajeDirigidoLogica.promedioVisible(0, 0.0))
        assertNull(ViajeDirigidoLogica.promedioVisible(2, 10.0))
        assertEquals(4.0, ViajeDirigidoLogica.promedioVisible(3, 12.0)!!, 0.0001)
        assertEquals(4.5, ViajeDirigidoLogica.promedioVisible(10, 45.0)!!, 0.0001)
    }

    @Test fun conFotoSonLosMasCercanosHastaElTope() {
        assertEquals(setOf(0, 1, 2), ViajeDirigidoLogica.conFoto(listOf(10.0, 20.0, 30.0)))
        val muchos = (0 until 40).map { (40 - it).toDouble() }          // el último es el más cercano
        val conFoto = ViajeDirigidoLogica.conFoto(muchos)
        assertEquals(30, conFoto.size)
        assertTrue(39 in conFoto && 10 in conFoto && 9 !in conFoto)
        assertEquals(setOf(2), ViajeDirigidoLogica.conFoto(listOf(30.0, 20.0, 5.0), tope = 1))
        assertEquals(emptySet<Int>(), ViajeDirigidoLogica.conFoto(emptyList()))
    }

    // ───── Todo viaje nuevo es abierto por defecto (0025 §2) ─────
    @Test fun elViajeNuevoEsAbiertoPorDefecto() {
        assertEquals("", Viaje().choferPreferido)
        assertEquals("", Viaje(idViaje = "v", uidPasajero = "ana").choferPreferido)
        assertEquals("diego", Viaje(choferPreferido = "diego").choferPreferido)
        // un `copy` del chofer (aceptar, contraofertar) conserva el valor: el chofer no lo cambia
        assertEquals("diego", Viaje(choferPreferido = "diego").copy(uidChofer = "diego", estado = "Aceptado").choferPreferido)
    }
}
