package com.cruceelmilagro.app.ui.itaxi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.cruceelmilagro.app.R

/**
 * Ícono del chofer (aro naranja) o del propio vecino (aro de la marca y la etiqueta «Tú») en el mapa (spec 029): un círculo con su foto (o su inicial si aún no llegó o no tiene), el borde de la marca y su nombre debajo.
 * Se **dibuja una vez** (`Canvas`) y se le cambia al marcador **una sola vez** cuando llega la foto: mover al chofer solo cambia la posición del marcador
 * y no vuelve a descargar ni a dibujar nada. Sin sombras ni vistas: un `BitmapDrawable` por chofer.
 */
object MarcadorChofer {
    /** Altura relativa del centro del círculo dentro del ícono (círculo de 46 dp con aro de 3 dp, 3 dp de aire y la etiqueta de 17 dp): ancla del marcador sobre la posición real. */
    const val ANCLA_Y = (3f + 23f) / (46f + 6f + 3f + 17f)

    fun crear(ctx: Context, nombre: String, foto: Bitmap?, colorAro: Int = R.color.cruce_warning, etiqueta: String? = null): Drawable {
        val d = ctx.resources.displayMetrics.density
        val diametro = 46 * d
        val borde = 3 * d
        val etiquetaAlto = 17 * d
        val ancho = maxOf(diametro + 2 * borde, 84 * d).toInt()
        val alto = (diametro + 2 * borde + 3 * d + etiquetaAlto).toInt()
        val bmp = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = ancho / 2f
        val cy = borde + diametro / 2f
        val radio = diametro / 2f

        // Aro de la marca (naranja de iTaxi) y fondo blanco
        c.drawCircle(cx, cy, radio + borde, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(ctx, colorAro) })
        c.drawCircle(cx, cy, radio, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(ctx, R.color.cruce_surface) })

        if (foto != null) {
            val lado = minOf(foto.width, foto.height)
            val recorte = Bitmap.createBitmap(foto, (foto.width - lado) / 2, (foto.height - lado) / 2, lado, lado)
            val escalada = Bitmap.createScaledBitmap(recorte, diametro.toInt(), diametro.toInt(), true)
            val sombreador = BitmapShader(escalada, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val pincel = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = sombreador }
            c.save(); c.translate(cx - radio, cy - radio); c.drawCircle(radio, radio, radio, pincel); c.restore()
        } else {
            // Iniciales sobre el naranja de la marca
            c.drawCircle(cx, cy, radio, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(ctx, colorAro) })
            val letra = nombre.trim().firstOrNull()?.uppercase() ?: "C"
            val pincelLetra = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ContextCompat.getColor(ctx, R.color.cruce_on_primary); textSize = 22 * d; textAlign = Paint.Align.CENTER
                typeface = ResourcesCompat.getFont(ctx, R.font.nunito_extrabold) ?: Typeface.DEFAULT_BOLD
            }
            c.drawText(letra, cx, cy - (pincelLetra.descent() + pincelLetra.ascent()) / 2, pincelLetra)
        }

        // Nombre debajo, en una pastilla legible en claro y en oscuro
        val pincelNombre = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(ctx, R.color.cruce_text_primary); textSize = 11 * d; textAlign = Paint.Align.CENTER
            typeface = ResourcesCompat.getFont(ctx, R.font.nunito_bold) ?: Typeface.DEFAULT_BOLD
        }
        val texto = etiqueta ?: nombre.trim().substringBefore(' ').take(14).ifEmpty { "Chofer" }
        val anchoTexto = pincelNombre.measureText(texto)
        val yEtiqueta = diametro + 2 * borde + 3 * d
        val pastilla = RectF(cx - anchoTexto / 2 - 6 * d, yEtiqueta, cx + anchoTexto / 2 + 6 * d, yEtiqueta + etiquetaAlto)
        c.drawRoundRect(pastilla, 9 * d, 9 * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ContextCompat.getColor(ctx, R.color.cruce_surface) })
        c.drawText(texto, cx, pastilla.centerY() - (pincelNombre.descent() + pincelNombre.ascent()) / 2, pincelNombre)
        return BitmapDrawable(ctx.resources, bmp)
    }
}
