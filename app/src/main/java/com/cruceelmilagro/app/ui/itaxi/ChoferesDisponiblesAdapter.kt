package com.cruceelmilagro.app.ui.itaxi

import com.cruceelmilagro.app.utils.cruceColor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import java.util.Locale

class ChoferesDisponiblesAdapter(
    private val currentUid: String,
    private val onSolicitarClick: (ChoferDisponible) -> Unit,
    private val onCardClick: (ChoferDisponible) -> Unit
) : RecyclerView.Adapter<ChoferesDisponiblesAdapter.ChoferViewHolder>() {

    private var items: List<ChoferDisponible> = emptyList()

    fun submitList(list: List<ChoferDisponible>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChoferViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chofer_disponible, parent, false)
        return ChoferViewHolder(view)
    }

    override fun onBindViewHolder(holder: ChoferViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ChoferViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivAvatar: ImageView = itemView.findViewById(R.id.ivAvatar)
        private val tvNombre: TextView = itemView.findViewById(R.id.tvNombre)
        private val tvRating: TextView = itemView.findViewById(R.id.tvRating)
        private val tvResenasCount: TextView = itemView.findViewById(R.id.tvResenasCount)
        private val tvVehiculo: TextView = itemView.findViewById(R.id.tvVehiculo)
        private val tvPlaca: TextView = itemView.findViewById(R.id.tvPlaca)
        private val btnSolicitarDirecto: Button = itemView.findViewById(R.id.btnSolicitarDirecto)

        fun bind(chofer: ChoferDisponible) {
            tvNombre.text = chofer.nombre
            tvPlaca.text = chofer.placa
            tvVehiculo.text = "🏍️ " + chofer.vehiculo.ifBlank { "Mototaxi" }
            // Sin calificaciones no se inventa una nota de 5.0
            if (chofer.resenasCount == 0) {
                tvRating.text = "Nuevo"
                tvResenasCount.text = "(sin opiniones)"
            } else {
                tvRating.text = String.format(Locale.US, "%.1f", chofer.averageRating)
                tvResenasCount.text = "(${chofer.resenasCount} opiniones)"
            }

            val fotoChofer = com.cruceelmilagro.app.data.imagenes.Imagenes.chofer(chofer.uid, chofer.fotoAvatar)
            if (fotoChofer != null) {
                ivAvatar.imageTintList = null
                ivAvatar.clearColorFilter()
                ivAvatar.setPadding(0, 0, 0, 0)
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(ivAvatar, fotoChofer)
            } else {
                ivAvatar.setImageResource(R.drawable.ic_person)
                val density = itemView.context.resources.displayMetrics.density
                val p = (12 * density).toInt()
                ivAvatar.setPadding(p, p, p, p)
                ivAvatar.imageTintList = android.content.res.ColorStateList.valueOf(
                    itemView.cruceColor(R.color.cruce_success)
                )
            }

            // Ocultar botón si es el mismo chofer
            if (chofer.uid == currentUid) {
                btnSolicitarDirecto.visibility = View.GONE
            } else {
                btnSolicitarDirecto.visibility = View.VISIBLE
                btnSolicitarDirecto.setOnClickListener {
                    onSolicitarClick(chofer)
                }
            }

            // Click en todo el cuadro para abrir perfil
            itemView.setOnClickListener {
                onCardClick(chofer)
            }
        }
    }
}
