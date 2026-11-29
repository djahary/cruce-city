package com.cruceelmilagro.app.ui.imagenes

import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.cruceelmilagro.app.data.imagenes.ImagenRemota
import com.cruceelmilagro.app.data.imagenes.Imagenes

/**
 * Mostrar imágenes de Firestore con la caché en el teléfono (spec 022). Todas las pantallas pasan por aquí: **`ruta + versión`** al cargador de Glide,
 * que no lee Firestore ni gasta red si esa versión ya está en el disco del teléfono.
 */
object ImagenesUi {

    /** Una imagen cualquiera (miniatura o completa). `null` = sin imagen: se limpia la vista. */
    fun mostrar(vista: ImageView, imagen: ImagenRemota?, circulo: Boolean = false, alFallar: (() -> Unit)? = null, alMostrar: (() -> Unit)? = null) {
        if (imagen == null) {
            Glide.with(vista).clear(vista)
            vista.setImageDrawable(null)
            alFallar?.invoke()
            return
        }
        var pedido = Glide.with(vista).load(imagen).diskCacheStrategy(DiskCacheStrategy.DATA).dontAnimate()
        if (circulo) pedido = pedido.circleCrop()
        pedido.listener(object : RequestListener<Drawable> {
            override fun onLoadFailed(e: GlideException?, model: Any?, target: Target<Drawable>, isFirstResource: Boolean): Boolean {
                vista.post { alFallar?.invoke() }
                return false
            }

            override fun onResourceReady(resource: Drawable, model: Any, target: Target<Drawable>?, dataSource: DataSource, isFirstResource: Boolean): Boolean {
                alMostrar?.invoke()
                return false
            }
        }).into(vista)
    }

    /** La imagen remota con caché por versión o, si no hay, una URL `https://` con Glide directo (las que admiten las reglas); si no, se limpia. */
    fun mostrarOUrl(vista: ImageView, imagen: ImagenRemota?, url: String?, circulo: Boolean = false) {
        when {
            imagen != null -> mostrar(vista, imagen, circulo)
            !url.isNullOrBlank() && url.startsWith("http") -> Glide.with(vista).load(url).into(vista)
            else -> mostrar(vista, null)
        }
    }

    /**
     * Avatar del vecino: su foto en círculo (la miniatura `users/{uid}/imagenes/avatar`, caché por `fotoVersion`) o, si no hay o no se pudo traer,
     * su inicial. [inicial] puede ser `null` en pantallas que no la tienen.
     */
    fun avatar(foto: ImageView, inicial: TextView?, uid: String, fotoVersion: String?, nombre: String) {
        val letra = nombre.trim().firstOrNull()?.uppercase() ?: "U"
        inicial?.text = letra
        val imagen = Imagenes.avatar(uid, fotoVersion)
        if (imagen == null) {
            Glide.with(foto).clear(foto)
            inicial?.visibility = View.VISIBLE
            foto.visibility = if (inicial == null) View.VISIBLE else View.GONE
            if (inicial == null) foto.setImageDrawable(null)
            return
        }
        foto.visibility = View.VISIBLE
        inicial?.visibility = View.VISIBLE   // la inicial hace de marcador de posición hasta que llegue la foto
        mostrar(foto, imagen, circulo = true,
            alFallar = { inicial?.visibility = View.VISIBLE; if (inicial != null) foto.visibility = View.GONE },
            alMostrar = { inicial?.visibility = View.GONE })
    }
}
