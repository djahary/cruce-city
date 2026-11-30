package com.cruceelmilagro.app.ui.chofer

import com.cruceelmilagro.app.utils.cruceColor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RatingBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ResenasAdapter(
    private val db: FirebaseFirestore
) : RecyclerView.Adapter<ResenasAdapter.ResenaViewHolder>() {

    private var items: List<Resena> = emptyList()

    @androidx.annotation.Keep  // mismo nombre que la `Resena` de Firestore (ui.tienda): se protege también; ver ClasesDeFirestoreTest
    data class Resena(
        val uidPasajero: String,
        val rating: Double,
        val comentario: String,
        val timestamp: Date?
    )

    fun submitList(list: List<Resena>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ResenaViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chofer_resena, parent, false)
        return ResenaViewHolder(view)
    }

    override fun onBindViewHolder(holder: ResenaViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ResenaViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivAvatar: ImageView = itemView.findViewById(R.id.ivPasajeroAvatar)
        private val tvNombre: TextView = itemView.findViewById(R.id.tvPasajeroNombre)
        private val ratingBar: RatingBar = itemView.findViewById(R.id.ratingBarResena)
        private val tvFecha: TextView = itemView.findViewById(R.id.tvFechaResena)
        private val tvComentario: TextView = itemView.findViewById(R.id.tvComentarioResena)

        fun bind(resena: Resena) {
            ratingBar.rating = resena.rating.toFloat()
            tvComentario.text = resena.comentario.ifBlank { "Sin comentario escrito" }
            tvComentario.alpha = if (resena.comentario.isBlank()) 0.5f else 1.0f

            // Formatear fecha
            if (resena.timestamp != null) {
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                tvFecha.text = sdf.format(resena.timestamp)
            } else {
                tvFecha.text = ""
            }

            // Cargar datos del pasajero de manera asíncrona
            tvNombre.text = "Cargando..."
            ivAvatar.setImageResource(R.drawable.ic_person)
            ivAvatar.imageTintList = android.content.res.ColorStateList.valueOf(
                itemView.cruceColor(R.color.cruce_text_secondary)
            )
            ivAvatar.setPadding(8, 8, 8, 8)

            db.collection("users").document(resena.uidPasajero).get()
                .addOnSuccessListener { doc ->
                    val nombre = doc?.getString("nombre") ?: "Pasajero Anónimo"
                    tvNombre.text = nombre

                    // Spec 022: miniatura del pasajero con caché por versión
                    val imagen = com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(resena.uidPasajero, doc?.getString("fotoVersion"))
                    if (imagen != null) {
                        ivAvatar.imageTintList = null
                        ivAvatar.clearColorFilter()
                        ivAvatar.setPadding(0, 0, 0, 0)
                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(ivAvatar, imagen, circulo = true)
                    }
                }
                .addOnFailureListener {
                    tvNombre.text = "Pasajero Anónimo"
                }
        }
    }
}
