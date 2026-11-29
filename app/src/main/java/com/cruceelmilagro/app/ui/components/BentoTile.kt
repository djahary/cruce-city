package com.cruceelmilagro.app.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.R
import com.google.android.material.card.MaterialCardView

/**
 * Tarjeta Bento (spec 016): una idea por tarjeta, seis variantes sobre una misma anatomía.
 *
 * Variantes (`app:tileVariant`): `accion`, `dato`, `destacado` (máx. 1 por pantalla), `media`, `lista`, `calido`.
 * Todos los colores salen de los tokens `cruce_*` (claro/oscuro automático); no hay hexadecimales.
 *
 * Alturas: la tarjeta pide solo una altura **mínima** (`cruce_tile_min_height`); crece con el texto
 * (fuente al 130 %) y nunca recorta. En un bloque bento se usa `layout_height="match_parent"` en una fila de
 * `LinearLayout` para que las tarjetas vecinas se estiren.
 *
 * Variante `lista`: las vistas hijas escritas en el XML se mueven a [listContainer].
 */
class BentoTile @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle
) : MaterialCardView(context, attrs, defStyleAttr) {

    enum class Variant { ACCION, DATO, DESTACADO, MEDIA, LISTA, CALIDO }
    enum class Tone { PRIMARY, SUCCESS, WARNING, INFO, ERROR, ACCENT, NEUTRAL }

    val variant: Variant
    private var tone: Tone

    private val iconContainer: View?
    private val iconView: ImageView?
    private val titleView: TextView?
    private val subtitleView: TextView?
    private val valueView: TextView?
    private val badgeView: TextView?
    private val tagView: TextView?
    private val overlineView: TextView?
    private val actionView: TextView?
    private val mediaView: BentoMediaView?
    private val scrimView: View?
    private val dashedView: View?
    private val seeAllView: TextView?

    /** Contenedor de las vistas hijas de la variante `lista` (nulo en las demás). */
    val listContainer: LinearLayout?

    private var ready = false

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.BentoTile, defStyleAttr, 0)
        variant = Variant.values()[a.getInt(R.styleable.BentoTile_tileVariant, 0)]
        tone = Tone.values()[a.getInt(R.styleable.BentoTile_tileTone, 0)]
        val iconRes = a.getResourceId(R.styleable.BentoTile_tileIcon, 0)
        val title = a.getString(R.styleable.BentoTile_tileTitle)
        val subtitle = a.getString(R.styleable.BentoTile_tileSubtitle)
        val value = a.getString(R.styleable.BentoTile_tileValue)
        val actionText = a.getString(R.styleable.BentoTile_tileActionText)
        val badge = a.getString(R.styleable.BentoTile_tileBadge)
        val tag = a.getString(R.styleable.BentoTile_tileTag)
        val overline = a.getString(R.styleable.BentoTile_tileOverline)
        val showSeeAll = a.getBoolean(R.styleable.BentoTile_tileShowSeeAll, true)
        val dashed = a.getBoolean(R.styleable.BentoTile_tileDashed, false)
        a.recycle()

        radius = resources.getDimension(R.dimen.cruce_radius_tile)
        cardElevation = 0f
        minimumHeight = resources.getDimensionPixelSize(R.dimen.cruce_tile_min_height)

        val layoutRes = when (variant) {
            Variant.CALIDO -> R.layout.view_bento_tile_row
            Variant.LISTA -> R.layout.view_bento_tile_list
            else -> R.layout.view_bento_tile_stack
        }
        LayoutInflater.from(context).inflate(layoutRes, this, true)

        iconContainer = findViewById(R.id.tileIconContainer)
        iconView = findViewById(R.id.tileIcon)
        titleView = findViewById(R.id.tileTitle)
        subtitleView = findViewById(R.id.tileSubtitle)
        valueView = findViewById(R.id.tileValue)
        badgeView = findViewById(R.id.tileBadge)
        tagView = findViewById(R.id.tileTag)
        overlineView = findViewById(R.id.tileOverline)
        actionView = findViewById(R.id.tileAction)
        mediaView = findViewById(R.id.tileMedia)
        scrimView = findViewById(R.id.tileScrim)
        dashedView = findViewById(R.id.tileDashed)
        seeAllView = findViewById(R.id.tileSeeAll)
        listContainer = findViewById(R.id.tileListContent)

        applyVariantStyle()
        if (iconRes != 0) setIcon(iconRes)
        setTitle(title)
        setSubtitle(subtitle)
        setValue(value)
        setBadge(badge)
        setTag(tag)
        setOverline(overline)
        setActionText(actionText)
        seeAllView?.visibility = if (showSeeAll) View.VISIBLE else View.GONE
        if (dashed) setDashed(true)

        // El contenedor de una tarjeta `lista` no es tocable como un todo (tiene "Ver todo" y filas propias).
        ready = true
    }

    // ───────────────────────────── API ─────────────────────────────

    fun setIcon(@DrawableRes res: Int) {
        iconView?.setImageResource(res)
        iconContainer?.visibility = if (res == 0) View.GONE else View.VISIBLE
    }

    fun setTitle(text: CharSequence?) {
        titleView?.text = text
        titleView?.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    fun setSubtitle(text: CharSequence?) = setOptionalText(subtitleView, text)

    /** Número grande de la variante `dato`. */
    fun setValue(text: CharSequence?) = setOptionalText(valueView, text)

    /** Contador ámbar (p. ej. notificaciones nuevas). Texto vacío o nulo lo oculta. */
    fun setBadge(text: CharSequence?) = setOptionalText(badgeView, text)

    /** Etiqueta en píldora ámbar sobre el título (variante `media`). */
    fun setTag(text: CharSequence?) = setOptionalText(tagView, text)

    fun setOverline(text: CharSequence?) = setOptionalText(overlineView, text)

    /** Botón visual de la variante `destacado` ("Pedir ahora →"); el toque lo recibe toda la tarjeta. */
    fun setActionText(text: CharSequence?) {
        val v = actionView ?: return
        setOptionalText(v, text)
        if (!text.isNullOrEmpty()) {
            v.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_bento_flecha, 0)
        }
    }

    /** Carga una imagen (URL) en la variante `media`. Sin imagen se ve el fondo `surfaceVariant`. */
    fun setMedia(url: String?) {
        val iv = mediaView ?: return
        if (url.isNullOrEmpty()) {
            iv.setImageDrawable(null)
        } else if (url.startsWith("http://") || url.startsWith("https://")) {
            Glide.with(this).load(url).centerCrop().into(iv)
        } else {
            // Las imágenes de Firestore pueden venir en base64 (con o sin cabecera «data:image/…;base64,»)
            try {
                val limpio = if (url.contains(",")) url.substringAfter(",") else url
                val bytes = android.util.Base64.decode(limpio, android.util.Base64.DEFAULT)
                Glide.with(this).load(bytes).centerCrop().into(iv)
            } catch (e: Exception) {
                iv.setImageDrawable(null)
            }
        }
    }

    /** Variante `media` con una imagen remota (caché por versión) o, si no hay, una URL `https://` (spec 022). */
    fun setMedia(imagen: com.cruceelmilagro.app.data.imagenes.ImagenRemota?, url: String?) {
        val iv = mediaView ?: return
        if (imagen == null) { setMedia(url); return }
        iv.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(iv, imagen)
    }

    fun setMediaResource(@DrawableRes res: Int) {
        mediaView?.setImageResource(res)
    }

    /**
     * Tarjeta de invitación ("¿Tienes un negocio?"): fondo del tema y borde punteado.
     * Solo para las variantes `accion` y `dato`.
     */
    fun setDashed(value: Boolean) {
        val dashed = dashedView ?: return
        if (variant != Variant.ACCION && variant != Variant.DATO) return
        dashed.visibility = if (value) View.VISIBLE else View.GONE
        if (value) {
            setCardBackgroundColor(color(R.color.cruce_background))
            strokeWidth = 0
        } else {
            setCardBackgroundColor(color(R.color.cruce_surface))
            strokeColor = color(R.color.cruce_outline)
            strokeWidth = resources.getDimensionPixelSize(R.dimen.cruce_stroke_card)
        }
    }

    fun setTone(value: Tone) {
        tone = value
        applyTone()
    }

    /** Hace tocable toda la tarjeta (con ripple) y le da la descripción de accesibilidad indicada o la derivada. */
    fun setOnTileClick(description: CharSequence? = null, listener: (() -> Unit)?) {
        if (listener == null) {
            setOnClickListener(null)
            isClickable = false
            return
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { listener() }
        contentDescription = description ?: defaultDescription()
    }

    /** Solo variante `lista`. */
    fun setOnSeeAllClick(listener: (() -> Unit)?) {
        seeAllView?.setOnClickListener(listener?.let { l -> View.OnClickListener { l() } })
    }

    // ─────────────────────────── Interno ───────────────────────────

    private fun setOptionalText(view: TextView?, text: CharSequence?) {
        view ?: return
        view.text = text
        view.visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    private fun defaultDescription(): String =
        listOfNotNull(titleView?.text?.toString(), valueView?.text?.toString(), subtitleView?.text?.toString())
            .filter { it.isNotBlank() }
            .joinToString(". ")

    private fun color(res: Int) = ContextCompat.getColor(context, res)

    private fun applyVariantStyle() {
        when (variant) {
            Variant.ACCION, Variant.DATO, Variant.LISTA -> {
                setCardBackgroundColor(color(R.color.cruce_surface))
                strokeColor = color(R.color.cruce_outline)
                strokeWidth = resources.getDimensionPixelSize(R.dimen.cruce_stroke_card)
            }
            Variant.DESTACADO -> {
                setCardBackgroundColor(color(R.color.cruce_primary))
                strokeWidth = 0
                titleView?.setTextAppearance(R.style.TextAppearance_Cruce_TileTitleLarge)
                titleView?.setTextColor(color(R.color.cruce_on_primary))
                titleView?.maxLines = 3
                subtitleView?.setTextColor(color(R.color.cruce_on_primary))
                subtitleView?.alpha = 0.92f
                overlineView?.setTextColor(color(R.color.cruce_on_primary))
                overlineView?.alpha = 0.9f
                iconContainer?.layoutParams = iconContainer?.layoutParams?.apply {
                    width = resources.getDimensionPixelSize(R.dimen.cruce_tile_icon_container_featured)
                    height = resources.getDimensionPixelSize(R.dimen.cruce_tile_icon_container_featured)
                }
                iconView?.layoutParams = iconView?.layoutParams?.apply {
                    width = resources.getDimensionPixelSize(R.dimen.cruce_tile_icon_featured)
                    height = resources.getDimensionPixelSize(R.dimen.cruce_tile_icon_featured)
                }
            }
            Variant.MEDIA -> {
                setCardBackgroundColor(color(R.color.cruce_surface_variant))
                strokeWidth = 0
                mediaView?.visibility = View.VISIBLE
                scrimView?.visibility = View.VISIBLE
                findViewById<View>(R.id.tileTopRow)?.visibility = View.GONE
                titleView?.setTextColor(color(R.color.blanco))
                titleView?.textSize = 19f
                subtitleView?.setTextColor(color(R.color.blanco))
                subtitleView?.alpha = 0.92f
                minimumHeight = resources.getDimensionPixelSize(R.dimen.cruce_tile_min_height) * 3 / 2 + 4
            }
            Variant.CALIDO -> {
                setCardBackgroundColor(color(R.color.cruce_accent_container))
                strokeWidth = 0
                overlineView?.setTextColor(color(R.color.cruce_text_secondary))
                minimumHeight = 0
            }
        }
        applyTone()
        // Sin acción que la haga tocable, la tarjeta no responde al toque (ripple solo si hay listener)
        isClickable = false
        rippleColor = ColorStateList.valueOf(color(R.color.cruce_primary_container))
    }

    private fun applyTone() {
        val container = iconContainer ?: return
        val icon = iconView ?: return
        val (bg, fg) = when {
            variant == Variant.DESTACADO -> R.color.cruce_on_primary_veil to R.color.cruce_on_primary
            variant == Variant.CALIDO -> R.color.cruce_accent to R.color.cruce_on_accent
            else -> when (tone) {
                Tone.PRIMARY -> R.color.cruce_primary_container to R.color.cruce_on_primary_container
                Tone.SUCCESS -> R.color.cruce_success_container to R.color.cruce_success
                Tone.WARNING -> R.color.cruce_warning_container to R.color.cruce_warning
                Tone.INFO -> R.color.cruce_info_container to R.color.cruce_info
                Tone.ERROR -> R.color.cruce_error_container to R.color.cruce_error
                Tone.ACCENT -> R.color.cruce_accent_container to R.color.cruce_warning
                Tone.NEUTRAL -> R.color.cruce_surface_variant to R.color.cruce_text_secondary
            }
        }
        ViewCompat.setBackgroundTintList(container, ColorStateList.valueOf(color(bg)))
        icon.imageTintList = ColorStateList.valueOf(color(fg))
    }

    /** Las vistas hijas escritas en el XML de una tarjeta `lista` van al contenedor interno. */
    override fun addView(child: View?, index: Int, params: ViewGroup.LayoutParams?) {
        val target = listContainer
        if (ready && target != null && child != null) {
            val lp = params as? LinearLayout.LayoutParams
                ?: LinearLayout.LayoutParams(
                    params?.width ?: ViewGroup.LayoutParams.MATCH_PARENT,
                    params?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
                )
            target.addView(child, lp)
        } else {
            super.addView(child, index, params)
        }
    }
}

/**
 * Imagen de fondo de la variante `media`: no aporta altura propia (la tarjeta crece con su texto y la foto se recorta
 * al tamaño final). Sin esto, `match_parent` dentro de una tarjeta `wrap_content` tomaría la altura de la foto.
 */
class BentoMediaView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : androidx.appcompat.widget.AppCompatImageView(context, attrs, defStyleAttr) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        } else {
            setMeasuredDimension(getDefaultSize(0, widthMeasureSpec), 0)
        }
    }
}
