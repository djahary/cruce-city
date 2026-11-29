package com.cruceelmilagro.app.ui.notifications

import com.cruceelmilagro.app.utils.cruceColor

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.ItemNotificacionBinding

class NotificacionesAdapter(
    private val onItemClick: (Notificacion) -> Unit
) : ListAdapter<Notificacion, NotificacionesAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemNotificacionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemNotificacionBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: Notificacion) {
            binding.tvTitle.text = item.titulo
            binding.tvDescription.text = item.descripcion
            binding.tvTime.text = item.fecha

            // Configure icon background, icon, and colors according to the type of notification
            when (item.tipo) {
                "itaxi" -> {
                    binding.flIconBg.setBackgroundResource(R.drawable.bg_circle_pastel_blue)
                    binding.ivIcon.setImageResource(R.drawable.ic_shield)
                    binding.ivIcon.imageTintList = ColorStateList.valueOf(binding.root.cruceColor(R.color.cruce_info)) // Indigo
                }
                "obra" -> {
                    binding.flIconBg.setBackgroundResource(R.drawable.bg_circle_pastel_blue)
                    binding.ivIcon.setImageResource(R.drawable.ic_construction)
                    binding.ivIcon.imageTintList = ColorStateList.valueOf(binding.root.cruceColor(R.color.cruce_info)) // Blue
                }
                "tienda" -> {
                    binding.flIconBg.setBackgroundResource(R.drawable.bg_circle_pastel_green)
                    binding.ivIcon.setImageResource(R.drawable.ic_store)
                    binding.ivIcon.imageTintList = ColorStateList.valueOf(binding.root.cruceColor(R.color.cruce_success)) // Green
                }
                "alerta" -> {
                    binding.flIconBg.setBackgroundResource(R.drawable.bg_circle_pastel_red)
                    binding.ivIcon.setImageResource(R.drawable.ic_shield)
                    binding.ivIcon.imageTintList = ColorStateList.valueOf(binding.root.cruceColor(R.color.cruce_error)) // Red
                }
                else -> { // announcement / community
                    binding.flIconBg.setBackgroundResource(R.drawable.bg_circle_pastel_orange)
                    binding.ivIcon.setImageResource(R.drawable.ic_megaphone)
                    binding.ivIcon.imageTintList = ColorStateList.valueOf(binding.root.cruceColor(R.color.cruce_warning)) // Orange
                }
            }

            val context = binding.root.context
            // Unread indicators
            if (item.leida) {
                binding.vUnreadDot.visibility = View.GONE
                binding.cardNotification.strokeColor = androidx.core.content.ContextCompat.getColor(context, R.color.notification_stroke_read)
                binding.cardNotification.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(context, R.color.notification_read_bg))
            } else {
                binding.vUnreadDot.visibility = View.VISIBLE
                binding.cardNotification.strokeColor = androidx.core.content.ContextCompat.getColor(context, R.color.notification_stroke_unread)
                binding.cardNotification.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(context, R.color.notification_unread_bg))
            }

            binding.root.setOnClickListener {
                onItemClick(item)
            }
        }
    }

    companion object DiffCallback : DiffUtil.ItemCallback<Notificacion>() {
        override fun areItemsTheSame(oldItem: Notificacion, newItem: Notificacion): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: Notificacion, newItem: Notificacion): Boolean {
            return oldItem == newItem
        }
    }
}
