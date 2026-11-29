package com.cruceelmilagro.app.utils

import android.app.Activity
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Bordes a pantalla completa (spec 024 T9): con `targetSdk` 35 o más, Android 15+ dibuja la app **debajo** de la barra de estado
 * y de la de navegación y **ignora** `statusBarColor`/`navigationBarColor` del tema. Esto separa el contenido de las barras
 * (relleno con los insets) y pinta esas franjas con los mismos colores que ya declara el tema, para que se vea igual que antes.
 *
 * Llamar justo después de `setContentView`. En Android 14 o menos (y con `targetSdk` bajo) el sistema ya separa el contenido:
 * los insets llegan en cero y no cambia nada.
 *
 * @param rellenarAbajo si es `false` no se deja espacio abajo (lo gestiona la pantalla; p. ej. la barra inferior de Material).
 * También sube el contenido cuando aparece el teclado (con `targetSdk` 35+ `adjustResize` ya no redimensiona la ventana).
 * @param alCambiar recibe los insets (barras del sistema + recorte) y si el teclado está abierto, cada vez que cambian.
 */
fun Activity.respetarBarrasDelSistema(rellenarAbajo: Boolean = true, alCambiar: ((Insets, Boolean) -> Unit)? = null) {
    val contenido = findViewById<ViewGroup>(android.R.id.content) ?: return
    val barras = BarrasDrawable(
        arriba = colorDeTema(android.R.attr.statusBarColor),
        abajo = colorDeTema(android.R.attr.navigationBarColor),
        medio = colorDeTema(android.R.attr.colorBackground)
    )
    window.setBackgroundDrawable(barras)
    ViewCompat.setOnApplyWindowInsetsListener(contenido) { vista, insets ->
        val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val teclado = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        val tecladoAbierto = teclado > 0
        // Con teclado abierto el contenido se eleva por encima de él (incluida la barra inferior de la app)
        val rellenoAbajo = when {
            rellenarAbajo -> maxOf(i.bottom, teclado)
            tecladoAbierto -> teclado
            else -> 0
        }
        vista.setPadding(i.left, i.top, i.right, rellenoAbajo)
        barras.fijar(i.top, i.bottom)
        alCambiar?.invoke(i, tecladoAbierto)
        // El relleno ya está hecho: los hijos no lo repiten (si el relleno inferior es de la pantalla y no hay teclado, el borde de abajo sigue llegando)
        val sigueAbajo = if (rellenarAbajo || tecladoAbierto) 0 else i.bottom
        WindowInsetsCompat.Builder(insets)
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 0, 0, sigueAbajo))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
            .build()
    }
    ViewCompat.requestApplyInsets(contenido)
}

private fun Activity.colorDeTema(atributo: Int): Int {
    val a = theme.obtainStyledAttributes(intArrayOf(atributo))
    return try { a.getColor(0, 0) } finally { a.recycle() }
}

/** Fondo de la ventana: franja superior del color de la barra de estado, inferior del de navegación y el resto del fondo. */
private class BarrasDrawable(private val arriba: Int, private val abajo: Int, private val medio: Int) : Drawable() {
    private val pincel = Paint()
    private var altoArriba = 0
    private var altoAbajo = 0

    fun fijar(arriba: Int, abajo: Int) {
        if (arriba == altoArriba && abajo == altoAbajo) return
        altoArriba = arriba; altoAbajo = abajo; invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        pincel.color = medio; canvas.drawRect(b, pincel)
        if (altoArriba > 0) { pincel.color = arriba; canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), (b.top + altoArriba).toFloat(), pincel) }
        if (altoAbajo > 0) { pincel.color = abajo; canvas.drawRect(b.left.toFloat(), (b.bottom - altoAbajo).toFloat(), b.right.toFloat(), b.bottom.toFloat(), pincel) }
    }

    override fun setAlpha(alpha: Int) { pincel.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { pincel.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
