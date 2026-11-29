package com.cruceelmilagro.app.utils

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout

/** Ancho máximo del contenido en pantallas grandes (spec 006 B6 / decisión 0009 §7): unos 600 dp, centrado. */
const val ANCHO_MAXIMO_DP = 600

/**
 * Llamar justo después de `setContentView`: en teléfonos no hace nada; en tablets (más de [ANCHO_MAXIMO_DP] dp de ancho)
 * deja el contenido de la actividad (incluida la barra inferior) centrado y con ese ancho, sobre el fondo de la ventana.
 */
fun Activity.limitarAnchoContenido(maxDp: Int = ANCHO_MAXIMO_DP) {
    if (resources.configuration.screenWidthDp <= maxDp) return
    val contenido = findViewById<ViewGroup>(android.R.id.content) ?: return
    val hijo = contenido.getChildAt(0) ?: return
    val lp = (hijo.layoutParams as? FrameLayout.LayoutParams)
        ?: FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    lp.width = (maxDp * resources.displayMetrics.density).toInt()
    lp.gravity = Gravity.CENTER_HORIZONTAL
    hijo.layoutParams = lp
}
