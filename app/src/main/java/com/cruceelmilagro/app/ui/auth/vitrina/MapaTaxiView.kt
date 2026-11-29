package com.cruceelmilagro.app.ui.auth.vitrina

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.cruceelmilagro.app.R

/**
 * Mapa **dibujado** (calles en líneas suaves, manzanas y un parque; sin teselas reales ni red) para la escena de iTaxi de la vitrina de la
 * bienvenida. Una sola vista que dibuja con `Canvas`: barata, sin sombras y sin imágenes. La escena la mueve con [pines] y [progresoMoto].
 */
class MapaTaxiView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    /** 0..1: opacidad de la ruta y de los dos pines (origen y destino). */
    var pines: Float = 1f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }

    /** < 0: la mototaxi no se ve. 0..1: avance a lo largo de la ruta. */
    var progresoMoto: Float = -1f
        set(v) { field = v; invalidate() }

    private val dp = resources.displayMetrics.density
    private fun c(res: Int) = ContextCompat.getColor(context, res)

    private val pFondo = Paint().apply { color = c(R.color.vitrina_mapa_fondo) }
    private val pManzana = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(R.color.vitrina_mapa_manzana) }
    private val pParque = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(R.color.vitrina_mapa_parque) }
    private val pCalle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = c(R.color.vitrina_mapa_calle); style = Paint.Style.STROKE; strokeWidth = 9 * dp; strokeCap = Paint.Cap.ROUND
    }
    private val pRuta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = c(R.color.cruce_primary); style = Paint.Style.STROKE; strokeWidth = 4 * dp; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val pOrigen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(R.color.vitrina_origen) }
    private val pDestino = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(R.color.vitrina_destino) }
    private val pAro = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(R.color.cruce_surface) }
    private val iconoMoto = ContextCompat.getDrawable(context, R.drawable.ic_moto)?.mutate()?.let { d ->
        DrawableCompat.wrap(d).also { DrawableCompat.setTint(it, c(R.color.cruce_primary)) }
    }

    // Ruta (en fracciones del ancho y el alto) por las calles: sube por la de la izquierda, cruza y sube por la de la derecha.
    // Va en la mitad de arriba: abajo se superponen las tarjetas de la escena.
    private val xCalles = floatArrayOf(0.12f, 0.47f, 0.82f)
    private val yCalles = floatArrayOf(0.08f, 0.24f, 0.58f, 0.95f)
    private val ruta = listOf(0.12f to 0.42f, 0.12f to 0.24f, 0.82f to 0.24f, 0.82f to 0.08f)

    private val camino = Path()
    private val medidor = PathMeasure()
    private val pos = FloatArray(2)
    private val tmp = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        camino.reset()
        ruta.forEachIndexed { i, (fx, fy) -> if (i == 0) camino.moveTo(fx * w, fy * h) else camino.lineTo(fx * w, fy * h) }
        medidor.setPath(camino, false)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, pFondo)
        // manzanas y un parque entre las calles
        for (i in 0 until xCalles.size - 1) for (j in 0 until yCalles.size - 1) {
            tmp.set(xCalles[i] * w + 7 * dp, yCalles[j] * h + 7 * dp, xCalles[i + 1] * w - 7 * dp, yCalles[j + 1] * h - 7 * dp)
            canvas.drawRoundRect(tmp, 8 * dp, 8 * dp, if (i == 1 && j == 1) pParque else pManzana)
        }
        for (x in xCalles) canvas.drawLine(x * w, 0f, x * w, h, pCalle)
        for (y in yCalles) canvas.drawLine(0f, y * h, w, y * h, pCalle)

        if (pines > 0f) {
            val a = (pines * 255).toInt()
            pRuta.alpha = a; pOrigen.alpha = a; pDestino.alpha = a; pAro.alpha = a
            canvas.drawPath(camino, pRuta)
            val (ox, oy) = ruta.first(); val (dx, dy) = ruta.last()
            canvas.drawCircle(ox * w, oy * h, 9 * dp, pAro); canvas.drawCircle(ox * w, oy * h, 6 * dp, pOrigen)
            canvas.drawCircle(dx * w, dy * h, 9 * dp, pAro); canvas.drawCircle(dx * w, dy * h, 6 * dp, pDestino)
        }
        if (progresoMoto >= 0f && medidor.length > 0f) {
            medidor.getPosTan(medidor.length * progresoMoto.coerceIn(0f, 1f), pos, null)
            pAro.alpha = 255
            canvas.drawCircle(pos[0], pos[1], 14 * dp, pAro)
            iconoMoto?.let {
                val r = (9 * dp).toInt()
                it.setBounds((pos[0] - r).toInt(), (pos[1] - r).toInt(), (pos[0] + r).toInt(), (pos[1] + r).toInt())
                it.draw(canvas)
            }
        }
    }
}
