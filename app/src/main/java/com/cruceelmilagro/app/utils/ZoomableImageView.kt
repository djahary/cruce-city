package com.cruceelmilagro.app.utils

import android.content.Context
import android.graphics.Matrix
import android.graphics.PointF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.max
import kotlin.math.min

/**
 * ImageView con zoom por pellizco, arrastre cuando está ampliada y doble-toque
 * para acercar/restablecer. Pensado para ver fotos a pantalla completa.
 */
class ZoomableImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : AppCompatImageView(context, attrs, defStyle) {

    private val matrixValues = FloatArray(9)
    private val imgMatrix = Matrix()
    private var minScale = 1f
    private val maxScale = 5f
    private var scale = 1f

    private val last = PointF()
    private var dragging = false

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            var factor = detector.scaleFactor
            val newScale = scale * factor
            if (newScale in minScale..maxScale) {
                scale = newScale
            } else {
                factor = if (newScale < minScale) minScale / scale else maxScale / scale
                scale *= factor
            }
            imgMatrix.postScale(factor, factor, detector.focusX, detector.focusY)
            fixTranslation()
            imageMatrix = imgMatrix
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (scale > minScale * 1.1f) {
                resetZoom()
            } else {
                val target = 2.5f
                imgMatrix.postScale(target / scale, target / scale, e.x, e.y)
                scale = target
                fixTranslation()
                imageMatrix = imgMatrix
            }
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
        isClickable = true
    }

    override fun setImageDrawable(drawable: android.graphics.drawable.Drawable?) {
        super.setImageDrawable(drawable)
        if (drawable != null && width > 0 && height > 0) center()
    }

    private fun resetZoom() {
        scale = minScale
        center()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (drawable != null) center()
    }

    /** Centra y ajusta la imagen al ancho/alto del view. */
    private fun center() {
        val d = drawable ?: return
        val vw = width.toFloat(); val vh = height.toFloat()
        val dw = d.intrinsicWidth.toFloat(); val dh = d.intrinsicHeight.toFloat()
        if (dw <= 0 || dh <= 0 || vw <= 0 || vh <= 0) return
        val fit = min(vw / dw, vh / dh)
        minScale = fit
        scale = fit
        imgMatrix.reset()
        imgMatrix.postScale(fit, fit)
        val tx = (vw - dw * fit) / 2f
        val ty = (vh - dh * fit) / 2f
        imgMatrix.postTranslate(tx, ty)
        imageMatrix = imgMatrix
    }

    private fun fixTranslation() {
        imgMatrix.getValues(matrixValues)
        val transX = matrixValues[Matrix.MTRANS_X]
        val transY = matrixValues[Matrix.MTRANS_Y]
        val d = drawable ?: return
        val contentW = d.intrinsicWidth * scale
        val contentH = d.intrinsicHeight * scale
        val fixX = getFixTrans(transX, width.toFloat(), contentW)
        val fixY = getFixTrans(transY, height.toFloat(), contentH)
        imgMatrix.postTranslate(fixX, fixY)
    }

    private fun getFixTrans(trans: Float, viewSize: Float, contentSize: Float): Float {
        val minTrans: Float; val maxTrans: Float
        if (contentSize <= viewSize) {
            minTrans = (viewSize - contentSize) / 2f
            maxTrans = minTrans
        } else {
            minTrans = viewSize - contentSize
            maxTrans = 0f
        }
        if (trans < minTrans) return minTrans - trans
        if (trans > maxTrans) return maxTrans - trans
        return 0f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                last.set(event.x, event.y)
                dragging = scale > minScale
                parent?.requestDisallowInterceptTouchEvent(dragging)
            }
            MotionEvent.ACTION_MOVE -> if (dragging && !scaleDetector.isInProgress) {
                val dx = event.x - last.x
                val dy = event.y - last.y
                imgMatrix.postTranslate(dx, dy)
                fixTranslation()
                imageMatrix = imgMatrix
                last.set(event.x, event.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}
