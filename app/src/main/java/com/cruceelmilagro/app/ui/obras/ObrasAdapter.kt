package com.cruceelmilagro.app.ui.obras

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.databinding.ItemObraBinding

class ObrasAdapter(private val onObraClick: (Obra) -> Unit) : RecyclerView.Adapter<ObrasAdapter.ViewHolder>() {

    private val items = mutableListOf<Obra>()

    fun submitList(newItems: List<Obra>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(ItemObraBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(private val binding: ItemObraBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(obra: Obra) {
            binding.tvTitulo.text = obra.titulo
            binding.tvDescripcion.text = obra.descripcionCorta
            binding.tvUpdateDate.text = "Actualizado: ${obra.fechaActualizacion}"
            binding.tvStatus.text = obra.estado
            
            ObraEstado.aplicar(binding.root.context, obra.estado, binding.vStatusDot, binding.tvStatus)
            
            val miniObra = com.cruceelmilagro.app.data.imagenes.Imagenes.mini("obras", obra.id, obra.imagenesVersion)
            if (miniObra != null || obra.imageUrl.startsWith("http")) {
                binding.ivObra.visibility = View.VISIBLE
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(binding.ivObra, miniObra, obra.imageUrl)
            } else {
                binding.ivObra.visibility = View.GONE
            }

            if (obra.progreso != null) {
                binding.llProgress.visibility = View.VISIBLE
                binding.pbProgress.progress = obra.progreso
                binding.tvProgressPercent.text = "${obra.progreso}%"
            } else {
                binding.llProgress.visibility = View.GONE
            }

            binding.root.setOnClickListener { onObraClick(obra) }
        }
    }
}