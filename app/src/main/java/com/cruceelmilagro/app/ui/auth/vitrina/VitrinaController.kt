package com.cruceelmilagro.app.ui.auth.vitrina

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.VitrinaBinding
import com.cruceelmilagro.app.databinding.VitrinaEscenaChatsBinding
import com.cruceelmilagro.app.databinding.VitrinaEscenaMuroBinding
import com.cruceelmilagro.app.databinding.VitrinaEscenaTaxiBinding
import com.cruceelmilagro.app.databinding.VitrinaEscenaTiendaBinding
import com.cruceelmilagro.app.databinding.VitrinaProductoBinding

/**
 * Vitrina animada de la bienvenida (prompt 26): 4 escenas de ejemplo (iTaxi, Muro, Chats, Tienda) de ~5 s que cambian solas.
 *
 * **Diseño:** cada escena es una función del tiempo `render(t)` con `t` de 0 a 1; un solo `ValueAnimator` lineal la mueve. Así **pausar es
 * pausar un animador**, y con las animaciones del sistema apagadas basta con `render(1f)` (la escena queda quieta y completa).
 * Sin librerías, sin video, sin GIF, sin fotos y sin sombras por tarjeta (solo la de la ventana).
 */
class VitrinaController(private val b: VitrinaBinding, private val animaciones: Boolean) {

    private val ctx = b.root.context
    private val escenas: List<Escena> = listOf(
        EscenaTaxi(b.escenaTaxi), EscenaMuro(b.escenaMuro), EscenaChats(b.escenaChats), EscenaTienda(b.escenaTienda, LayoutInflater.from(ctx))
    )
    private val puntos = listOf(b.punto0, b.punto1, b.punto2, b.punto3)
    private var actual = -1
    private var animador: ValueAnimator? = null
    private var pausadoPorElVecino = false
    private var enPrimerPlano = true
    private var cancelando = false

    fun iniciar() {
        puntos.forEachIndexed { i, p ->
            p.contentDescription = ctx.getString(R.string.vitrina_punto_desc, i + 1)
            p.setOnClickListener { ir(i) }
        }
        // Tocar la vitrina la pausa y otro toque la reanuda (norma de accesibilidad para lo que se mueve solo más de 5 s).
        // Con las animaciones apagadas no hay nada que pausar: el toque pasa a la escena siguiente.
        b.vitrinaVentana.setOnClickListener {
            if (animaciones) alternarPausa() else ir((actual + 1) % escenas.size)
        }
        ir(0)
    }

    private fun alternarPausa() {
        pausadoPorElVecino = !pausadoPorElVecino
        aplicarPausa()
    }

    private fun aplicarPausa() {
        val a = animador ?: return
        if (!a.isStarted) return
        if (pausadoPorElVecino || !enPrimerPlano) { if (a.isRunning) a.pause() } else if (a.isPaused) a.resume()
    }

    /** `onPause` de la pantalla: se detiene el movimiento. */
    fun pausar() { enPrimerPlano = false; aplicarPausa() }

    /** `onResume`: sigue, salvo que el vecino la haya pausado. */
    fun reanudar() { enPrimerPlano = true; aplicarPausa() }

    /** Se quita la vitrina (un error tiene prioridad, o no cabe): se para todo. */
    fun detener() {
        cancelando = true
        animador?.cancel()
        animador = null
        cancelando = false
    }

    private fun ir(i: Int) {
        detener()
        actual = i
        escenas.forEachIndexed { k, e ->
            e.raiz.visibility = if (k == i) View.VISIBLE else View.GONE
        }
        val e = escenas[i]
        b.vitrinaTitulo.setText(e.titulo)
        b.vitrinaVentana.contentDescription = ctx.getString(e.descripcion)
        puntos.forEachIndexed { k, p ->
            p.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, if (k == i) R.color.cruce_primary else R.color.cruce_outline_strong))
            p.alpha = if (k == i) 1f else 0.45f
        }
        if (!animaciones) {
            // Animaciones del sistema apagadas: la escena queda quieta y completa; se cambia con los puntos
            e.raiz.alpha = 1f
            e.render(1f)
            return
        }
        e.render(0f)
        e.raiz.alpha = 0f
        e.raiz.animate().alpha(1f).setDuration(220).start()
        animador = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURACION_ESCENA_MS
            interpolator = LinearInterpolator()
            addUpdateListener { e.render(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelando) ir((actual + 1) % escenas.size)
                }
            })
            start()
        }
        aplicarPausa()
    }

    companion object {
        const val DURACION_ESCENA_MS = 5200L
    }
}

// ───────────────────────────── utilidades ─────────────────────────────

/** Fracción 0..1 del tramo [a, b] de la línea de tiempo de una escena. */
internal fun tramo(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

private fun suave(x: Float): Float = x * x * (3 - 2 * x)

/** Aparece con un desplazamiento corto: opacidad y posición según el avance [p] (0 = oculto, 1 = en su sitio). */
private fun aparecer(v: View, p: Float, dx: Float = 0f, dy: Float = 0f) {
    val s = suave(p)
    v.alpha = s
    v.translationX = (1 - s) * dx
    v.translationY = (1 - s) * dy
    v.visibility = if (p > 0f) View.VISIBLE else View.INVISIBLE
}

internal interface Escena {
    val raiz: View
    val titulo: Int
    val descripcion: Int
    /** Pone la escena en el instante [t] (0..1). Sin estado propio: se puede llamar en cualquier orden. */
    fun render(t: Float)
}

// ───────────────────────────── 1. iTaxi ─────────────────────────────

internal class EscenaTaxi(private val b: VitrinaEscenaTaxiBinding) : Escena {
    override val raiz: View = b.raizTaxi
    override val titulo = R.string.vitrina_titulo_taxi
    override val descripcion = R.string.vitrina_desc_taxi
    private val dp = b.root.resources.displayMetrics.density
    private var textoAceptar = -1

    override fun render(t: Float) {
        b.mapaTaxi.pines = tramo(t, 0f, 0.08f)
        // «Buscando mototaxi…» con su barra avanzando
        val entra = tramo(t, 0.08f, 0.14f)
        val sale = tramo(t, 0.28f, 0.33f)
        aparecer(b.taxiBuscando, entra * (1 - sale), dy = 16 * dp)
        b.taxiBuscando.alpha = suave(entra) * (1 - suave(sale))
        b.taxiBarra.pivotX = 0f
        b.taxiBarra.scaleX = tramo(t, 0.08f, 0.30f).coerceAtLeast(0.02f)
        // La oferta: chofer, precio en soles y «llega en 2 min»
        aparecer(b.taxiOferta, tramo(t, 0.33f, 0.42f), dy = 20 * dp)
        // «Aceptar» se aprieta y pasa a «En camino»
        val apreton = tramo(t, 0.52f, 0.55f) * (1 - tramo(t, 0.55f, 0.58f))
        b.taxiAceptar.scaleX = 1f - 0.1f * apreton
        b.taxiAceptar.scaleY = 1f - 0.1f * apreton
        val texto = if (t >= 0.58f) R.string.vitrina_taxi_en_camino else R.string.vitrina_taxi_aceptar
        if (texto != textoAceptar) { textoAceptar = texto; b.taxiAceptar.setText(texto) }
        // La mototaxi avanza por la ruta
        b.mapaTaxi.progresoMoto = if (t < 0.58f) -1f else suave(tramo(t, 0.58f, 0.96f))
    }
}

// ───────────────────────────── 2. Muro comunitario ─────────────────────────────

internal class EscenaMuro(private val b: VitrinaEscenaMuroBinding) : Escena {
    override val raiz: View = b.raizMuro
    override val titulo = R.string.vitrina_titulo_muro
    override val descripcion = R.string.vitrina_desc_muro
    private val dp = b.root.resources.displayMetrics.density
    private var contador = -1

    override fun render(t: Float) {
        // entra un comentario y luego otro, y el contador sube
        aparecer(b.muroComentario1, tramo(t, 0.22f, 0.34f), dy = 14 * dp)
        aparecer(b.muroComentario2, tramo(t, 0.52f, 0.64f), dy = 14 * dp)
        val n = if (t >= 0.60f) 2 else if (t >= 0.30f) 1 else 0
        if (n != contador) {
            contador = n
            b.muroContador.setText(when (n) { 2 -> R.string.vitrina_muro_dos_comentarios; 1 -> R.string.vitrina_muro_un_comentario; else -> R.string.vitrina_muro_comentar })
        }
    }
}

// ───────────────────────────── 3. Chats ─────────────────────────────

internal class EscenaChats(private val b: VitrinaEscenaChatsBinding) : Escena {
    override val raiz: View = b.raizChats
    override val titulo = R.string.vitrina_titulo_chats
    override val descripcion = R.string.vitrina_desc_chats
    private val dp = b.root.resources.displayMetrics.density

    override fun render(t: Float) {
        aparecer(b.chatMsg1, tramo(t, 0.08f, 0.16f), dx = -18 * dp)
        aparecer(b.chatMsg2, tramo(t, 0.30f, 0.38f), dx = 18 * dp)
        // «escribiendo…» parpadea y la respuesta lo reemplaza
        val escribiendo = t in 0.50f..0.76f
        b.chatEscribiendo.visibility = if (escribiendo) View.VISIBLE else View.INVISIBLE
        b.chatEscribiendo.alpha = if (escribiendo) 0.55f + 0.45f * kotlin.math.abs(kotlin.math.sin(t * 40f)) else 0f
        aparecer(b.chatMsg3, tramo(t, 0.76f, 0.84f), dx = -18 * dp)
    }
}

// ───────────────────────────── 4. Tienda ─────────────────────────────

internal class EscenaTienda(private val b: VitrinaEscenaTiendaBinding, inflater: LayoutInflater) : Escena {
    override val raiz: View = b.raizTienda
    override val titulo = R.string.vitrina_titulo_tienda
    override val descripcion = R.string.vitrina_desc_tienda

    private class Prod(val forma: Int, val nombre: Int, val precio: Int, val favorito: Boolean)

    init {
        val col1 = listOf(
            Prod(R.drawable.vitrina_forma_pan, R.string.vitrina_prod_pan, R.string.vitrina_prod_pan_precio, true),
            Prod(R.drawable.vitrina_forma_abarrote, R.string.vitrina_prod_arroz, R.string.vitrina_prod_arroz_precio, false),
            Prod(R.drawable.vitrina_forma_abarrote, R.string.vitrina_prod_huevos, R.string.vitrina_prod_huevos_precio, false),
            Prod(R.drawable.vitrina_forma_abarrote, R.string.vitrina_prod_leche, R.string.vitrina_prod_leche_precio, true)
        )
        val col2 = listOf(
            Prod(R.drawable.vitrina_forma_fruta, R.string.vitrina_prod_platanos, R.string.vitrina_prod_platanos_precio, false),
            Prod(R.drawable.vitrina_forma_comida, R.string.vitrina_prod_menu, R.string.vitrina_prod_menu_precio, true),
            Prod(R.drawable.vitrina_forma_fruta, R.string.vitrina_prod_limones, R.string.vitrina_prod_limones_precio, false),
            Prod(R.drawable.vitrina_forma_pan, R.string.vitrina_prod_empanada, R.string.vitrina_prod_empanada_precio, false)
        )
        // Cada columna se repite dos veces: al subir una vuelta completa el bucle no tiene saltos
        for (vuelta in 0..1) {
            col1.forEach { agregar(inflater, b.tiendaColumna1, it) }
            col2.forEach { agregar(inflater, b.tiendaColumna2, it) }
        }
    }

    private fun agregar(inflater: LayoutInflater, col: android.view.ViewGroup, p: Prod) {
        val v = VitrinaProductoBinding.inflate(inflater, col, false)
        v.prodForma.setImageResource(p.forma)
        v.prodNombre.setText(p.nombre)
        v.prodPrecio.setText(p.precio)
        if (p.favorito) {
            v.prodCorazon.setImageResource(R.drawable.ic_favorite_filled)
            v.prodCorazon.setColorFilter(androidx.core.content.ContextCompat.getColor(col.context, R.color.cruce_error))
        }
        col.addView(v.root)
    }

    override fun render(t: Float) {
        val col = b.tiendaColumna1
        if (col.childCount < 5) return
        // una vuelta = 4 tarjetas; en cada escena sube exactamente una vuelta
        val vuelta = col.getChildAt(4).top - col.getChildAt(0).top
        b.tiendaRejilla.translationY = -t * vuelta
    }
}
