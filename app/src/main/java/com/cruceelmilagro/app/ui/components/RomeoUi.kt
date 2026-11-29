package com.cruceelmilagro.app.ui.components

import android.animation.Animator
import android.animation.ObjectAnimator
import android.content.Context
import android.provider.Settings
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView

/**
 * Romeo, la mascota (decisión 0031). Solo ayudas de presentación: las poses son `res/drawable-nodpi/romeo_*.webp` y **no se modifican**
 * (ni recorte, ni colores, ni deformación: siempre cuadrado). Es **decorativo** para TalkBack. El movimiento es discreto y **no existe**
 * si el sistema tiene las animaciones apagadas.
 */
object RomeoUi {

    /** `false` si el usuario apagó las animaciones del sistema (Opciones de desarrollador / Accesibilidad): entonces Romeo no se mueve. */
    fun animacionesActivas(contexto: Context): Boolean =
        Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    /** Lo deja decorativo: TalkBack no lo lee. */
    fun decorativo(imagen: ImageView) {
        imagen.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        imagen.contentDescription = null
    }

    /** Saludo de entrada (~600 ms): aparece subiendo un poco y con un cabeceo que se asienta. Sin animaciones del sistema, solo se ve. */
    fun saludar(vista: View, retrasoMs: Long = 0L) {
        if (!animacionesActivas(vista.context)) return
        val dp = vista.resources.displayMetrics.density
        vista.alpha = 0f
        vista.translationY = 14 * dp
        vista.post {
            vista.pivotX = vista.width / 2f
            vista.pivotY = vista.height.toFloat()
            vista.rotation = -6f
            vista.animate().alpha(1f).translationY(0f).rotation(0f)
                .setStartDelay(retrasoMs).setDuration(600).setInterpolator(AccelerateDecelerateInterpolator()).start()
        }
    }

    /**
     * Balanceo suave y continuo (±3°, 1,6 s) mientras la vista está en pantalla. Se cancela solo al salir de la pantalla.
     * Devuelve el animador (o `null` si las animaciones del sistema están apagadas) por si quien llama quiere pararlo antes.
     */
    fun balancear(vista: View): Animator? {
        if (!animacionesActivas(vista.context)) return null
        val animador = ObjectAnimator.ofFloat(vista, View.ROTATION, -3f, 3f).apply {
            duration = 1600
            repeatMode = ObjectAnimator.REVERSE
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        val iniciar = {
            vista.pivotX = vista.width / 2f
            vista.pivotY = vista.height.toFloat()
            if (!animador.isStarted) animador.start()
        }
        vista.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { v.post(iniciar) }
            override fun onViewDetachedFromWindow(v: View) { animador.cancel(); v.rotation = 0f }
        })
        if (vista.isAttachedToWindow) vista.post(iniciar)
        return animador
    }
}
