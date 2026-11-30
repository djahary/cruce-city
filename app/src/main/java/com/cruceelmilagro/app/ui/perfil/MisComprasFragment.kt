package com.cruceelmilagro.app.ui.perfil

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.databinding.FragmentMisComprasBinding
import com.cruceelmilagro.app.databinding.ItemPedidoUsuarioBinding
import com.cruceelmilagro.app.databinding.ItemProductoTiendaBinding
import com.cruceelmilagro.app.ui.chat.ChatListAdapter
import com.cruceelmilagro.app.ui.chat.ChatModel
import com.google.android.material.tabs.TabLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

// Pedido del comprador (historial)
@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class Pedido(
    var idPedido: String = "",
    val uidVendedor: String = "",
    val uidComprador: String = "",
    val nombreVendedor: String = "Tienda Local",
    val total: Double = 0.0,
    val estado: String = "pendiente",
    val fecha: String = ""
)

/**
 * Mis compras (spec 003, B3): las 3 pestañas que antes vivían dentro del Perfil —
 * Pedidos · Favoritos · Chats de tienda—, con la misma lógica de carga.
 */
@AndroidEntryPoint
class MisComprasFragment : Fragment() {

    private var _binding: FragmentMisComprasBinding? = null
    private val binding get() = _binding!!

    @Inject lateinit var auth: FirebaseAuth
    @Inject lateinit var db: FirebaseFirestore

    private lateinit var pedidosAdapter: PedidosAdapter
    private lateinit var favoritosAdapter: SimpleProductsAdapter
    private lateinit var chatsAdapter: ChatListAdapter
    private var chatsListener: ListenerRegistration? = null
    private val chatList = mutableListOf<ChatModel>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMisComprasBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val uid = auth.currentUser?.uid
        if (uid == null) {
            findNavController().popBackStack()
            return
        }
        binding.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }

        setupRecyclerViews(uid)
        setupTabs()
        loadBuyerOrders(uid)
        loadBuyerFavorites()
        loadBuyerChats(uid)
    }

    private fun setupRecyclerViews(currentUid: String) {
        pedidosAdapter = PedidosAdapter { ped ->
            // Tocar un pedido abre el chat con el vendedor para negociar
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val doc = db.collection("users").document(ped.uidVendedor).get().await()
                    val sellerName = doc.getString("nombre") ?: "Vendedor Local"
                    val bundle = Bundle().apply {
                        putString("peerUid", ped.uidVendedor)
                        putString("peerName", sellerName)
                        putBoolean("isSeller", false)
                    }
                    findNavController().navigate(R.id.chatFragment, bundle)
                } catch (e: Exception) {
                    Toast.makeText(context, "No se pudo abrir el chat. Inténtalo de nuevo.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        binding.rvPedidos.layoutManager = LinearLayoutManager(context)
        binding.rvPedidos.adapter = pedidosAdapter

        favoritosAdapter = SimpleProductsAdapter { product ->
            val bundle = Bundle().apply { putString("idProducto", product.idProducto) }
            findNavController().navigate(R.id.productoDetalleFragment, bundle)
        }
        binding.rvFavoritos.layoutManager = GridLayoutManager(context, 2)
        binding.rvFavoritos.adapter = favoritosAdapter

        chatsAdapter = ChatListAdapter(chatList, currentUid, { chat ->
            val peerUid = when {
                chat.sellerUid == currentUid -> chat.buyerUid
                chat.buyerUid == currentUid -> chat.sellerUid
                else -> chat.participants.firstOrNull { it != currentUid } ?: ""
            }
            val peerName = when {
                chat.sellerUid == currentUid -> chat.buyerName
                chat.buyerUid == currentUid -> chat.sellerName
                else -> "Usuario"
            }
            if (peerUid.isBlank()) return@ChatListAdapter

            val bundle = Bundle().apply {
                putString("chatId", chat.chatId)
                putString("peerUid", peerUid)
                putString("peerName", peerName.ifBlank { "Usuario" })
                putBoolean("isSeller", currentUid == chat.sellerUid)
            }
            findNavController().navigate(R.id.chatFragment, bundle)
        }, { peerUid ->
            val bundle = Bundle().apply { putString("authorUid", peerUid) }
            findNavController().navigate(R.id.perfilComunidadFragment, bundle)
        })
        binding.rvChats.layoutManager = LinearLayoutManager(context)
        binding.rvChats.adapter = chatsAdapter
    }

    private fun setupTabs() {
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                val pos = tab?.position ?: 0
                binding.llPedidosContainer.visibility = if (pos == 0) View.VISIBLE else View.GONE
                binding.llFavoritosContainer.visibility = if (pos == 1) View.VISIBLE else View.GONE
                binding.llChatsContainer.visibility = if (pos == 2) View.VISIBLE else View.GONE
                if (pos == 1) loadBuyerFavorites() // se refresca al entrar
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun loadBuyerOrders(uid: String) {
        binding.estadosPedidos.contenido = binding.rvPedidos
        binding.estadosPedidos.alReintentar = { loadBuyerOrders(uid) }
        binding.estadosPedidos.cargando()
        db.collection("pedidos")
            .whereEqualTo("uidComprador", uid)
            .get()
            .addOnSuccessListener { snap ->
                if (_binding == null) return@addOnSuccessListener
                val orders = snap.toObjects(Pedido::class.java)
                if (orders.isEmpty()) {
                    binding.estadosPedidos.vacio("Aún no tienes pedidos", "Cuando compres en la tienda de vecinos, tus pedidos aparecerán aquí.", com.cruceelmilagro.app.R.drawable.romeo_compras)
                    pedidosAdapter.submitList(emptyList())
                } else {
                    binding.estadosPedidos.conDatos()
                    pedidosAdapter.submitList(orders.sortedByDescending { it.fecha })
                }
            }
            .addOnFailureListener {
                if (_binding == null) return@addOnFailureListener
                binding.estadosPedidos.error("No pudimos cargar tus pedidos")
            }
    }

    private fun loadBuyerFavorites() {
        val context = context ?: return
        val sharedPrefs = context.getSharedPreferences("cruce_tienda_prefs", Context.MODE_PRIVATE)
        val favoritesSet = sharedPrefs.getStringSet("favorites", emptySet()) ?: emptySet()

        binding.estadosFavoritos.contenido = binding.rvFavoritos
        binding.estadosFavoritos.alReintentar = { loadBuyerFavorites() }
        if (favoritesSet.isEmpty()) {
            binding.estadosFavoritos.vacio("Aún no tienes favoritos", "Marca con un corazón los productos que te gusten para verlos rápido.")
            favoritosAdapter.submitList(emptyList())
            return
        }

        binding.estadosFavoritos.cargando()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val resolved = mutableListOf<Producto>()
                for (id in favoritesSet) {
                    // Spec 023: si la tienda venció las reglas niegan la lectura de ese producto: se omite, no es un error de la lista
                    try {
                        val doc = db.collection("productos").document(id).get().await()
                        if (doc.exists()) Producto.fromDocument(doc)?.let { resolved.add(it) }
                    } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                        if (e.code != com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                    }
                }
                if (_binding == null) return@launch
                if (resolved.isEmpty()) {
                    binding.estadosFavoritos.vacio("Aún no tienes favoritos", "Marca con un corazón los productos que te gusten para verlos rápido.")
                    favoritosAdapter.submitList(emptyList())
                } else {
                    binding.estadosFavoritos.conDatos()
                    favoritosAdapter.submitList(resolved)
                }
            } catch (e: Exception) {
                if (_binding == null) return@launch
                binding.estadosFavoritos.error("No pudimos cargar tus favoritos")
            }
        }
    }

    private fun loadBuyerChats(uid: String) {
        // Sin orderBy: se ordena aquí para no exigir un índice compuesto en Firestore
        binding.estadosChats.contenido = binding.rvChats
        binding.estadosChats.alReintentar = { chatsListener?.remove(); loadBuyerChats(uid) }
        binding.estadosChats.cargando()
        chatsListener = db.collection("chats")
            .whereArrayContains("participants", uid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null || snapshot == null) {
                    binding.estadosChats.error("No pudimos cargar tus chats")
                    return@addSnapshotListener
                }
                chatList.clear()
                for (doc in snapshot.documents) {
                    doc.toObject(ChatModel::class.java)?.copy(chatId = doc.id)?.let { chatList.add(it) }
                }
                chatList.sortByDescending { it.lastMessageTime }

                if (chatList.isEmpty()) {
                    binding.estadosChats.vacio("Aún no tienes chats", "Escríbele a un vendedor o a un chofer para coordinar con él.")
                } else {
                    binding.estadosChats.conDatos()
                    chatsAdapter.updateData(chatList)
                }
            }
    }

    override fun onDestroyView() {
        chatsListener?.remove()
        chatsListener = null
        super.onDestroyView()
        _binding = null
    }

    // ───────────── Adaptador de pedidos ─────────────
    private class PedidosAdapter(
        private val onPedidoClick: (Pedido) -> Unit
    ) : RecyclerView.Adapter<PedidosAdapter.ViewHolder>() {

        private val items = mutableListOf<Pedido>()

        fun submitList(newItems: List<Pedido>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            ViewHolder(ItemPedidoUsuarioBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(items[position])

        override fun getItemCount() = items.size

        inner class ViewHolder(private val binding: ItemPedidoUsuarioBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(ped: Pedido) {
                val ctx = binding.root.context
                binding.tvOrderStoreName.text = ped.nombreVendedor.ifBlank { "Tienda Local" }
                binding.tvOrderStatus.text = ped.estado.uppercase()
                binding.tvOrderDate.text = if (ped.fecha.isBlank()) "Fecha no disponible" else "Fecha: ${ped.fecha}"
                binding.tvOrderTotal.text = "S/ ${String.format(java.util.Locale.US, "%.2f", ped.total)}"

                // Estado: texto (nunca solo color) + par texto/contenedor de los tokens de estado
                val (fg, bg) = when (ped.estado.lowercase()) {
                    "pendiente" -> R.color.cruce_warning to R.color.cruce_warning_container
                    "completado", "entregado" -> R.color.cruce_success to R.color.cruce_success_container
                    else -> R.color.cruce_error to R.color.cruce_error_container
                }
                binding.tvOrderStatus.setTextColor(ContextCompat.getColor(ctx, fg))
                binding.tvOrderStatus.setBackgroundResource(R.drawable.bg_tile_tag)
                binding.tvOrderStatus.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, bg))

                binding.root.setOnClickListener { onPedidoClick(ped) }
            }
        }
    }

    // ───────────── Adaptador de favoritos ─────────────
    private class SimpleProductsAdapter(
        private val onProductClick: (Producto) -> Unit
    ) : RecyclerView.Adapter<SimpleProductsAdapter.ProductViewHolder>() {

        private val items = mutableListOf<Producto>()

        fun submitList(newItems: List<Producto>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            ProductViewHolder(ItemProductoTiendaBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: ProductViewHolder, position: Int) = holder.bind(items[position])

        override fun getItemCount() = items.size

        inner class ProductViewHolder(private val binding: ItemProductoTiendaBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(prod: Producto) {
                binding.tvNombre.text = prod.nombre
                binding.tvPrecio.text = "S/ ${prod.precio}"

                var displayVendedor = prod.vendedorNombre
                if (displayVendedor.isBlank() || displayVendedor.matches(Regex("\\d+"))) {
                    displayVendedor = "Tienda Local"
                }
                binding.tvVendedor.text = "Por: $displayVendedor"

                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivProducto, prod.imagenMini())

                binding.ivFavorite.setImageResource(R.drawable.ic_favorite_filled)
                binding.ivFavorite.setOnClickListener {
                    val context = binding.root.context
                    val prefs = context.getSharedPreferences("cruce_tienda_prefs", Context.MODE_PRIVATE)
                    val mutable = (prefs.getStringSet("favorites", emptySet()) ?: emptySet()).toMutableSet()
                    mutable.remove(prod.idProducto)
                    prefs.edit().putStringSet("favorites", mutable).apply()

                    val pos = adapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        items.removeAt(pos)
                        notifyItemRemoved(pos)
                    }
                    Toast.makeText(context, "Quitado de favoritos", Toast.LENGTH_SHORT).show()
                }

                binding.root.setOnClickListener { onProductClick(prod) }
            }
        }
    }
}
