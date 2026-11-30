package com.mypk2.myapplication.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Prompt 46 (adenda): la lista de choferes de iTaxi no puede llevar un `uid` repetido (clave de la LazyColumn). */
class ChoferesActivosTest {
    private fun c(uid: String, nombre: String = "Chofer", lat: Double? = null, lng: Double? = null) =
        ChoferActivo(uid, true, nombre, "ABC-123", lat, lng)

    @Test fun sinRepetidosQuedaIgual() {
        val l = listOf(c("a"), c("b"), c("c"))
        assertEquals(l, ChoferesActivos.unicos(l))
    }

    @Test fun conUidRepetidoQuedaUnoYElOrdenEsElDeLaPrimeraAparicion() {
        val r = ChoferesActivos.unicos(listOf(c("a", "A1"), c("b", "B"), c("a", "A2")))
        assertEquals(listOf("a", "b"), r.map { it.uid })
        assertEquals("A2", r.first { it.uid == "a" }.nombre) // empatan sin posición: gana el último
    }

    @Test fun ganaElQueTraePosicion() {
        val conPos = c("a", "con", -12.0, -77.0)
        assertEquals(conPos, ChoferesActivos.unicos(listOf(conPos, c("a", "sin"))).single())
        assertEquals(conPos, ChoferesActivos.unicos(listOf(c("a", "sin"), conPos)).single())
    }

    @Test fun listaVaciaYUnaSolaFila() {
        assertTrue(ChoferesActivos.unicos(emptyList()).isEmpty())
        assertEquals(1, ChoferesActivos.unicos(listOf(c("x"))).size)
    }

    @Test fun laPantallaDeITaxiNoUsaLosChoferesSinPasarPorUnicos() {
        val f = listOf("src/main/java/com/mypk2/myapplication/ui/screens/ITaxiScreen.kt", "app/src/main/java/com/mypk2/myapplication/ui/screens/ITaxiScreen.kt")
            .map(::File).firstOrNull { it.exists() } ?: return
        val t = f.readText()
        assertTrue("`choferes.addAll` debe pasar por ChoferesActivos.unicos", t.contains("choferes.addAll(ChoferesActivos.unicos("))
    }
}
