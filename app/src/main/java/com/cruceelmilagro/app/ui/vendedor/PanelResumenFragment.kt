package com.cruceelmilagro.app.ui.vendedor

import com.cruceelmilagro.app.ui.components.enlazar

import com.cruceelmilagro.app.data.membresia.RolMembresia

import com.cruceelmilagro.app.data.membresia.MembresiaRepository

import com.cruceelmilagro.app.utils.telefonoEnPedido

import com.cruceelmilagro.app.utils.cruceColor

import android.net.Uri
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
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentPanelResumenBinding
import com.cruceelmilagro.app.databinding.ItemResenaBinding
import com.cruceelmilagro.app.ui.chat.MessageModel
import com.cruceelmilagro.app.ui.tienda.Resena
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class PanelResumenFragment : Fragment() {

    private var _binding: FragmentPanelResumenBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject lateinit var membresia: MembresiaRepository

    private var chatsListener: com.google.firebase.firestore.ListenerRegistration? = null
    private lateinit var pendingOrdersAdapter: PedidoVendedorAdapter
    private lateinit var reviewsAdapter: DashboardReviewsAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPanelResumenBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        // -------------------------------------------------------------
        // INITIALIZE RECYCLER VIEWS & ADAPTERS
        // -------------------------------------------------------------
        pendingOrdersAdapter = PedidoVendedorAdapter(mutableListOf(),
            onContactar = { pedido -> openWhatsApp(pedido.telefonoComprador, pedido.nombreComprador) },
            onActualizarEstado = { pedido -> showUpdateStatusDialog(pedido) }
        )
        binding.rvPedidosPendientes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPedidosPendientes.adapter = pendingOrdersAdapter

        reviewsAdapter = DashboardReviewsAdapter()
        binding.rvResenasRecientes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvResenasRecientes.adapter = reviewsAdapter

        binding.cardMembresia.enlazar(this, membresia, RolMembresia.TIENDA, soloSiHaceFalta = true)

        loadSellerDashboardData()

        // -------------------------------------------------------------
        // SHORTCUTS FOR THE FOUR METRIC CARDS
        // -------------------------------------------------------------
        binding.cardVentasHoy.setOnClickListener {
            findNavController().navigate(R.id.ventasAnaliticaFragment)
        }

        binding.cardProductosActivos.setOnClickListener {
            selectTab(1) // Switch to 'Mis Productos' tab
        }

        binding.cardPedidos.setOnClickListener {
            findNavController().navigate(R.id.misPedidosFragment)
        }

        binding.cardMensajes.setOnClickListener {
            findNavController().navigate(R.id.chatListFragment)
        }

        // -------------------------------------------------------------
        // SHORTCUTS FOR THE QUICK ACTIONS
        // -------------------------------------------------------------
        binding.actionAgregarProducto.setOnClickListener {
            selectTab(2) // Switch to 'Agregar Producto' tab
        }

        binding.actionPedidos.setOnClickListener {
            findNavController().navigate(R.id.misPedidosFragment)
        }

        binding.actionClientes.setOnClickListener {
            findNavController().navigate(R.id.misClientesFragment)
        }

        binding.actionMensajes.setOnClickListener {
            findNavController().navigate(R.id.chatListFragment)
        }

        binding.btnMiPerfil.setOnClickListener {
            val uid = auth.currentUser?.uid ?: return@setOnClickListener
            val bundle = Bundle().apply {
                putString("uidVendedor", uid)
                putString("nombreTienda", binding.tvNombreVendedor.text.toString())
            }
            findNavController().navigate(R.id.perfilTiendaFragment, bundle)
        }

        // Bottom section interactive links
        binding.btnVerPedidos.setOnClickListener {
            findNavController().navigate(R.id.misPedidosFragment)
        }

        binding.btnVerResenas.setOnClickListener {
            val uid = auth.currentUser?.uid ?: return@setOnClickListener
            val bundle = Bundle().apply {
                putString("uidVendedor", uid)
                putString("nombreTienda", binding.tvNombreVendedor.text.toString())
            }
            findNavController().navigate(R.id.perfilTiendaFragment, bundle)
        }
    }

    private fun selectTab(index: Int) {
        (parentFragment as? VendedorPanelFragment)?.selectTab(index)
    }

    private fun loadSellerDashboardData() {
        val uid = auth.currentUser?.uid ?: return
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // 1. Fetch Merchant Profile Name
                val userDoc = db.collection("users").document(uid).get().await()
                val businessName = userDoc.getString("nombreNegocio")
                val personName = userDoc.getString("nombre") ?: "Vendedor Local"
                
                binding.tvNombreVendedor.text = if (!businessName.isNullOrBlank()) businessName else personName

                // 2. Real Query: Count Active Products for this merchant
                val productsQuery = db.collection("productos")
                    .whereEqualTo("uidVendedor", uid)
                    .get()
                    .await()
                binding.tvProductosCount.text = productsQuery.size().toString()

                // 3. Real Query: Count Active Messages / Chats in Real-time
                chatsListener?.remove()
                chatsListener = db.collection("chats")
                    .whereArrayContains("participants", uid)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null || _binding == null) return@addSnapshotListener
                        if (snapshot != null) {
                            val unreadCount = snapshot.documents.count { doc ->
                                val lastSender = doc.getString("lastMessageSenderId") ?: ""
                                val seen = doc.getBoolean("lastMessageSeen") ?: true
                                lastSender.isNotEmpty() && lastSender != uid && !seen
                            }
                            binding.tvMensajesCount.text = unreadCount.toString()
                            if (unreadCount > 0) {
                                binding.tvMensajesSub.text = "$unreadCount sin responder"
                                binding.tvMensajesSub.setTextColor(binding.root.cruceColor(R.color.cruce_error)) // Accent Red
                                binding.tvMensajesCount.setTextColor(binding.root.cruceColor(R.color.cruce_error))
                            } else {
                                binding.tvMensajesSub.text = "Sin mensajes nuevos"
                                binding.tvMensajesSub.setTextColor(binding.root.cruceColor(R.color.cruce_error)) // Default muted red
                                binding.tvMensajesCount.setTextColor(binding.root.cruceColor(R.color.cruce_error))
                            }
                        }
                    }

                // 4 & 5. Fetch ALL pedidos for this vendor in one query, filter locally
                // (avoids FAILED_PRECONDITION: composite index required)
                val startOfDay = System.currentTimeMillis() - (System.currentTimeMillis() % (24 * 60 * 60 * 1000L))
                try {
                    val allPedidosSnap = db.collection("pedidos")
                        .whereEqualTo("uidVendedor", uid)
                        .get()
                        .await()

                    // Convert and parse orders to resolve purchaser details
                    val pendingOrders = mutableListOf<PedidoVendedor>()
                    val todaySales = mutableListOf<com.google.firebase.firestore.DocumentSnapshot>()

                    for (doc in allPedidosSnap.documents) {
                        val estado = doc.getString("estado") ?: "pendiente"
                        var timestamp = doc.getLong("timestamp") ?: 0L
                        if (timestamp == 0L) {
                            val fechaStr = doc.getString("fecha")
                            if (!fechaStr.isNullOrBlank()) {
                                try {
                                    val sdf = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault())
                                    sdf.parse(fechaStr)?.let { timestamp = it.time }
                                } catch (e: Exception) { /* ignore */ }
                            }
                        }
                        if (estado == "pendiente") {
                            val uidComprador = doc.getString("uidComprador") ?: ""
                            var nombreComprador = doc.getString("nombreComprador") ?: ""
                            var telefonoComprador = doc.getString("telefonoComprador") ?: ""

                            if (nombreComprador.isBlank() && uidComprador.isNotBlank()) {
                                try {
                                    val purchaserDoc = db.collection("users").document(uidComprador).get().await()
                                    nombreComprador = purchaserDoc.getString("nombre") ?: "Cliente"
                                } catch (e: Exception) { /* ignore */ }
                            }

                            val itemsList = doc.get("items") as? List<*> ?: emptyList<Any>()
                            val nombresProductos = itemsList.joinToString(", ") { item ->
                                val map = item as? Map<*, *>
                                val cant = map?.get("cantidad") ?: 1
                                val nombre = map?.get("nombre") ?: "Producto"
                                "${cant}x $nombre"
                            }

                            pendingOrders.add(PedidoVendedor(
                                idPedido = doc.id,
                                uidComprador = uidComprador,
                                nombreComprador = nombreComprador.ifBlank { "Cliente" },
                                telefonoComprador = telefonoComprador,
                                total = doc.getDouble("total") ?: 0.0,
                                estado = estado,
                                fecha = doc.getString("fecha") ?: "Reciente",
                                cantidadItems = itemsList.size,
                                nombresProductos = nombresProductos
                            ))
                        } else if (estado == "completado" && timestamp >= startOfDay) {
                            todaySales.add(doc)
                        }
                    }

                    binding.tvPedidosCount.text = pendingOrders.size.toString()
                    binding.tvPedidosSub.text = "Pendientes de envío"

                    // Handle Pending Orders Recycler Visibility and Content
                    if (pendingOrders.isEmpty()) {
                        binding.tvPedidosEmptyState.visibility = View.VISIBLE
                        binding.rvPedidosPendientes.visibility = View.GONE
                    } else {
                        binding.tvPedidosEmptyState.visibility = View.GONE
                        binding.rvPedidosPendientes.visibility = View.VISIBLE
                        pendingOrdersAdapter.updateList(pendingOrders)
                    }

                    var totalSales = 0.0
                    for (doc in todaySales) {
                        totalSales += doc.getDouble("total") ?: 0.0
                    }
                    binding.tvVentasHoy.text = "S/ ${String.format(java.util.Locale.US, "%.2f", totalSales)}"
                    binding.tvVentasHoySub.text = "+${todaySales.size} completados hoy"
                } catch (e: Exception) {
                    binding.tvVentasHoy.text = "S/ 0.00"
                    binding.tvVentasHoySub.text = "Ventas reales de hoy"
                }

                // 6. Fetch Recent Reviews
                try {
                    val reviewsSnap = db.collection("resenas_tiendas")
                        .whereEqualTo("uidVendedor", uid)
                        .get()
                        .await()
                    
                    val reviews = reviewsSnap.toObjects(Resena::class.java)
                    val sortedReviews = reviews.sortedByDescending { it.fecha }.take(5)

                    if (sortedReviews.isEmpty()) {
                        binding.tvResenasEmptyState.visibility = View.VISIBLE
                        binding.rvResenasRecientes.visibility = View.GONE
                    } else {
                        binding.tvResenasEmptyState.visibility = View.GONE
                        binding.rvResenasRecientes.visibility = View.VISIBLE
                        reviewsAdapter.submitList(sortedReviews)
                    }
                } catch (e: Exception) {
                    binding.tvResenasEmptyState.visibility = View.VISIBLE
                    binding.rvResenasRecientes.visibility = View.GONE
                }

            } catch (e: Exception) {
                Toast.makeText(context, "Error al sincronizar datos en vivo: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openWhatsApp(telefono: String, nombre: String) {
        if (telefono.isBlank()) {
            Toast.makeText(context, "Este cliente no tiene teléfono registrado", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val cleanPhone = telefono.replace("[^\\d]".toRegex(), "")
            val phoneWithCountry = if (cleanPhone.startsWith("51")) cleanPhone else "51$cleanPhone"
            val uri = Uri.parse("https://wa.me/$phoneWithCountry?text=Hola%20$nombre,%20te%20contacto%20desde%20Cruce%20City%20Tienda!")
            startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir WhatsApp", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showUpdateStatusDialog(pedido: PedidoVendedor) {
        val options = arrayOf("Pendiente ⏳", "Confirmado ✓", "Completado 🎉", "Rechazado ✕")
        val states = arrayOf("pendiente", "confirmado", "completado", "rechazado")
        
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Actualizar Estado del Pedido")
            .setItems(options) { dialog, which ->
                val newStatus = states[which]
                updateOrderStatus(pedido, newStatus)
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun updateOrderStatus(pedido: PedidoVendedor, newStatus: String) {
        val currentUid = auth.currentUser?.uid ?: return
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // 1. Update status in /pedidos
                // El vendedor copia SU teléfono en el pedido (spec 010, opción A) para que el comprador pueda contactarlo
                db.collection("pedidos").document(pedido.idPedido)
                    .update(mapOf<String, Any>("estado" to newStatus) + db.telefonoEnPedido(currentUid, esVendedor = true))
                    .await()
                
                // 2. Resolve buyer and chat details
                val buyerUid = pedido.uidComprador
                val chatId = if (currentUid < buyerUid) "${currentUid}_${buyerUid}_store" else "${buyerUid}_${currentUid}_store"
                
                // 3. Try to update or delete corresponding chat order message
                val msgQuery = db.collection("chats").document(chatId)
                    .collection("messages")
                    .whereEqualTo("orderId", pedido.idPedido)
                    .get()
                    .await()
                
                val messageDoc = msgQuery.documents.firstOrNull()
                if (messageDoc != null) {
                    if (newStatus == "completado") {
                        db.collection("chats").document(chatId)
                            .collection("messages").document(messageDoc.id)
                            .delete()
                            .await()
                    } else {
                        db.collection("chats").document(chatId)
                            .collection("messages").document(messageDoc.id)
                            .update("orderStatus", newStatus)
                            .await()
                    }
                }
                
                // Fetch seller name
                val sellerDoc = db.collection("users").document(currentUid).get().await()
                val sellerName = sellerDoc.getString("nombre") ?: "Vendedor"
                
                val statusText = when (newStatus) {
                    "confirmado" -> "marcado el pedido como CONFIRMADO ✓"
                    "completado" -> "marcado el pedido como COMPLETADO 🎉"
                    "rechazado"  -> "RECHAZADO el pedido ✕"
                    else         -> "actualizado el pedido a PENDIENTE ⏳"
                }
                
                val systemText = "📢 $sellerName ha $statusText"
                val timestamp = System.currentTimeMillis()
                val systemMessage = MessageModel(
                    senderId = "system",
                    text = systemText,
                    timestamp = timestamp
                )
                
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(systemMessage)
                
                // Update parent chat metadata
                val chatData = mapOf(
                    "lastMessage" to systemText,
                    "lastMessageTime" to timestamp,
                    "lastMessageSenderId" to currentUid,
                    "lastMessageSeen" to false
                )
                db.collection("chats").document(chatId).update(chatData)
                
                // 4. Send Firestore notification
                sendOrderNotification(buyerUid, pedido.idPedido, pedido.nombresProductos.ifBlank { "Pedido" }, newStatus)
                
                Toast.makeText(context, "Pedido actualizado con éxito ✓", Toast.LENGTH_SHORT).show()
                loadSellerDashboardData() // Reload dashboard data
            } catch (e: Exception) {
                Toast.makeText(context, "Error al actualizar pedido: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun sendOrderNotification(peerUid: String, orderId: String, productName: String, status: String) {
        val title = when (status) {
            "confirmado" -> "Pedido Confirmado ✓"
            "completado" -> "Pedido Completado 🎉"
            "rechazado"  -> "Pedido Rechazado ✕"
            "enviado"    -> "Pedido Enviado 🚚"
            "cancelado"  -> "Pedido Cancelado ✕"
            else         -> "Pedido Pendiente ⏳"
        }
        val description = when (status) {
            "confirmado" -> "Tu pedido de '$productName' ha sido confirmado por el vendedor."
            "completado" -> "¡Buenas noticias! Tu pedido de '$productName' ha sido completado y entregado."
            "rechazado"  -> "Lo sentimos, tu pedido de '$productName' ha sido rechazado por el vendedor."
            "enviado"    -> "Tu pedido de '$productName' ha sido enviado y va en camino."
            "cancelado"  -> "Tu pedido de '$productName' ha sido cancelado."
            else         -> "Tu pedido de '$productName' se encuentra en estado pendiente de atención."
        }
        
        val notificationData = mapOf(
            "titulo" to title,
            "descripcion" to description,
            "timestamp" to System.currentTimeMillis(),
            "tipo" to "tienda",
            "pedidoId" to orderId,
            "leida" to false
        )
        
        db.collection("users").document(peerUid)
            .collection("notificaciones")
            .add(notificationData)
    }

    override fun onDestroyView() {
        chatsListener?.remove()
        chatsListener = null
        super.onDestroyView()
        _binding = null
    }

    // =================================================================
    // ADAPTER: RECENT REVIEWS
    // =================================================================
    private class DashboardReviewsAdapter : RecyclerView.Adapter<DashboardReviewsAdapter.ViewHolder>() {
        private val items = mutableListOf<Resena>()

        fun submitList(newItems: List<Resena>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(ItemResenaBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            holder.bind(items[position])
        }

        override fun getItemCount() = items.size

        inner class ViewHolder(private val binding: ItemResenaBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(res: Resena) {
                binding.tvAuthorName.text = res.nombreUsuario
                binding.tvReviewDate.text = res.fecha
                binding.ratingBar.rating = res.calificacion.toFloat()
                binding.tvReviewContent.text = res.comentario
                binding.cvReply.visibility = View.GONE
                binding.btnReplyAction.visibility = View.GONE
            }
        }
    }
}
