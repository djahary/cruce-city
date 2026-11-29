package com.cruceelmilagro.app.utils

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.cruceelmilagro.app.R
import androidx.core.view.ViewCompat

/**
 * Atajos para usar los tokens `cruce_*` desde Kotlin (spec 006): sustituyen a los colores escritos en código.
 * Los tokens ya cambian solos en modo oscuro (`values-night`).
 */
fun Context.cruceColor(@ColorRes id: Int): Int = ContextCompat.getColor(this, id)

fun View.cruceColor(@ColorRes id: Int): Int = ContextCompat.getColor(context, id)

fun View.cruceFondoTinte(@ColorRes id: Int) = ViewCompat.setBackgroundTintList(this, ColorStateList.valueOf(cruceColor(id)))

fun ImageView.cruceTinte(@ColorRes id: Int) {
    imageTintList = ColorStateList.valueOf(cruceColor(id))
}

fun TextView.cruceTexto(@ColorRes id: Int) = setTextColor(cruceColor(id))

/**
 * Nunito para las vistas creadas en código (spec 006 B6): una `TextView` creada con `TextView(ctx)` no pasa por el
 * inflador y no recibe el `textAppearance` del tema, así que cae en la fuente del sistema. Llamar al crearla.
 */
fun TextView.nunito(negrita: Boolean = false) {
    val fuente = ResourcesCompat.getFont(context, if (negrita) R.font.nunito_bold else R.font.nunito_regular)
    if (fuente != null) typeface = fuente
}
