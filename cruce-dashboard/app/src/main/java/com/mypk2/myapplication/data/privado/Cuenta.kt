package com.mypk2.myapplication.data.privado

/**
 * Spec 026 · lo que el administrador hace con la cuenta de un vecino: «Corregir teléfono» y «Liberar DNI». Módulo PURO, copia de
 * `cruce-dashboard/src/privado/cuenta.js`. Contrato (`sdd/specs/026-registro-con-google/spec.md` §3 y §4):
 *  - Corregir teléfono = `update` de `users/{uid}/privado/datos` con SOLO `telefono` (9 dígitos que empiezan por 9; declarado, no verificado).
 *  - Liberar DNI = `delete` de `dnis/{dni}` (8 dígitos) tras comprobar a la persona. Solo el admin lee y borra esos documentos.
 */
object Cuenta {
    const val LEYENDA_TELEFONO = "declarado, no verificado"

    /** Resultado de validar el teléfono: el número normalizado, o el mensaje en español. */
    data class Telefono(val ok: Boolean, val valor: String = "", val error: String = "")

    /** Teléfono escrito por el administrador → número normalizado (sin espacios ni guiones) o mensaje en español. */
    fun validarTelefonoDeclarado(valor: String?): Telefono {
        val limpio = valor.orEmpty().replace(Regex("[\\s-]"), "")
        return when {
            limpio.isEmpty() -> Telefono(false, error = "Escribe el número de celular.")
            !Regex("^[0-9]+$").matches(limpio) -> Telefono(false, error = "Usa solo números, sin letras ni signos.")
            limpio.length != 9 -> Telefono(false, error = "El celular debe tener 9 números.")
            limpio[0] != '9' -> Telefono(false, error = "El celular debe empezar con 9.")
            else -> Telefono(true, valor = limpio)
        }
    }

    /** Los campos del `update` de «Corregir teléfono»: SOLO `telefono`. */
    fun cambioDeTelefono(telefono: String): Map<String, Any> = mapOf("telefono" to telefono)

    /** DNI de 8 dígitos (el id de `dnis/{dni}`), tal cual: sin espacios. */
    fun esDniValido(dni: String?): Boolean = dni != null && Regex("^[0-9]{8}$").matches(dni)

    /** ¿Tiene sentido ofrecer «Liberar DNI» a este vecino? (hay un DNI de 8 dígitos leído de sus datos privados). */
    fun puedeLiberarDni(dni: String?): Boolean = esDniValido(dni)

    /** Ruta de la entrada de auditoría de «Liberar DNI»: nunca lleva el DNI (decisión 0026, punto 14). */
    fun rutaDeLiberacion(): String = "dnis/(liberado)"

    /** Texto del teléfono en las listas: el número y la leyenda, o «N/A». */
    fun textoDeTelefono(telefono: String?): String = if (telefono.isNullOrEmpty()) "N/A" else "$telefono ($LEYENDA_TELEFONO)"
}
