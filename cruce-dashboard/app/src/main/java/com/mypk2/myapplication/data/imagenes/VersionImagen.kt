package com.mypk2.myapplication.data.imagenes

import java.security.MessageDigest

/**
 * Spec 022 · versión de las imágenes de un documento (decisión 0026, punto 8). Módulo PURO, copia de `src/imagenes/version.js`.
 * versión = los 16 primeros caracteres hex (minúsculas) del SHA-256 de las cadenas base64 UNIDAS CON «|», sobre los bytes UTF-8:
 *  - `users`: `avatar|perfil` (sin perfil, solo `avatar`); los demás: `mini|1|2|3`, solo hasta `numImagenes`.
 * Vectores compartidos con Android y el panel web: `sdd/specs/022-miniaturas-y-salida-de-datos/vectores-version.json`.
 */
object VersionImagen {
    /** La cadena que se hashea: las `cadenas` unidas con «|». */
    fun cadenaDeVersion(cadenas: List<String>): String = cadenas.joinToString("|")

    /** Versión (16 hex) de una lista de cadenas base64 en el orden del contrato. */
    fun de(cadenas: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cadenaDeVersion(cadenas).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(16)
    }

    /** Versión de un documento con miniatura y `completas` (0 a max), en el orden `mini|1|…|n`. */
    fun deDocumento(mini: String, completas: List<String> = emptyList()): String = de(listOf(mini) + completas)

    /** Versión del perfil: `avatar|perfil` (o solo `avatar` si no hay foto grande). */
    fun dePerfil(avatar: String, perfil: String = ""): String = de(if (perfil.isNotEmpty()) listOf(avatar, perfil) else listOf(avatar))

    fun esVersionValida(v: String?): Boolean = v != null && ContratoImagenes.PATRON_VERSION.matches(v)
}
