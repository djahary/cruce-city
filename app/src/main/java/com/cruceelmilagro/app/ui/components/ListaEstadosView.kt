package com.cruceelmilagro.app.ui.components

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.DrawableRes
import android.widget.LinearLayout
import android.widget.TextView
import com.cruceelmilagro.app.R

/**
 * Estados de una lista (spec 006 B6): esqueleto mientras carga, vacío con mensaje claro y error con «Reintentar».
 * Se coloca donde va la lista; [contenido] es la lista (o el bloque) que se oculta cuando se muestra un estado.
 */
class ListaEstadosView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    /** Vista de datos (normalmente el RecyclerView) que se oculta mientras se muestra un estado. */
    var contenido: View? = null

    /** Acción del botón «Reintentar». */
    var alReintentar: (() -> Unit)? = null

    private val esqueleto: LinearLayout
    private val vacio: View
    private val error: View
    private val ivVacio: ImageView
    private val tvVacioTitulo: TextView
    private val tvVacioMensaje: TextView
    private val tvErrorTitulo: TextView
    private val tvErrorMensaje: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_lista_estados, this, true)
        esqueleto = findViewById(R.id.llEsqueleto)
        vacio = findViewById(R.id.llVacio)
        error = findViewById(R.id.llError)
        ivVacio = findViewById(R.id.ivVacio)
        tvVacioTitulo = findViewById(R.id.tvVacioTitulo)
        tvVacioMensaje = findViewById(R.id.tvVacioMensaje)
        tvErrorTitulo = findViewById(R.id.tvErrorTitulo)
        tvErrorMensaje = findViewById(R.id.tvErrorMensaje)
        findViewById<View>(R.id.btnReintentar).setOnClickListener { alReintentar?.invoke() }
        filasEsqueleto(5)
        visibility = GONE
    }

    /** Número de filas del esqueleto (5 por defecto; menos para tiras o secciones pequeñas). */
    fun filasEsqueleto(n: Int) {
        esqueleto.removeAllViews()
        repeat(n) { LayoutInflater.from(context).inflate(R.layout.item_skeleton_fila, esqueleto, true) }
    }

    fun cargando() = mostrar(esqueleto)

    /** [pose]: Romeo de este vacío (por omisión pensando; `romeo_compras` en tienda y pedidos, `romeo_durmiendo` sin choferes en línea). */
    fun vacio(titulo: String, mensaje: String, @DrawableRes pose: Int = R.drawable.romeo_pensando) {
        ivVacio.setImageResource(pose)
        tvVacioTitulo.text = titulo
        tvVacioMensaje.text = mensaje
        mostrar(vacio)
    }

    fun error(
        titulo: String = "No pudimos cargar la lista",
        mensaje: String = "Revisa tu conexión e inténtalo de nuevo."
    ) {
        tvErrorTitulo.text = titulo
        tvErrorMensaje.text = mensaje
        mostrar(error)
    }

    /** Oculta los estados sin tocar la lista (la pantalla la gestiona, p. ej. al cambiar de pestaña). */
    fun ocultar() {
        visibility = GONE
    }

    /** Hay datos: se oculta todo estado y se muestra la lista. */
    fun conDatos() = mostrar(null)

    private fun mostrar(activo: View?) {
        esqueleto.visibility = if (activo === esqueleto) VISIBLE else GONE
        vacio.visibility = if (activo === vacio) VISIBLE else GONE
        error.visibility = if (activo === error) VISIBLE else GONE
        visibility = if (activo == null) GONE else VISIBLE
        contenido?.visibility = if (activo == null) VISIBLE else GONE
    }
}
