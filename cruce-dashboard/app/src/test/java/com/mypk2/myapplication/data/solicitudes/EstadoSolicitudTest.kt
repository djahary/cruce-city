package com.mypk2.myapplication.data.solicitudes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec 027 · con la decisión 0026 (punto 13) una solicitud aprobada ya no se borra: la lista y el conteo de «por aprobar» miran SOLO las
 * `Pendiente` (también `pendiente`, como las reglas), y no las `Aprobado`, `Rechazado` ni `Baja`.
 */
class EstadoSolicitudTest {
    @Test fun pendienteConCualquierMayuscula() {
        assertTrue(EstadoSolicitud.esPendiente("Pendiente"))
        assertTrue(EstadoSolicitud.esPendiente("pendiente"))
        assertTrue(EstadoSolicitud.esPendiente(" PENDIENTE "))
    }

    @Test fun lasResueltasNoSonPendientes() {
        for (e in listOf("Aprobado", "aprobado", "Rechazado", "Baja", "", "   ", "Pendiente de pago")) assertFalse(e, EstadoSolicitud.esPendiente(e))
        assertFalse(EstadoSolicitud.esPendiente(null))
    }

    @Test fun lasConstantesSonLasDelContrato() {
        assertEquals("Pendiente", EstadoSolicitud.PENDIENTE)
        assertEquals("Aprobado", EstadoSolicitud.APROBADO)
        assertEquals("Rechazado", EstadoSolicitud.RECHAZADO)
        assertEquals("Baja", EstadoSolicitud.BAJA)
    }

    @Test fun lasVariantesDeLaConsultaSonTodasPendientes() {
        assertEquals(listOf("Pendiente", "pendiente", "PENDIENTE"), EstadoSolicitud.VARIANTES_PENDIENTE)
        for (v in EstadoSolicitud.VARIANTES_PENDIENTE) assertTrue(v, EstadoSolicitud.esPendiente(v))
    }

    @Test fun soloPendientesDeUnaLista() {
        val lista = listOf("a" to "Pendiente", "b" to "Aprobado", "c" to "pendiente", "d" to "Baja", "e" to "Rechazado")
        assertEquals(listOf("a", "c"), EstadoSolicitud.soloPendientes(lista) { it.second }.map { it.first })
    }
}
