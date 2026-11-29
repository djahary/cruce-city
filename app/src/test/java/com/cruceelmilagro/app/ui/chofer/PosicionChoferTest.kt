package com.cruceelmilagro.app.ui.chofer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Nota: `PosicionChofer.clasificar` con `FirebaseFirestoreException.Code` NO se prueba en JVM (el enum necesita Android al
 * inicializarse); se verifica en emulador. Aquí se prueba el plan de escritura y los campos.
 */
class PosicionChoferTest {

    private val pausa = PlanEscrituraPosicion.PAUSA_TRAS_FALLO_MS

    @Test fun otrasExcepcionesSeClasificanComoOtro() {
        assertEquals(FalloEscritura.OTRO, PosicionChofer.clasificar(RuntimeException("no existe")))
        assertEquals(FalloEscritura.OTRO, PosicionChofer.clasificar(null))
    }

    @Test fun losCamposSonLosMismosOchoDeSiempre() {
        val d = PosicionChofer.campos(123L, "u1", "Diego", "ABC-123", -5.1, -80.6, 999L)
        assertEquals(
            setOf("venceEl", "uid", "nombre", "placa", "latitude", "longitude", "online", "updatedAt"),
            d.keys
        )
        assertEquals(true, d["online"])
        assertEquals(999L, d["updatedAt"])
        assertEquals("u1", d["uid"])
    }

    @Test fun laPrimeraEscrituraDelArranqueEsSetYLasSiguientesUpdate() {
        val p = PlanEscrituraPosicion()
        assertEquals(ModoEscritura.SET, p.elegir(0))
        p.terminoSet(true, 10)
        assertEquals(ModoEscritura.UPDATE, p.elegir(5_000))
        assertEquals(ModoEscritura.UPDATE, p.elegir(10_000))
    }

    @Test fun mientrasElSetNoTermineNoSeMandaOtroNiUnUpdate() {
        val p = PlanEscrituraPosicion()
        assertEquals(ModoEscritura.SET, p.elegir(0))
        assertNull(p.elegir(3_000))   // el set sigue en vuelo (p. ej. sin red)
        p.terminoSet(true, 4_000)
        assertEquals(ModoEscritura.UPDATE, p.elegir(5_000))
    }

    @Test fun siElSetPrimeroFallaSePausaYLuegoVuelveAIntentarSet() {
        val p = PlanEscrituraPosicion()
        p.elegir(0)
        p.terminoSet(false, 100)
        assertNull(p.elegir(100 + pausa - 1))
        assertEquals(ModoEscritura.SET, p.elegir(100 + pausa))
    }

    @Test fun unUpdateQueNoExisteOSinPermisoPideUnSetDeRespaldo() {
        for (f in listOf(FalloEscritura.NO_EXISTE, FalloEscritura.SIN_PERMISO)) {
            val p = PlanEscrituraPosicion().also { it.elegir(0); it.terminoSet(true, 1) }
            assertEquals(ModoEscritura.UPDATE, p.elegir(5_000))
            assertTrue(p.fallaUpdate(f))
            // Un segundo update que también falle mientras el respaldo sigue en vuelo NO pide otro
            assertFalse(p.fallaUpdate(f))
            p.terminoRespaldo(true, 6_000)
            assertEquals(ModoEscritura.UPDATE, p.elegir(10_000))   // después del respaldo vuelve a update
        }
    }

    @Test fun unFalloDeRedNoSeRespalda() {
        val p = PlanEscrituraPosicion().also { it.elegir(0); it.terminoSet(true, 1) }
        assertFalse(p.fallaUpdate(FalloEscritura.OTRO))
        assertEquals(ModoEscritura.UPDATE, p.elegir(5_000))
    }

    @Test fun siElRespaldoTambienFallaSePausaParaNoMandarEscriturasRechazadas() {
        val p = PlanEscrituraPosicion().also { it.elegir(0); it.terminoSet(true, 1) }
        assertTrue(p.fallaUpdate(FalloEscritura.SIN_PERMISO))
        p.terminoRespaldo(false, 7_000)
        assertNull(p.elegir(7_000 + pausa - 1))
        assertEquals(ModoEscritura.UPDATE, p.elegir(7_000 + pausa))
    }

    @Test fun quienNoCreaElDocumentoEmpiezaConUpdate() {
        val p = PlanEscrituraPosicion(primeraEsSet = false)
        assertEquals(ModoEscritura.UPDATE, p.elegir(0))
        assertTrue(p.fallaUpdate(FalloEscritura.NO_EXISTE))
    }
}
