package com.cruceelmilagro.app.data.solicitudes

import com.cruceelmilagro.app.data.solicitudes.DireccionLogica.EstadoDireccion
import com.cruceelmilagro.app.data.solicitudes.DireccionLogica.ResultadoDireccion
import com.cruceelmilagro.app.data.solicitudes.DireccionLogica.ResultadoReferencia
import com.cruceelmilagro.app.data.solicitudes.EstadoSolicitudVendedor.Pantalla
import org.junit.Assert.assertEquals
import org.junit.Test

class DireccionLogicaTest {
    @Test fun limitesDeLaDireccion_10a150() {
        assertEquals(ResultadoDireccion.VACIA, DireccionLogica.validarDireccion(""))
        assertEquals(ResultadoDireccion.VACIA, DireccionLogica.validarDireccion("    "))
        assertEquals(ResultadoDireccion.CORTA, DireccionLogica.validarDireccion("a".repeat(9)))
        assertEquals(ResultadoDireccion.OK, DireccionLogica.validarDireccion("a".repeat(10)))
        assertEquals(ResultadoDireccion.OK, DireccionLogica.validarDireccion("a".repeat(150)))
        assertEquals(ResultadoDireccion.LARGA, DireccionLogica.validarDireccion("a".repeat(151)))
    }

    @Test fun losEspaciosDeLosBordesYLosRepetidosNoCuentan() {
        assertEquals(ResultadoDireccion.OK, DireccionLogica.validarDireccion("  Jr.   Grau 1  "))   // «Jr. Grau 1» = 10
        assertEquals(ResultadoDireccion.CORTA, DireccionLogica.validarDireccion("  Jr.   Grau  "))  // «Jr. Grau» = 8
        assertEquals("Jr. Grau 123, Mz B", DireccionLogica.limpiar("  Jr. Grau   123,  Mz B  "))
    }

    @Test fun tildesYEnieCuentanComoUnCaracter() {
        assertEquals(ResultadoDireccion.OK, DireccionLogica.validarDireccion("ñ".repeat(10)))
        assertEquals(ResultadoDireccion.OK, DireccionLogica.validarDireccion("ñ".repeat(150)))
        assertEquals(ResultadoDireccion.LARGA, DireccionLogica.validarDireccion("ñ".repeat(151)))
    }

    @Test fun unaDireccionConNumerosEsValida_noSeBuscaUnTelefono() {
        assertEquals(ResultadoDireccion.OK, DireccionLogica.validarDireccion("Jr. Grau 123456789, Mz B Lt 4"))
    }

    @Test fun emojiCuentaPorCaracter() {
        assertEquals(ResultadoDireccion.OK, DireccionLogica.validarDireccion("😀".repeat(150)))
        assertEquals(ResultadoDireccion.LARGA, DireccionLogica.validarDireccion("😀".repeat(151)))
    }

    @Test fun referenciaOpcionalHasta100() {
        assertEquals(ResultadoReferencia.OK, DireccionLogica.validarReferencia(""))
        assertEquals(ResultadoReferencia.OK, DireccionLogica.validarReferencia("a".repeat(100)))
        assertEquals(ResultadoReferencia.LARGA, DireccionLogica.validarReferencia("a".repeat(101)))
    }

    @Test fun elDocumentoLlevaExactamenteDireccionYReferencia_aunqueEsteVacia() {
        val d = DireccionLogica.documento("  Jr. Grau 123 ", "")
        assertEquals(setOf("direccion", "referencia"), d.keys)
        assertEquals("Jr. Grau 123", d["direccion"])
        assertEquals("", d["referencia"])
    }

    @Test fun estadoDeLaDireccion() {
        assertEquals(EstadoDireccion.FALTA, DireccionLogica.estadoDeLaDireccion(false, null, null))
        assertEquals(EstadoDireccion.FALTA, DireccionLogica.estadoDeLaDireccion(true, "  ", null))
        assertEquals(EstadoDireccion.EN_VERIFICACION, DireccionLogica.estadoDeLaDireccion(true, "Jr. Grau 123", null))
        assertEquals(EstadoDireccion.EN_VERIFICACION, DireccionLogica.estadoDeLaDireccion(true, "Jr. Grau 123", ""))
        assertEquals(EstadoDireccion.VERIFICADA, DireccionLogica.estadoDeLaDireccion(true, "Jr. Grau 123", "admin1"))
    }

    // ───── Pantalla de solicitud de vendedor (0026 punto 13) ─────
    @Test fun vendedorYaAutorizado_noVeFormularioNiEnRevision() {
        assertEquals(Pantalla.YA_ES_VENDEDOR, EstadoSolicitudVendedor.decidir(existe = true, estado = "Aprobado", esVendedor = true))
        assertEquals(Pantalla.YA_ES_VENDEDOR, EstadoSolicitudVendedor.decidir(existe = false, estado = null, esVendedor = true))
    }

    @Test fun sinSolicitudSeVeElFormulario() {
        assertEquals(Pantalla.FORMULARIO, EstadoSolicitudVendedor.decidir(false, null, false))
    }

    @Test fun pendienteEnRevision_sinDistinguirMayusculas() {
        assertEquals(Pantalla.EN_REVISION, EstadoSolicitudVendedor.decidir(true, "PENDIENTE", false))
        assertEquals(Pantalla.EN_REVISION, EstadoSolicitudVendedor.decidir(true, "Pendiente", false))
    }

    @Test fun aprobadaSinMarcaDeVendedorEsTransitoria() {
        assertEquals(Pantalla.APROBADA, EstadoSolicitudVendedor.decidir(true, "Aprobado", false))
        assertEquals(Pantalla.APROBADA, EstadoSolicitudVendedor.decidir(true, "APROBADO", false))
        assertEquals(Pantalla.APROBADA, EstadoSolicitudVendedor.decidir(true, " aprobado ", false))
    }

    @Test fun estadoDesconocidoNuncaMuestraElFormulario() {
        assertEquals(Pantalla.EN_REVISION, EstadoSolicitudVendedor.decidir(true, "algo raro", false))
        assertEquals(Pantalla.EN_REVISION, EstadoSolicitudVendedor.decidir(true, null, false))
        assertEquals(Pantalla.EN_REVISION, EstadoSolicitudVendedor.decidir(true, "", false))
    }
}
