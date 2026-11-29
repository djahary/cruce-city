package com.cruceelmilagro.app.data.baja

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BajaLogicaTest {
    @Test fun lasFasesVanEnElOrdenDelContrato_elPerfilAlFinal_laMarcaPrimero() {
        val f = PlanDeBaja.fases
        assertEquals(10, f.size)
        assertEquals(Fase.MARCA, f.first())
        assertEquals(Fase.LOTE_FINAL, f.last())
        assertEquals((1..10).toList(), f.map { it.numero })
        // `enBaja` antes de cualquier borrado ajeno; el lote final es la única «última»
        assertTrue(f.drop(1).all { PlanDeBaja.exigeMarca(it) })
        assertFalse(PlanDeBaja.exigeMarca(Fase.MARCA))
        assertEquals(listOf(Fase.LOTE_FINAL), f.filter { it.esUltima })
    }

    @Test fun siguienteSaltaLoHechoYTerminaEnNulo() {
        assertEquals(Fase.MARCA, PlanDeBaja.siguiente(emptySet()))
        assertEquals(Fase.TIENDA, PlanDeBaja.siguiente(setOf(Fase.MARCA)))
        assertEquals(Fase.LOTE_FINAL, PlanDeBaja.siguiente(PlanDeBaja.fases.toSet() - Fase.LOTE_FINAL))
        assertNull(PlanDeBaja.siguiente(PlanDeBaja.fases.toSet()))
    }

    @Test fun reanudarTrasCortarEnCadaFase_siempreContinuaEnLaSiguientePendiente() {
        for (corte in PlanDeBaja.fases.indices) {
            val hechas = PlanDeBaja.fases.take(corte).toSet()
            assertEquals(PlanDeBaja.fases[corte], PlanDeBaja.siguiente(hechas))
        }
    }

    @Test fun alReabrirConLaMarcaPuestaSeEmpiezaPorLaFase2() {
        assertEquals(Fase.MARCA, PlanDeBaja.siguiente(PlanDeBaja.faseInicial(tieneMarca = false)))
        assertEquals(Fase.TIENDA, PlanDeBaja.siguiente(PlanDeBaja.faseInicial(tieneMarca = true)))
    }

    @Test fun troceadoEnLotesDe400() {
        fun partes(n: Int) = PlanDeBaja.troceado((1..n).toList()).map { it.size }
        assertEquals(emptyList<Int>(), partes(0))
        assertEquals(listOf(1), partes(1))
        assertEquals(listOf(399), partes(399))
        assertEquals(listOf(400), partes(400))
        assertEquals(listOf(400, 1), partes(401))
        assertEquals(listOf(400, 400, 400), partes(1200))
    }

    @Test fun troceadoConservaElOrden_hijosAntesQueElPadre() {
        val rutas = listOf("a/imagenes/mini", "a/imagenes/1", "a", "b/imagenes/mini", "b")
        val lotes = PlanDeBaja.troceado(rutas, 2)
        assertEquals(rutas, lotes.flatten())
        assertEquals(listOf(2, 2, 1), lotes.map { it.size })
    }

    @Test(expected = IllegalArgumentException::class) fun troceadoPideUnTamanoPositivo() {
        PlanDeBaja.troceado(listOf(1), 0)
    }

    @Test fun erroresAMensajes() {
        assertEquals(ErrorBaja.SIN_RED, ErrorBaja.desdeCodigo("UNAVAILABLE"))
        assertEquals(ErrorBaja.SIN_RED, ErrorBaja.desdeCodigo("deadline_exceeded"))
        assertEquals(ErrorBaja.CUOTA, ErrorBaja.desdeCodigo("RESOURCE_EXHAUSTED"))
        assertEquals(ErrorBaja.SESION_ANTIGUA, ErrorBaja.desdeCodigo("ERROR_REQUIRES_RECENT_LOGIN"))
        assertEquals(ErrorBaja.SIN_PERMISO, ErrorBaja.desdeCodigo("PERMISSION_DENIED"))
        assertEquals(ErrorBaja.OTRO, ErrorBaja.desdeCodigo("ALGO_RARO"))
        assertEquals(ErrorBaja.OTRO, ErrorBaja.desdeCodigo(null))
        assertFalse(ErrorBaja.SUSPENDIDA.sePuedeReintentar)
        assertTrue(ErrorBaja.CUOTA.sePuedeReintentar)
    }

    @Test fun progresoCreceConLasFases_yNuncaMarca100HastaTerminar() {
        assertEquals(0, EstadoBaja.NoIniciada.porcentaje())
        assertEquals(0, EstadoBaja.EnCurso(Fase.MARCA, 0, 0).porcentaje())
        val medio = EstadoBaja.EnCurso(Fase.CONTENIDO, 5, 10).porcentaje()
        val antes = EstadoBaja.EnCurso(Fase.TIENDA, 0, 10).porcentaje()
        assertTrue(medio > antes)
        assertTrue(EstadoBaja.EnCurso(Fase.LOTE_FINAL, 1, 1).porcentaje() < 100)
        assertEquals(100, EstadoBaja.Terminada.porcentaje())
        assertEquals(0, EstadoBaja.Fallida(ErrorBaja.SIN_RED, Fase.TIENDA).porcentaje())
        // `hechos` fuera de rango no rompe la barra
        assertTrue(EstadoBaja.EnCurso(Fase.TIENDA, 99, 10).porcentaje() in 0..99)
    }

    @Test fun reingresoReciente_hasta10Minutos() {
        val ahora = 1_000_000_000L
        assertTrue(ReingresoReciente.esReciente(ahora - 9 * 60_000, ahora))
        assertTrue(ReingresoReciente.esReciente(ahora - 10 * 60_000, ahora))
        assertFalse(ReingresoReciente.esReciente(ahora - 10 * 60_000 - 1, ahora))
        assertFalse(ReingresoReciente.esReciente(null, ahora))
        // un reloj del teléfono atrasado respecto de `auth_time` no cuenta como reciente
        assertFalse(ReingresoReciente.esReciente(ahora + 1, ahora))
    }
}
