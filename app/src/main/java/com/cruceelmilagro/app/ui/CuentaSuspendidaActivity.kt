package com.cruceelmilagro.app.ui

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.limitarAnchoContenido
import com.cruceelmilagro.app.utils.respetarBarrasDelSistema

import com.cruceelmilagro.app.R

import com.cruceelmilagro.app.utils.cruceColor

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.cruceelmilagro.app.ui.auth.LoginActivity
import com.google.firebase.auth.FirebaseAuth

/**
 * Pantalla mostrada cuando la cuenta del vecino fue suspendida por un administrador.
 * Bloquea el acceso a la app y muestra el motivo. La única salida es cerrar sesión.
 */
class CuentaSuspendidaActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val motivo = intent.getStringExtra("motivo")?.takeIf { it.isNotBlank() }
            ?: "Tu cuenta ha sido suspendida por un administrador."

        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(cruceColor(R.color.cruce_background))
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }

        root.addView(TextView(this).apply {
            nunito()
            text = "⛔"
            textSize = 60f
            gravity = Gravity.CENTER
        })

        root.addView(TextView(this).apply {
            nunito()
            text = "Cuenta suspendida"
            textSize = 22f
            nunito(true)
            setTextColor(cruceColor(R.color.cruce_text_primary))
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })

        root.addView(TextView(this).apply {
            nunito()
            text = "Un administrador suspendió tu cuenta por el siguiente motivo:"
            textSize = 14f
            setTextColor(cruceColor(R.color.cruce_text_secondary))
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })

        root.addView(TextView(this).apply {
            nunito()
            text = motivo
            textSize = 15f
            setTextColor(cruceColor(R.color.cruce_text_primary))
            gravity = Gravity.CENTER
            setBackgroundColor(cruceColor(R.color.cruce_error_container))
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(20) })

        root.addView(TextView(this).apply {
            nunito()
            text = "Si crees que es un error, comunícate con la administración."
            textSize = 12f
            setTextColor(cruceColor(R.color.cruce_text_hint))
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })

        // Spec 028 (0026 punto 4): una cuenta suspendida no se da de baja sola; la baja la completa un administrador
        root.addView(TextView(this).apply {
            nunito()
            text = getString(R.string.baja_suspendida_texto, com.cruceelmilagro.app.data.Enlaces.CORREO_PRIVACIDAD)
            textSize = 13f
            setTextColor(cruceColor(R.color.cruce_text_secondary))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        })

        root.addView(Button(this).apply {
            nunito()
            text = "Cerrar sesión"
            isAllCaps = false
            setTextColor(cruceColor(R.color.cruce_on_primary))
            setBackgroundColor(cruceColor(R.color.cruce_primary))
            setOnClickListener {
                com.cruceelmilagro.app.data.auth.IngresoGoogle.cerrarSesion(this@CuentaSuspendidaActivity)
                startActivity(
                    Intent(this@CuentaSuspendidaActivity, LoginActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
                finish()
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(28) })

        setContentView(root)
        limitarAnchoContenido()
        respetarBarrasDelSistema()

        // Bloquear el botón "atrás": no debe poder volver a la app.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { /* sin acción */ }
        })
    }
}
