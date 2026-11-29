package com.cruceelmilagro.app.ui.obras

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentObraDetalleBinding
import com.cruceelmilagro.app.databinding.ItemObraTimelineBinding
import com.google.firebase.firestore.FirebaseFirestore

class ObraDetalleFragment : Fragment() {

    private var _binding: FragmentObraDetalleBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentObraDetalleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        binding.toolbar.setNavigationIcon(R.drawable.ic_bento_flecha_atras)
        binding.toolbar.setNavigationContentDescription("Volver")
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }
        
        val obraId = arguments?.getString("obraId") ?: ""
        if (obraId.isNotEmpty()) {
            fetchObraFromFirestore(obraId)
        } else {
            loadFallbackMockData()
        }
    }

    private fun fetchObraFromFirestore(obraId: String) {
        FirebaseFirestore.getInstance().collection("obras").document(obraId)
            .get()
            .addOnSuccessListener { doc ->
                if (isAdded && _binding != null && doc != null && doc.exists()) {
                    val titulo = doc.getString("titulo") ?: "Sin Título"
                    val descCompleta = doc.getString("descripcionCompleta") ?: doc.getString("descripcionCorta") ?: ""
                    val estado = doc.getString("estado") ?: "En Planificación"
                    val imageUrl = doc.getString("imageUrl") ?: ""
                    val fotoObra = com.cruceelmilagro.app.data.imagenes.Imagenes.completas("obras", obraId, doc.getString("imagenesVersion"), 1, 1).firstOrNull()
                    
                    binding.tvTitulo.text = titulo
                    binding.tvDescripcionCompleta.text = descCompleta
                    binding.tvStatus.text = estado
                    
                    ObraEstado.aplicar(requireContext(), estado, binding.vStatusDot, binding.tvStatus)

                    if (fotoObra != null || imageUrl.startsWith("http")) {
                        binding.ivHeader.visibility = View.VISIBLE
                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(binding.ivHeader, fotoObra, imageUrl)
                    } else {
                        binding.ivHeader.visibility = View.GONE
                    }
                    
                    val timeline = mutableListOf<TimelineItem>()
                    val timelineArray = doc.get("timeline") as? List<*>
                    if (timelineArray != null) {
                        for (item in timelineArray) {
                            val map = item as? Map<*, *>
                            if (map != null) {
                                val fecha = map["fecha"] as? String ?: ""
                                val mensaje = map["mensaje"] as? String ?: ""
                                timeline.add(TimelineItem(fecha, mensaje))
                            }
                        }
                    }
                    
                    if (timeline.isEmpty()) {
                        timeline.add(TimelineItem("Hoy", "Proyecto registrado."))
                    }

                    binding.rvTimeline.layoutManager = LinearLayoutManager(requireContext())
                    binding.rvTimeline.adapter = TimelineAdapter(timeline)
                    
                    binding.btnShare.setOnClickListener {
                        val shareIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_TEXT, "Mira el avance de la obra '$titulo' ($estado) en la app Cruce City.")
                            type = "text/plain"
                        }
                        startActivity(Intent.createChooser(shareIntent, "Compartir Obra"))
                    }
                } else {
                    loadFallbackMockData()
                }
            }
            .addOnFailureListener {
                loadFallbackMockData()
            }
    }

    /** Sin obra que mostrar (no existe o falló la lectura): mensaje honesto, sin obra de ejemplo (spec 006). */
    private fun loadFallbackMockData() {
        if (!isAdded || _binding == null) return

        binding.tvTitulo.text = "No pudimos cargar esta obra"
        binding.tvDescripcionCompleta.text = "Revisa tu conexión e inténtalo de nuevo, o vuelve al plan de obras."
        binding.tvStatus.visibility = View.GONE
        binding.vStatusDot.visibility = View.GONE
        binding.ivHeader.visibility = View.GONE
        binding.rvTimeline.visibility = View.GONE
        binding.btnShare.visibility = View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class TimelineAdapter(private val items: List<TimelineItem>) : RecyclerView.Adapter<TimelineAdapter.ViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(ItemObraTimelineBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.binding.tvFecha.text = items[position].fecha
        holder.binding.tvMensaje.text = items[position].mensaje
    }
    override fun getItemCount() = items.size
    inner class ViewHolder(val binding: ItemObraTimelineBinding) : RecyclerView.ViewHolder(binding.root)
}