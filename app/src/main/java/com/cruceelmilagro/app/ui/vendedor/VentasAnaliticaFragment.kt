package com.cruceelmilagro.app.ui.vendedor

import com.cruceelmilagro.app.utils.cruceColor

import com.cruceelmilagro.app.R

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.databinding.FragmentVentasAnaliticaBinding
import com.cruceelmilagro.app.databinding.ItemTopProductoBinding
import com.cruceelmilagro.app.databinding.ItemPedidoUsuarioBinding
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

data class VentaItem(
    val idProducto: String = "",
    val nombre: String = "",
    val imagenUrl: String = "",
    val cantidadVendida: Int = 0,
    val ingresoTotal: Double = 0.0
)

@AndroidEntryPoint
class VentasAnaliticaFragment : Fragment() {

    private var _binding: FragmentVentasAnaliticaBinding? = null
    private val binding get() = _binding!!

    @Inject lateinit var db: FirebaseFirestore
    @Inject lateinit var auth: FirebaseAuth

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentVentasAnaliticaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBack.setOnClickListener { findNavController().popBackStack() }

        binding.rvTopProductos.layoutManager = LinearLayoutManager(requireContext())
        binding.rvVentasRecientes.layoutManager = LinearLayoutManager(requireContext())

        loadAnalytics()
    }

    private fun loadAnalytics() {
        val uid = auth.currentUser?.uid ?: return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val pedidosSnap = db.collection("pedidos")
                    .whereEqualTo("uidVendedor", uid)
                    .get().await()

                val allPedidos = pedidosSnap.documents

                // Compute sales totals
                var totalMes = 0.0
                var totalSemana = 0.0
                var totalHoy = 0.0
                val now = System.currentTimeMillis()
                val dayMs = 86_400_000L
                val weekMs = dayMs * 7
                val monthMs = dayMs * 30

                // Map product sales
                val productSales = mutableMapOf<String, Pair<Int, Double>>() // idProd -> (qty, revenue)
                val productNames = mutableMapOf<String, String>()

                for (doc in allPedidos) {
                    val estado = doc.getString("estado") ?: ""
                    if (estado != "completado") continue

                    val total = doc.getDouble("total") ?: 0.0
                    var ts = doc.getLong("timestamp") ?: 0L
                    if (ts == 0L) {
                        val fechaStr = doc.getString("fecha")
                        if (!fechaStr.isNullOrBlank()) {
                            try {
                                val sdf = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault())
                                sdf.parse(fechaStr)?.let { ts = it.time }
                            } catch (e: Exception) { /* ignore */ }
                        }
                    }
                    val diff = now - ts

                    if (diff <= dayMs) totalHoy += total
                    if (diff <= weekMs) totalSemana += total
                    if (diff <= monthMs) totalMes += total

                    // Aggregate by product
                    val items = doc.get("items") as? List<Map<String, Any>> ?: emptyList()
                    for (item in items) {
                        val idProd = (item["idProducto"] as? String) ?: (item["nombre"] as? String) ?: continue
                        val nombre = (item["nombre"] as? String) ?: idProd
                        val qty = (item["cantidad"] as? Long)?.toInt() ?: 1
                        val precio = (item["precio"] as? Double) ?: (item["precio"] as? Long)?.toDouble() ?: 0.0
                        val prev = productSales[idProd] ?: (0 to 0.0)
                        productSales[idProd] = (prev.first + qty) to (prev.second + precio * qty)
                        productNames[idProd] = nombre
                    }
                }

                if (_binding == null) return@launch

                binding.tvTotalMes.text = "S/ ${String.format(java.util.Locale.US, "%.2f", totalMes)}"
                binding.tvTotalSemana.text = "S/ ${String.format(java.util.Locale.US, "%.2f", totalSemana)}"
                binding.tvTotalHoy.text = "S/ ${String.format(java.util.Locale.US, "%.2f", totalHoy)}"

                // Build top products from Firestore product data
                val topProductList = mutableListOf<VentaItem>()
                for ((idProd, data) in productSales.entries.sortedByDescending { it.value.first }) {
                    var nombre = productNames[idProd] ?: idProd
                    var imagenUrl = ""
                    try {
                        val prodDoc = db.collection("productos").document(idProd).get().await()
                        if (prodDoc.exists()) {
                            nombre = prodDoc.getString("nombre") ?: nombre
                            imagenUrl = prodDoc.getString("imagenesVersion").orEmpty()   // spec 022: la versión; la miniatura sale de imagenes/mini
                        }
                    } catch (e: Exception) {
                        // ignore and use fallback values
                    }
                    topProductList.add(VentaItem(idProd, nombre, imagenUrl, data.first, data.second))
                }

                if (topProductList.isEmpty()) {
                    binding.llEmptyState.visibility = View.VISIBLE
                    binding.rvTopProductos.visibility = View.GONE
                } else {
                    binding.llEmptyState.visibility = View.GONE
                    binding.rvTopProductos.visibility = View.VISIBLE
                    binding.rvTopProductos.adapter = TopProductosAdapter(topProductList)
                }

            } catch (e: Exception) {
                Toast.makeText(context, "Error al cargar analítica: ${e.message}", Toast.LENGTH_SHORT).show()
                binding.llEmptyState.visibility = View.VISIBLE
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class TopProductosAdapter(private val items: List<VentaItem>) : RecyclerView.Adapter<TopProductosAdapter.VH>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemTopProductoBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.binding.tvRank.text = "#${position + 1}"
        holder.binding.tvNombreProducto.text = item.nombre
        holder.binding.tvCantidadVendida.text = "${item.cantidadVendida} vendidos"
        holder.binding.tvIngreso.text = "S/ ${String.format(java.util.Locale.US, "%.2f", item.ingresoTotal)}"
        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(holder.binding.ivProducto, com.cruceelmilagro.app.data.imagenes.Imagenes.mini("productos", item.idProducto, item.imagenUrl))
        // Gold/Silver/Bronze colors for top 3
        val rankColor = when (position) {
            0 -> holder.binding.root.cruceColor(R.color.cruce_accent) // Oro
            1 -> holder.binding.root.cruceColor(R.color.cruce_text_secondary) // Plata
            2 -> holder.binding.root.cruceColor(R.color.cruce_warning) // Bronce
            else -> holder.binding.root.cruceColor(R.color.cruce_primary)
        }
        holder.binding.tvRank.setTextColor(rankColor)
        holder.binding.tvRank.backgroundTintList = android.content.res.ColorStateList.valueOf(
            holder.binding.root.cruceColor(if (position < 3) R.color.cruce_accent_container else R.color.cruce_primary_container)
        )
    }

    override fun getItemCount() = items.size
    inner class VH(val binding: ItemTopProductoBinding) : RecyclerView.ViewHolder(binding.root)
}
