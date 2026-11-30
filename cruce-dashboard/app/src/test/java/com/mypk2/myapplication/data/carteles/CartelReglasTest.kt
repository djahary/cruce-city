package com.mypk2.myapplication.data.carteles

import com.mypk2.myapplication.data.carteles.CartelReglas.Destino
import com.mypk2.myapplication.data.carteles.CartelReglas.Estado
import com.mypk2.myapplication.data.carteles.CartelReglas.Formulario
import com.mypk2.myapplication.data.carteles.CartelReglas.Rango
import com.mypk2.myapplication.data.membresia.Vigencia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Decisión 0034 · las reglas del panel del Cartel de Inicio (validación, estado según la fecha, máximo de 3 activos, destinos). */
class CartelReglasTest {
    private val DIA = CartelReglas.DIA_MS
    private fun dia(s: String) = Vigencia.medianocheLima(s)!!
    private fun f(
        titulo: String = "Conoce a Romeo", primero: String = "2026-12-01", ultimo: String = "2026-12-07",
        destino: String = "ninguno", imagen: Boolean = true,
    ) = Formulario(titulo, primero, ultimo, destino, imagen)

    // ---------- validación ----------
    @Test fun formularioValidoGuardaDesdeYHastaALaMedianocheDelDiaSiguienteAlUltimo() {
        val r = CartelReglas.validar(f())
        assertTrue(r.errores.isEmpty())
        val v = r.valor!!
        assertEquals(dia("2026-12-01"), v.desde)
        assertEquals(dia("2026-12-07") + DIA, v.hasta)
        assertTrue(v.hasta > v.desde)
    }

    @Test fun unSoloDiaTambienVale() {
        val v = CartelReglas.validar(f(primero = "2026-12-05", ultimo = "2026-12-05")).valor!!
        assertEquals(DIA, v.hasta - v.desde)
    }

    @Test fun tituloDe1Falla2PasaY80PasaY81Falla() {
        assertNotNull(CartelReglas.validar(f(titulo = "a")).errores["titulo"])
        assertNull(CartelReglas.validar(f(titulo = "ab")).errores["titulo"])
        assertNull(CartelReglas.validar(f(titulo = "a".repeat(80))).errores["titulo"])
        assertNotNull(CartelReglas.validar(f(titulo = "a".repeat(81))).errores["titulo"])
        assertNotNull(CartelReglas.validar(f(titulo = "   ")).errores["titulo"])
    }

    @Test fun elTituloSeGuardaSinEspaciosSobrantes() {
        assertEquals("Romeo", CartelReglas.validar(f(titulo = "  Romeo  ")).valor!!.titulo)
    }

    @Test fun elUltimoDiaNoPuedeSerAntesDelPrimero() {
        assertNotNull(CartelReglas.validar(f(primero = "2026-12-05", ultimo = "2026-12-04")).errores["ultimoDia"])
    }

    @Test fun fechasQueNoExistenFallan() {
        val r = CartelReglas.validar(f(primero = "", ultimo = "2026-02-31"))
        assertNotNull(r.errores["primerDia"]); assertNotNull(r.errores["ultimoDia"]); assertNull(r.valor)
    }

    @Test fun sinImagenFalla() {
        assertNotNull(CartelReglas.validar(f(imagen = false)).errores["imagen"])
    }

    // ---------- destinos ----------
    @Test fun laListaDeDestinosEsCerradaYEnElOrdenDeLaDecision() {
        assertEquals(listOf("ninguno", "tienda", "muro", "itaxi", "noticias", "obras", "directorio", "reclamos"), Destino.claves)
    }

    @Test fun cadaDestinoDeLaListaPasa() {
        for (clave in Destino.claves) assertNull(clave, CartelReglas.validar(f(destino = clave)).errores["destino"])
    }

    @Test fun soloSeEnvianLosValoresDeLaLista() {
        for (malo in listOf("perfil", "", "TIENDA", " tienda", "http://x.com", "1")) {
            val r = CartelReglas.validar(f(destino = malo))
            assertNotNull("«$malo» no es un destino", r.errores["destino"])
            assertNull(r.valor)
        }
        // lo que sale en `valor` siempre es una clave de la lista
        assertTrue(CartelReglas.validar(f(destino = "muro")).valor!!.destino in Destino.claves)
    }

    @Test fun unDestinoDesconocidoSeTrataComoNinguno() {
        assertEquals(Destino.NINGUNO, CartelReglas.destinoDe("perfil"))
        assertEquals(Destino.NINGUNO, CartelReglas.destinoDe(null))
        assertEquals(Destino.NINGUNO, CartelReglas.destinoDe(""))
        assertEquals(Destino.MURO, CartelReglas.destinoDe("muro"))
    }

    @Test fun losTextosDeLosBotonesSonLosDeLaDecision() {
        assertNull(Destino.NINGUNO.boton)
        assertEquals("Ir a la Tienda", Destino.TIENDA.boton)
        assertEquals("Ir al Muro Comunitario", Destino.MURO.boton)
        assertEquals("Pedir mototaxi", Destino.ITAXI.boton)
        assertEquals("Ver noticias", Destino.NOTICIAS.boton)
        assertEquals("Ver obras", Destino.OBRAS.boton)
        assertEquals("Ver el Directorio", Destino.DIRECTORIO.boton)
        assertEquals("Hacer un reclamo", Destino.RECLAMOS.boton)
    }

    // ---------- atajos ----------
    @Test fun atajosDesdeHoy() {
        val ahora = dia("2026-12-10") + 15 * 3_600_000L // 10 dic 15:00 (Lima)
        assertEquals("2026-12-10" to "2026-12-10", CartelReglas.atajo(1, ahora))
        assertEquals("2026-12-10" to "2026-12-12", CartelReglas.atajo(3, ahora))
        assertEquals("2026-12-10" to "2026-12-16", CartelReglas.atajo(7, ahora))
    }

    @Test fun unAtajoSiempreEsValidoYDuraLosDiasPedidos() {
        val ahora = dia("2026-12-10") + 3_600_000L
        for (n in listOf(1, 3, 7)) {
            val (a, b) = CartelReglas.atajo(n, ahora)
            val v = CartelReglas.validar(f(primero = a, ultimo = b)).valor!!
            assertEquals(n * DIA, v.hasta - v.desde)
        }
    }

    @Test fun elUltimoDiaMostradoVuelveAlDiaElegido() {
        val v = CartelReglas.validar(f(primero = "2026-12-01", ultimo = "2026-12-07")).valor!!
        assertEquals("2026-12-07", CartelReglas.ultimoDiaDe(v.hasta))
    }

    // ---------- estado ----------
    @Test fun estadoSegunLaFecha() {
        val d = dia("2026-12-05"); val h = dia("2026-12-08")
        assertEquals(Estado.PROGRAMADO, CartelReglas.estado(true, d, h, d - 1))
        assertEquals(Estado.SE_MUESTRA_HOY, CartelReglas.estado(true, d, h, d))          // desde incluido
        assertEquals(Estado.SE_MUESTRA_HOY, CartelReglas.estado(true, d, h, h - 1))
        assertEquals(Estado.TERMINADO, CartelReglas.estado(true, d, h, h))               // hasta excluido
        assertEquals(Estado.APAGADO, CartelReglas.estado(false, d, h, d + 1))
        assertEquals(Estado.APAGADO, CartelReglas.estado(false, d, h, h + 1))            // apagado manda aunque haya terminado
    }

    @Test fun losTextosDelEstado() {
        assertEquals("Se muestra hoy", Estado.SE_MUESTRA_HOY.texto)
        assertEquals("Programado", Estado.PROGRAMADO.texto)
        assertEquals("Terminado", Estado.TERMINADO.texto)
        assertEquals("Apagado", Estado.APAGADO.texto)
    }

    // ---------- máximo de 3 activos que se cruzan ----------
    private fun r(id: String, d: String, h: String, activo: Boolean = true) = Rango(id, activo, dia(d), dia(h) + DIA)
    private val ahora = dia("2026-12-01")

    @Test fun conTresActivosQueSeCruzanElCuartoNoEntra() {
        val otros = listOf(r("a", "2026-12-01", "2026-12-10"), r("b", "2026-12-02", "2026-12-09"), r("c", "2026-12-03", "2026-12-08"))
        assertTrue(CartelReglas.excedeMaximo(r("nuevo", "2026-12-04", "2026-12-06"), otros, ahora))
    }

    @Test fun conDosActivosElTerceroSiEntra() {
        val otros = listOf(r("a", "2026-12-01", "2026-12-10"), r("b", "2026-12-02", "2026-12-09"))
        assertFalse(CartelReglas.excedeMaximo(r("nuevo", "2026-12-04", "2026-12-06"), otros, ahora))
    }

    @Test fun losQueNoSeCruzanEnFechasNoCuentan() {
        val otros = listOf(r("a", "2026-12-01", "2026-12-03"), r("b", "2026-12-01", "2026-12-03"), r("c", "2026-12-01", "2026-12-03"))
        assertFalse("después de que ellos terminan", CartelReglas.excedeMaximo(r("nuevo", "2026-12-04", "2026-12-06"), otros, ahora))
    }

    @Test fun tresActivosEnMomentosDistintosNoSonTresALaVez() {
        // a y b se cruzan con el nuevo, pero c solo empieza cuando a ya terminó: nunca hay 3 a la vez entre los otros
        val otros = listOf(r("a", "2026-12-01", "2026-12-04"), r("b", "2026-12-03", "2026-12-08"), r("c", "2026-12-05", "2026-12-09"))
        assertFalse(CartelReglas.excedeMaximo(r("nuevo", "2026-12-01", "2026-12-09"), otros, ahora))
    }

    @Test fun losApagadosNoCuentan() {
        val otros = listOf(r("a", "2026-12-01", "2026-12-10"), r("b", "2026-12-01", "2026-12-10"), r("c", "2026-12-01", "2026-12-10", activo = false))
        assertFalse(CartelReglas.excedeMaximo(r("nuevo", "2026-12-02", "2026-12-05"), otros, ahora))
    }

    @Test fun elNuevoApagadoSiempreSePuedeGuardar() {
        val otros = listOf(r("a", "2026-12-01", "2026-12-10"), r("b", "2026-12-01", "2026-12-10"), r("c", "2026-12-01", "2026-12-10"))
        assertFalse(CartelReglas.excedeMaximo(r("nuevo", "2026-12-02", "2026-12-05", activo = false), otros, ahora))
    }

    @Test fun editarUnoNoSeCuentaASiMismo() {
        val otros = listOf(r("a", "2026-12-01", "2026-12-10"), r("b", "2026-12-01", "2026-12-10"), r("c", "2026-12-01", "2026-12-10"))
        assertFalse(CartelReglas.excedeMaximo(r("a", "2026-12-02", "2026-12-05"), otros.filter { it.id != "a" }, ahora))
        assertFalse("aunque la lista lo traiga, el mismo id no cuenta", CartelReglas.excedeMaximo(r("a", "2026-12-02", "2026-12-05"), otros, ahora))
    }

    @Test fun loQueYaPasoNoCuentaParaElMaximo() {
        // los otros 3 terminaron antes de ahora; el candidato (que viene de hace tiempo) no choca con nadie hacia adelante
        val otros = listOf(r("a", "2026-11-01", "2026-11-10"), r("b", "2026-11-01", "2026-11-10"), r("c", "2026-11-01", "2026-11-10"))
        assertFalse(CartelReglas.excedeMaximo(r("nuevo", "2026-11-05", "2026-12-20"), otros, ahora))
    }

    @Test fun elFinDeUnoYElInicioDeOtroNoSeCruzan() {
        val otros = listOf(r("a", "2026-12-01", "2026-12-03"), r("b", "2026-12-01", "2026-12-03"), r("c", "2026-12-01", "2026-12-03"))
        // el nuevo empieza justo a la medianoche en que ellos terminan
        assertFalse(CartelReglas.excedeMaximo(r("nuevo", "2026-12-04", "2026-12-05"), otros, ahora))
    }
}
