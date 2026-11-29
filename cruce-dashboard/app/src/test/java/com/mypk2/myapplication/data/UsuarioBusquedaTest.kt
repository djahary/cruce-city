package com.mypk2.myapplication.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spec 010: la búsqueda de Vecinos usa el perfil público (nombre) y `privado/datos` (celular y DNI). */
class UsuarioBusquedaTest {
    private val ana = Usuario("ana", "Ana Quispe", false, false, false, "", false, "")
    private val datos = DatosPrivados(dni = "11111111", telefono = "911111111")

    @Test fun porNombreSinMirarMayusculas() = assertTrue(UsuarioBusqueda.coincide(ana, datos, "quispe"))
    @Test fun porDni() = assertTrue(UsuarioBusqueda.coincide(ana, datos, "1111"))
    @Test fun porCelular() = assertTrue(UsuarioBusqueda.coincide(ana, datos, "9111"))
    @Test fun sinDatosPrivadosSoloBuscaPorNombre() {
        assertTrue(UsuarioBusqueda.coincide(ana, null, "ana"))
        assertFalse(UsuarioBusqueda.coincide(ana, null, "1111"))
    }
    @Test fun consultaVaciaMuestraATodos() {
        assertTrue(UsuarioBusqueda.coincide(ana, null, ""))
        assertTrue(UsuarioBusqueda.coincide(ana, datos, "   "))
    }
    @Test fun sinCoincidencia() = assertFalse(UsuarioBusqueda.coincide(ana, datos, "zzz"))
}
