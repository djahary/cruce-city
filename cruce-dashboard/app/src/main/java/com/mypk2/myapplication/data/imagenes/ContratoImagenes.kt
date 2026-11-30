package com.mypk2.myapplication.data.imagenes

/**
 * Spec 022 · imágenes fuera del documento principal. Módulo PURO (sin Firebase), copia de `cruce-dashboard/src/imagenes/contrato.js`.
 * Contrato (fuente única: `sdd/specs/022-miniaturas-y-salida-de-datos/plan-seguridad.md` §2 y decisión 0026, puntos 5, 6, 8 y 9):
 * subdocumento `…/imagenes/{id}` = exactamente `{version, data}`; `version` = 16 hex del SHA-256 (ver [VersionImagen]); el principal lleva
 * `imagenesVersion` y `numImagenes` (las dos o ninguna) y el lote deja escritas `mini` y `1..n` (y no `n+1`).
 * El móvil NO sube fotos en esta etapa (decisión 0027, punto 5): usa esto para leer, validar la URL y borrar sin dejar huérfanos.
 */
object ContratoImagenes {
    /** Decisión 0032: miniatura de 480 px, hasta 60 000 caracteres (antes 15 000). */
    const val TOPE_MINIATURA = 60_000
    const val TOPE_COMPLETA = 300_000
    const val TOPE_URL = 500
    val PATRON_VERSION = Regex("^[0-9a-f]{16}$")

    /** Un tipo de documento con imágenes: cuántas completas admite y en qué campo del principal vale una URL `https://`. */
    data class Tipo(val max: Int, val campoUrl: String?, val etiqueta: String)

    /** Documentos con imágenes. Obras guarda su URL en `imageUrl` (decisión 0026, punto 16). */
    val TIPOS: Map<String, Tipo> = mapOf(
        "noticias" to Tipo(1, "imagenUrl", "la noticia"),
        "obras" to Tipo(1, "imageUrl", "la obra"),
        "promociones" to Tipo(1, "imagen", "el banner"),
        "publicidad" to Tipo(1, "imagen", "el anuncio"),
        "productos" to Tipo(3, null, "el producto"),
        "publicaciones" to Tipo(3, "imagenUrl", "la publicación"),
    )

    val CAMPOS_PRINCIPAL = listOf("imagenesVersion", "numImagenes")

    /** Ids de subdocumentos que admite un tipo: `mini`, `1`…`max`. Un tipo desconocido no admite ninguno. */
    fun idsDe(tipo: String): List<String> = TIPOS[tipo]?.let { listOf("mini") + (1..it.max).map(Int::toString) } ?: emptyList()

    /** ¿Es una URL remota que aceptan las reglas? (`https://`, sin espacios, ≤ 500). */
    fun esUrlRemota(s: String?): Boolean = s != null && s.length <= TOPE_URL && Regex("^https://[^ ]+$").matches(s)

    private val PREFIJO = Regex("^data:image/[a-z+.-]+;base64,", RegexOption.IGNORE_CASE)

    /** Quita el prefijo `data:image/…;base64,` (las reglas y la app guardan el base64 SIN prefijo). */
    fun quitarPrefijo(valor: String?): String = valor.orEmpty().trim().replace(PREFIJO, "")

    /** ¿Es una cadena base64 «de verdad» (alfabeto estándar o de URL, con relleno `=` al final)? */
    fun esBase64(s: String?): Boolean = !s.isNullOrEmpty() && Regex("^[A-Za-z0-9+/_-]+={0,2}$").matches(s)
}
