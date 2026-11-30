package com.cruceelmilagro.app.data.cartel

import com.cruceelmilagro.app.data.model.Cartel
import com.cruceelmilagro.app.data.model.CartelDestino
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Elección de los carteles de Inicio (0034): vigentes hoy, máximo 3, orden por `desde`, una vez al día por cartel. Reloj inyectado. */
class SeleccionCartelesTest {
    private val zona = ZoneId.of("America/Lima")
    private fun ms(y: Int, m: Int, d: Int, h: Int = 12) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, zona).toInstant().toEpochMilli()
    private val hoy = ms(2026, 11, 29)
    private val v = "0123456789abcdef"

    private fun cartel(id: String, desde: Long = ms(2026, 11, 28), hasta: Long = ms(2026, 12, 5), activo: Boolean = true, version: String = v) =
        Cartel(id = id, titulo = "Cartel $id", desde = desde, hasta = hasta, activo = activo, imagenVersion = version)

    private fun seleccion(ahora: Long = hoy) = SeleccionCarteles({ ahora }, zona)

    @Test fun soloSeMuestranLosActivosYVigentesHoy() {
        val lista = listOf(
            cartel("vigente"),
            cartel("apagado", activo = false),
            cartel("programado", desde = ms(2026, 12, 1), hasta = ms(2026, 12, 3)),
            cartel("terminado", desde = ms(2026, 11, 1), hasta = ms(2026, 11, 20))
        )
        assertEquals(listOf("vigente"), seleccion().elegir(lista, emptyMap()).map { it.id })
    }

    @Test fun losExtremosDeLaVigenciaEntran() {
        val a = cartel("a", desde = hoy, hasta = hoy + 1)
        val b = cartel("b", desde = hoy - 1, hasta = hoy)
        assertEquals(setOf("a", "b"), seleccion().elegir(listOf(a, b), emptyMap()).map { it.id }.toSet())
    }

    @Test fun comoMaximoTresOrdenadosPorDesde() {
        val lista = listOf(
            cartel("d", desde = ms(2026, 11, 27)), cartel("a", desde = ms(2026, 11, 20)),
            cartel("c", desde = ms(2026, 11, 25)), cartel("b", desde = ms(2026, 11, 22))
        )
        assertEquals(listOf("a", "b", "c"), seleccion().elegir(lista, emptyMap()).map { it.id })
    }

    @Test fun conLaMismaFechaDesdeElOrdenEsPorIdYNoCambia() {
        val d = ms(2026, 11, 28)
        val lista = listOf(cartel("z", desde = d), cartel("m", desde = d), cartel("a", desde = d))
        assertEquals(listOf("a", "m", "z"), seleccion().elegir(lista, emptyMap()).map { it.id })
    }

    @Test fun unaVezAlDiaPorCartel() {
        val s = seleccion()
        val lista = listOf(cartel("uno"), cartel("dos"))
        assertEquals(listOf("dos"), s.elegir(lista, mapOf("uno" to s.dia(hoy))).map { it.id })       // «uno» ya se vio hoy
        assertEquals(listOf("dos", "uno"), s.elegir(lista, mapOf("uno" to "2026-11-28")).map { it.id }) // se vio ayer: vuelve (a igual fecha, por id)
        assertTrue(s.elegir(lista, mapOf("uno" to s.dia(hoy), "dos" to s.dia(hoy))).isEmpty())
    }

    @Test fun alDiaSiguienteElCartelVuelveASalir() {
        val vistos = mapOf("uno" to "2026-11-29")
        val lista = listOf(cartel("uno"))
        assertTrue(seleccion(ms(2026, 11, 29, 23)).elegir(lista, vistos).isEmpty())
        assertEquals(listOf("uno"), seleccion(ms(2026, 11, 30, 0)).elegir(lista, vistos).map { it.id })
    }

    @Test fun elDiaSeCuentaEnLaZonaDelVecino() {
        // 2026-11-30 03:00 UTC = 2026-11-29 22:00 en Lima: sigue siendo el 29
        val s = SeleccionCarteles({ ms(2026, 11, 29, 22) }, zona)
        assertEquals("2026-11-29", s.dia())
    }

    @Test fun sinImagenOConVersionInvalidaNoSeMuestra() {
        val lista = listOf(cartel("sin", version = ""), cartel("mala", version = "xyz"), cartel("buena"))
        assertEquals(listOf("buena"), seleccion().elegir(lista, emptyMap()).map { it.id })
    }

    @Test fun elDestinoDesconocidoOAusenteEsNinguno() {
        assertEquals(CartelDestino.NINGUNO, CartelDestino.deValor(null))
        assertEquals(CartelDestino.NINGUNO, CartelDestino.deValor(""))
        assertEquals(CartelDestino.NINGUNO, CartelDestino.deValor("perfil"))
        assertEquals(CartelDestino.NINGUNO, CartelDestino.deValor("TIENDA "))   // mayúsculas: no es de la lista
    }

    @Test fun cadaDestinoDeLaListaSeMapeaYTieneSuTexto() {
        val esperado = mapOf(
            "tienda" to "Ir a la Tienda", "muro" to "Ir al Muro Comunitario", "itaxi" to "Pedir mototaxi", "noticias" to "Ver noticias",
            "obras" to "Ver obras", "directorio" to "Ver el Directorio", "reclamos" to "Hacer un reclamo"
        )
        for ((valor, texto) in esperado) {
            val d = CartelDestino.deValor(valor)
            assertEquals(valor, d.valor); assertEquals(texto, d.textoBoton); assertTrue(d.llevaAAlgunLado)
        }
        assertEquals(null, CartelDestino.NINGUNO.textoBoton)
        assertEquals(8, CartelDestino.values().size)
    }
}
