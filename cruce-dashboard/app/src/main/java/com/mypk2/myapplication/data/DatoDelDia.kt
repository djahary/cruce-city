package com.mypk2.myapplication.data

import java.util.Calendar
import java.util.TimeZone

/**
 * Dato del día común a los tres clientes (decisión 0010 §1), sin escribir en Firestore:
 *
 *     índice = (díaDelAño − 1) mod tamañoDeLaLista     (díaDelAño 1–366, hora de America/Lima)
 *     lista  = appConfig/home.datosEducativos, en su orden guardado
 */
object DatoDelDia {
    private val LIMA: TimeZone = TimeZone.getTimeZone("America/Lima")

    /** Día del año (1–366) en America/Lima para el instante `ahoraMs`. */
    fun diaDelAnio(ahoraMs: Long = System.currentTimeMillis()): Int =
        Calendar.getInstance(LIMA).apply { timeInMillis = ahoraMs }.get(Calendar.DAY_OF_YEAR)

    /** Índice del dato de hoy, o -1 si la lista está vacía. */
    fun indice(tamano: Int, ahoraMs: Long = System.currentTimeMillis()): Int =
        if (tamano <= 0) -1 else (diaDelAnio(ahoraMs) - 1) % tamano

    /** El dato de hoy, o `null` si no hay datos. */
    fun de(datos: List<String>, ahoraMs: Long = System.currentTimeMillis()): String? =
        indice(datos.size, ahoraMs).takeIf { it >= 0 }?.let { datos[it] }
}
