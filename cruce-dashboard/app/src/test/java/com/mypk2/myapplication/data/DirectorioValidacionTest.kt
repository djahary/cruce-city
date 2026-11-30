package com.mypk2.myapplication.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Spec 018: la validación del Directorio (misma tabla que el panel web). */
class DirectorioValidacionTest {

    private fun nombre(v: String) = DirectorioValidacion.validarNombre(v, "el nombre")

    // ---------- Textos (cargo, calle, nombreApellido) ----------
    @Test fun textoValido() {
        assertNull(nombre("María Vargas"))
        assertNull(nombre("Teniente Gobernador"))
    }

    @Test fun textoEnLosLimites() {
        assertNull(nombre("Ab"))                 // 2: mínimo
        assertNull(nombre("a".repeat(80)))       // 80: máximo
        assertNotNull(nombre("a"))               // 1: corto
        assertNotNull(nombre("a".repeat(81)))    // 81: largo
    }

    @Test fun textoVacioOSoloEspacios() {
        assertEquals("Escribe el nombre.", nombre(""))
        assertEquals("Escribe el nombre.", nombre("     "))
    }

    @Test fun textoConEspaciosSobrantesSeNormaliza() {
        assertEquals("Ana", DirectorioValidacion.normalizarTexto("   Ana  "))
        assertNull(nombre("   Ana  "))                  // 3 letras tras quitar espacios
        assertNotNull(nombre("  a  "))                   // 1 letra tras quitar espacios
        assertNull(nombre(" " + "a".repeat(80) + " "))   // 80 + espacios de los extremos: válido
    }

    @Test fun mensajeUsaLaEtiqueta() {
        assertEquals("Escribe el cargo.", DirectorioValidacion.validarNombre("", "el cargo"))
        assertEquals("Escribe la calle.", DirectorioValidacion.validarNombre("", "la calle"))
    }

    // ---------- Celular ----------
    @Test fun celularValido() {
        assertNull(DirectorioValidacion.validarCelular("987654321"))
        assertNull(DirectorioValidacion.validarCelular("912345678"))
    }

    @Test fun celularConEspaciosYGuionesSeNormaliza() {
        assertEquals("987654321", DirectorioValidacion.normalizarTelefono(" 987 654-321 "))
        assertNull(DirectorioValidacion.validarCelular("987 654 321"))
        assertNull(DirectorioValidacion.validarCelular("987-654-321"))
    }

    @Test fun celularVacio() {
        assertEquals("Escribe el celular.", DirectorioValidacion.validarCelular(""))
        assertEquals("Escribe el celular.", DirectorioValidacion.validarCelular(" - "))
    }

    @Test fun celularDeOchoYDiezDigitos() {
        assertEquals("El celular tiene 9 números.", DirectorioValidacion.validarCelular("98765432"))
        assertEquals("El celular tiene 9 números.", DirectorioValidacion.validarCelular("9876543210"))
    }

    @Test fun celularQueNoEmpiezaPor9() {
        assertEquals("El celular empieza con 9.", DirectorioValidacion.validarCelular("887654321"))
        assertEquals("El celular empieza con 9.", DirectorioValidacion.validarCelular("087654321"))
    }

    @Test fun celularConLetras() {
        assertEquals("Usa solo números.", DirectorioValidacion.validarCelular("98765432a"))
        assertEquals("Usa solo números.", DirectorioValidacion.validarCelular("abcdefghi"))
        assertEquals("Usa solo números.", DirectorioValidacion.validarCelular("+51987654321"))
    }

    // ---------- Celular opcional de la autoridad (decisión 0033) ----------
    @Test fun celularOpcionalVacioSirve() {
        assertNull(DirectorioValidacion.validarCelularOpcional(""))
        assertNull(DirectorioValidacion.validarCelularOpcional("   "))
        assertNull(DirectorioValidacion.validarCelularOpcional(" - "))
    }

    @Test fun celularOpcionalSiSeEscribeValeLoMismoQueUnLider() {
        assertNull(DirectorioValidacion.validarCelularOpcional("987 654-321"))
        assertEquals("El celular tiene 9 números.", DirectorioValidacion.validarCelularOpcional("98765432"))
        assertEquals("El celular empieza con 9.", DirectorioValidacion.validarCelularOpcional("887654321"))
        assertEquals("Usa solo números.", DirectorioValidacion.validarCelularOpcional("98765432a"))
    }

    @Test fun datosDeAutoridadSinCelularNoLlevanElCampo() {
        assertEquals(mapOf("cargo" to "Alcalde", "nombreApellido" to "Rosa Díaz"), DirectorioValidacion.datosAutoridad(" Alcalde ", "Rosa Díaz ", ""))
        assertEquals(setOf("cargo", "nombreApellido"), DirectorioValidacion.datosAutoridad("Alcalde", "Rosa Díaz", "  - ").keys)
    }

    @Test fun datosDeAutoridadConCelularLoGuardanNormalizado() {
        assertEquals("987654321", DirectorioValidacion.datosAutoridad("Alcalde", "Rosa Díaz", "987 654-321")["celular"])
    }

    @Test fun telefonoCortoComo105YaNoEsValidoComoCelular() {
        // Decisión 0013: no hay teléfonos de emergencia; un número de 3 dígitos no es un celular.
        assertNotNull(DirectorioValidacion.validarCelular("105"))
        assertNotNull(DirectorioValidacion.validarCelular("116"))
    }
}
