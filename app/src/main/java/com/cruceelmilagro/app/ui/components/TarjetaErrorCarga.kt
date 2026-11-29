package com.cruceelmilagro.app.ui.components

import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.cruceelmilagro.app.R

/**
 * Tarjeta «No pudimos cargar… Reintentar» para las pantallas cuya escucha de Firestore falla (0030, prompt 33): en vez de dejar la lista
 * vacía sin decir por qué, se muestra al centro con un botón de 48 dp. Se agrega al centro de una pantalla con raíz `ConstraintLayout`, `CoordinatorLayout` o `FrameLayout` y empieza oculta.
 *
 * Uso: `tarjeta = TarjetaErrorCarga(binding.root, R.string.…) { volverAEscuchar() }`; en el error de la escucha, `tarjeta.mostrar()` (solo si no
 * hay nada que mostrar); en el primer resultado bueno, `tarjeta.ocultar()`. Al tocar «Reintentar» se oculta y se llama a [alReintentar].
 */
class TarjetaErrorCarga(private val raiz: ViewGroup, @StringRes mensaje: Int, private val alReintentar: () -> Unit) {

    private val vista: View = LayoutInflater.from(raiz.context).inflate(R.layout.view_tarjeta_error_carga, raiz, false)

    init {
        vista.findViewById<TextView>(R.id.tvErrorCarga).setText(mensaje)
        vista.findViewById<View>(R.id.btnErrorReintentar).setOnClickListener {
            ocultar()
            alReintentar()
        }
        val margen = (24 * raiz.resources.displayMetrics.density).toInt()
        vista.layoutParams = when (raiz) {
            is ConstraintLayout -> ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.WRAP_CONTENT, ConstraintLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                marginStart = margen
                marginEnd = margen
            }
            is CoordinatorLayout -> CoordinatorLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER; marginStart = margen; marginEnd = margen }
            else -> FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER; marginStart = margen; marginEnd = margen }
        }
        vista.visibility = View.GONE
        raiz.addView(vista)
    }

    fun mostrar() {
        vista.visibility = View.VISIBLE
        vista.bringToFront()
    }

    fun ocultar() {
        vista.visibility = View.GONE
    }
}
