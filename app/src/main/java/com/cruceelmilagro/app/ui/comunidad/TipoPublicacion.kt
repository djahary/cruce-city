package com.cruceelmilagro.app.ui.comunidad

import androidx.annotation.ColorRes
import com.cruceelmilagro.app.R

/** Colores de la etiqueta de tipo de una publicación, con pares de contenedor/texto del sistema (spec 006). */
object TipoPublicacion {
    data class Colores(@ColorRes val fondo: Int, @ColorRes val texto: Int)

    fun colores(tipo: String): Colores = when (tipo) {
        "Social" -> Colores(R.color.cruce_info_container, R.color.cruce_info)
        "Queja" -> Colores(R.color.cruce_error_container, R.color.cruce_error)
        "Sugerencia" -> Colores(R.color.cruce_success_container, R.color.cruce_success)
        "Reclamo" -> Colores(R.color.cruce_warning_container, R.color.cruce_warning)
        else -> Colores(R.color.cruce_surface_variant, R.color.cruce_text_secondary)
    }
}
