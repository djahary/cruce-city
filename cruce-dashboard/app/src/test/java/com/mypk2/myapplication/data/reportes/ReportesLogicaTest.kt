package com.mypk2.myapplication.data.reportes

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec 025, bloque 1: la lógica de la bandeja con LOS MISMOS vectores que `cruce-dashboard/src/reportes/reportes.test.js` del web
 * (commit 30774ec) y la matriz de estados de `functions/test/reportes.cases.js`. Kotlin no puede importar ese JavaScript: si el
 * contrato cambia, salta en una de las dos pruebas.
 */
class ReportesLogicaTest {
    // ---------- categorías ----------
    @Test fun lasSieteCategoriasDelContratoConSuNombreEnEspanol() {
        assertEquals(
            listOf("instalacion_actualizacion", "iniciar_sesion", "membresia", "tienda", "itaxi", "comunidad", "otra"),
            Categoria.entries.map { it.codigo },
        )
        assertEquals("Instalación o actualización", Categoria.etiquetaDe("instalacion_actualizacion"))
        assertEquals("Iniciar sesión", Categoria.etiquetaDe("iniciar_sesion"))
        assertEquals("Membresía", Categoria.etiquetaDe("membresia"))
        assertEquals("iTaxi", Categoria.etiquetaDe("itaxi"))
    }

    @Test fun unaCategoriaDesconocidaVaciaONulaSeMuestraComoOtra() {
        for (x in listOf("cerrado", "", "TIENDA", null)) assertEquals(x.toString(), "Otra", Categoria.etiquetaDe(x))
    }

    // ---------- estados ----------
    @Test fun nuevoVistoResueltoConSuNombreYSuTono() {
        assertEquals(listOf("nuevo", "visto", "resuelto"), EstadoReporte.entries.map { it.codigo })
        assertEquals("Nuevo", EstadoReporte.etiquetaDe("nuevo"))
        assertEquals("Resuelto", EstadoReporte.etiquetaDe("resuelto"))
        assertEquals("Desconocido", EstadoReporte.etiquetaDe("x"))
        assertEquals(TonoEstado.ACENTO, EstadoReporte.tonoDe("nuevo"))
        assertEquals(TonoEstado.INFO, EstadoReporte.tonoDe("visto"))
        assertEquals(TonoEstado.EXITO, EstadoReporte.tonoDe("resuelto"))
        assertEquals(TonoEstado.NEUTRO, EstadoReporte.tonoDe("x"))
    }

    @Test fun siguientesSoloHaciaAdelanteSinRepetirYElSaltoNuevoResueltoVale() {
        assertEquals(listOf(EstadoReporte.VISTO, EstadoReporte.RESUELTO), EstadoReporte.siguientesDe("nuevo"))
        assertEquals(listOf(EstadoReporte.RESUELTO), EstadoReporte.siguientesDe("visto"))
        assertEquals(emptyList<EstadoReporte>(), EstadoReporte.siguientesDe("resuelto"))
        assertEquals(emptyList<EstadoReporte>(), EstadoReporte.siguientesDe("cerrado"))
        assertEquals(emptyList<EstadoReporte>(), EstadoReporte.siguientesDe(null))
    }

    @Test fun matrizCompletaDeTransicionesTresValidasYSeisInvalidas() {
        // Copiada de los casos de estado del admin de functions/test/reportes.cases.js (mismo veredicto que las reglas).
        val validas = setOf("nuevo>visto", "nuevo>resuelto", "visto>resuelto")
        var cuentaValidas = 0
        for (desde in EstadoReporte.entries) for (hasta in EstadoReporte.entries) {
            val ok = hasta in desde.siguientes()
            assertEquals("${desde.codigo}>${hasta.codigo}", "${desde.codigo}>${hasta.codigo}" in validas, ok)
            if (ok) cuentaValidas++
        }
        assertEquals(3, cuentaValidas)
    }

    @Test fun cambioDeEstadoLlevaExactamenteTresCampos() {
        val marca = Any()
        val c = EstadoReporte.cambioDeEstado(EstadoReporte.VISTO, "admin1", marca)
        assertEquals(setOf("actualizadoEn", "actualizadoPor", "estado"), c.keys)
        assertEquals("visto", c["estado"])
        assertEquals("admin1", c["actualizadoPor"])
        assertTrue(c["actualizadoEn"] === marca)
    }

    @Test fun vistoAutomaticoSoloDesdeNuevo() {
        assertTrue(EstadoReporte.debeMarcarseVisto("nuevo"))
        assertFalse(EstadoReporte.debeMarcarseVisto("visto"))
        assertFalse(EstadoReporte.debeMarcarseVisto("resuelto"))
        assertFalse(EstadoReporte.debeMarcarseVisto(""))
        assertFalse(EstadoReporte.debeMarcarseVisto(null))
    }

    // ---------- Android ----------
    @Test fun nombreDeAndroidDel21Al36() {
        assertEquals("Android 5.0", NombreAndroid.de(21))
        assertEquals("Android 9", NombreAndroid.de(28))
        assertEquals("Android 12", NombreAndroid.de(31))
        assertEquals("Android 12L", NombreAndroid.de(32))
        assertEquals("Android 14", NombreAndroid.de(34))
        assertEquals("Android 16", NombreAndroid.de(36))
    }

    @Test fun fueraDelCuadroEsApiNYSinNumeroEsDesconocido() {
        assertEquals("API 99", NombreAndroid.de(99))
        assertEquals("API 20", NombreAndroid.de(20))
        assertEquals("Android desconocido", NombreAndroid.de(null))
        assertEquals("Android desconocido", NombreAndroid.de(0))
    }

    @Test fun androidCompleto() {
        assertEquals("Android 14 (API 34)", NombreAndroid.completo(34))
        assertEquals("API 99", NombreAndroid.completo(99))
    }

    // ---------- modelo ----------
    private val datos: Map<String, Any?> = mapOf(
        "uid" to "alice", "nombre" to "Alice", "categoria" to "tienda", "descripcion" to "No me carga la lista.",
        "appVersionName" to "1.1", "appVersionCode" to 26112501L, "androidSdk" to 34L, "modelo" to "Samsung SM-A135M",
        "tieneCaptura" to true, "estado" to "nuevo", "creadoEn" to Timestamp(1_700_000_000, 0),
    )

    @Test fun reporteConSusOnceCamposYLaFechaEnMilisegundos() {
        val r = ReporteApp.desde("r1", datos)
        assertEquals("r1", r.id)
        assertEquals("Alice", r.nombre)
        assertEquals(1_700_000_000_000L, r.creadoEn)
        assertTrue(r.tieneCaptura)
        assertEquals(0L, r.actualizadoEn)
        assertEquals(34, r.androidSdk)
        assertEquals(26112501, r.appVersionCode)
        assertEquals(EstadoReporte.NUEVO, r.estadoReporte)
    }

    @Test fun reporteConDatosFaltantesODeOtroTipoNoRompe() {
        val r = ReporteApp.desde("r2", mapOf("nombre" to 5L, "appVersionCode" to "26112501", "tieneCaptura" to "si", "creadoEn" to null, "categoria" to null))
        assertEquals("", r.nombre)
        assertEquals(0, r.appVersionCode)
        assertFalse(r.tieneCaptura)
        assertEquals(0L, r.creadoEn)
        assertEquals("", ReporteApp.desde("r3", emptyMap()).descripcion)
        assertEquals("", ReporteApp.desde("r4", null).estado)
        assertNull(ReporteApp.desde("r5", null).estadoReporte)
    }

    @Test fun reporteConUnEnteroDecimalOFueraDeRangoQuedaEnCero() {
        assertEquals(0, ReporteApp.desde("r", mapOf("androidSdk" to 34.5)).androidSdk)
        assertEquals(34, ReporteApp.desde("r", mapOf("androidSdk" to 34.0)).androidSdk)
    }

    @Test fun reporteLeeLosCamposDeGestionTrasElPrimerCambio() {
        val r = ReporteApp.desde("r1", datos + mapOf("estado" to "visto", "actualizadoEn" to java.util.Date(1_700_000_100_000), "actualizadoPor" to "admin1"))
        assertEquals(1_700_000_100_000L, r.actualizadoEn)
        assertEquals("admin1", r.actualizadoPor)
    }

    // ---------- textos ----------
    @Test fun resumenEnUnaLineaYCortaConPuntos() {
        assertEquals("Hola mundo linea", TextosReportes.resumenDe("Hola  mundo\n\nlinea"))
        assertEquals("a".repeat(100), TextosReportes.resumenDe("a".repeat(100)))
        assertEquals("a".repeat(100) + "…", TextosReportes.resumenDe("a".repeat(101)))
        assertEquals("x".repeat(10) + "…", TextosReportes.resumenDe("x".repeat(30), 10))
        assertEquals("", TextosReportes.resumenDe(null))
    }

    @Test fun resumenCuentaCaracteresYNoUnidadesUtf16() {
        val emoji = "😀" // 😀
        assertEquals(emoji.repeat(80) + "…", TextosReportes.resumenDe(emoji.repeat(81), 80))
        assertEquals(emoji.repeat(80), TextosReportes.resumenDe(emoji.repeat(80), 80))
    }

    @Test fun lineaDelAparato() {
        assertEquals("1.1 · Android 14 · Samsung SM-A135M", TextosReportes.lineaDeAparato("1.1", 34, "Samsung SM-A135M"))
        assertEquals("Android desconocido · Moto", TextosReportes.lineaDeAparato("", 0, "Moto"))
        assertEquals("1.1 · API 99", TextosReportes.lineaDeAparato("1.1", 99, ""))
    }

    @Test fun contadorVacioNumeroY99Mas() {
        assertEquals("", TextosReportes.contador(0))
        assertEquals("1", TextosReportes.contador(1))
        assertEquals("99", TextosReportes.contador(99))
        assertEquals("99+", TextosReportes.contador(100))
        assertEquals("99+", TextosReportes.contador(5000))
        assertEquals("", TextosReportes.contador(-1))
        assertEquals("", TextosReportes.contador(null))
    }

    @Test fun contadorAccesible() {
        assertEquals("1 reporte nuevo", TextosReportes.contadorAccesible(1))
        assertEquals("3 reportes nuevos", TextosReportes.contadorAccesible(3))
        assertEquals("Más de 99 reportes nuevos", TextosReportes.contadorAccesible(100))
        assertEquals("", TextosReportes.contadorAccesible(0))
        assertEquals("", TextosReportes.contadorAccesible(null))
    }

    // ---------- filtros ----------
    @Test fun cadaCombinacionPideElIndiceQueDiceElPlan() {
        val todo = FiltrosReportes(null, null).consulta()
        assertEquals(emptyList<Pair<String, String>>(), todo.donde)
        assertNull(todo.indice)

        val soloEstado = FiltrosReportes(EstadoReporte.NUEVO, null).consulta()
        assertEquals(listOf("estado" to "nuevo"), soloEstado.donde)
        assertEquals("estado + creadoEn", soloEstado.indice)

        val soloCategoria = FiltrosReportes(null, Categoria.TIENDA).consulta()
        assertEquals(listOf("categoria" to "tienda"), soloCategoria.donde)
        assertEquals("categoria + creadoEn", soloCategoria.indice)

        val ambos = FiltrosReportes(EstadoReporte.RESUELTO, Categoria.ITAXI).consulta()
        assertEquals(listOf("estado" to "resuelto", "categoria" to "itaxi"), ambos.donde)
        assertEquals("estado + categoria + creadoEn", ambos.indice)
    }

    @Test fun lasOchoCombinacionesDeEstadoYCategoriaConTodasLasCategorias() {
        var conIndice = 0
        for (e in EstadoReporte.entries + listOf(null)) for (c in Categoria.entries + listOf(null)) {
            val q = FiltrosReportes(e, c).consulta()
            assertEquals(listOfNotNull(e?.let { "estado" to it.codigo }, c?.let { "categoria" to it.codigo }), q.donde)
            if (q.indice != null) conIndice++
        }
        assertEquals(4 * 8 - 1, conIndice) // 4 estados × 8 categorías (con «todas»), menos «todo sin filtro»
    }

    @Test fun porOmisionNuevosYSinCategoria() {
        assertEquals(FiltrosReportes(EstadoReporte.NUEVO, null), FiltrosReportes())
        assertEquals(listOf("Nuevos", "Vistos", "Resueltos", "Todos"), PestanaReportes.entries.map { it.titulo })
        assertEquals(listOf(EstadoReporte.NUEVO, EstadoReporte.VISTO, EstadoReporte.RESUELTO, null), PestanaReportes.entries.map { it.estado })
    }

    @Test fun mensajeDeVacioDistintoPorFiltro() {
        assertEquals("No hay reportes nuevos.", FiltrosReportes(EstadoReporte.NUEVO, null).mensajeVacio())
        assertEquals("No hay reportes nuevos de esa categoría.", FiltrosReportes(EstadoReporte.NUEVO, Categoria.TIENDA).mensajeVacio())
        assertEquals("No hay reportes vistos.", FiltrosReportes(EstadoReporte.VISTO, null).mensajeVacio())
        assertEquals("No hay reportes resueltos de esa categoría.", FiltrosReportes(EstadoReporte.RESUELTO, Categoria.OTRA).mensajeVacio())
        assertEquals("Todavía no hay reportes.", FiltrosReportes(null, null).mensajeVacio())
        assertEquals("Todavía no hay reportes de esa categoría.", FiltrosReportes(null, Categoria.ITAXI).mensajeVacio())
    }
}
