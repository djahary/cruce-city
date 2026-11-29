package com.cruceelmilagro.app.data.reportes

import java.util.Locale

/**
 * Lógica pura de los reportes de problemas (spec 025, decisiones 0018 y su adenda; contrato de campos en
 * `sdd/specs/025-reportes-de-problemas/plan-seguridad.md` §1). Sin Android: se prueba en JVM.
 */

/** Las 7 categorías (decisión 0018 §4). El `id` es lo que aceptan las reglas; el texto en español va en `strings.xml` (`reporte_categoria_*`). */
enum class Categoria(val id: String) {
    INSTALACION_ACTUALIZACION("instalacion_actualizacion"),
    INICIAR_SESION("iniciar_sesion"),
    MEMBRESIA("membresia"),
    TIENDA("tienda"),
    ITAXI("itaxi"),
    COMUNIDAD("comunidad"),
    OTRA("otra");

    companion object {
        fun desde(id: String?): Categoria? = values().firstOrNull { it.id == id }
    }
}

enum class EstadoReporte {
    NUEVO, VISTO, RESUELTO;

    companion object {
        /** Cualquier valor desconocido se trata como «Nuevo»: la lista nunca falla. */
        fun desde(texto: String?): EstadoReporte = when (texto) {
            "visto" -> VISTO
            "resuelto" -> RESUELTO
            else -> NUEVO
        }
    }
}

enum class ResultadoTexto { OK, MUY_CORTA, MUY_LARGA, CONTACTO_PERSONAL }

object ReporteLogica {
    const val DESCRIPCION_MIN = 10
    const val DESCRIPCION_MAX = 500
    const val NOMBRE_MAX = 80
    const val MODELO_MAX = 80
    const val VERSION_NAME_MAX = 30

    /** Caracteres que se ignoran al buscar un teléfono: «999 999 999», «999-999-999», «999.999.999», «(999) 999 999». */
    private fun esSeparador(c: Char) = c.isWhitespace() || c == '-' || c == '.' || c == '(' || c == ')'

    /**
     * ¿Hay un teléfono o un correo? **Más estricto que las reglas** a propósito (0018 §5): las reglas buscan 9 dígitos seguidos o una
     * arroba; aquí además se ignoran espacios, guiones, puntos y paréntesis entre los dígitos.
     */
    fun tieneContactoPersonal(texto: String): Boolean {
        if (texto.contains('@')) return true
        var seguidos = 0
        for (c in texto) {
            when {
                c in '0'..'9' -> if (++seguidos >= 9) return true
                esSeparador(c) -> Unit            // no corta la racha
                else -> seguidos = 0
            }
        }
        return false
    }

    /** Valida la descripción tal como la comprueban las reglas (10–500 caracteres, sin teléfono ni correo). El texto se recorta. */
    fun validarDescripcion(texto: String): ResultadoTexto {
        val t = texto.trim()
        val largo = t.codePointCount(0, t.length)
        return when {
            largo < DESCRIPCION_MIN -> ResultadoTexto.MUY_CORTA
            largo > DESCRIPCION_MAX -> ResultadoTexto.MUY_LARGA
            tieneContactoPersonal(t) -> ResultadoTexto.CONTACTO_PERSONAL
            else -> ResultadoTexto.OK
        }
    }

    // ───────────── Datos técnicos que añade la app sola ─────────────

    data class DatosTecnicos(val appVersionName: String, val appVersionCode: Long, val androidSdk: Int, val modelo: String)

    /** Nombre comercial de Android a partir del nivel de API (solo para mostrar al vecino). */
    fun nombreAndroid(sdk: Int): String = when (sdk) {
        26 -> "8.0"; 27 -> "8.1"; 28 -> "9"; 29 -> "10"; 30 -> "11"; 31 -> "12"; 32 -> "12L"
        33 -> "13"; 34 -> "14"; 35 -> "15"; 36 -> "16"
        else -> "API $sdk"
    }

    fun datosTecnicos(versionName: String?, versionCode: Long, sdk: Int, fabricante: String?, modelo: String?): DatosTecnicos {
        val f = fabricante.orEmpty().trim()
        val m = modelo.orEmpty().trim()
        // Muchos teléfonos repiten la marca en el modelo («samsung SM-A155» / «Samsung»): no se duplica
        val completo = when {
            m.isEmpty() -> f
            f.isEmpty() || m.startsWith(f, ignoreCase = true) -> m
            else -> "$f $m"
        }.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
        return DatosTecnicos(
            appVersionName = versionName.orEmpty().trim().ifBlank { "?" }.take(VERSION_NAME_MAX),
            appVersionCode = versionCode.coerceIn(1L, 2_100_000_000L),
            androidSdk = sdk.coerceIn(21, 99),
            modelo = completo.ifBlank { "Desconocido" }.take(MODELO_MAX)
        )
    }

    /** «Cruce City 1.3 (26112503) · Android 16 (API 36) · Samsung SM-A155» — lo que se le enseña al vecino antes de enviar. */
    fun textoSeEnviara(d: DatosTecnicos): String =
        "Cruce City ${d.appVersionName} (${d.appVersionCode}) · Android ${nombreAndroid(d.androidSdk)} (API ${d.androidSdk}) · ${d.modelo}"
}

// ───────────── Freno por vecino: 10 minutos entre reportes y 5 por ventana móvil de 24 h (plan-seguridad §1.3) ─────────────

/** Lo que dice `reportes_app_limite/{uid}`: `ultimoEn`, `desde` (inicio de la ventana) y `n`, en milisegundos. */
data class LimiteReportes(val ultimoEnMs: Long, val desdeMs: Long, val n: Int)

/** `DENTRO`: sigue la ventana (`desde` copiado, `n + 1`). `NUEVA`: abre ventana (`desde` = hora del servidor, `n = 1`). */
enum class Rama { DENTRO, NUEVA }

sealed class DecisionLimite {
    data class Enviar(val rama: Rama) : DecisionLimite()
    /** Menos de 10 minutos desde el último reporte. */
    data class Espera(val minutos: Int) : DecisionLimite()
    /** Ya van 5 en la ventana: se puede volver a enviar a partir de [hastaMs] (`desde + 24 h`; se muestra en la hora del teléfono). */
    data class LlenoHasta(val hastaMs: Long) : DecisionLimite()
}

object LimiteLogica {
    const val MIN_ENTRE_REPORTES_MS = 10L * 60 * 1000
    const val VENTANA_MS = 24L * 60 * 60 * 1000
    const val MAX_POR_VENTANA = 5

    /** Decide con el reloj del teléfono. Las reglas lo repiten con el del servidor; si discrepan, se reintenta con [otraRama]. */
    fun decidir(limite: LimiteReportes?, ahoraMs: Long): DecisionLimite {
        if (limite == null) return DecisionLimite.Enviar(Rama.NUEVA)
        val dentro = ahoraMs < limite.desdeMs + VENTANA_MS
        if (dentro && limite.n >= MAX_POR_VENTANA) return DecisionLimite.LlenoHasta(limite.desdeMs + VENTANA_MS)
        // Las reglas piden «más de 10 minutos»: con exactamente 10 todavía no
        val faltaMs = limite.ultimoEnMs + MIN_ENTRE_REPORTES_MS - ahoraMs
        if (faltaMs >= 0) return DecisionLimite.Espera(((faltaMs + 59_999) / 60_000).toInt().coerceAtLeast(1))
        return DecisionLimite.Enviar(if (dentro) Rama.DENTRO else Rama.NUEVA)
    }

    fun otraRama(rama: Rama): Rama = if (rama == Rama.DENTRO) Rama.NUEVA else Rama.DENTRO

    /**
     * Tras un rechazo: ¿con qué rama se reintenta (una sola vez)? `null` si no tiene sentido (la nueva lectura ya manda esperar o
     * está lleno, o la otra rama es «dentro» sin ventana previa).
     */
    fun ramaDeReintento(primera: Rama, limite: LimiteReportes?, ahoraMs: Long): Rama? {
        if (decidir(limite, ahoraMs) !is DecisionLimite.Enviar) return null
        val otra = otraRama(primera)
        if (otra == Rama.DENTRO && (limite == null || limite.n >= MAX_POR_VENTANA)) return null
        return otra
    }

    /**
     * Tercer y último intento (decisión 0025 §5, R7): tras la pausa y una nueva lectura, la rama la decide [decidir] con el reloj de
     * ahora (**no** «la otra»). `null` si ya no corresponde enviar (hay que esperar o la ventana está llena): se muestra eso.
     */
    fun ramaDelUltimoIntento(releido: LimiteReportes?, ahoraMs: Long): Rama? =
        (decidir(releido, ahoraMs) as? DecisionLimite.Enviar)?.rama

    /** `n` que se escribe en el lote para una rama. */
    fun nSiguiente(rama: Rama, limite: LimiteReportes?): Int = if (rama == Rama.DENTRO) (limite?.n ?: 0) + 1 else 1
}
