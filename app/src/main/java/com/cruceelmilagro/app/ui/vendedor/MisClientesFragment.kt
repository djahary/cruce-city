package com.cruceelmilagro.app.ui.vendedor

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
import com.cruceelmilagro.app.databinding.FragmentMisClientesBinding
import com.cruceelmilagro.app.databinding.ItemClienteVendedorBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

data class ClienteVendedor(
    val uid: String = "",
    val nombre: String = "",
    val telefono: String = "",
    val cantidadCompras: Int = 0,
    val totalGastado: Double = 0.0
)

@AndroidEntryPoint
class MisClientesFragment : Fragment() {

    private var _binding: FragmentMisClientesBinding? = null
    private val binding get() = _binding!!

    @Inject lateinit var db: FirebaseFirestore
    @Inject lateinit var auth: FirebaseAuth

    private val clientesList = mutableListOf<ClienteVendedor>()
    private lateinit var adapter: ClientesAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMisClientesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBack.setOnClickListener { findNavController().popBackStack() }

        adapter = ClientesAdapter(clientesList) { cliente ->
            openWhatsApp(cliente.telefono, cliente.nombre)
        }
        binding.rvClientes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvClientes.adapter = adapter

        // Send promo to all clients
        binding.btnEnviarPromo.setOnClickListener {
            val message = binding.etMensajePromo.text.toString().trim()
            if (message.isEmpty()) {
                Toast.makeText(context, "Escribe un mensaje para tus clientes", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (clientesList.isEmpty()) {
                Toast.makeText(context, "No tienes clientes aún", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            sendPromoToAll(message)
        }

        loadClientes()
    }

    private fun loadClientes() {
        val uid = auth.currentUser?.uid ?: return

        binding.estados.contenido = binding.rvClientes
        binding.estados.alReintentar = { loadClientes() }
        binding.estados.cargando()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val pedidosSnap = db.collection("pedidos")
                    .whereEqualTo("uidVendedor", uid)
                    .get().await()

                // Aggregate unique buyers
                val buyerMap = mutableMapOf<String, Triple<String, String, Pair<Int, Double>>>()
                // uid -> (name, phone, (qty, total))

                for (doc in pedidosSnap.documents) {
                    val uidComprador = doc.getString("uidComprador") ?: continue
                    val total = doc.getDouble("total") ?: 0.0

                    // Spec 010: el teléfono del comprador sale del pedido (lo copia él), no de su perfil
                    val telefonoPedido = doc.getString("telefonoComprador") ?: ""
                    val existing = buyerMap[uidComprador]
                    if (existing != null) {
                        buyerMap[uidComprador] = existing.copy(
                            second = existing.second.ifBlank { telefonoPedido },
                            third = (existing.third.first + 1) to (existing.third.second + total)
                        )
                    } else {
                        // Fetch user profile
                        var nombre = "Cliente"
                        val telefono = telefonoPedido
                        try {
                            val userDoc = db.collection("users").document(uidComprador).get().await()
                            nombre = userDoc.getString("nombre") ?: "Cliente"
                        } catch (e: Exception) { /* offline */ }

                        buyerMap[uidComprador] = Triple(nombre, telefono, 1 to total)
                    }
                }

                clientesList.clear()
                for ((uid, data) in buyerMap.entries.sortedByDescending { it.value.third.first }) {
                    clientesList.add(ClienteVendedor(uid, data.first, data.second, data.third.first, data.third.second))
                }

                if (_binding == null) return@launch

                binding.tvClientesCount.text = "${clientesList.size} compradores registrados"

                if (clientesList.isEmpty()) {
                    binding.estados.vacio(
                        "Sin compradores registrados aún",
                        "Cuando alguien complete un pedido en tu tienda, aparecerá aquí como cliente."
                    )
                } else {
                    binding.estados.conDatos()
                    adapter.notifyDataSetChanged()
                }

            } catch (e: Exception) {
                if (_binding == null) return@launch
                binding.estados.error("No pudimos cargar tus clientes")
            }
        }
    }

    private fun openWhatsApp(telefono: String, nombre: String) {
        if (telefono.isBlank()) {
            Toast.makeText(context, "$nombre no tiene teléfono registrado", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val cleanPhone = telefono.replace("[^\\d]".toRegex(), "")
            val phoneWithCountry = if (cleanPhone.startsWith("51")) cleanPhone else "51$cleanPhone"
            val uri = Uri.parse("https://wa.me/$phoneWithCountry?text=Hola%20$nombre,%20te%20escribimos%20desde%20nuestra%20tienda%20en%20Cruce%20City!")
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir WhatsApp", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sendPromoToAll(message: String) {
        val clientesConTelefono = clientesList.filter { it.telefono.isNotBlank() }

        if (clientesConTelefono.isEmpty()) {
            Toast.makeText(context, "Ningún cliente tiene teléfono registrado", Toast.LENGTH_SHORT).show()
            return
        }

        // Open WhatsApp for first client and show count notification
        val first = clientesConTelefono.first()
        val encoded = Uri.encode(message)
        val cleanPhone = first.telefono.replace("[^\\d]".toRegex(), "")
        val phoneWithCountry = if (cleanPhone.startsWith("51")) cleanPhone else "51$cleanPhone"

        try {
            val uri = Uri.parse("https://wa.me/$phoneWithCountry?text=$encoded")
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            Toast.makeText(
                context,
                "Enviando a ${clientesConTelefono.size} clientes. Continuará con el siguiente al volver.",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir WhatsApp", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class ClientesAdapter(
    private val items: List<ClienteVendedor>,
    private val onWhatsApp: (ClienteVendedor) -> Unit
) : RecyclerView.Adapter<ClientesAdapter.VH>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(ItemClienteVendedorBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val cliente = items[position]
        holder.binding.tvNombreCliente.text = cliente.nombre
        holder.binding.tvAvatarCliente.text = cliente.nombre.firstOrNull()?.uppercase() ?: "C"
        holder.binding.tvTelefonoCliente.text = if (cliente.telefono.isNotBlank()) cliente.telefono else "Sin teléfono"
        holder.binding.tvComprasCliente.text = "${cliente.cantidadCompras} compra(s) · S/ ${String.format(java.util.Locale.US, "%.2f", cliente.totalGastado)}"
        holder.binding.btnWhatsApp.setOnClickListener { onWhatsApp(cliente) }
    }

    override fun getItemCount() = items.size
    inner class VH(val binding: ItemClienteVendedorBinding) : RecyclerView.ViewHolder(binding.root)
}
