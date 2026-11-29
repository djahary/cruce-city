package com.mypk2.myapplication.data.reportes

/**
 * Lógica pura de la bandeja de **Reportes de la app** (spec 025, plan-admin-movil.md §4). Sin Android: se prueba con JVM.
 * Es la COPIA de los módulos `cruce-dashboard/src/reportes/` del panel web (los archivos .js) (categorías, estados, Android, lectura, filtros y
 * contador) y de las reglas (`sdd/specs/025-reportes-de-problemas/plan-seguridad.md` §1). Si el contrato cambia, se pide allí y se
 * cambia en las dos partes; las pruebas llevan los mismos vectores que el web.
 */

/** Las 7 categorías del contrato (decisión 0018 §4). Los códigos van en minúscula y sin tildes: es lo que aceptan las reglas. */
enum class Categoria(val codigo: String, val etiqueta: String) {
    INSTALACION_ACTUALIZACION("instalacion_actualizacion", "Instalación o actualización"),
    INICIAR_SESION("iniciar_sesion", "Iniciar sesión"),
    MEMBRESIA("membresia", "Membresía"),
    TIENDA("tienda", "Tienda"),
    ITAXI("itaxi", "iTaxi"),
    COMUNIDAD("comunidad", "Comunidad"),
    OTRA("otra", "Otra");

    companion object {
        fun deCodigo(codigo: String?): Categoria? = entries.firstOrNull { it.codigo == codigo }

        /** Nombre en español; un código que no es del contrato se muestra como «Otra». */
        fun etiquetaDe(codigo: String?): String = deCodigo(codigo)?.etiqueta ?: OTRA.etiqueta
    }
}

/** Cómo se pinta un estado (el estado siempre va escrito; el color solo acompaña). */
enum class TonoEstado { ACENTO, INFO, EXITO, NEUTRO }

/** `nuevo → visto → resuelto`, solo hacia adelante (el salto `nuevo → resuelto` vale). */
enum class EstadoReporte(val codigo: String, val etiqueta: String, val tono: TonoEstado) {
    NUEVO("nuevo", "Nuevo", TonoEstado.ACENTO),
    VISTO("visto", "Visto", TonoEstado.INFO),
    RESUELTO("resuelto", "Resuelto", TonoEstado.EXITO);

    /** Estados a los que se puede pasar desde éste (sin volver atrás ni repetir). */
    fun siguientes(): List<EstadoReporte> = entries.drop(ordinal + 1)

    companion object {
        fun deCodigo(codigo: String?): EstadoReporte? = entries.firstOrNull { it.codigo == codigo }

        fun etiquetaDe(codigo: String?): String = deCodigo(codigo)?.etiqueta ?: "Desconocido"
        fun tonoDe(codigo: String?): TonoEstado = deCodigo(codigo)?.tono ?: TonoEstado.NEUTRO

        /** Estados a los que se puede pasar desde el que dice `codigo` (vacío si no se conoce). */
        fun siguientesDe(codigo: String?): List<EstadoReporte> = deCodigo(codigo)?.siguientes().orEmpty()

        /**
         * ¿Se marca «visto» al abrir el detalle? (decisión 0019 #2) Solo si el estado que **leyó la lista** era `nuevo`:
         * nunca sobre `visto` ni `resuelto`.
         */
        fun debeMarcarseVisto(estadoLeido: String?): Boolean = estadoLeido == NUEVO.codigo

        /**
         * Los campos del `update` del administrador: exactamente `estado`, `actualizadoEn` y `actualizadoPor`
         * (las reglas rechazan cualquier otro). `marcaDeTiempo` es el `serverTimestamp()` que pone el repositorio.
         */
        fun cambioDeEstado(nuevo: EstadoReporte, uid: String, marcaDeTiempo: Any): Map<String, Any> =
            mapOf("estado" to nuevo.codigo, "actualizadoEn" to marcaDeTiempo, "actualizadoPor" to uid)
    }
}

/** Nombre comercial de Android a partir de `Build.VERSION.SDK_INT` (`androidSdk`). El mismo cuadro que usa el panel web. */
object NombreAndroid {
    private val NOMBRES = mapOf(
        21 to "5.0", 22 to "5.1", 23 to "6", 24 to "7.0", 25 to "7.1", 26 to "8.0", 27 to "8.1", 28 to "9", 29 to "10", 30 to "11",
        31 to "12", 32 to "12L", 33 to "13", 34 to "14", 35 to "15", 36 to "16",
    )

    /** «Android 14» para 34; un nivel fuera del cuadro se muestra como «API n»; sin número, «Android desconocido». */
    fun de(sdk: Int?): String {
        if (sdk == null || sdk <= 0) return "Android desconocido"
        return NOMBRES[sdk]?.let { "Android $it" } ?: "API $sdk"
    }

    /** «Android 14 (API 34)», o solo «API 99» si no se conoce el nombre. */
    fun completo(sdk: Int?): String = if (sdk != null && NOMBRES.containsKey(sdk)) "${de(sdk)} (API $sdk)" else de(sdk)
}

/** Texto de la bandeja: resumen de la descripción, línea del aparato y contador. */
object TextosReportes {
    /** Primeros `max` caracteres de la descripción en una sola línea, con «…» si se cortó (cuenta caracteres, no unidades UTF-16). */
    fun resumenDe(descripcion: String?, max: Int = 100): String {
        val t = descripcion.orEmpty().replace(Regex("\\s+"), " ").trim()
        val puntos = t.codePoints().toArray()
        if (puntos.size <= max) return t
        return String(puntos, 0, max).trimEnd() + "…"
    }

    /** «1.1 · Android 14 · Samsung SM-A135M»: versión de la app, Android y modelo (lo que falte no deja separadores sueltos). */
    fun lineaDeAparato(appVersionName: String, androidSdk: Int, modelo: String): String =
        listOf(appVersionName, NombreAndroid.de(androidSdk), modelo).filter { it.isNotBlank() }.joinToString(" · ")

    /** Insignia del contador: vacío si no hay (o no se pudo contar), el número hasta 99 y «99+» desde 100. */
    fun contador(n: Int?): String = when {
        n == null || n <= 0 -> ""
        n >= 100 -> "99+"
        else -> n.toString()
    }

    /** Para lectores de pantalla: «3 reportes nuevos». */
    fun contadorAccesible(n: Int?): String = when {
        n == null || n <= 0 -> ""
        n == 1 -> "1 reporte nuevo"
        n >= 100 -> "Más de 99 reportes nuevos"
        else -> "$n reportes nuevos"
    }
}

/** Las cuatro pestañas de estado de la bandeja. `estado == null` es «Todos». */
enum class PestanaReportes(val titulo: String, val estado: EstadoReporte?) {
    NUEVOS("Nuevos", EstadoReporte.NUEVO),
    VISTOS("Vistos", EstadoReporte.VISTO),
    RESUELTOS("Resueltos", EstadoReporte.RESUELTO),
    TODOS("Todos", null),
}

/** Filtros de la bandeja: `null` = sin filtro (todos los estados / todas las categorías). Por omisión, Nuevos. */
data class FiltrosReportes(val estado: EstadoReporte? = EstadoReporte.NUEVO, val categoria: Categoria? = null) {
    /** Descriptor de la consulta (siempre por `creadoEn` descendente) y el índice que pide (§3 del plan; los añade Seguridad). */
    fun consulta(): ConsultaReportes {
        val donde = buildList {
            estado?.let { add("estado" to it.codigo) }
            categoria?.let { add("categoria" to it.codigo) }
        }
        val campos = donde.map { it.first }
        return ConsultaReportes(donde, if (campos.isEmpty()) null else campos.joinToString(" + ") + " + creadoEn")
    }

    /** Mensaje cuando no hay reportes con estos filtros. */
    fun mensajeVacio(): String {
        val deCategoria = if (categoria != null) " de esa categoría" else ""
        return when (estado) {
            EstadoReporte.NUEVO -> "No hay reportes nuevos$deCategoria."
            EstadoReporte.VISTO -> "No hay reportes vistos$deCategoria."
            EstadoReporte.RESUELTO -> "No hay reportes resueltos$deCategoria."
            null -> if (categoria != null) "Todavía no hay reportes de esa categoría." else "Todavía no hay reportes."
        }
    }
}

/** `donde` = pares campo-valor con `==`; `indice` = índice compuesto necesario (nulo si basta el automático de `creadoEn`). */
data class ConsultaReportes(val donde: List<Pair<String, String>>, val indice: String?)
