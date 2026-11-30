package com.mypk2.myapplication.data.carteles

import com.mypk2.myapplication.data.membresia.Vigencia

/**
 * Decisión 0034 · Cartel de Inicio: las reglas del panel, en un módulo PURO (sin Firebase ni Android) para probarlas con JVM.
 * Mismas reglas que el panel web: título de 2 a 80, `desde` < `hasta`, destino de una lista cerrada, imagen obligatoria al crear,
 * y como máximo 3 carteles activos a la vez (que se cruzan en fechas). Las fechas se eligen por DÍA (hora de Lima):
 * `desde` = medianoche del primer día y `hasta` = medianoche del día SIGUIENTE al último (el último día se muestra entero).
 */
object CartelReglas {
    const val TITULO_MIN = 2
    const val TITULO_MAX = 80
    const val MAX_ACTIVOS = 3
    const val DIA_MS = 86_400_000L

    /** Lado largo de la imagen del cartel y su tope en caracteres de base64 (la escalera de la 0032 con otro lado). */
    const val LADO_IMAGEN = 1280
    const val TOPE_IMAGEN = 300_000

    /** Calidades JPEG de la imagen del cartel, de mayor a menor (q 80 → 50). */
    val CALIDADES = intArrayOf(80, 70, 60, 50)

    /** A dónde lleva el cartel al tocarlo (lista cerrada de la adenda de la 0034). Un valor que la app no conozca se trata como [NINGUNO]. */
    enum class Destino(val clave: String, val etiqueta: String, val boton: String?) {
        NINGUNO("ninguno", "No lleva a ningún lado", null),
        TIENDA("tienda", "La Tienda", "Ir a la Tienda"),
        MURO("muro", "Comunidad › Muro Comunitario", "Ir al Muro Comunitario"),
        ITAXI("itaxi", "iTaxi", "Pedir mototaxi"),
        NOTICIAS("noticias", "Noticias", "Ver noticias"),
        OBRAS("obras", "Obras", "Ver obras"),
        DIRECTORIO("directorio", "El Directorio", "Ver el Directorio"),
        RECLAMOS("reclamos", "Reclamos", "Hacer un reclamo");

        companion object {
            val claves: List<String> = entries.map { it.clave }
        }
    }

    /** El destino de una clave guardada; una clave desconocida o vacía = [Destino.NINGUNO]. */
    fun destinoDe(clave: String?): Destino = Destino.entries.firstOrNull { it.clave == clave } ?: Destino.NINGUNO

    // ---------- Validación del formulario ----------
    /** Lo que escribe quien administra: los días como AAAA-MM-DD (campo de fecha). */
    data class Formulario(
        val titulo: String,
        val primerDia: String,
        val ultimoDia: String,
        val destino: String,
        val hayImagen: Boolean,
    )

    /** Lo que se guarda en `carteles/{id}` (sin la versión de la imagen ni `activo`, que deciden otras partes). */
    data class Valido(val titulo: String, val desde: Long, val hasta: Long, val destino: String)

    data class Resultado(val errores: Map<String, String>, val valor: Valido?)

    private fun largo(s: String) = s.codePointCount(0, s.length)

    fun validar(f: Formulario): Resultado {
        val e = linkedMapOf<String, String>()
        val titulo = f.titulo.trim()
        when {
            titulo.isEmpty() -> e["titulo"] = "Escribe el título (sirve de descripción de la imagen)."
            largo(titulo) < TITULO_MIN -> e["titulo"] = "Escribe al menos $TITULO_MIN letras."
            largo(titulo) > TITULO_MAX -> e["titulo"] = "El título admite hasta $TITULO_MAX caracteres."
        }
        val desde = Vigencia.medianocheLima(f.primerDia)
        val ultimo = Vigencia.medianocheLima(f.ultimoDia)
        if (desde == null) e["primerDia"] = "Elige el primer día."
        if (ultimo == null) e["ultimoDia"] = "Elige el último día."
        if (desde != null && ultimo != null && ultimo < desde) e["ultimoDia"] = "El último día no puede ser antes del primero."
        if (f.destino !in Destino.claves) e["destino"] = "Elige a dónde lleva el cartel."
        if (!f.hayImagen) e["imagen"] = "Elige la imagen del cartel."
        val valor = if (e.isEmpty()) Valido(titulo, desde!!, ultimo!! + DIA_MS, f.destino) else null
        return Resultado(e, valor)
    }

    /** Atajos «Hoy, 1 día», «3 días» y «7 días»: el primer día es hoy y el último es hoy + (días − 1). Devuelve (primerDia, ultimoDia). */
    fun atajo(dias: Int, ahora: Long): Pair<String, String> {
        val hoy = Vigencia.aFechaInputLima(ahora)
        val ultimoMs = (Vigencia.medianocheLima(hoy) ?: 0L) + (dias - 1).coerceAtLeast(0) * DIA_MS
        return hoy to Vigencia.aFechaInputLima(ultimoMs)
    }

    /** El último día mostrado de un `hasta` guardado (el día anterior a la medianoche que marca el fin). */
    fun ultimoDiaDe(hasta: Long): String = Vigencia.aFechaInputLima(hasta - 1)

    // ---------- Estado ----------
    enum class Estado(val texto: String) {
        SE_MUESTRA_HOY("Se muestra hoy"),
        PROGRAMADO("Programado"),
        TERMINADO("Terminado"),
        APAGADO("Apagado"),
    }

    /** Apagado manda; luego Terminado (ya pasó `hasta`), Programado (aún no llega `desde`) y, si no, Se muestra hoy. */
    fun estado(activo: Boolean, desde: Long, hasta: Long, ahora: Long): Estado = when {
        !activo -> Estado.APAGADO
        ahora >= hasta -> Estado.TERMINADO
        ahora < desde -> Estado.PROGRAMADO
        else -> Estado.SE_MUESTRA_HOY
    }

    // ---------- Máximo de 3 activos a la vez ----------
    /** Un cartel para contar: solo importan los activos. */
    data class Rango(val id: String, val activo: Boolean, val desde: Long, val hasta: Long)

    /**
     * ¿Guardar `candidato` activo dejaría más de [max] carteles activos al mismo tiempo en algún momento futuro?
     * Solo cuenta el tramo que todavía no pasó (de `ahora` en adelante) y los otros carteles activos (el mismo `id` no se cuenta a sí mismo).
     */
    fun excedeMaximo(candidato: Rango, otros: List<Rango>, ahora: Long, max: Int = MAX_ACTIVOS): Boolean {
        if (!candidato.activo) return false
        val ini = maxOf(candidato.desde, ahora)
        val fin = candidato.hasta
        if (fin <= ini) return false
        // Eventos (+1 al empezar, −1 al terminar) de los otros activos, recortados al tramo del candidato; el fin va antes que el inicio si coinciden.
        val eventos = mutableListOf<Pair<Long, Int>>()
        for (o in otros) {
            if (!o.activo || o.id == candidato.id) continue
            val a = maxOf(o.desde, ini)
            val b = minOf(o.hasta, fin)
            if (b <= a) continue
            eventos += a to 1
            eventos += b to -1
        }
        var enCurso = 0
        for ((_, d) in eventos.sortedWith(compareBy({ it.first }, { it.second }))) {
            enCurso += d
            if (enCurso >= max) return true
        }
        return false
    }

    const val MENSAJE_MAXIMO = "Ya hay 3 carteles activos en esas fechas. Apaga uno o cambia los días para guardar este."
}
