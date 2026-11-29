package com.mypk2.myapplication.data.privado

import com.google.firebase.Timestamp
import com.mypk2.myapplication.data.privado.Direccion.DireccionSolicitud
import com.mypk2.myapplication.data.privado.Direccion.Fase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.URLDecoder

/**
 * Specs 027 (dirección) y 026 (teléfono y DNI), con LOS MISMOS vectores que `cruce-dashboard/src/privado/direccion.test.js` del web.
 * Contrato: `sdd/specs/027-direccion-en-solicitudes/spec.md` y `sdd/specs/026-registro-con-google/spec.md`.
 */
class DireccionCuentaTest {
    private val dir = DireccionSolicitud("Jr. Los Pinos 123, Mz B Lt 4", "Frente al parque", "", 0)

    private fun consulta(url: String): String = URLDecoder.decode(url.substringAfter("query="), "UTF-8")

    // ---------- 027: dirección ----------
    @Test fun laLocalidadDelMapaViveEnUnaConstanteYEsLaConfirmadaPorElDueno() {
        assertEquals("Pacasmayo, La Libertad, Perú", Direccion.SUFIJO_MAPA)
    }

    @Test fun limitesDelContratoDireccion10a150ReferenciaHasta100() {
        assertEquals(10, Direccion.DIRECCION_MIN)
        assertEquals(150, Direccion.DIRECCION_MAX)
        assertEquals(100, Direccion.REFERENCIA_MAX)
    }

    @Test fun leerLosCuatroCamposTolerantesYNullSiElDocumentoNoExiste() {
        assertNull(Direccion.leer(null))
        val d = Direccion.leer(mapOf("direccion" to "Jr. Los Pinos 123", "referencia" to "", "verificadaPor" to "admin1", "verificadaEn" to Timestamp(1_700_000_000L, 0)))
        assertEquals(DireccionSolicitud("Jr. Los Pinos 123", "", "admin1", 1_700_000_000_000L), d)
        assertEquals(DireccionSolicitud("", "", "", 0), Direccion.leer(emptyMap()))
        assertEquals("", Direccion.leer(mapOf("direccion" to 5, "referencia" to null))!!.direccion)
    }

    @Test fun direccionUtilAlMenos10CaracteresDeVerdad() {
        assertTrue(dir.util())
        assertFalse(dir.copy(direccion = "corta").util())
        assertFalse(dir.copy(direccion = "          ").util())
        assertTrue(dir.copy(direccion = "1234567890").util())
        assertFalse(dir.copy(direccion = "123456789").util())
    }

    @Test fun yaVerificadaNecesitaUidYFecha() {
        assertFalse(dir.yaVerificada())
        assertTrue(dir.copy(verificadaPor = "admin1", verificadaEn = 5).yaVerificada())
        assertFalse(dir.copy(verificadaPor = "admin1").yaVerificada())
    }

    @Test fun urlDeMapaBusquedaPorTextoConLaLocalidadSinCoordenadasBienCodificada() {
        val u = Direccion.urlDeMapa("Jr. Los Pinos 123, Mz B Lt 4")
        assertTrue(u.startsWith("https://www.google.com/maps/search/?api=1&query="))
        assertEquals("Jr. Los Pinos 123, Mz B Lt 4, ${Direccion.SUFIJO_MAPA}", consulta(u))
        assertFalse("sin coordenadas", Regex("[0-9]+\\.[0-9]+,-?[0-9]+\\.[0-9]+").containsMatchIn(u))
    }

    @Test fun urlDeMapaLosCaracteresEspecialesNoRompenElEnlaceNiInyectanParametros() {
        val u = Direccion.urlDeMapa("Av. \"Sol\" & Luna #5?x=1&y=2")
        assertEquals("solo api=1 y query: el & del texto va codificado", 2, u.split("&").size)
        assertEquals("Av. \"Sol\" & Luna #5?x=1&y=2, ${Direccion.SUFIJO_MAPA}", consulta(u))
        assertFalse(Regex("[ \"<>]").containsMatchIn(u))
    }

    @Test fun urlDeMapaIgualQueEncodeURIComponent() {
        // encodeURIComponent deja sin codificar A-Z a-z 0-9 - _ . ! ~ * ' ( ) y codifica el espacio como %20 (no «+»)
        val u = Direccion.urlDeMapa("Jr. San Martín (2.º piso) *10* ~a~ it's!")
        assertFalse(u.contains("+"))
        assertTrue(u.contains("(2.%C2%BA%20piso)"))
        assertTrue(u.contains("*10*") && u.contains("~a~") && u.contains("it's!"))
        assertTrue(u.contains("Mart%C3%ADn"))
        assertTrue(u.endsWith("Pacasmayo%2C%20La%20Libertad%2C%20Per%C3%BA"))
    }

    @Test fun urlDeMapaEspaciosSobrantesSeLimpianYUnValorVacioNoReviente() {
        assertEquals("Jr. Sol 10, ${Direccion.SUFIJO_MAPA}", consulta(Direccion.urlDeMapa("  Jr.   Sol   10  ")))
        assertTrue(Direccion.urlDeMapa(null).contains("query="))
    }

    @Test fun motivoSinAprobarCadaCasoDicePorQueNoSePuedeYVacioCuandoSi() {
        assertTrue(Direccion.motivoSinAprobar(Fase.CARGANDO).contains("Cargando"))
        assertTrue(Direccion.motivoSinAprobar(Fase.ERROR).contains("No se pudo leer la dirección"))
        assertTrue(Direccion.motivoSinAprobar(Fase.FALTANTE).contains("Falta la dirección"))
        assertTrue(Direccion.motivoSinAprobar(Fase.FALTANTE).contains("rechazarla"))
        assertTrue(Direccion.motivoSinAprobar(Fase.LISTO, dir.copy(direccion = "x"), true).contains("texto válido"))
        assertTrue(Direccion.motivoSinAprobar(Fase.LISTO, null, true).contains("texto válido"))
        assertTrue(Direccion.motivoSinAprobar(Fase.LISTO, dir, false).contains("Dirección verificada en persona"))
        assertEquals("", Direccion.motivoSinAprobar(Fase.LISTO, dir, true))
    }

    @Test fun unaVerificacionDeAntesNoBastaHayQueMarcarLaCasillaDeNuevo() {
        val antes = dir.copy(verificadaPor = "admin1", verificadaEn = 10)
        assertTrue(Direccion.motivoSinAprobar(Fase.LISTO, antes, false).contains("verificada en persona"))
    }

    @Test fun marcaDeVerificacionExactamenteVerificadaPorYVerificadaEn() {
        val marca = Any()
        val m = Direccion.marcaDeVerificacion("admin1", marca)
        assertEquals(setOf("verificadaEn", "verificadaPor"), m.keys)
        assertEquals("admin1", m["verificadaPor"])
        assertTrue(m["verificadaEn"] === marca)
    }

    @Test fun coleccionDeSolicitudChoferYVendedor() {
        assertEquals("solicitudes_chofer", Direccion.coleccionDeSolicitud("chofer"))
        assertEquals("solicitudes_vendedor", Direccion.coleccionDeSolicitud("vendedor"))
        assertEquals("solicitudes_chofer", Direccion.coleccionDeSolicitud("otro"))
    }

    // ---------- 026: teléfono y DNI ----------
    @Test fun telefono9DigitosQueEmpiezanPor9Normalizado() {
        assertEquals(Cuenta.Telefono(true, "987654321"), Cuenta.validarTelefonoDeclarado("987 654-321"))
        assertEquals(Cuenta.Telefono(true, "912345678"), Cuenta.validarTelefonoDeclarado("912345678"))
    }

    @Test fun telefonoRechazaVacioLetrasLargoYPrimerDigitoConMensajeEnEspanol() {
        for (malo in listOf("", "   ", "98765432", "9876543210", "812345678", "98765432a", "+51987654321", null)) {
            val r = Cuenta.validarTelefonoDeclarado(malo)
            assertFalse(malo.toString(), r.ok)
            assertTrue(r.error.any { it.isLetter() })
        }
        assertTrue(Cuenta.validarTelefonoDeclarado("812345678").error.contains("empezar con 9"))
        assertTrue(Cuenta.validarTelefonoDeclarado("98765").error.contains("9 números"))
        assertTrue(Cuenta.validarTelefonoDeclarado("98765432a").error.contains("solo números"))
    }

    @Test fun cambioDeTelefonoSoloTelefono() {
        assertEquals(mapOf("telefono" to "987654321"), Cuenta.cambioDeTelefono("987654321"))
        assertEquals(listOf("telefono"), Cuenta.cambioDeTelefono("987654321").keys.toList())
    }

    @Test fun dni8DigitosComoTextoSoloSeOfreceLiberarSiHayUnoValido() {
        assertTrue(Cuenta.esDniValido("12345678"))
        for (malo in listOf("1234567", "123456789", "1234567a", "", " 12345678", "12345678\n", null)) assertFalse(malo.toString(), Cuenta.esDniValido(malo))
        assertTrue(Cuenta.puedeLiberarDni("12345678"))
        assertFalse(Cuenta.puedeLiberarDni(""))
        assertFalse(Cuenta.puedeLiberarDni(null))
    }

    @Test fun laRutaDeLiberacionNuncaLlevaElDni() {
        assertEquals("dnis/(liberado)", Cuenta.rutaDeLiberacion())
        assertFalse(Regex("\\d{8}").containsMatchIn(Cuenta.rutaDeLiberacion()))
    }

    @Test fun textoDeTelefonoElNumeroVaConLaLeyendaDeclaradoNoVerificado() {
        assertEquals("declarado, no verificado", Cuenta.LEYENDA_TELEFONO)
        assertEquals("987654321 (declarado, no verificado)", Cuenta.textoDeTelefono("987654321"))
        assertEquals("N/A", Cuenta.textoDeTelefono(""))
        assertEquals("N/A", Cuenta.textoDeTelefono(null))
    }

    // ---------- paridad con las reglas (solo lectura; se omite visiblemente si el archivo no está) ----------
    @Test fun losLimitesCoincidenConLosDeLasReglas() {
        val f = listOf("../../firestore.rules", "../../sdd/specs/026-registro-con-google/firestore.rules.candidata").map { File(it) }.firstOrNull { it.exists() }
        assumeTrue("no está firestore.rules en este equipo; no verificado", f != null)
        val reglas = f!!.readText()
        val d = Regex("d\\.direccion\\.size\\(\\) >= (\\d+) && d\\.direccion\\.size\\(\\) <= (\\d+)").find(reglas)
        val r = Regex("d\\.referencia\\.size\\(\\) <= (\\d+)").find(reglas)
        assumeTrue("estas reglas no traen los límites de la dirección; no verificado", d != null && r != null)
        assertEquals(Direccion.DIRECCION_MIN, d!!.groupValues[1].toInt())
        assertEquals(Direccion.DIRECCION_MAX, d.groupValues[2].toInt())
        assertEquals(Direccion.REFERENCIA_MAX, r!!.groupValues[1].toInt())
        assertTrue(reglas.contains("onlyChanges(['verificadaPor', 'verificadaEn'])"))
    }
}
