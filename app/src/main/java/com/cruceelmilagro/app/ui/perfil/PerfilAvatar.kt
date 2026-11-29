package com.cruceelmilagro.app.ui.perfil

import android.content.Context
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.cruceelmilagro.app.ui.imagenes.ImagenesUi

/**
 * Avatar del vecino (spec 022): la miniatura `users/{uid}/imagenes/avatar` con caché por `fotoVersion` o, si no hay, su inicial.
 * (Antes decodificaba `users/{uid}.fotoPerfil` en base64; ese campo ya no existe en el perfil.)
 */
object PerfilAvatar {

    fun inicial(nombre: String): String = nombre.trim().firstOrNull()?.uppercase() ?: "U"

    @Suppress("UNUSED_PARAMETER")
    fun bind(fragment: Fragment, uid: String, fotoVersion: String?, nombre: String, foto: ImageView, inicial: TextView) =
        ImagenesUi.avatar(foto, inicial, uid, fotoVersion, nombre)

    /** Versión para vistas de un RecyclerView (sin fragmento propio). */
    @Suppress("UNUSED_PARAMETER")
    fun bind(context: Context, uid: String, fotoVersion: String?, nombre: String, foto: ImageView, inicial: TextView) =
        ImagenesUi.avatar(foto, inicial, uid, fotoVersion, nombre)
}
