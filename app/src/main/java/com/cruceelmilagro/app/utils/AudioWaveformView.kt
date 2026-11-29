package com.cruceelmilagro.app.utils

import com.cruceelmilagro.app.utils.cruceColor

import com.cruceelmilagro.app.R

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * Visualizador de onda de audio estilo WhatsApp.
 * Se alimenta con [addAmplitude] (0f..1f) mientras se graba y dibuja barras
 * que se desplazan de derecha a izquierda reaccionando a la voz en tiempo real.
 */
class AudioWaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val density = resources.displayMetrics.density
    private val barWidth = 3f * density
    private val barGap = 2f * density
    private val cornerRadius = 2f * density

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.cruceColor(R.color.cruce_primary)
        style = Paint.Style.FILL
    }
    private val idlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.cruceColor(R.color.cruce_text_hint)
        style = Paint.Style.FILL
    }

    private val amplitudes = ArrayDeque<Float>()
    private val rect = RectF()
    private var paused = false

    /** Cantidad de barras que caben en el ancho actual. */
    private fun maxBars(): Int {
        if (width <= 0) return 48
        return max(1, (width / (barWidth + barGap)).toInt())
    }

    /** Agrega una muestra de amplitud normalizada (0f..1f). */
    fun addAmplitude(amp: Float) {
        if (paused) return
        val clamped = amp.coerceIn(0f, 1f)
        amplitudes.addLast(clamped)
        while (amplitudes.size > maxBars()) amplitudes.removeFirst()
        invalidate()
    }

    fun setPaused(value: Boolean) { paused = value }

    /** Limpia la onda (al iniciar una nueva grabación). */
    fun reset() {
        amplitudes.clear()
        paused = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        val centerY = h / 2f
        val minBar = 3f * density
        val maxBar = h * 0.92f

        val bars = amplitudes.toList()
        val total = maxBars()
        // Dibuja alineado a la derecha (lo más reciente a la derecha).
        var x = width - barWidth
        for (i in bars.indices.reversed()) {
            if (x < 0) break
            val amp = bars[i]
            val barH = (minBar + amp * (maxBar - minBar)).coerceAtMost(maxBar)
            rect.set(x, centerY - barH / 2f, x + barWidth, centerY + barH / 2f)
            // Las barras más recientes (derecha) en color de acento; las viejas atenuadas.
            val recent = (bars.size - i) <= total * 0.5
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, if (recent) activePaint else idlePaint)
            x -= (barWidth + barGap)
        }
    }
}
