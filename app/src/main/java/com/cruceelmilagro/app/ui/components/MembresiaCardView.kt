package com.cruceelmilagro.app.ui.components

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.membresia.EstadoMembresia
import com.cruceelmilagro.app.data.membresia.RolMembresia
import com.cruceelmilagro.app.data.membresia.TipoEstado
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Tarjeta de Membresía (spec 023 T3.1). El estado y la fecha están SIEMPRE visibles («Gratis hasta…», «Vigente hasta…»,
 * «Vencida el…»), con el precio, una franja de aviso a 7 días o menos y los botones Renovar y Pagos y recibos.
 * Se oculta sola si la persona no tiene ese rol. En los paneles del chofer y de la tienda (`soloSiHaceFalta`) solo aparece vencida o con 7 días o menos
 * (`MembresiaLogica.mostrarEnPanel`) y, oculta, no deja hueco ni margen.
 */
class MembresiaCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val tvRol: TextView
    private val tvEstado: TextView
    private val tvPrecio: TextView
    private val tvAviso: TextView
    private val btnRenovar: Button
    private val btnPagos: Button

    init {
        LayoutInflater.from(context).inflate(R.layout.view_membresia_card, this, true)
        tvRol = findViewById(R.id.tvMembresiaRol)
        tvEstado = findViewById(R.id.tvMembresiaEstado)
        tvPrecio = findViewById(R.id.tvMembresiaPrecio)
        tvAviso = findViewById(R.id.tvMembresiaAviso)
        btnRenovar = findViewById(R.id.btnMembresiaRenovar)
        btnPagos = findViewById(R.id.btnMembresiaPagos)
        visibility = GONE
    }

    /** `estado == null` = no tiene el rol: la tarjeta no se muestra. */
    fun mostrar(
        estado: EstadoMembresia?,
        conBotones: Boolean = true,
        compacta: Boolean = false,
        soloSiHaceFalta: Boolean = false,
        alRenovar: (RolMembresia) -> Unit = {},
        alAbrirPagos: (RolMembresia) -> Unit = {}
    ) {
        if (estado == null || (soloSiHaceFalta && !com.cruceelmilagro.app.data.membresia.MembresiaLogica.mostrarEnPanel(estado))) {
            visibility = GONE   // GONE no deja ni el margen
            return
        }
        visibility = VISIBLE
        tvRol.text = "Membresía de " + (if (estado.rol == RolMembresia.TIENDA) "la tienda" else "iTaxi")
        // Compacta (panel del chofer, con poco espacio): sin rótulo ni precio y con avisos cortos
        tvRol.visibility = if (compacta) GONE else VISIBLE
        tvPrecio.visibility = if (compacta) GONE else VISIBLE
        tvEstado.text = estado.titulo()
        contentDescription = null

        if (estado.tipo == TipoEstado.SIN_COBRO) {
            tvPrecio.text = "Por ahora no se cobra la membresía."
        } else {
            tvPrecio.text = String.format(Locale.US, "S/ %.2f al mes", estado.precio)
        }

        // Franja: aviso a ≤ 7 días, o la invitación a renovar si ya venció
        val aviso = if (estado.tipo == TipoEstado.VENCIDA) {
            if (compacta) "Renueva para volver a conectarte." else when (estado.rol) {
                RolMembresia.TIENDA -> "Tus productos y tu tienda no se muestran a los vecinos. Renueva para volver a aparecer."
                RolMembresia.TAXI -> "No puedes activarte ni recibir viajes. Renueva para volver a conectarte."
            }
        } else estado.aviso()
        tvAviso.visibility = if (aviso != null) VISIBLE else GONE
        tvAviso.text = aviso
        // Romeo alerta, chico y a la izquierda del aviso (0031): solo cuando hay aviso (vencida o a 7 días o menos); decorativo (un
        // compuesto no lo lee TalkBack) y sin crecer más que su propio lado
        if (aviso != null) {
            val dp = resources.displayMetrics.density
            val lado = ((if (compacta) 40 else 48) * dp).toInt()
            val romeo = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.romeo_alerta)?.mutate()
            romeo?.setBounds(0, 0, lado, lado)
            tvAviso.setCompoundDrawablesRelative(romeo, null, null, null)
            tvAviso.compoundDrawablePadding = (8 * dp).toInt()
        } else {
            tvAviso.setCompoundDrawablesRelative(null, null, null, null)
        }

        val renovable = estado.tipo != TipoEstado.SIN_COBRO
        btnRenovar.visibility = if (conBotones && renovable) VISIBLE else GONE
        btnPagos.visibility = if (conBotones && renovable) VISIBLE else GONE
        findViewById<View>(R.id.llMembresiaBotones).visibility = if (conBotones && renovable) VISIBLE else GONE
        btnRenovar.setOnClickListener { alRenovar(estado.rol) }
        btnPagos.setOnClickListener { alAbrirPagos(estado.rol) }
    }
}

/**
 * Conecta la tarjeta con la membresía en vivo: se actualiza sola cuando el admin aprueba un pago (T3.5) y sus botones abren la
 * pantalla de Membresía del rol (Renovar y Pagos y recibos).
 */
fun MembresiaCardView.enlazar(
    fragmento: androidx.fragment.app.Fragment,
    repo: com.cruceelmilagro.app.data.membresia.MembresiaRepository,
    rol: RolMembresia,
    conBotones: Boolean = true,
    compacta: Boolean = false,
    soloSiHaceFalta: Boolean = false
) {
    val abrir: (RolMembresia, Boolean) -> Unit = { r, renovar ->
        val args = android.os.Bundle().apply {
            putString("rol", r.id)
            putBoolean("renovar", renovar)
        }
        androidx.navigation.fragment.NavHostFragment.findNavController(fragmento).navigate(R.id.membresiaFragment, args)
    }
    fragmento.viewLifecycleOwner.lifecycleScope.launch {
        repo.estado(rol).collect { estado ->
            mostrar(estado, conBotones, compacta, soloSiHaceFalta, { abrir(it, true) }, { abrir(it, false) })
        }
    }
}
