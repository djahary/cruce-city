package com.cruceelmilagro.app.data.reportes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReporteLogicaTest {

    private fun texto(n: Int) = "a".repeat(n)
    private fun valida(t: String) = ReporteLogica.validarDescripcion(t)

    // ───────── categorías y estados ─────────

    @Test fun lasSieteCategoriasCoincidenConElContrato() {
        assertEquals(
            listOf("instalacion_actualizacion", "iniciar_sesion", "membresia", "tienda", "itaxi", "comunidad", "otra"),
            Categoria.values().map { it.id }
        )
        assertEquals(Categoria.MEMBRESIA, Categoria.desde("membresia"))
        assertNull(Categoria.desde("Tienda"))      // con mayúscula no vale
        assertNull(Categoria.desde(null))
    }

    @Test fun elEstadoDesconocidoSeTrataComoNuevo() {
        assertEquals(EstadoReporte.NUEVO, EstadoReporte.desde("nuevo"))
        assertEquals(EstadoReporte.VISTO, EstadoReporte.desde("visto"))
        assertEquals(EstadoReporte.RESUELTO, EstadoReporte.desde("resuelto"))
        assertEquals(EstadoReporte.NUEVO, EstadoReporte.desde("archivado"))
        assertEquals(EstadoReporte.NUEVO, EstadoReporte.desde(null))
    }

    // ───────── descripción: 10 a 500 y sin teléfonos ni correos ─────────

    @Test fun de9CaracteresEsMuyCortaYDe10Vale() {
        assertEquals(ResultadoTexto.MUY_CORTA, valida(texto(9)))
        assertEquals(ResultadoTexto.OK, valida(texto(10)))
    }

    @Test fun de500ValeYDe501EsMuyLarga() {
        assertEquals(ResultadoTexto.OK, valida(texto(500)))
        assertEquals(ResultadoTexto.MUY_LARGA, valida(texto(501)))
    }

    @Test fun losEspaciosDeLosBordesNoCuentan() {
        assertEquals(ResultadoTexto.MUY_CORTA, valida("   " + texto(9) + "   "))
        assertEquals(ResultadoTexto.MUY_CORTA, valida(""))
    }

    @Test fun cuentaCaracteresNoUnidadesUtf16() {
        // 10 emojis = 10 caracteres (20 unidades UTF-16): valen
        assertEquals(ResultadoTexto.OK, valida("😀".repeat(10)))
        assertEquals(ResultadoTexto.MUY_CORTA, valida("😀".repeat(9)))
    }

    @Test fun tildesYEnnesYSaltosDeLineaValen() {
        assertEquals(ResultadoTexto.OK, valida("No puedo iniciar sesión\ny la contraseña no me deja pasar, año nuevo"))
    }

    @Test fun ochoDigitosValenYNueveSeBloquean() {
        assertEquals(ResultadoTexto.OK, valida("Mi código es 12345678 y no entra"))
        assertEquals(ResultadoTexto.CONTACTO_PERSONAL, valida("Llámame al 987654321 por favor"))
    }

    @Test fun losTelefonosConSeparadoresSeBloquean() {
        for (t in listOf(
            "Llámame al 987 654 321 por favor",
            "Mi número es 987-654-321 gracias",
            "Escríbeme al 987.654.321 si puedes",
            "Mi celular (987) 654 321 es este",
            "Es el 9 8 7 6 5 4 3 2 1 dime algo",
            "Línea uno\n987654\n321 de nuevo"           // el celular partido por un salto de línea
        )) assertEquals(t, ResultadoTexto.CONTACTO_PERSONAL, valida(t))
    }

    @Test fun losDigitosSeparadosPorLetrasNoSumanNueve() {
        assertEquals(ResultadoTexto.OK, valida("Tengo 3 productos, 4 ventas y 2 pedidos sin ver"))
        assertEquals(ResultadoTexto.OK, valida("Paso 1234 luego error 5678 después nada más"))
    }

    @Test fun cualquierArrobaSeBloquea() {
        assertEquals(ResultadoTexto.CONTACTO_PERSONAL, valida("Escríbanme a ana@correo.com por favor"))
        assertEquals(ResultadoTexto.CONTACTO_PERSONAL, valida("Mi usuario es @ana y no puedo entrar"))
    }

    @Test fun losDigitosNoLatinosNoCuentanComoTelefono() {
        // Las reglas solo cuentan 0-9: dígitos de otros alfabetos no se confunden con un teléfono
        assertEquals(ResultadoTexto.OK, valida("Número ٩٨٧٦٥٤٣٢١ en árabe, solo un ejemplo"))
    }

    // ───────── datos técnicos ─────────

    @Test fun losDatosTecnicosSeAcotanALosLimitesDelContrato() {
        val d = ReporteLogica.datosTecnicos("1.3".repeat(20), 26112503L, 36, "samsung", "SM-A155")
        assertEquals(30, d.appVersionName.length)
        assertEquals(26112503L, d.appVersionCode)
        assertEquals(36, d.androidSdk)
        assertEquals("Samsung SM-A155", d.modelo)
        assertEquals(80, ReporteLogica.datosTecnicos("1", 1, 30, "x".repeat(60), "y".repeat(60)).modelo.length)
    }

    @Test fun laMarcaRepetidaEnElModeloNoSeDuplica() {
        assertEquals("Xiaomi 2201123G", ReporteLogica.datosTecnicos("1.0", 1, 33, "Xiaomi", "Xiaomi 2201123G").modelo)
        assertEquals("Motorola moto g", ReporteLogica.datosTecnicos("1.0", 1, 33, "Motorola", "moto g").modelo)
    }

    @Test fun losVaciosTienenValorPorDefecto() {
        val d = ReporteLogica.datosTecnicos(null, 0, 10, null, "")
        assertEquals("?", d.appVersionName)
        assertEquals(1L, d.appVersionCode)       // las reglas piden ≥ 1
        assertEquals(21, d.androidSdk)           // y 21–99
        assertEquals("Desconocido", d.modelo)
    }

    @Test fun elTextoParaElVecinoNombraAndroidYModelo() {
        val d = ReporteLogica.datosTecnicos("1.3", 26112503L, 36, "samsung", "SM-A155")
        assertEquals("Cruce City 1.3 (26112503) · Android 16 (API 36) · Samsung SM-A155", ReporteLogica.textoSeEnviara(d))
        assertEquals("API 40", ReporteLogica.nombreAndroid(40))
    }

    // ───────── freno: 10 minutos y 5 por ventana de 24 h ─────────

    private val min = 60_000L
    private val h = 60 * min
    private fun limite(ultimoHace: Long, desdeHace: Long, n: Int, ahora: Long) =
        LimiteReportes(ultimoEnMs = ahora - ultimoHace, desdeMs = ahora - desdeHace, n = n)

    @Test fun sinDocumentoSeAbreVentanaNueva() {
        assertEquals(DecisionLimite.Enviar(Rama.NUEVA), LimiteLogica.decidir(null, 1_000_000L))
    }

    @Test fun dentroDeLaVentanaSigueConDesdeCopiado() {
        val ahora = 100 * h
        assertEquals(DecisionLimite.Enviar(Rama.DENTRO), LimiteLogica.decidir(limite(11 * min, 2 * h, 3, ahora), ahora))
    }

    @Test fun elQuintoSiPeroElSextoNoConSuHoraDeDesbloqueo() {
        val ahora = 100 * h
        assertEquals(DecisionLimite.Enviar(Rama.DENTRO), LimiteLogica.decidir(limite(11 * min, 2 * h, 4, ahora), ahora))
        val lleno = limite(11 * min, 2 * h, 5, ahora)
        assertEquals(DecisionLimite.LlenoHasta(lleno.desdeMs + 24 * h), LimiteLogica.decidir(lleno, ahora))
    }

    @Test fun pasadaLaVentanaVuelveAUno() {
        val ahora = 100 * h
        assertEquals(DecisionLimite.Enviar(Rama.NUEVA), LimiteLogica.decidir(limite(11 * min, 24 * h + 1, 5, ahora), ahora))
        assertEquals(1, LimiteLogica.nSiguiente(Rama.NUEVA, limite(11 * min, 25 * h, 5, ahora)))
    }

    @Test fun enElBordeExactoDeLas24HorasYaEsVentanaNueva() {
        val ahora = 100 * h
        // ahora == desde + 24 h → las reglas dicen «ahora ≥ desde + 24 h» = vencida
        assertEquals(DecisionLimite.Enviar(Rama.NUEVA), LimiteLogica.decidir(limite(11 * min, 24 * h, 5, ahora), ahora))
        assertEquals(DecisionLimite.LlenoHasta(ahora + 1), LimiteLogica.decidir(limite(11 * min, 24 * h - 1, 5, ahora), ahora))
    }

    @Test fun conMenosDe10MinutosHayQueEsperarYConExactamente10Todavia() {
        val ahora = 100 * h
        assertEquals(DecisionLimite.Espera(1), LimiteLogica.decidir(limite(9 * min + 1_000, 2 * h, 1, ahora), ahora))
        assertEquals(DecisionLimite.Espera(9), LimiteLogica.decidir(limite(1 * min, 2 * h, 1, ahora), ahora))
        assertEquals(DecisionLimite.Espera(1), LimiteLogica.decidir(limite(10 * min, 2 * h, 1, ahora), ahora))      // «más de» 10
        assertEquals(DecisionLimite.Enviar(Rama.DENTRO), LimiteLogica.decidir(limite(10 * min + 1, 2 * h, 1, ahora), ahora))
    }

    @Test fun cuandoEstaLlenoMandaElDesbloqueoAunqueSeaReciente() {
        val ahora = 100 * h
        assertTrue(LimiteLogica.decidir(limite(2 * min, 1 * h, 5, ahora), ahora) is DecisionLimite.LlenoHasta)
    }

    @Test fun elSiguienteNDependeDeLaRama() {
        val l = LimiteReportes(0, 0, 3)
        assertEquals(4, LimiteLogica.nSiguiente(Rama.DENTRO, l))
        assertEquals(1, LimiteLogica.nSiguiente(Rama.NUEVA, l))
        assertEquals(1, LimiteLogica.nSiguiente(Rama.DENTRO, null))     // sin documento
    }

    @Test fun elReintentoUsaLaOtraRamaSoloSiTieneSentido() {
        val ahora = 100 * h
        val dentro = limite(11 * min, 2 * h, 2, ahora)
        // Se eligió DENTRO y el servidor rechazó (reloj corrido cerca del borde): reintento con NUEVA
        assertEquals(Rama.NUEVA, LimiteLogica.ramaDeReintento(Rama.DENTRO, dentro, ahora))
        // Se eligió NUEVA y rechazó: la otra es DENTRO, válida porque hay ventana con cupo
        assertEquals(Rama.DENTRO, LimiteLogica.ramaDeReintento(Rama.NUEVA, dentro, ahora))
        // Sin documento no existe «dentro»
        assertNull(LimiteLogica.ramaDeReintento(Rama.NUEVA, null, ahora))
        // Si al releer manda esperar o está lleno, no se reintenta
        assertNull(LimiteLogica.ramaDeReintento(Rama.DENTRO, limite(1 * min, 2 * h, 2, ahora), ahora))
        assertNull(LimiteLogica.ramaDeReintento(Rama.DENTRO, limite(11 * min, 2 * h, 5, ahora), ahora))
    }

    @Test fun elRelojAdelantadoOAtrasadoDelTelefonoCambiaLaRamaPeroElReintentoLaCorrige() {
        val servidor = 100 * h
        val l = limite(11 * min, 24 * h - 30_000, 3, servidor)         // el servidor aún está dentro de la ventana (faltan 30 s)
        val relojAdelantado = servidor + 60_000                          // el teléfono cree que ya venció
        assertEquals(DecisionLimite.Enviar(Rama.NUEVA), LimiteLogica.decidir(l, relojAdelantado))
        // Las reglas (reloj del servidor) rechazan NUEVA; se relee y el reintento va con DENTRO
        assertEquals(Rama.DENTRO, LimiteLogica.ramaDeReintento(Rama.NUEVA, l, servidor))
    }

    @Test fun elUltimoIntentoUsaLaRamaQueDecideElReloj_noLaOtra() {
        val ahora = 100 * h
        val vence = 24 * h                       // antigüedad de `desde` respecto de ahora
        // Justo antes del vencimiento: sigue DENTRO
        assertEquals(Rama.DENTRO, LimiteLogica.ramaDelUltimoIntento(limite(11 * min, vence - 1, 2, ahora), ahora))
        // En el instante del vencimiento ya no está dentro (decidir usa «<»): abre ventana NUEVA
        assertEquals(Rama.NUEVA, LimiteLogica.ramaDelUltimoIntento(limite(11 * min, vence, 2, ahora), ahora))
        // Después del vencimiento: NUEVA, aunque haya 5 (la ventana ya acabó)
        assertEquals(Rama.NUEVA, LimiteLogica.ramaDelUltimoIntento(limite(11 * min, vence + 1, 5, ahora), ahora))
        // Dentro con 5: ya no corresponde enviar; menos de 10 min desde el último: tampoco
        assertNull(LimiteLogica.ramaDelUltimoIntento(limite(11 * min, vence - 1, 5, ahora), ahora))
        assertNull(LimiteLogica.ramaDelUltimoIntento(limite(1 * min, vence + 1, 2, ahora), ahora))
        // Sin documento: NUEVA
        assertEquals(Rama.NUEVA, LimiteLogica.ramaDelUltimoIntento(null, ahora))
    }

    @Test fun elRelojAdelantadoOAtrasadoNoCambiaLaRamaDelUltimoIntentoSiSeReleeConElMismoReloj() {
        val servidor = 100 * h
        val l = limite(20 * min, 24 * h - 30_000, 3, servidor)    // al servidor le faltan 30 s
        val adelantado = servidor + 60_000
        val atrasado = servidor - 60_000
        assertEquals(Rama.NUEVA, LimiteLogica.ramaDelUltimoIntento(l, adelantado))
        assertEquals(Rama.DENTRO, LimiteLogica.ramaDelUltimoIntento(l, atrasado))
        assertEquals(Rama.DENTRO, LimiteLogica.ramaDelUltimoIntento(l, servidor))
    }

    @Test fun losLimitesDelContratoSonLosDeLaDecision() {
        assertEquals(10 * 60_000L, LimiteLogica.MIN_ENTRE_REPORTES_MS)
        assertEquals(24 * 3_600_000L, LimiteLogica.VENTANA_MS)
        assertEquals(5, LimiteLogica.MAX_POR_VENTANA)
        assertFalse(ReporteLogica.DESCRIPCION_MIN > ReporteLogica.DESCRIPCION_MAX)
    }
}
