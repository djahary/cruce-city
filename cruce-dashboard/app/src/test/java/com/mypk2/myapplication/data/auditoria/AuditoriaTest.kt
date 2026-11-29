package com.mypk2.myapplication.data.auditoria

import com.google.firebase.Timestamp
import com.mypk2.myapplication.data.auditoria.EntradaAuditoria.Datos
import com.mypk2.myapplication.data.auditoria.EntradaAuditoria.DatosResumen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Spec 030, bloque 1: el registro de acciones con LOS MISMOS vectores que `cruce-dashboard/src/auditoria/auditoria.test.js` del web
 * (contrato de Seguridad: `sdd/specs/030-registro-de-acciones-de-admins/plan-seguridad.md`). Kotlin no puede importar ese JavaScript:
 * si el contrato cambia, salta en una de las dos pruebas.
 */
class AuditoriaTest {
    private val base = Datos("pago_aprobado", "membresia_pagos/10000001", "ana", "aprobado")
    private val peligrosos = DatosResumen(
        dias = 30, rol = "esVendedor", valor = true, versionCode = 26112601L, que = "publicación de 987654321 y a@b.com",
    )

    // ---------- acciones ----------
    @Test fun laListaCerradaTieneLas22AccionesSinRepetirConEtiquetaYGrupo() {
        assertEquals(22, AccionAuditoria.entries.size)
        assertEquals(22, AccionAuditoria.codigos.toSet().size)
        for (a in AccionAuditoria.entries) {
            assertTrue(a.etiqueta.any { it.isLetter() })
            assertTrue(a.grupo.isNotEmpty())
            assertTrue(Regex("^[a-z_]+$").matches(a.codigo))
        }
        assertTrue("los roles a mano sí se auditan", "rol_cambiado" in AccionAuditoria.codigos)
        assertTrue("baja_completada" in AccionAuditoria.codigos)
        assertTrue("solicitud_vendedor_rechazada" in AccionAuditoria.codigos)
        assertFalse("el «visto» no se audita", "reporte_visto" in AccionAuditoria.codigos)
    }

    @Test fun etiquetasYGruposUnCodigoDesconocidoEsAccionDesconocidaYOtras() {
        assertEquals("DNI liberado", AccionAuditoria.etiquetaDe("dni_liberado"))
        assertEquals("Acción desconocida", AccionAuditoria.etiquetaDe("borrada"))
        assertEquals("Acción desconocida", AccionAuditoria.etiquetaDe(null))
        assertEquals("Pagos", AccionAuditoria.grupoDe("pago_aprobado"))
        assertEquals("Otras", AccionAuditoria.grupoDe("x"))
    }

    @Test fun porGrupoTrae22AccionesAgrupadasEnElOrdenDeLaLista() {
        val g = AccionAuditoria.porGrupo()
        assertEquals(22, g.sumOf { it.second.size })
        assertEquals("Solicitudes", g.first().first)
        assertEquals(7, g.first { it.first == "Cuentas" }.second.size)
        assertEquals(g.map { it.first }.distinct(), g.map { it.first })
    }

    // ---------- entrada y contador ----------
    @Test fun idDeLaEntradaYSiguienteN() {
        assertEquals("admin1_7", EntradaAuditoria.idDeEntrada("admin1", 7))
        assertEquals(1L, EntradaAuditoria.siguienteN(null))
        assertEquals(5L, EntradaAuditoria.siguienteN(4L))
        assertEquals(5L, EntradaAuditoria.siguienteN(4))
        assertEquals(1L, EntradaAuditoria.siguienteN("x"))
        assertEquals(1L, EntradaAuditoria.siguienteN(-3L))
        assertEquals(1L, EntradaAuditoria.siguienteN(0L))
    }

    @Test fun contadorDeExactamenteNYUltimoEn() {
        val marca = Any()
        val c = EntradaAuditoria.contadorDe(3, marca)
        assertEquals(setOf("n", "ultimoEn"), c.keys)
        assertEquals(3L, c["n"])
        assertTrue(c["ultimoEn"] === marca)
    }

    @Test fun entradaDeExactamenteLos6CamposConElCampoDeFechaEn() {
        val marca = Any()
        val e = EntradaAuditoria.entradaDe(base, "admin1", marca)
        assertEquals(setOf("accion", "adminUid", "en", "resumen", "ruta", "uidAfectado"), e.keys)
        assertTrue(e["en"] === marca)
        assertEquals("admin1", e["adminUid"])
        assertFalse(e.containsKey("creadoEn"))
        assertFalse("sin adminNombre (0026 punto 11)", e.containsKey("adminNombre"))
    }

    private fun rechaza(d: Datos, admin: String = "a", contiene: String) {
        try {
            EntradaAuditoria.entradaDe(d, admin, 1)
            fail("debía rechazar: $contiene")
        } catch (e: IllegalArgumentException) {
            assertTrue("«${e.message}» debía contener «$contiene»", e.message!!.contains(contiene))
        }
    }

    @Test fun entradaDeRechazaAccionRutaVecinoResumenTelefonoCorreoYAdministradorVacio() {
        rechaza(base.copy(accion = "otra"), contiene = "lista del registro")
        rechaza(base.copy(ruta = ""), contiene = "ruta")
        rechaza(base.copy(ruta = "x".repeat(201)), contiene = "ruta")
        rechaza(base.copy(uidAfectado = "u".repeat(129)), contiene = "vecino")
        rechaza(base.copy(resumen = "r".repeat(201)), contiene = "resumen")
        rechaza(base.copy(resumen = "llamó al 987654321"), contiene = "teléfonos")
        rechaza(base.copy(resumen = "escribió a x@y.com"), contiene = "correos")
        rechaza(base, admin = "", contiene = "administrador")
        // límites: vacío y 200 valen
        val ok = EntradaAuditoria.entradaDe(base.copy(uidAfectado = "", ruta = "x".repeat(200), resumen = ""), "a", 1)
        assertEquals("", ok["uidAfectado"])
        assertEquals(200, (ok["ruta"] as String).length)
    }

    @Test fun limitesDelContrato() {
        assertEquals(1, EntradaAuditoria.RUTA_MIN)
        assertEquals(200, EntradaAuditoria.RUTA_MAX)
        assertEquals(128, EntradaAuditoria.UID_AFECTADO_MAX)
        assertEquals(200, EntradaAuditoria.RESUMEN_MAX)
    }

    @Test fun sinDatosPersonalesNueveDigitosConEspaciosOGuionesOUnaArrobaLoImpiden() {
        assertTrue(EntradaAuditoria.sinDatosPersonales("aprobado"))
        assertTrue(EntradaAuditoria.sinDatosPersonales("operación 12345678"))
        assertFalse(EntradaAuditoria.sinDatosPersonales("987 654 321"))
        assertFalse(EntradaAuditoria.sinDatosPersonales("987-654-321"))
        assertFalse(EntradaAuditoria.sinDatosPersonales("a@b"))
        assertTrue(EntradaAuditoria.sinDatosPersonales(null))
    }

    @Test fun sanearResumenQuitaArrobasYNumerosLargosYRecorta() {
        assertEquals("hola a b.com", EntradaAuditoria.sanearResumen("hola a@b.com"))
        assertFalse(Regex("\\d{9}").containsMatchIn(EntradaAuditoria.sanearResumen("tel 987 654 321 fin")))
        assertEquals(200, EntradaAuditoria.sanearResumen("x".repeat(500)).length)
        assertEquals("", EntradaAuditoria.sanearResumen(null))
    }

    @Test fun resumenDeCadaAccionEsValidoYSinDatosPersonalesAunConDatosPeligrosos() {
        for (a in AccionAuditoria.codigos) {
            val r = EntradaAuditoria.resumenDe(a, peligrosos)
            assertTrue(a, r.isNotEmpty() && r.length <= 200)
            assertTrue("$a: $r", EntradaAuditoria.sinDatosPersonales(r))
            assertFalse(a, Regex("987|12345678|Pinos|llámame").containsMatchIn(r))
            assertTrue(a, EntradaAuditoria.validar(base.copy(accion = a, resumen = r)).ok)
        }
        assertEquals("-5 día(s)", EntradaAuditoria.resumenDe("membresia_ajustada", DatosResumen(dias = -5)))
        assertEquals("+30 día(s)", EntradaAuditoria.resumenDe("membresia_ajustada", DatosResumen(dias = 30)))
        assertEquals("ajustada", EntradaAuditoria.resumenDe("membresia_ajustada"))
        assertEquals("chofer: quitado", EntradaAuditoria.resumenDe("rol_cambiado", DatosResumen(rol = "esChofer", valor = false)))
        assertEquals("vendedor: activado", EntradaAuditoria.resumenDe("rol_cambiado", DatosResumen(rol = "esVendedor", valor = true)))
        assertEquals("versión 26112601", EntradaAuditoria.resumenDe("version_publicada", DatosResumen(versionCode = 26112601L)))
        assertEquals("borrado", EntradaAuditoria.resumenDe("contenido_borrado"))
        assertEquals("", EntradaAuditoria.resumenDe("inventada"))
    }

    // ---------- lectura ----------
    @Test fun entradaLeidaLeeEnYEsTolerante() {
        val e = EntradaLeida.desde("a_1", mapOf("adminUid" to "a", "accion" to "pago_aprobado", "ruta" to "x/y", "uidAfectado" to "ana", "resumen" to "aprobado", "en" to Timestamp(1_700_000_000L, 0)))
        assertEquals(1_700_000_000_000L, e.en)
        assertEquals("a_1", e.id)
        assertEquals(EntradaLeida("a_2", "", "", "", "", "", 0), EntradaLeida.desde("a_2", null))
        assertEquals("", EntradaLeida.desde("a_3", mapOf("accion" to 5)).accion)
    }

    @Test fun cadaCombinacionDeFiltrosPideElIndiceDelContrato() {
        assertEquals(ConsultaAuditoria(emptyList(), null), FiltrosAuditoria().consulta())
        assertEquals(listOf("adminUid" to "a1"), FiltrosAuditoria(admin = "a1").consulta().donde)
        assertEquals("adminUid + en", FiltrosAuditoria(admin = "a1").consulta().indice)
        assertEquals("accion + en", FiltrosAuditoria(accion = AccionAuditoria.DNI_LIBERADO).consulta().indice)
        val ambos = FiltrosAuditoria("a1", AccionAuditoria.DNI_LIBERADO).consulta()
        assertEquals(listOf("adminUid" to "a1", "accion" to "dni_liberado"), ambos.donde)
        assertEquals("adminUid + accion + en", ambos.indice)
        assertEquals("un admin vacío es «todos»", null, FiltrosAuditoria(admin = "").consulta().indice)
        assertEquals(20, LecturaAuditoria.PAGINA)
    }

    @Test fun rutaEnLenguajeSimpleNombreSimpleIdCortoYElDniNunca() {
        assertEquals("Solicitud de chofer (abcdefgh…)", LecturaAuditoria.rutaEnLenguajeSimple("solicitudes_chofer/abcdefghijklmnop"))
        assertEquals("Pago de membresía (10000001)", LecturaAuditoria.rutaEnLenguajeSimple("membresia_pagos/10000001"))
        assertEquals("DNI", LecturaAuditoria.rutaEnLenguajeSimple("dnis/12345678"))
        assertEquals("DNI", LecturaAuditoria.rutaEnLenguajeSimple("dnis/(liberado)"))
        assertEquals("Configuración (version)", LecturaAuditoria.rutaEnLenguajeSimple("appConfig/version"))
        assertEquals("cosa_rara (x)", LecturaAuditoria.rutaEnLenguajeSimple("cosa_rara/x"))
        assertEquals("Documento", LecturaAuditoria.rutaEnLenguajeSimple(""))
        assertEquals("Documento", LecturaAuditoria.rutaEnLenguajeSimple(null))
    }

    @Test fun nombreDeAdminYAdministradoresDe() {
        assertEquals("Rosa", LecturaAuditoria.nombreDeAdmin("adminuid1234567", mapOf("adminuid1234567" to "Rosa")))
        assertEquals("adminuid…", LecturaAuditoria.nombreDeAdmin("adminuid1234567", emptyMap()))
        assertEquals("corto", LecturaAuditoria.nombreDeAdmin("corto", emptyMap()))
        assertEquals("desconocido", LecturaAuditoria.nombreDeAdmin("", emptyMap()))
        val e = { uid: String -> EntradaLeida("i", uid, "", "", "", "", 0) }
        assertEquals(listOf("a", "b"), LecturaAuditoria.administradoresDe(listOf(e("a"), e("b"), e("a"), e(""))))
    }

    // ---------- paridad con las reglas (solo lectura; se omite visiblemente si el archivo no está) ----------
    private fun archivoDelRepositorio(vararg rutas: String): File? =
        rutas.map { File(it) }.firstOrNull { it.exists() }

    @Test fun laListaDeAccionesYLosLimitesCoincidenConLasReglas() {
        val f = archivoDelRepositorio("../../firestore.rules", "../../sdd/specs/026-registro-con-google/firestore.rules.candidata")
        assumeTrue("no está firestore.rules en este equipo; no verificado", f != null)
        val reglas = f!!.readText()
        val m = Regex("function accionesAuditoria\\(\\) \\{\\s*return \\[([^\\]]+)\\]").find(reglas)
        assumeTrue("estas reglas todavía no traen accionesAuditoria() (paso A sin aplicar); no verificado", m != null)
        // Spec 031: las reglas vivas del paso A anterior traen 21 acciones; el paso A nuevo trae 22 (`limpieza_vencidos`). Hasta que se cargue, no se compara.
        assumeTrue("estas reglas son el paso A anterior (21 acciones, sin limpieza_vencidos); no verificado", m!!.groupValues[1].contains("limpieza_vencidos"))
        val enReglas = Regex("'([a-z_]+)'").findAll(m!!.groupValues[1]).map { it.groupValues[1] }.toList().sorted()
        assertEquals(AccionAuditoria.codigos.sorted(), enReglas)
        assertNotNull(Regex("d\\.ruta\\.size\\(\\) >= 1 && d\\.ruta\\.size\\(\\) <= 200").find(reglas))
        assertNotNull(Regex("d\\.uidAfectado\\.size\\(\\) <= 128").find(reglas))
        assertNotNull(Regex("d\\.resumen\\.size\\(\\) <= 200").find(reglas))
        assertNull("las reglas no deben pedir adminNombre", Regex("adminNombre").find(reglas))
    }
}
