package com.mypk2.myapplication.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Spec 018: el orden en pantalla (autoridades por cargo; líderes por calle y nombre). */
class DirectorioOrdenTest {

    @Test fun autoridadesPorCargoSinMirarMayusculasNiTildes() {
        val orden = DirectorioOrden.autoridades(
            listOf(
                Autoridad("1", "teniente Gobernador", "Rosa"),
                Autoridad("2", "Alcalde", "Luis"),
                Autoridad("3", "Árbitro de paz", "Ana"),
            )
        )
        assertEquals(listOf("2", "3", "1"), orden.map { it.id })
    }

    @Test fun lideresPorCalleYLuegoPorNombre() {
        val orden = DirectorioOrden.lideres(
            listOf(
                LiderCalle("1", "Jirón Lima", "Zoila", "912345678"),
                LiderCalle("2", "Avenida Principal", "Luis", "912345678"),
                LiderCalle("3", "Jirón Lima", "Ana", "912345678"),
            )
        )
        assertEquals(listOf("2", "3", "1"), orden.map { it.id })
    }

    @Test fun listaVaciaSigueVacia() {
        assertEquals(emptyList<Autoridad>(), DirectorioOrden.autoridades(emptyList()))
        assertEquals(emptyList<LiderCalle>(), DirectorioOrden.lideres(emptyList()))
    }
}
