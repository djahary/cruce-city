package com.cruceelmilagro.app.data.model

import com.google.firebase.Timestamp

data class PostComunidad(
    val idPost: String = "",
    val uidAutor: String? = null,
    val esAnonimo: Boolean = false,
    val tipo: String = "",
    val contenido: String = "",
    /** Solo URL `https://` (la imagen en base64 salió del documento: spec 022). */
    val imagenUrl: String = "",
    /** Versión de las imágenes (`mini|1|…|n`) y cuántas completas hay: la foto sale de `publicaciones/{id}/imagenes/…`. */
    val imagenesVersion: String = "",
    val numImagenes: Int = 0,
    val fecha: Timestamp? = null,
    val likes: Int = 0,
    val likedBy: List<String> = emptyList(),
    val commentCount: Int = 0,
    val shareCount: Int = 0,
    val animo: String? = null,
    val enableDirectChat: Boolean = true
)
