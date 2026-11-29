package com.cruceelmilagro.app.ui.tienda

import com.cruceelmilagro.app.utils.miTelefono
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
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.cart.CartManager
import com.cruceelmilagro.app.databinding.FragmentCarritoBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.net.URLEncoder
import javax.inject.Inject

@AndroidEntryPoint
class CarritoFragment : Fragment() {

    private var _binding: FragmentCarritoBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private lateinit var adapter: CartAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCarritoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupRecyclerView()
        refreshCartState()

        binding.btnSeguirComprando.setOnClickListener {
            findNavController().navigateUp()
        }

        // Spec 010: el teléfono del vendedor ya no es legible fuera de un pedido, así que no hay envío directo por WhatsApp:
        // el pedido se crea con tu teléfono y se coordina por el chat de la tienda.
        binding.btnSendWhatsApp.visibility = View.GONE

        binding.btnSendChat.setOnClickListener {
            checkoutInAppChat()
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
    }

    private fun setupRecyclerView() {
        adapter = CartAdapter(CartManager.getItems()) {
            refreshCartState()
        }
        binding.rvCartItems.layoutManager = LinearLayoutManager(context)
        binding.rvCartItems.adapter = adapter
    }

    private fun refreshCartState() {
        val items = CartManager.getItems()
        if (items.isEmpty()) {
            binding.llEmptyState.visibility = View.VISIBLE
            binding.rlContent.visibility = View.GONE
        } else {
            binding.llEmptyState.visibility = View.GONE
            binding.rlContent.visibility = View.VISIBLE
            adapter.updateData(items)
            binding.tvTotal.text = "S/ ${CartManager.getTotal()}"
        }
    }

    private fun buildOrderText(items: List<com.cruceelmilagro.app.data.cart.CartItem>): String {
        val sb = StringBuilder()
        sb.append("🛒 *Nuevo Pedido desde Cruce City App*\n\n")
        items.forEach {
            sb.append("• ${it.cantidad}x *${it.producto.nombre}* - S/ ${it.producto.precioEfectivo() * it.cantidad}\n")
        }
        val total = items.sumOf { it.producto.precioEfectivo() * it.cantidad }
        sb.append("\n💵 *Total a Pagar: S/ $total*")
        return sb.toString()
    }

    // ── Chat interno: un pedido/chat por tienda ──────────────────────────
    private fun checkoutInAppChat() {
        val groups = CartManager.getItems().groupBy { it.producto.uidVendedor }
        if (groups.isEmpty()) return
        val currentUid = auth.currentUser?.uid ?: return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val buyerDoc = db.collection("users").document(currentUid).get().await()
                val buyerName = buyerDoc.getString("nombre") ?: "Cliente"
                val buyerPhone = db.miTelefono(currentUid)
                val fechaHoy = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date())

                var firstChatId: String? = null
                var firstSellerUid: String? = null
                var firstSellerName: String? = null

                for ((sellerUid, items) in groups) {
                    val sellerDoc = db.collection("users").document(sellerUid).get().await()
                    val sellerName = sellerDoc.getString("nombreNegocio")
                        ?: sellerDoc.getString("nombre")
                        ?: "Vendedor Local"

                    val orderRef = db.collection("pedidos").document()
                    val orderId = orderRef.id
                    val total = items.sumOf { it.producto.precioEfectivo() * it.cantidad }

                    val itemsList = items.map {
                        mapOf(
                            "idProducto" to it.producto.idProducto,
                            "nombre" to it.producto.nombre,
                            "cantidad" to it.cantidad,
                            "precio" to it.producto.precioEfectivo()
                        )
                    }

                    val orderData = mapOf(
                        "idPedido" to orderId,
                        "uidVendedor" to sellerUid,
                        "uidComprador" to currentUid,
                        "nombreVendedor" to sellerName,
                        "nombreComprador" to buyerName,
                        "telefonoComprador" to buyerPhone,
                        "total" to total,
                        "estado" to "pendiente",
                        "fecha" to fechaHoy,
                        "timestamp" to System.currentTimeMillis(),
                        "items" to itemsList
                    )
                    orderRef.set(orderData).await()

                    val chatId = if (currentUid < sellerUid) "${currentUid}_${sellerUid}_store" else "${sellerUid}_${currentUid}_store"
                    val timestamp = System.currentTimeMillis()
                    val productName = items.first().producto.nombre
                    val orderMessage = com.cruceelmilagro.app.ui.chat.MessageModel(
                        senderId = currentUid,
                        text = "🛒 He enviado un nuevo pedido de compra.",
                        timestamp = timestamp,
                        type = "order",
                        orderId = orderId,
                        orderStatus = "pendiente",
                        orderProductName = if (items.size > 1) "$productName y ${items.size - 1} más" else productName,
                        orderTotal = total,
                        orderBuyerUid = currentUid,
                        orderSellerUid = sellerUid
                    )
                    db.collection("chats").document(chatId)
                        .collection("messages")
                        .add(orderMessage)

                    val lastMsgText = "🛒 Nuevo Pedido: $productName (S/ $total)"
                    val chatData = mapOf(
                        "chatId" to chatId,
                        "lastMessage" to lastMsgText,
                        "lastMessageTime" to timestamp,
                        "participants" to listOf(currentUid, sellerUid),
                        "buyerUid" to currentUid,
                        "sellerUid" to sellerUid,
                        "buyerName" to buyerName,
                        "sellerName" to sellerName,
                        "lastMessageSenderId" to currentUid,
                        "lastMessageSeen" to false
                    )
                    db.collection("chats").document(chatId)
                        .set(chatData, com.google.firebase.firestore.SetOptions.merge())

                    if (firstChatId == null) {
                        firstChatId = chatId; firstSellerUid = sellerUid; firstSellerName = sellerName
                    }
                }

                CartManager.clear()
                refreshCartState()

                // Pedido confirmado (0031): Romeo celebra en un diálogo breve y luego se abre el chat (no es una pantalla nueva)
                val irAlChat = {
                    if (isAdded && _binding != null) {
                        if (groups.size == 1 && firstChatId != null) {
                            val bundle = Bundle().apply {
                                putString("chatId", firstChatId)
                                putString("peerUid", firstSellerUid)
                                putString("peerName", firstSellerName)
                                putBoolean("isSeller", false)
                            }
                            findNavController().navigate(R.id.chatFragment, bundle)
                        } else {
                            findNavController().navigate(R.id.chatListFragment)
                        }
                    }
                }
                if (groups.size == 1 && firstChatId != null) {
                    com.cruceelmilagro.app.ui.components.RomeoDialogo.exito(requireContext(), R.string.romeo_pedido_titulo, R.string.romeo_pedido_mensaje, alCerrar = irAlChat)
                } else {
                    com.cruceelmilagro.app.ui.components.RomeoDialogo.exito(
                        requireContext(), R.string.romeo_pedido_titulo, R.string.romeo_pedidos_mensaje,
                        mensajeArgs = arrayOf(groups.size), alCerrar = irAlChat
                    )
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error al crear pedido en chat: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
