package com.mypk2.myapplication.data.auditoria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Spec 030 · «ninguna acción sin su entrada» y que las transacciones del panel móvil escriban entradas VÁLIDAS.
 *
 * La primera prueba recorre [AccionAuditoria] frente al código fuente de la app (`src/main/java`): cada acción de la lista cerrada debe
 * estar usada por alguna transacción del móvil, salvo las que SOLO existen en el panel web (listadas aquí, con el motivo). Una acción nueva
 * que se agregue a la lista y no se use —o una que se use sin estar en la lista— hace fallar la prueba. (Las reglas la exigen de todos modos.)
 */
class CoberturaDeAccionesTest {
    /** Acciones que el panel móvil NO ejecuta (solo el web): quedan fuera de la comprobación, a propósito y por escrito. */
    private val soloDelWeb = setOf(
        AccionAuditoria.PAGO_BORRADO,           // el móvil no borra pagos
        AccionAuditoria.BAJA_REVERTIDA,         // la 028 no deja cancelar una baja desde el móvil
        AccionAuditoria.VERSION_PUBLICADA,      // las versiones de la app se publican desde el panel web
        AccionAuditoria.AUDITORIA_BORRADA,      // sin botón de limpieza (0026 §11)
        AccionAuditoria.CONSENTIMIENTO_BORRADO, // retención de la constancia: del panel web y de la limpieza (031)
        AccionAuditoria.LIMPIEZA_VENCIDOS,      // spec 031: la limpieza de datos vencidos la hace el panel web; el móvil solo la muestra en el Historial
    )

    private fun fuentes(): List<Pair<String, String>>? {
        val raiz = listOf("src/main/java", "app/src/main/java").map { File(it) }.firstOrNull { it.isDirectory } ?: return null
        return raiz.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { it.name != "AccionesAuditoria.kt" && it.name != "EntradaAuditoria.kt" } // las definiciones no cuentan como uso
            .map { it.name to it.readText() }.toList()
    }

    @Test fun cadaAccionDelMovilTieneUnaTransaccionQueLaEscribe() {
        val codigo = fuentes()
        assumeTrue("no está src/main/java en este equipo; no verificado", codigo != null)
        val todo = codigo!!.joinToString("\n") { it.second }
        val sinUso = AccionAuditoria.entries.filter { it !in soloDelWeb && !todo.contains("AccionAuditoria.${it.name}") }
        assertEquals("acciones de la lista cerrada que ninguna transacción del móvil escribe: $sinUso", emptyList<AccionAuditoria>(), sinUso)
    }

    @Test fun lasAccionesSoloDelWebNoSeUsanEnElMovil() {
        val codigo = fuentes()
        assumeTrue("no está src/main/java en este equipo; no verificado", codigo != null)
        val todo = codigo!!.joinToString("\n") { it.second }
        val usadas = soloDelWeb.filter { todo.contains("AccionAuditoria.${it.name}") }
        assertEquals("si ahora se usan en el móvil, quítalas de la lista «solo del web»: $usadas", emptyList<AccionAuditoria>(), usadas)
    }

    @Test fun noQuedaInterruptorDeAuditoria() {
        // Decisión 0027, punto 3: la entrada se escribe SIEMPRE; no hay interruptor.
        val codigo = fuentes()
        assumeTrue("no está src/main/java en este equipo; no verificado", codigo != null)
        assertFalse(codigo!!.any { it.second.contains("AUDITORIA_ACTIVA") })
    }

    @Test fun nadaLeeLasImagenesCompletasDeUnaLista() {
        // Spec 022: ninguna lista lee `imagenes/1…3`; solo existe la lectura de `mini` (ImagenesRepo.leerMini).
        val codigo = fuentes()
        assumeTrue("no está src/main/java en este equipo; no verificado", codigo != null)
        for ((nombre, texto) in codigo!!) {
            for (n in 1..3) assertFalse("$nombre pide imagenes/$n", texto.contains("\"imagenes/$n\"") || texto.contains(".document(\"$n\")"))
        }
        val lecturas = codigo.filter { it.second.contains("collection(\"imagenes\").document(\"mini\")") }.map { it.first }
        assertEquals(listOf("ImagenesRepo.kt"), lecturas)
    }

    // ---------- Las entradas que arma el móvil pasan la validación del contrato ----------
    private fun valida(accion: AccionAuditoria, resumen: String, ruta: String = "users/uid", afectado: String = "uid") =
        EntradaAuditoria.validar(EntradaAuditoria.Datos(accion.codigo, ruta, afectado, resumen))

    @Test fun losResumenesFijosDeLaMembresiaVan() {
        assertTrue(valida(AccionAuditoria.MEMBRESIA_AJUSTADA, "vencimiento aplicado al aprobar un pago").ok)
        assertTrue(valida(AccionAuditoria.MEMBRESIA_AJUSTADA, "regalo de bienvenida").ok)
        assertTrue(valida(AccionAuditoria.MEMBRESIA_AJUSTADA, EntradaAuditoria.resumenDe("membresia_ajustada", EntradaAuditoria.DatosResumen(dias = -30))).ok)
    }

    @Test fun elBorradoDePublicacionYProductoNoLlevaElTextoDelVecino() {
        for (que in listOf("publicación", "producto")) {
            val resumen = EntradaAuditoria.resumenDe("contenido_borrado", EntradaAuditoria.DatosResumen(que = que))
            assertEquals("borrado: $que", resumen)
            assertTrue(valida(AccionAuditoria.CONTENIDO_BORRADO, resumen, "publicaciones/abc").ok)
        }
    }

    @Test fun cadaEntradaDelMovilTieneSeisCamposYRutaDeAfectadoCorrectas() {
        val e = EntradaAuditoria.entradaDe(
            EntradaAuditoria.Datos("dni_liberado", "dnis/(liberado)", "uidReserva", EntradaAuditoria.resumenDe("dni_liberado")), "admin1", "SERVER"
        )
        assertEquals(setOf("adminUid", "accion", "ruta", "uidAfectado", "resumen", "en"), e.keys)
        assertEquals("dnis/(liberado)", e["ruta"])
        assertFalse((e["ruta"] as String).any { it.isDigit() })
    }

    @Test fun laConfiguracionDeLaMembresiaVaConAfectadoVacio() {
        assertTrue(valida(AccionAuditoria.MEMBRESIA_CONFIG_CAMBIADA, EntradaAuditoria.resumenDe("membresia_config_cambiada"), "appConfig/membresia", "").ok)
    }

    @Test fun elIdDeLaEntradaYElContadorSuben() {
        assertEquals("admin1_1", EntradaAuditoria.idDeEntrada("admin1", EntradaAuditoria.siguienteN(null)))
        assertEquals("admin1_8", EntradaAuditoria.idDeEntrada("admin1", EntradaAuditoria.siguienteN(7L)))
    }

    @Test fun laLimpiezaDeVencidosEsLa22YSuResumenNoLlevaDatosPersonales() {
        assertEquals(22, AccionAuditoria.entries.size)
        assertEquals("Limpieza de datos vencidos", AccionAuditoria.etiquetaDe("limpieza_vencidos"))
        assertEquals("Registro y privacidad", AccionAuditoria.grupoDe("limpieza_vencidos"))
        assertEquals("datos vencidos borrados", EntradaAuditoria.resumenDe("limpieza_vencidos"))
        val r = EntradaAuditoria.resumenDe("limpieza_vencidos", EntradaAuditoria.DatosResumen(tipo = "consentimientos", borrados = 12))
        assertEquals("consentimientos: 12 borrados", r)
        // el lote no tiene vecino afectado: uidAfectado vacio
        assertTrue(valida(AccionAuditoria.LIMPIEZA_VENCIDOS, r, "consentimientos", "").ok)
    }
}
