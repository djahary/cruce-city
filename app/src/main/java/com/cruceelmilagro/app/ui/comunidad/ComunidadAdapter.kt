package com.cruceelmilagro.app.ui.comunidad

import com.cruceelmilagro.app.utils.cruceColor

import com.cruceelmilagro.app.R

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.MotionEvent
import com.bumptech.glide.Glide
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.databinding.ItemComunidadPostBinding

data class Post(
    val id: String,
    val authorName: String,
    val isAnonymous: Boolean,
    val type: String,
    val content: String,
    val imageUrl: String?,
    val timeAgo: String,
    val likeCount: Int,
    val commentCount: Int,
    val likedBy: List<String> = emptyList(),
    val shareCount: Int = 0,
    val authorUid: String = "",
    /** `fotoVersion` del autor (spec 022): su avatar sale de `users/{authorUid}/imagenes/avatar`. */
    val authorPhotoUrl: String? = null,
    val sharedByComment: String? = null,
    val sharedByUserName: String? = null,
    val sharedByPhotoUrl: String? = null,
    val sharedByUid: String? = null,
    /** Versión de las imágenes de la publicación (la miniatura está en `publicaciones/{id}/imagenes/mini`). */
    val imagenesVersion: String? = null,
    val animo: String? = null,
    val enableDirectChat: Boolean = true,
    val isSaved: Boolean = false,
    val timestampMillis: Long = 0L
)

class ComunidadAdapter(
    private val currentUid: String = "",
    private val onPostClick: (Post) -> Unit,
    private val onLikeClick: ((Post) -> Unit)? = null,
    private val onChatDirectoClick: ((Post) -> Unit)? = null,
    private val onAuthorClick: ((Post) -> Unit)? = null,
    private val onSharerClick: ((Post) -> Unit)? = null,
    private val onSaveClick: ((Post) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    // Tipos de fila del feed: publicación, encabezado "nuevas" y separador "al día".
    private sealed class Row {
        data class PostRow(val post: Post) : Row()
        object NewHeader : Row()
        object CaughtUp : Row()
    }

    private val rows = mutableListOf<Row>()

    /** Lista simple (sin secciones), usada en perfil/social. */
    fun submitList(newItems: List<Post>) {
        rows.clear()
        rows.addAll(newItems.map { Row.PostRow(it) })
        notifyDataSetChanged()
    }

    /**
     * Lista dividida en "Publicaciones nuevas" y "viejas". Si hay nuevas, se muestra
     * el encabezado, las nuevas, el separador "Estás al día" y luego las viejas.
     */
    fun submitSectioned(newPosts: List<Post>, oldPosts: List<Post>) {
        rows.clear()
        if (newPosts.isNotEmpty()) {
            rows.add(Row.NewHeader)
            rows.addAll(newPosts.map { Row.PostRow(it) })
            rows.add(Row.CaughtUp)
        }
        rows.addAll(oldPosts.map { Row.PostRow(it) })
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.PostRow -> TYPE_POST
        is Row.NewHeader -> TYPE_NEW_HEADER
        is Row.CaughtUp -> TYPE_CAUGHT_UP
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_NEW_HEADER -> SimpleViewHolder(
                inflater.inflate(com.cruceelmilagro.app.R.layout.item_feed_new_header, parent, false)
            )
            TYPE_CAUGHT_UP -> SimpleViewHolder(
                inflater.inflate(com.cruceelmilagro.app.R.layout.item_feed_caught_up, parent, false)
            )
            else -> ViewHolder(ItemComunidadPostBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val row = rows[position]
        if (holder is ViewHolder && row is Row.PostRow) {
            holder.bind(row.post)
        }
    }

    override fun getItemCount() = rows.size

    private class SimpleViewHolder(view: View) : RecyclerView.ViewHolder(view)

    companion object {
        private const val TYPE_POST = 0
        private const val TYPE_NEW_HEADER = 1
        private const val TYPE_CAUGHT_UP = 2
    }

    inner class ViewHolder(private val binding: ItemComunidadPostBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(post: Post) {
            if (!post.sharedByUserName.isNullOrBlank()) {
                binding.llSharedHeader.visibility = View.VISIBLE
                binding.tvSharedBy.text = "${post.sharedByUserName} compartió:"
                
                // Cargar avatar de quien compartió
                val avatarCompartio = com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(post.sharedByUid.orEmpty(), post.sharedByPhotoUrl)
                if (avatarCompartio != null) {
                    binding.cvSharedAvatar.visibility = View.VISIBLE
                    binding.ivSharedAvatar.imageTintList = null
                    binding.ivSharedAvatar.clearColorFilter()
                    com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivSharedAvatar, avatarCompartio, circulo = true)
                } else {
                    binding.cvSharedAvatar.visibility = View.GONE
                }

                if (!post.sharedByComment.isNullOrBlank()) {
                    binding.tvSharedComment.visibility = View.VISIBLE
                    binding.tvSharedComment.text = post.sharedByComment
                } else {
                    binding.tvSharedComment.visibility = View.GONE
                }

                val sharerClickListener: () -> Unit = {
                    onSharerClick?.invoke(post)
                }
                binding.tvSharedBy.setOnScaleClickListener(sharerClickListener)
                binding.cvSharedAvatar.setOnScaleClickListener(sharerClickListener)
            } else {
                binding.llSharedHeader.visibility = View.GONE
            }

            val displayName = if (post.isAnonymous) "Anónimo" else post.authorName
            binding.tvAuthorName.text = if (!post.isAnonymous && !post.animo.isNullOrBlank()) {
                "$displayName se siente ${post.animo}"
            } else {
                displayName
            }
            binding.tvAvatarInitials.text = if (post.isAnonymous) "?" else post.authorName.firstOrNull()?.uppercase() ?: "U"
            
            if (!post.isAnonymous) {
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(binding.ivAvatarImage, binding.tvAvatarInitials, post.authorUid, post.authorPhotoUrl, post.authorName)
            } else {
                binding.tvAvatarInitials.visibility = View.VISIBLE
                binding.ivAvatarImage.visibility = View.GONE
            }

            binding.tvTime.text = post.timeAgo
            binding.tvContent.text = post.content
            binding.tvLikeCount.text = post.likeCount.toString()
            binding.tvCommentCount.text = post.commentCount.toString()
            
            // Likes styling
            val isLiked = post.likedBy.contains(currentUid)
            if (isLiked) {
                binding.ivLike.setImageResource(com.cruceelmilagro.app.R.drawable.ic_favorite_filled)
                binding.ivLike.setColorFilter(binding.root.cruceColor(R.color.cruce_error))
                binding.tvLikeCount.setTextColor(binding.root.cruceColor(R.color.cruce_error))
            } else {
                binding.ivLike.setImageResource(com.cruceelmilagro.app.R.drawable.ic_favorite_border)
                binding.ivLike.setColorFilter(binding.root.cruceColor(R.color.cruce_text_secondary))
                binding.tvLikeCount.setTextColor(binding.root.cruceColor(R.color.cruce_text_secondary))
            }

            // Share count binding is deprecated for social feed, kept empty for compatibility
            // binding.tvShareCount.text = ""
            
            binding.tvTypeTag.text = post.type
            val colores = TipoPublicacion.colores(post.type)
            binding.tvTypeTag.setTextColor(binding.root.cruceColor(colores.texto))
            
            val density = binding.root.context.resources.displayMetrics.density
            val tagDrawable = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 24f * density // completely rounded pill tag
                setColor(binding.root.cruceColor(colores.fondo))
            }
            binding.tvTypeTag.background = tagDrawable
            binding.tvTypeTag.setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
            
            // Imagen de la publicación (spec 022, decisión 0032): la tarjeta del muro ocupa todo el ancho y la publicación no tiene otro detalle con la foto,
            // así que pinta la primera foto **completa** (con caché por versión: se baja una sola vez por teléfono); si esa no llega, la miniatura.
            // Una URL `https://` sigue con Glide directo.
            val idPost = post.id.substringBefore("_shared_")
            val miniPost = com.cruceelmilagro.app.data.imagenes.Imagenes.mini("publicaciones", idPost, post.imagenesVersion)
            val fotoPost = com.cruceelmilagro.app.data.imagenes.Imagenes.completas("publicaciones", idPost, post.imagenesVersion, 1, 1).firstOrNull()
            if (miniPost != null) {
                binding.cvImage.visibility = View.VISIBLE
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivPostImage, fotoPost ?: miniPost, alFallar = {
                    if (fotoPost != null) {
                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivPostImage, miniPost, alFallar = { binding.cvImage.visibility = View.GONE })
                    } else binding.cvImage.visibility = View.GONE
                })
            } else if (!post.imageUrl.isNullOrBlank() && post.imageUrl.startsWith("http")) {
                binding.cvImage.visibility = View.VISIBLE
                Glide.with(binding.root).load(post.imageUrl).into(binding.ivPostImage)
            } else {
                binding.cvImage.visibility = View.GONE
            }
            
            // Action Click Listeners
            binding.root.setOnScaleClickListener { onPostClick(post) }
            binding.llLike.setOnClickListener { onLikeClick?.invoke(post) }
            
            // Show/hide Direct Chat button based on publication options & and if the current user isn't the author
            val isAuthor = currentUid == post.authorUid
            if (post.enableDirectChat && !post.isAnonymous && !isAuthor) {
                binding.llChatDirecto.visibility = View.VISIBLE
                binding.llChatDirecto.setOnClickListener { onChatDirectoClick?.invoke(post) }
            } else {
                binding.llChatDirecto.visibility = View.GONE
            }
            
            // Bind Saved state and click
            if (post.isSaved) {
                binding.ivGuardar.setColorFilter(binding.root.cruceColor(R.color.cruce_warning))
                binding.tvGuardarText.setTextColor(binding.root.cruceColor(R.color.cruce_warning))
            } else {
                binding.ivGuardar.setColorFilter(binding.root.cruceColor(R.color.cruce_text_secondary))
                binding.tvGuardarText.setTextColor(binding.root.cruceColor(R.color.cruce_text_secondary))
            }
            binding.llGuardar.setOnClickListener { onSaveClick?.invoke(post) }
            
            val authorClickListener: () -> Unit = {
                if (!post.isAnonymous) {
                    onAuthorClick?.invoke(post)
                }
            }
            binding.tvAuthorName.setOnScaleClickListener(authorClickListener)
            binding.tvAvatarInitials.setOnScaleClickListener(authorClickListener)
            binding.flAvatar.setOnScaleClickListener(authorClickListener)
        }
    }
}

@android.annotation.SuppressLint("ClickableViewAccessibility")
private fun View.setOnScaleClickListener(onClick: () -> Unit) {
    this.setOnTouchListener { v, event ->
        when (event.action) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(100).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start()
        }
        false
    }
    this.setOnClickListener { onClick() }
}