package com.mypk2.myapplication.data.usuarios

import org.junit.Assert.assertEquals
import org.junit.Test

/** Spec 028 · «Cuenta eliminada» solo cuando se puede afirmar: con la lista de vecinos COMPLETA y un `uid` sin perfil. */
class NombreDeCuentaTest {
    private val nombres = mapOf("u1" to "Dora Ramírez", "u2" to "", "u3" to "   ")

    @Test fun conPerfilSeMuestraElNombre() {
        assertEquals("Dora Ramírez", NombreDeCuenta.de("u1", nombres, listaCompleta = true))
        assertEquals("Dora Ramírez", NombreDeCuenta.de("u1", nombres, listaCompleta = false))
    }

    @Test fun conPerfilSinNombre() {
        assertEquals(NombreDeCuenta.SIN_NOMBRE, NombreDeCuenta.de("u2", nombres, true))
        assertEquals(NombreDeCuenta.SIN_NOMBRE, NombreDeCuenta.de("u3", nombres, true))
    }

    @Test fun sinPerfilConListaCompletaEsCuentaEliminada() {
        assertEquals("Cuenta eliminada", NombreDeCuenta.de("fantasma", nombres, listaCompleta = true))
    }

    @Test fun sinPerfilConListaParcialNoAfirmaNada() {
        assertEquals("Vecino", NombreDeCuenta.de("fantasma", nombres, listaCompleta = false))
    }

    @Test fun nuncaMuestraElUid() {
        for (uid in listOf("abcdefghijk123", "", null)) {
            for (completa in listOf(true, false)) {
                val t = NombreDeCuenta.de(uid, nombres, completa)
                assertEquals(false, uid != null && uid.isNotEmpty() && t.contains(uid))
            }
        }
    }
}
