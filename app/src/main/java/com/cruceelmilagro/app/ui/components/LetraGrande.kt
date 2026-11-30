package com.cruceelmilagro.app.ui.components

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/**
 * Letra grande del teléfono (decisión 0033, punto 2). Con la letra al 200 % las filas de dos columnas dejan de caber y las palabras se parten
 * («Notificacio-nes», «Te reco-me-nda-mos»). Con [activa] las filas horizontales se **apilan**: cada elemento ocupa todo el ancho y su altura
 * es la de su contenido (los de tamaño fijo, como un avatar, se quedan como están). A tamaño normal no cambia nada.
 */
object LetraGrande {
    /** A partir de este `fontScale` se apilan las filas (con 1,3 todavía caben de a dos; con 1,5 y 2,0 no). */
    const val ESCALA_PARA_APILAR = 1.45f

    fun activa(contexto: Context): Boolean = contexto.resources.configuration.fontScale >= ESCALA_PARA_APILAR

    /** `true` si [escala] pide apilar (para probarlo sin Android). */
    fun pideApilar(escala: Float): Boolean = escala >= ESCALA_PARA_APILAR

    /**
     * Apila una fila `LinearLayout` horizontal si la letra es grande: vertical, hijos de ancho completo y alto según el contenido, sin pesos,
     * con [separacionPx] entre ellos. Se puede llamar más de una vez.
     */
    fun apilarSiHaceFalta(fila: LinearLayout?, separacionPx: Int) {
        if (fila == null || !activa(fila.context)) return
        fila.orientation = LinearLayout.VERTICAL
        for (i in 0 until fila.childCount) {
            val hijo = fila.getChildAt(i)
            val lp = (hijo.layoutParams as? LinearLayout.LayoutParams) ?: continue
            // Solo se estiran los que repartían el ancho (ancho 0 con peso) o ya eran de ancho completo; los de tamaño fijo o «según el contenido»
            // (un avatar redondo, un botón) conservan su tamaño y su forma.
            if (lp.width == 0 || lp.width == ViewGroup.LayoutParams.MATCH_PARENT) lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            if (lp.height == 0 || lp.height == ViewGroup.LayoutParams.MATCH_PARENT) lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.weight = 0f
            lp.marginStart = 0
            lp.marginEnd = 0
            lp.topMargin = if (i == 0) 0 else separacionPx
            lp.bottomMargin = 0
            hijo.layoutParams = lp
        }
        fila.requestLayout()
    }
}
