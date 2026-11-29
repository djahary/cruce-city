package com.cruceelmilagro.app.ui.obras

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.cruceelmilagro.app.R

/** Color del estado de una obra con tokens (spec 004 T4.9): Planificación → info, Ejecución → warning, Finalizado → success. */
object ObraEstado {
    @ColorRes
    fun colorRes(estado: String): Int = when (estado) {
        "En Planificación" -> R.color.cruce_info
        "En Ejecución" -> R.color.cruce_warning
        "Finalizado" -> R.color.cruce_success
        else -> R.color.cruce_text_secondary
    }

    /** Pinta el punto y el texto del estado. El estado nunca se comunica solo con color: el texto siempre está. */
    fun aplicar(context: Context, estado: String, punto: View, texto: TextView) {
        val color = ContextCompat.getColor(context, colorRes(estado))
        punto.backgroundTintList = ColorStateList.valueOf(color)
        texto.setTextColor(color)
    }
}
