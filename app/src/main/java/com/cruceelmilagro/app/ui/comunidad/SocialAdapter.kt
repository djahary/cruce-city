package com.cruceelmilagro.app.ui.comunidad

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.ItemSocialProfileBinding

class SocialAdapter(
    private val isHorizontal: Boolean = true,
    private val onProfileClick: (NeighborProfile) -> Unit
) : RecyclerView.Adapter<SocialAdapter.SocialViewHolder>() {
    
    private val items = mutableListOf<NeighborProfile>()
    private var isCompact: Boolean = false
    private val decodedImageCache = java.util.Collections.synchronizedMap(mutableMapOf<String, ByteArray>())
    
    fun submitList(newItems: List<NeighborProfile>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }
    
    fun setCompactMode(compact: Boolean) {
        if (isCompact != compact) {
            isCompact = compact
            notifyDataSetChanged()
        }
    }
    
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SocialViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val binding = ItemSocialProfileBinding.inflate(inflater, parent, false)
        return SocialViewHolder(binding)
    }
    
    override fun onBindViewHolder(holder: SocialViewHolder, position: Int) {
        holder.bind(items[position])
    }
    
    override fun getItemCount(): Int = items.size
    
    inner class SocialViewHolder(private val binding: ItemSocialProfileBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(profile: NeighborProfile) {
            val context = binding.root.context
            val density = context.resources.displayMetrics.density
            
            // Apply layout size, margins and padding dynamically
            val lp = binding.root.layoutParams as? ViewGroup.MarginLayoutParams ?: ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            
            if (isHorizontal) {
                if (isCompact) {
                    lp.width = (56 * density).toInt()
                    lp.height = (56 * density).toInt()
                    lp.setMargins((4 * density).toInt(), 0, (4 * density).toInt(), 0)
                    
                    binding.root.cardElevation = 0f
                    binding.root.strokeWidth = 0
                    binding.root.setCardBackgroundColor(android.graphics.Color.TRANSPARENT)
                    
                    binding.llInfoColumn.visibility = View.GONE
                    binding.flActionBadge.visibility = View.GONE
                    
                    val innerContainer = binding.flAvatar.parent as? ViewGroup
                    innerContainer?.setPadding(0, 0, 0, 0)
                } else {
                    lp.width = (280 * density).toInt()
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    lp.setMargins((16 * density).toInt(), (6 * density).toInt(), (16 * density).toInt(), (6 * density).toInt())
                    
                    binding.root.cardElevation = (1 * density)
                    binding.root.strokeWidth = (1 * density).toInt()
                    
                    val typedValue = android.util.TypedValue()
                    context.theme.resolveAttribute(android.R.attr.colorBackground, typedValue, true)
                    val bgColor = if (typedValue.resourceId != 0) {
                        androidx.core.content.ContextCompat.getColor(context, typedValue.resourceId)
                    } else {
                        typedValue.data
                    }
                    binding.root.setCardBackgroundColor(bgColor)
                    binding.root.strokeColor = androidx.core.content.ContextCompat.getColor(context, R.color.divider_color)
                    
                    binding.llInfoColumn.visibility = View.VISIBLE
                    binding.flActionBadge.visibility = View.VISIBLE
                    
                    val innerContainer = binding.flAvatar.parent as? ViewGroup
                    innerContainer?.setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
                }
            } else {
                // Vertical layout
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                lp.setMargins((16 * density).toInt(), (6 * density).toInt(), (16 * density).toInt(), (6 * density).toInt())
                
                binding.root.cardElevation = (1 * density)
                binding.root.strokeWidth = (1 * density).toInt()
                
                val typedValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.colorBackground, typedValue, true)
                val bgColor = if (typedValue.resourceId != 0) {
                    androidx.core.content.ContextCompat.getColor(context, typedValue.resourceId)
                } else {
                    typedValue.data
                }
                binding.root.setCardBackgroundColor(bgColor)
                binding.root.strokeColor = androidx.core.content.ContextCompat.getColor(context, R.color.divider_color)
                
                binding.llInfoColumn.visibility = View.VISIBLE
                binding.flActionBadge.visibility = View.VISIBLE
                
                val innerContainer = binding.flAvatar.parent as? ViewGroup
                innerContainer?.setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
            }
            binding.root.layoutParams = lp
            
            // Bind user data
            binding.tvUserName.text = profile.nombre
            binding.tvUserSubtitle.text = profile.rol
            binding.tvUserBio.text = if (profile.bio.isNotBlank()) profile.bio else "¡Hola! Estoy usando Cruce el Milagro."
            
            // Spec 022: miniatura con caché por versión
            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(binding.ivAvatarImage, binding.tvAvatarInitials, profile.uid, profile.fotoVersion, profile.nombre)
            
            binding.root.setOnClickListener { onProfileClick(profile) }
        }
    }
}
