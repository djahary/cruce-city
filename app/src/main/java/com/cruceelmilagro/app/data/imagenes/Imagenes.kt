package com.cruceelmilagro.app.data.imagenes

import java.security.MessageDigest

/**
 * Contrato de las imágenes fuera del documento principal (spec 022, decisión 0024 y 0026; reglas en `022/plan-seguridad.md`).
 * Sin Android: se prueba en JVM contra `vectores-version.json` (el mismo que usan los dos paneles).
 */
object VersionImagen {
    /**
     * Versión = los 16 primeros hex (minúsculas) del SHA-256 de las cadenas base64 **unidas con `|`**, sobre los bytes UTF-8 (decisión 0026, punto 8):
     * `users` → `avatar|perfil` (solo `avatar` si no hay perfil); los demás → `mini|1|…|n`; `portada` y `chofer` → solo su propia `data`.
     */
    fun de(vararg cadenas: String): String = de(cadenas.toList())

    fun de(cadenas: List<String>): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(cadenas.joinToString("|").toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }.substring(0, 16)
    }

    private val FORMATO = Regex("^[0-9a-f]{16}$")

    /** Las reglas piden exactamente 16 hex en minúsculas. */
    fun esValida(version: String?): Boolean = version != null && FORMATO.matches(version)
}

/** Lo que Glide recibe como «modelo»: la ruta del subdocumento y su versión. Su clave de caché es `ruta#version`. */
data class ImagenRemota(val ruta: String, val version: String) {
    val clave: String get() = "$ruta#$version"
}

object Imagenes {
    /**
     * Decisión 0032 (fotos más nítidas): `mini` ≤ 60 000 caracteres, `avatar` ≤ 40 000; completas (`perfil`, `1`…`3`, `portada`, `chofer`): ≤ 300 000.
     * Son los topes de `firestore.rules` (`imagenForma`).
     */
    const val MINIATURA_MAX_CHARS = 60_000
    const val AVATAR_MAX_CHARS = 40_000
    const val COMPLETA_MAX_CHARS = 300_000

    /** Cuántas completas admite cada documento (reglas: 3 en productos y publicaciones; 1 en el resto). */
    const val MAX_PRODUCTO = 3
    const val MAX_PUBLICACION = 3
    const val MAX_NOTICIA = 1

    fun ruta(coleccion: String, id: String, sub: String) = "$coleccion/$id/imagenes/$sub"

    fun avatar(uid: String, version: String?): ImagenRemota? = remota(ruta("users", uid, "avatar"), version)
    fun perfil(uid: String, version: String?): ImagenRemota? = remota(ruta("users", uid, "perfil"), version)
    fun portada(uid: String, version: String?): ImagenRemota? = remota(ruta("users", uid, "portada"), version)
    fun chofer(uid: String, version: String?): ImagenRemota? = remota(ruta("users", uid, "chofer"), version)
    /** La imagen del Cartel de Inicio (decisión 0034): `carteles/{id}/imagenes/completa`, sin miniatura; su versión es `imagenVersion` del cartel. */
    fun cartel(id: String, version: String?): ImagenRemota? = if (id.isBlank()) null else remota(ruta("carteles", id, "completa"), version)

    /** La miniatura de un documento con imágenes (`productos`, `publicaciones`, `noticias`, `obras`, `promociones`, `publicidad`). */
    fun mini(coleccion: String, id: String, version: String?): ImagenRemota? = remota(ruta(coleccion, id, "mini"), version)

    /**
     * Las completas `1..n`, **exactamente** las que dice `numImagenes` (acotado al máximo del documento): la app no pide ids que no existen.
     */
    fun completas(coleccion: String, id: String, version: String?, numImagenes: Int, maximo: Int): List<ImagenRemota> {
        if (!VersionImagen.esValida(version)) return emptyList()
        return (1..numImagenes.coerceIn(0, maximo)).map { ImagenRemota(ruta(coleccion, id, it.toString()), version!!) }
    }

    private fun remota(ruta: String, version: String?): ImagenRemota? =
        if (VersionImagen.esValida(version)) ImagenRemota(ruta, version!!) else null
}
