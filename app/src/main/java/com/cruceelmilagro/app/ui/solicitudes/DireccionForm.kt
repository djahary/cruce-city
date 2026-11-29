package com.cruceelmilagro.app.ui.solicitudes

import android.content.Context
import android.view.View
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.solicitudes.DireccionLogica
import com.cruceelmilagro.app.databinding.IncludeDireccionBinding

/**
 * Los campos de dirección y referencia (spec 027), compartidos por la solicitud de chofer, la de vendedor y el diálogo «Completar la
 * dirección». Valida **antes** de enviar con los límites de las reglas (10–150 / 0–100): las reglas no explican un rechazo.
 */
class DireccionForm(private val b: IncludeDireccionBinding, private val contexto: Context) {

    /** [conConsentimiento] = null: sin casilla (modo «completar», donde ya se aceptó al enviar la solicitud). */
    fun configurar(rotuloRes: Int, conConsentimiento: Int?) {
        b.tilDireccion.hint = contexto.getString(rotuloRes)
        if (conConsentimiento == null) {
            b.cbConsentimiento.visibility = View.GONE
        } else {
            b.cbConsentimiento.visibility = View.VISIBLE
            b.cbConsentimiento.setText(conConsentimiento)
            b.cbConsentimiento.setOnCheckedChangeListener { _, marcada -> if (marcada) b.tvConsentimientoError.visibility = View.GONE }
        }
    }

    fun poner(direccion: String, referencia: String) {
        b.etDireccion.setText(direccion)
        b.etReferencia.setText(referencia)
    }

    val direccion: String get() = b.etDireccion.text?.toString().orEmpty()
    val referencia: String get() = b.etReferencia.text?.toString().orEmpty()

    /** Muestra los errores en línea; devuelve `true` si se puede enviar. */
    fun validar(): Boolean {
        val d = DireccionLogica.validarDireccion(direccion)
        val r = DireccionLogica.validarReferencia(referencia)
        b.tilDireccion.error = when (d) {
            DireccionLogica.ResultadoDireccion.OK -> null
            DireccionLogica.ResultadoDireccion.VACIA -> contexto.getString(R.string.solicitud_direccion_error_vacia)
            DireccionLogica.ResultadoDireccion.CORTA -> contexto.getString(R.string.solicitud_direccion_error_corta)
            DireccionLogica.ResultadoDireccion.LARGA -> contexto.getString(R.string.solicitud_direccion_error_larga)
        }
        b.tilReferencia.error =
            if (r == DireccionLogica.ResultadoReferencia.LARGA) contexto.getString(R.string.solicitud_direccion_error_referencia) else null
        val falta = b.cbConsentimiento.visibility == View.VISIBLE && !b.cbConsentimiento.isChecked
        b.tvConsentimientoError.visibility = if (falta) View.VISIBLE else View.GONE
        return d == DireccionLogica.ResultadoDireccion.OK && r == DireccionLogica.ResultadoReferencia.OK && !falta
    }
}
