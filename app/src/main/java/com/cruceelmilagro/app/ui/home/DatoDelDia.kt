package com.cruceelmilagro.app.ui.home

import java.time.Instant
import java.time.ZoneId

/**
 * Dato del día común a los tres clientes (decisión 0010 §1; spec 004 T4.0). No se guarda nada en Firestore:
 *
 *     índice = (díaDelAño − 1) mod tamañoDeLaLista     (díaDelAño 1–366 en la zona America/Lima)
 *     lista  = appConfig/home.datosEducativos, en su orden guardado
 *
 * Mismo resultado que el panel web (`datoDelDia.js`) y el admin móvil (`DatoDelDia.kt`).
 * America/Lima es UTC−5 todo el año (sin horario de verano).
 */
object DatoDelDia {
    private val LIMA: ZoneId = ZoneId.of("America/Lima")

    const val TEXTO_POR_DEFECTO = "El Cruce el Milagro es nuestro hogar."

    /** Día del año (1–366) en America/Lima para el instante `ahoraMs`. */
    fun diaDelAnio(ahoraMs: Long = System.currentTimeMillis()): Int =
        Instant.ofEpochMilli(ahoraMs).atZone(LIMA).dayOfYear

    /** Índice (0-based) del dato de hoy, o -1 si la lista está vacía. */
    fun indice(tamano: Int, ahoraMs: Long = System.currentTimeMillis()): Int =
        if (tamano <= 0) -1 else (diaDelAnio(ahoraMs) - 1) % tamano

    /** El dato de hoy, o `null` si no hay datos. */
    fun de(datos: List<String>, ahoraMs: Long = System.currentTimeMillis()): String? =
        indice(datos.size, ahoraMs).takeIf { it >= 0 }?.let { datos[it] }
}
