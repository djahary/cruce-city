package com.mypk2.myapplication.data.membresia

import com.google.firebase.Timestamp
import com.mypk2.myapplication.data.Usuario
import com.mypk2.myapplication.data.membresia.Vigencia.Busqueda
import com.mypk2.myapplication.data.membresia.Vigencia.Clave
import com.mypk2.myapplication.data.membresia.Vigencia.DIA_MS
import com.mypk2.myapplication.data.membresia.Vigencia.SENTINELA_MS
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Spec 023, bloque 1: las fórmulas de la membresía con LOS MISMOS vectores que `cruce-dashboard/src/membresia/vigencia.test.js`
 * (mismas entradas y mismas salidas), más los límites propios del móvil. Si el web y el móvil se separan, salta aquí.
 */
class VigenciaTest {
    private fun dia(n: Int) = n * DIA_MS

    // Mediodía de Lima del 24 de noviembre de 2026 (17:00 UTC).
    private val ahora = Instant.parse("2026-11-24T17:00:00Z").toEpochMilli()
    private val cobroPasado = ahora - dia(5)

    private fun cfg(
        habilitada: Boolean = true, cobroDesde: Long? = cobroPasado, duracionDias: Int = 30, graciaDias: Int = 0, diasGratisNuevas: Int = 7,
    ) = MembresiaConfig(habilitada, cobroDesde, 10.0, 8.0, duracionDias, graciaDias, diasGratisNuevas)

    private fun lima(aaaammdd: String) = Vigencia.medianocheLima(aaaammdd)!!

    // ---------- aMs y configuración ----------
    @Test fun aMsConvierteTimestampDateNumeroYVacio() {
        assertEquals(1_500L, aMs(Timestamp(1, 500_000_000)))
        assertEquals(5000L, aMs(java.util.Date(5000)))
        assertEquals(99L, aMs(99L))
        assertEquals(99L, aMs(99.0))
        assertEquals(0L, aMs(null))
        assertEquals(0L, aMs("x"))
        assertEquals(0L, aMs(Double.NaN))
    }

    @Test fun configNormalizaYRespetaLosValoresPorDefecto() {
        assertNull(MembresiaConfig.desde(null))
        val c = MembresiaConfig.desde(mapOf("habilitada" to true, "cobroDesde" to Timestamp(10, 0), "precioTienda" to 10L, "precioTaxi" to 8.0))!!
        assertEquals(MembresiaConfig(true, 10_000L, 10.0, 8.0, 30, 0, 7), c)
        assertFalse("solo true enciende el cobro", MembresiaConfig.desde(mapOf("habilitada" to "sí"))!!.habilitada)
        assertNull(MembresiaConfig.desde(emptyMap())!!.cobroDesde)
        assertEquals(30, MembresiaConfig.desde(mapOf("duracionDias" to 12.5))!!.duracionDias)
        assertEquals(45, MembresiaConfig.desde(mapOf("duracionDias" to 45L))!!.duracionDias)
    }

    @Test fun sinPrefijoBase64TolerarAmbosFormatos() {
        assertEquals("AAAA", sinPrefijoBase64("AAAA"))
        assertEquals("AAAA", sinPrefijoBase64("data:image/png;base64,AAAA"))
        assertEquals("AAAA", sinPrefijoBase64("data:image/jpeg;base64,AAAA"))
        assertEquals("", sinPrefijoBase64(""))
    }

    // ---------- libre y vigencia ----------
    @Test fun libreSinConfigApagadoOAntesDeCobroDesde() {
        assertTrue(Vigencia.libre(null, ahora))
        assertTrue(Vigencia.libre(cfg(habilitada = false), ahora))
        assertTrue("cobroDesde en el futuro", Vigencia.libre(cfg(cobroDesde = ahora + 1), ahora))
        assertFalse("justo en cobroDesde ya corre el cobro", Vigencia.libre(cfg(cobroDesde = ahora), ahora))
        assertFalse(Vigencia.libre(cfg(), ahora))
        assertTrue("sin cobroDesde nunca empieza", Vigencia.libre(cfg(cobroDesde = null), ahora))
        assertTrue(Vigencia.cobroActivo(cfg(), ahora))
    }

    @Test fun vigenciaLimiteExactoYGracia() {
        val c = cfg()
        assertTrue(Vigencia.estaVigente(ahora + 1, c, ahora))
        assertFalse("venceX = ahora ya no es vigente", Vigencia.estaVigente(ahora, c, ahora))
        assertFalse("sin venceX", Vigencia.estaVigente(0, c, ahora))
        val g = cfg(graciaDias = 2)
        assertTrue(Vigencia.estaVigente(ahora - dia(2) + 1, g, ahora))
        assertFalse("el borde de la gracia ya no cuenta", Vigencia.estaVigente(ahora - dia(2), g, ahora))
        assertFalse("con el cobro apagado nadie está vencido", Vigencia.estaVencida(0, cfg(habilitada = false), ahora))
        assertFalse("antes de cobroDesde nadie está vencido", Vigencia.estaVencida(0, cfg(cobroDesde = ahora + dia(3)), ahora))
    }

    @Test fun vencimientoEfectivoEsMaxDeCobroDesdeYVenceX() {
        assertEquals(500L, Vigencia.vencimientoEfectivo(0, cfg(cobroDesde = 500)))
        assertEquals(900L, Vigencia.vencimientoEfectivo(900, cfg(cobroDesde = 500)))
        assertEquals(700L, Vigencia.vencimientoEfectivo(700, null))
    }

    // ---------- estado ----------
    @Test fun estadoEnElMesGratis() {
        val futuro = cfg(cobroDesde = ahora + dia(20))
        val e1 = Vigencia.estadoDeCuenta(0, futuro, ahora)
        assertEquals(Clave.GRATIS, e1.clave)
        assertEquals("Gratis hasta el 14 de diciembre de 2026", e1.texto)
        assertEquals(Clave.VIGENTE, Vigencia.estadoDeCuenta(ahora + dia(40), futuro, ahora).clave)
    }

    @Test fun estadoVigenteVenceHoyGraciaVencidaYSinMembresia() {
        val c = cfg()
        assertEquals("Vigente hasta el 4 de diciembre de 2026", Vigencia.estadoDeCuenta(ahora + dia(10), c, ahora).texto)
        assertEquals(Clave.VENCE_HOY, Vigencia.estadoDeCuenta(ahora + 3_600_000, c, ahora).clave)
        assertEquals("Vencida el 23 de noviembre de 2026", Vigencia.estadoDeCuenta(ahora - dia(1), c, ahora).texto)
        assertEquals(Clave.SIN_MEMBRESIA, Vigencia.estadoDeCuenta(0, c, ahora).clave)
        assertEquals("Sin membresía", Vigencia.estadoDeCuenta(0, c, ahora).texto)
        assertEquals(Clave.GRACIA, Vigencia.estadoDeCuenta(ahora - dia(1), cfg(graciaDias = 3), ahora).clave)
    }

    @Test fun estadoConElCobroApagado() {
        val apagado = cfg(habilitada = false)
        assertEquals(Clave.LIBRE, Vigencia.estadoDeCuenta(0, apagado, ahora).clave)
        assertEquals(Clave.VIGENTE, Vigencia.estadoDeCuenta(ahora + dia(2), apagado, ahora).clave)
        assertEquals(Clave.LIBRE, Vigencia.estadoDeCuenta(0, null, ahora).clave)
    }

    @Test fun vencePronto7DiasIncluyeMesGratis() {
        val c = cfg()
        assertTrue(Vigencia.vencePronto(ahora + dia(3), c, ahora))
        assertTrue("justo a 7 días entra", Vigencia.vencePronto(ahora + dia(7), c, ahora))
        assertFalse(Vigencia.vencePronto(ahora + dia(7) + 1, c, ahora))
        assertFalse("ya vencida", Vigencia.vencePronto(ahora - 1, c, ahora))
        assertFalse(Vigencia.vencePronto(0, c, ahora))
        assertTrue("en el mes gratis el vencimiento efectivo es cobroDesde", Vigencia.vencePronto(0, cfg(cobroDesde = ahora + dia(5)), ahora))
        assertFalse(Vigencia.vencePronto(0, cfg(cobroDesde = ahora + dia(20)), ahora))
    }

    // ---------- pagos, regalo y ajustes ----------
    @Test fun periodoRenovarAntesSumaAlFinal() {
        val p = Vigencia.periodoDePago(ahora + dia(10), cfg(), ahora)
        assertEquals(ahora + dia(10), p.desde)
        assertEquals(ahora + dia(40), p.hasta)
    }

    @Test fun periodoVencidaOSinMembresiaCuentaDesdeHoy() {
        val v = Vigencia.periodoDePago(ahora - dia(9), cfg(), ahora)
        assertEquals(ahora, v.desde)
        assertEquals(ahora + dia(30), v.hasta)
        assertEquals(ahora, Vigencia.periodoDePago(0, cfg(), ahora).desde)
    }

    @Test fun periodoEnElMesGratisCuentaDesdeCobroDesdeYRespetaLaDuracion() {
        val g = Vigencia.periodoDePago(0, cfg(cobroDesde = ahora + dia(12)), ahora)
        assertEquals("pagar en el mes gratis no desperdicia días", ahora + dia(12), g.desde)
        assertEquals(ahora + dia(42), g.hasta)
        assertEquals(ahora + dia(15), Vigencia.periodoDePago(0, cfg(duracionDias = 15), ahora).hasta)
    }

    @Test fun regaloSumaDesdeHoyODesdeSuVencimiento() {
        val c = cfg()
        assertEquals(Vigencia.Regalo(true, 7, 0, ahora + dia(7)), Vigencia.regaloDeBienvenida(0, c, ahora))
        assertEquals(ahora + dia(10), Vigencia.regaloDeBienvenida(ahora + dia(3), c, ahora).venceNuevo)
        assertEquals(ahora + dia(7), Vigencia.regaloDeBienvenida(ahora - dia(3), c, ahora).venceNuevo)
    }

    @Test fun regaloSoloConElCobroActivo() {
        assertFalse("cobro apagado", Vigencia.regaloDeBienvenida(0, cfg(habilitada = false), ahora).aplica)
        assertFalse("antes de cobroDesde", Vigencia.regaloDeBienvenida(0, cfg(cobroDesde = ahora + dia(2)), ahora).aplica)
        assertFalse(Vigencia.regaloDeBienvenida(0, cfg(diasGratisNuevas = 0), ahora).aplica)
        assertFalse(Vigencia.regaloDeBienvenida(0, null, ahora).aplica)
    }

    @Test fun ajusteSumaDesdeMaxCobroDesdeVenceXYAhora() {
        val c = cfg()
        assertEquals(ahora + dia(15), Vigencia.ajusteManual(ahora + dia(10), 5, c, ahora).venceNuevo)
        assertEquals("vencida: cuenta desde hoy", ahora + dia(5), Vigencia.ajusteManual(ahora - dia(4), 5, c, ahora).venceNuevo)
        assertEquals("se suma encima del mes gratis", ahora + dia(17), Vigencia.ajusteManual(0, 5, cfg(cobroDesde = ahora + dia(12)), ahora).venceNuevo)
    }

    @Test fun ajusteRestaDeVenceXConMinimoCero() {
        val c = cfg()
        assertEquals(ahora + dia(7), Vigencia.ajusteManual(ahora + dia(10), -3, c, ahora).venceNuevo)
        assertEquals("mínimo 0", 0L, Vigencia.ajusteManual(dia(1), -5, c, ahora).venceNuevo)
        assertEquals(0L, Vigencia.ajusteManual(0, -2, c, ahora).venceAnterior)
        assertEquals(123L, Vigencia.ajusteManual(123, 1, null, ahora).venceAnterior)
    }

    // ---------- recibo y búsqueda ----------
    @Test fun reciboTexto() {
        assertEquals("R-000001", Vigencia.reciboTexto(1))
        assertEquals("R-000123", Vigencia.reciboTexto(123))
        assertEquals("R-999999", Vigencia.reciboTexto(999_999))
        assertEquals("R-1000000", Vigencia.reciboTexto(1_000_000))
        for (malo in listOf(0L, -1L, null)) assertEquals("", Vigencia.reciboTexto(malo))
    }

    @Test fun busquedaReciboOperacionCodigoYNombre() {
        assertEquals(Busqueda.Recibo(123), Vigencia.leerBusqueda("R-000123"))
        assertEquals(Busqueda.Recibo(123), Vigencia.leerBusqueda("r-123"))
        assertEquals(Busqueda.Recibo(123), Vigencia.leerBusqueda("123"))
        assertEquals(Busqueda.Operacion("10000001"), Vigencia.leerBusqueda("10000001"))
        assertEquals("conserva los ceros a la izquierda", Busqueda.Operacion("00000001"), Vigencia.leerBusqueda("00000001"))
        assertEquals(Busqueda.Codigo("CC-7K3M9"), Vigencia.leerBusqueda(" cc-7k3m9 "))
        assertEquals(Busqueda.Codigo("CC-7K3M9"), Vigencia.leerBusqueda("CC7K3M9"))
        assertEquals(Busqueda.Nombre("Elena"), Vigencia.leerBusqueda("Elena"))
        assertEquals(Busqueda.Vacia, Vigencia.leerBusqueda("   "))
        assertEquals(Busqueda.Nombre("0"), Vigencia.leerBusqueda("0"))
        assertEquals("9 dígitos no es operación", Busqueda.Nombre("123456789"), Vigencia.leerBusqueda("123456789"))
        assertEquals(Busqueda.Vacia, Vigencia.leerBusqueda(null))
    }

    // ---------- reaplicar ----------
    private fun pago(estado: String = EstadoPago.APROBADO, hasta: Long = 5000) =
        PagoMembresia.desde("p1", mapOf("estado" to estado, "periodoHasta" to hasta))

    @Test fun reaplicarSoloElUltimoAprobadoSinLlegarAlFinYSinAjustes() {
        assertTrue(Vigencia.debeReaplicar(pago(), true, 4000, false))
        assertFalse("ya llegó", Vigencia.debeReaplicar(pago(), true, 5000, false))
        assertFalse(Vigencia.debeReaplicar(pago(), true, 6000, false))
        assertFalse("no es el último", Vigencia.debeReaplicar(pago(), false, 4000, false))
        assertFalse("no deshace un ajuste", Vigencia.debeReaplicar(pago(), true, 4000, true))
        assertFalse(Vigencia.debeReaplicar(pago(EstadoPago.PENDIENTE), true, 0, false))
        assertFalse(Vigencia.debeReaplicar(null, true, 0, false))
        assertFalse("sin periodoHasta", Vigencia.debeReaplicar(pago(hasta = 0), true, 0, false))
        assertTrue(Vigencia.debeReaplicar(pago(), true, 0, false))
    }

    @Test fun vencimientoDeBanner() {
        assertEquals(1234L, Vigencia.vencimientoDeBanner(1234))
        assertEquals(0L, Vigencia.vencimientoDeBanner(0))
        assertEquals(SENTINELA_MS, Vigencia.vencimientoDeBanner(null))
        assertEquals("9999-12-31T00:00:00Z", Instant.ofEpochMilli(SENTINELA_MS).toString())
    }

    // ---------- cuentas ----------
    private fun usuario(id: String, nombre: String = "", v: Boolean = false, c: Boolean = false, vt: Long = 0, vx: Long = 0) =
        Usuario(id, nombre, false, v, c, "", false, "", vt, vx)

    @Test fun cuentasConRolUnaFilaPorRolYListasOrdenadas() {
        val usuarios = listOf(
            usuario("ana", "Ana"),
            usuario("carlos", "Carlos", v = true, vt = ahora + dia(10)),
            usuario("elena", "Elena", v = true, vt = ahora - dia(3)),
            usuario("rita", "Rita", v = true, vt = ahora + dia(5)),
            usuario("dora", "Dora", v = true, c = true, vt = ahora + dia(10), vx = ahora - dia(1)),
            usuario("nora", "Nora", v = true),
            usuario("sin", c = true),
        )
        val filas = cuentasConRol(usuarios)
        assertEquals("ana no tiene rol; dora aparece dos veces", 7, filas.size)
        assertEquals(2, filas.count { it.uid == "dora" })
        assertEquals("Vecino sin nombre", filas.first { it.uid == "sin" }.nombre)
        val k = Vigencia.clasificarCuentas(filas, cfg(), ahora)
        assertEquals(listOf("rita"), k.pronto.map { it.cuenta.uid })
        assertEquals(listOf("dora:taxi", "elena:tienda", "nora:tienda", "sin:taxi"), k.vencidas.map { "${it.cuenta.uid}:${it.cuenta.rol.clave}" })
        assertEquals("con el cobro apagado no hay vencidas", 0, Vigencia.clasificarCuentas(filas, cfg(habilitada = false), ahora).vencidas.size)
    }

    // ---------- fechas ----------
    @Test fun medianocheDeLimaIdaYVuelta() {
        assertEquals(Instant.parse("2026-12-01T05:00:00Z").toEpochMilli(), lima("2026-12-01"))
        assertEquals("2026-12-01", Vigencia.aFechaInputLima(lima("2026-12-01")))
        assertEquals("2028-02-29", Vigencia.aFechaInputLima(lima("2028-02-29")))
        for (malo in listOf("2026-02-31", "2026-13-01", "", null, "01/12/2026", "2026-1-1")) assertNull(malo, Vigencia.medianocheLima(malo))
        assertEquals("", Vigencia.aFechaInputLima(SENTINELA_MS))
        assertEquals("", Vigencia.aFechaInputLima(0))
    }

    @Test fun medianocheDeLimaEsElLimiteDelDia() {
        // A las 23:59 de Lima sigue siendo el mismo día; un milisegundo después es el siguiente.
        val medianoche = lima("2026-12-02")
        assertEquals("2026-12-01", Vigencia.aFechaInputLima(medianoche - 1))
        assertEquals("2026-12-02", Vigencia.aFechaInputLima(medianoche))
        assertTrue(Vigencia.mismoDiaLima(medianoche - 1, lima("2026-12-01")))
        assertFalse(Vigencia.mismoDiaLima(medianoche - 1, medianoche))
    }

    @Test fun diasRestantesYFechaLima() {
        assertEquals(3L, Vigencia.diasRestantes(ahora + dia(3), ahora))
        assertEquals("redondea hacia arriba", 3L, Vigencia.diasRestantes(ahora + dia(3) - 1, ahora))
        assertEquals(-1L, Vigencia.diasRestantes(ahora - dia(1), ahora))
        assertEquals("sin fecha", Vigencia.fechaLima(SENTINELA_MS))
        assertEquals("sin fecha", Vigencia.fechaLima(0))
        assertEquals("las 23:00 de Lima siguen siendo el 24", "24 de diciembre de 2026", Vigencia.fechaLima(Instant.parse("2026-12-25T04:00:00Z").toEpochMilli()))
    }

    @Test fun fechaHoraLima() {
        assertEquals("24 nov 2026, 12:00 p. m.", Vigencia.fechaHoraLima(ahora))
        assertEquals("24 nov 2026, 12:05 a. m.", Vigencia.fechaHoraLima(Instant.parse("2026-11-24T05:05:00Z").toEpochMilli()))
        assertEquals("—", Vigencia.fechaHoraLima(0))
    }

    @Test fun resumenDelCobro() {
        assertEquals(Vigencia.ClaveCobro.SIN_CONFIGURAR, Vigencia.resumenCobro(null, ahora).clave)
        assertEquals(Vigencia.ClaveCobro.APAGADO, Vigencia.resumenCobro(cfg(habilitada = false), ahora).clave)
        val pronto = Vigencia.resumenCobro(cfg(cobroDesde = ahora + dia(20)), ahora)
        assertEquals(Vigencia.ClaveCobro.POR_EMPEZAR, pronto.clave)
        assertTrue(pronto.texto.contains("14 de diciembre de 2026"))
        val activo = Vigencia.resumenCobro(cfg(), ahora)
        assertEquals(Vigencia.ClaveCobro.ACTIVO, activo.clave)
        assertTrue(activo.texto.contains("19 de noviembre de 2026"))
    }

    // ---------- guarda de reloj (plan §5.2) ----------
    @Test fun guardaDeRelojToleraHastaDiezMinutos() {
        assertFalse(Vigencia.relojDesfasado(ahora, ahora))
        assertFalse("justo 10 minutos", Vigencia.relojDesfasado(ahora + 600_000, ahora))
        assertTrue("10 min y 1 ms", Vigencia.relojDesfasado(ahora + 600_001, ahora))
        assertTrue("teléfono atrasado", Vigencia.relojDesfasado(ahora - 600_001, ahora))
        assertFalse(Vigencia.relojDesfasado(ahora - 600_000, ahora))
    }
}
