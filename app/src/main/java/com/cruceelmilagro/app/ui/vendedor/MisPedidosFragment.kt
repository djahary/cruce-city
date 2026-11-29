package com.cruceelmilagro.app.ui.vendedor

import com.cruceelmilagro.app.utils.telefonoEnPedido

import com.cruceelmilagro.app.utils.cruceColor

import com.cruceelmilagro.app.R

import android.content.Intent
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
import com.cruceelmilagro.app.databinding.FragmentMisPedidosBinding
import com.cruceelmilagro.app.databinding.ItemPedidoVendedorBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import com.cruceelmilagro.app.ui.chat.MessageModel

data class PedidoVendedor(
    val idPedido: String = "",
    val uidComprador: String = "",
    val nombreComprador: String = "Cliente",
    val telefonoComprador: String = "",
    val total: Double = 0.0,
    val estado: String = "pendiente",
    val fecha: String = "",
    val cantidadItems: Int = 1,
    val nombresProductos: String = ""
)

@AndroidEntryPoint
class MisPedidosFragment : Fragment() {

    private var _binding: FragmentMisPedidosBinding? = null
    private val binding get() = _binding!!

    @Inject lateinit var db: FirebaseFirestore
    @Inject lateinit var auth: FirebaseAuth

    private var pedidosListener: ListenerRegistration? = null
    private val allPedidos = mutableListOf<PedidoVendedor>()
    private lateinit var adapter: PedidoVendedorAdapter
    private var currentFilter = "todos"
    private var pedidosCargados = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMisPedidosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBack.setOnClickListener { findNavController().popBackStack() }

        adapter = PedidoVendedorAdapter(mutableListOf(),
            onContactar = { pedido -> openWhatsApp(pedido.telefonoComprador, pedido.nombreComprador) },
            onActualizarEstado = { pedido -> showUpdateStatusDialog(pedido) }
        )
        binding.rvPedidos.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPedidos.adapter = adapter
        binding.estados.contenido = binding.rvPedidos
        binding.estados.alReintentar = { listenToPedidos() }

        // Chip filters
        binding.chipGroupFiltros.setOnCheckedStateChangeListener { _, checkedIds ->
            currentFilter = when (checkedIds.firstOrNull()) {
                binding.chipPendientes.id -> "pendiente"
                binding.chipCompletados.id -> "completado"
                else -> "todos"
            }
            applyFilter()
        }

        listenToPedidos()
    }

    private fun listenToPedidos() {
        val uid = auth.currentUser?.uid ?: return

        pedidosListener?.remove()
        pedidosCargados = false
        binding.estados.cargando()
        pedidosListener = db.collection("pedidos")
            .whereEqualTo("uidVendedor", uid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null) {
                    binding.estados.error("No pudimos cargar tus pedidos")
                    return@addSnapshotListener
                }

                viewLifecycleOwner.lifecycleScope.launch {
                    allPedidos.clear()
                    for (doc in snapshot?.documents ?: emptyList()) {
                        // Resolve buyer name
                        val uidComprador = doc.getString("uidComprador") ?: ""
                        var nombreComprador = doc.getString("nombreComprador") ?: ""
                        var telefonoComprador = doc.getString("telefonoComprador") ?: ""

                        if (nombreComprador.isBlank() && uidComprador.isNotBlank()) {
                            try {
                                val userDoc = db.collection("users").document(uidComprador).get().await()
                                nombreComprador = userDoc.getString("nombre") ?: "Cliente"
                            } catch (e: Exception) { /* ignore */ }
                        }

                        val itemsList = doc.get("items") as? List<*> ?: emptyList<Any>()
                        val nombresProductos = itemsList.joinToString(", ") { item ->
                            val map = item as? Map<*, *>
                            val cant = map?.get("cantidad") ?: 1
                            val nombre = map?.get("nombre") ?: "Producto"
                            "${cant}x $nombre"
                        }

                        allPedidos.add(PedidoVendedor(
                            idPedido = doc.id,
                            uidComprador = uidComprador,
                            nombreComprador = nombreComprador.ifBlank { "Cliente" },
                            telefonoComprador = telefonoComprador,
                            total = doc.getDouble("total") ?: 0.0,
                            estado = doc.getString("estado") ?: "pendiente",
                            fecha = doc.getString("fecha") ?: "Reciente",
                            cantidadItems = itemsList.size,
                            nombresProductos = nombresProductos
                        ))
                    }

                    // Sort: pending first, then by date
                    allPedidos.sortWith(compareBy(
                        { if (it.estado == "pendiente") 0 else 1 },
                        { it.fecha }
                    ))

                    if (_binding != null) {
                        pedidosCargados = true
                        binding.tvTotalPedidos.text = allPedidos.size.toString()
                        binding.tvPedidosPendientes.text = allPedidos.count { it.estado == "pendiente" }.toString()
                        applyFilter()
                    }
                }
            }
    }

    private fun applyFilter() {
        val filtered = if (currentFilter == "todos") allPedidos.toList()
                       else allPedidos.filter { it.estado == currentFilter }

        if (!pedidosCargados) return
        if (filtered.isEmpty()) {
            if (allPedidos.isEmpty()) {
                binding.estados.vacio("No tienes pedidos aún", "Cuando un vecino compre en tu tienda, su pedido aparecerá aquí.", com.cruceelmilagro.app.R.drawable.romeo_compras)
            } else {
                binding.estados.vacio("No hay pedidos en este estado", "Prueba con otro filtro para ver el resto de tus pedidos.")
            }
        } else {
            binding.estados.conDatos()
            adapter.updateList(filtered)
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
            startActivity(Intent(Intent.ACTION_VIEW, uri))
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
        pedidosListener?.remove()
        super.onDestroyView()
        _binding = null
    }
}

class PedidoVendedorAdapter(
    private val items: MutableList<PedidoVendedor>,
    private val onContactar: (PedidoVendedor) -> Unit,
    private val onActualizarEstado: (PedidoVendedor) -> Unit
) : RecyclerView.Adapter<PedidoVendedorAdapter.VH>() {

    fun updateList(newItems: List<PedidoVendedor>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemPedidoVendedorBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val pedido = items[position]
        holder.binding.tvNombreComprador.text = pedido.nombreComprador
        holder.binding.tvAvatarComprador.text = pedido.nombreComprador.firstOrNull()?.uppercase() ?: "C"
        holder.binding.tvTotal.text = "S/ ${String.format(java.util.Locale.US, "%.2f", pedido.total)}"
        holder.binding.tvFecha.text = pedido.fecha
        holder.binding.tvProductos.text = if (pedido.nombresProductos.isNotBlank()) pedido.nombresProductos else "${pedido.cantidadItems} producto(s)"
        holder.binding.tvEstado.text = pedido.estado.uppercase()

        // Estado con par relleno / texto del sistema (el texto del estado siempre está: no se usa solo el color)
        val (bgColor, textColor) = when (pedido.estado.lowercase()) {
            "completado" -> R.color.cruce_success to R.color.cruce_on_success
            "pendiente"  -> R.color.cruce_primary to R.color.cruce_on_primary
            "confirmado" -> R.color.cruce_info to R.color.cruce_on_info
            else         -> R.color.cruce_error to R.color.cruce_on_error
        }
        holder.binding.tvEstado.backgroundTintList = android.content.res.ColorStateList.valueOf(holder.binding.root.cruceColor(bgColor))
        holder.binding.tvEstado.setTextColor(holder.binding.root.cruceColor(textColor))

        // Hide button if the order is already completed or rejected
        val isFinalState = pedido.estado == "completado" || pedido.estado == "rechazado"
        holder.binding.btnMarcarCompletado.visibility = if (isFinalState) View.GONE else View.VISIBLE

        holder.binding.btnContactarComprador.setOnClickListener { onContactar(pedido) }
        holder.binding.btnMarcarCompletado.setOnClickListener { onActualizarEstado(pedido) }
    }

    override fun getItemCount() = items.size
    inner class VH(val binding: ItemPedidoVendedorBinding) : RecyclerView.ViewHolder(binding.root)
}
