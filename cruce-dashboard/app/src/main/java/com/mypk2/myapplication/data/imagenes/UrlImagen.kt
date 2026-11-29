package com.mypk2.myapplication.data.imagenes

/**
 * Spec 022 · validación de la URL de una foto antes de guardar (Noticias, Obras, Banners y Anuncios). Módulo PURO.
 * Las reglas (paso B) solo aceptan `https://…` sin espacios y de hasta 500 caracteres, y NO explican el motivo al rechazar:
 * por eso el panel lo comprueba antes y lo dice en español sin tocar la base.
 */
object UrlImagen {
    const val MENSAJE = "La foto debe ser un enlace que empiece por https:// (sin espacios, de hasta 500 caracteres)."
    const val MENSAJE_LARGA = "El enlace de la foto es demasiado largo (el máximo es 500 caracteres)."

    /** El mensaje de error en español, o `null` si el texto vale. Vacío vale (el documento queda sin foto por enlace). */
    fun validar(texto: String?): String? {
        val t = texto.orEmpty().trim()
        if (t.isEmpty()) return null
        if (t.length > ContratoImagenes.TOPE_URL && t.startsWith("https://") && !t.contains(' ')) return MENSAJE_LARGA
        return if (ContratoImagenes.esUrlRemota(t)) null else MENSAJE
    }

    /**
     * Lo que se pone en el campo del formulario al EDITAR: la URL guardada si es un enlace `https://`; vacío si lo guardado es una foto
     * antigua (base64 dentro del documento), que no cabe en un campo de texto ni se puede guardar de nuevo.
     */
    fun valorInicialDelCampo(guardado: String?): String = if (ContratoImagenes.esUrlRemota(guardado)) guardado.orEmpty() else ""

    /** ¿Lo guardado es una foto antigua (hay texto pero no es un enlace `https://`)? Al editar se quitará si no se pega un enlace. */
    fun esFotoAntigua(guardado: String?): Boolean = !guardado.isNullOrBlank() && !ContratoImagenes.esUrlRemota(guardado)
}
