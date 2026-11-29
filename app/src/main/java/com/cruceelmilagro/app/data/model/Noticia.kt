package com.cruceelmilagro.app.data.model

import com.google.firebase.Timestamp

data class Noticia(
    val idNoticia: String = "",
    val titulo: String = "",
    val contenido: String = "",
    val ubicacion: String = "",  // "Cruce el Milagro" | "Pacasmayo" | "San Pedro de Lloc"
    /** Solo una URL `https://` (la imagen en base64 salió del documento: spec 022). */
    val imagenUrl: String = "",
    val imagenesVersion: String = "",
    val numImagenes: Int = 0,
    val fechaPublicacion: Timestamp? = null
) {
    /** Miniatura (`noticias/{id}/imagenes/mini`) para listas y el tile del Inicio. */
    fun imagenMini() = com.cruceelmilagro.app.data.imagenes.Imagenes.mini("noticias", idNoticia, imagenesVersion)

    /** La foto completa (`1`) para el detalle. */
    fun imagenCompleta() = com.cruceelmilagro.app.data.imagenes.Imagenes.completas("noticias", idNoticia, imagenesVersion, numImagenes, com.cruceelmilagro.app.data.imagenes.Imagenes.MAX_NOTICIA).firstOrNull()

    /** ¿Tiene imagen (remota con versión o una URL)? */
    fun tieneImagen() = imagenesVersion.isNotEmpty() || imagenUrl.startsWith("http")
}
