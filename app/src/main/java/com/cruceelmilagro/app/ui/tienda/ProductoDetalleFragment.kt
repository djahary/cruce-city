package com.cruceelmilagro.app.ui.tienda

import com.cruceelmilagro.app.utils.cruceColor

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.databinding.FragmentProductoDetalleBinding
import com.cruceelmilagro.app.databinding.DialogDejarResenaBinding
import com.cruceelmilagro.app.databinding.ItemResenaBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

// Product Review model structure
@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class ResenaProducto(
    var idResena: String = "",
    val idProducto: String = "",
    val uidUsuario: String = "",
    val nombreUsuario: String = "",
    val calificacion: Double = 5.0,
    val comentario: String = "",
    val fecha: String = ""
)

@AndroidEntryPoint
class ProductoDetalleFragment : Fragment() {

    private var _binding: FragmentProductoDetalleBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var firestore: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private lateinit var reviewsAdapter: ProductReviewsAdapter
    private var currentProductName: String = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentProductoDetalleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val idProducto = arguments?.getString("idProducto") ?: ""

        // Custom circular back button for premium contrast on light/dark images
        binding.btnBack.setOnClickListener { requireActivity().onBackPressed() }

        // ✅ Increment real view count in Firestore every time this screen opens
        // Using set+merge so it works even if the field doesn't exist yet
        if (idProducto.isNotBlank()) {
            firestore.collection("productos").document(idProducto)
                .set(mapOf("vistas" to FieldValue.increment(1)), com.google.firebase.firestore.SetOptions.merge())
                .addOnFailureListener { /* silent — offline */ }
        }

        // Setup favorites button logic
        if (idProducto.isNotBlank()) {
            val sharedPrefs = requireContext().getSharedPreferences("cruce_tienda_prefs", android.content.Context.MODE_PRIVATE)
            val favoritesSet = sharedPrefs.getStringSet("favorites", emptySet()) ?: emptySet()
            var isFavorited = favoritesSet.contains(idProducto)

            val updateFavoriteUi = {
                if (isFavorited) {
                    binding.ivFavoriteDetail.setImageResource(R.drawable.ic_favorite_filled)
                } else {
                    binding.ivFavoriteDetail.setImageResource(R.drawable.ic_favorite_border)
                }
            }

            updateFavoriteUi()

            binding.ivFavoriteDetail.setOnClickListener {
                val current = sharedPrefs.getStringSet("favorites", emptySet()) ?: emptySet()
                val mutable = current.toMutableSet()
                if (isFavorited) {
                    mutable.remove(idProducto)
                    isFavorited = false
                    Toast.makeText(context, "Eliminado de favoritos", Toast.LENGTH_SHORT).show()
                } else {
                    mutable.add(idProducto)
                    isFavorited = true
                    Toast.makeText(context, "¡Agregado a favoritos!", Toast.LENGTH_SHORT).show()
                }
                sharedPrefs.edit().putStringSet("favorites", mutable).apply()
                updateFavoriteUi()

                // Sync like count to Firestore
                firestore.collection("productos")
                    .document(idProducto)
                    .set(mapOf("likes" to (if (isFavorited) FieldValue.increment(1) else FieldValue.increment(-1))), com.google.firebase.firestore.SetOptions.merge())
                    .addOnFailureListener { /* silent — offline */ }
            }
        } else {
            binding.ivFavoriteDetail.visibility = View.GONE
        }

        setupReviewsRecyclerView()
        loadProductDetails(idProducto)
        loadProductReviews(idProducto)

        binding.swipeRefreshLayout.setOnRefreshListener {
            loadProductDetails(idProducto)
            loadProductReviews(idProducto)
        }

        // Setup floating cart button
        binding.fabCart.setOnClickListener {
            findNavController().navigate(R.id.carritoFragment)
        }

        // Setup reviews write button
        binding.btnDejarResena.setOnClickListener {
            val currentUser = auth.currentUser
            if (currentUser == null) {
                Toast.makeText(context, "Debe iniciar sesión para dejar una opinión", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            viewLifecycleOwner.lifecycleScope.launch {
                Toast.makeText(context, "Verificando tu compra...", Toast.LENGTH_SHORT).show()
                val purchased = checkIfUserPurchasedProduct(idProducto, currentProductName)
                if (purchased) {
                    showLeaveReviewDialog(idProducto)
                } else {
                    showEducationalDialog()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateCartBadge(animate = false)
    }

    private fun setupReviewsRecyclerView() {
        reviewsAdapter = ProductReviewsAdapter()
        binding.rvResenas.layoutManager = LinearLayoutManager(requireContext())
        binding.rvResenas.adapter = reviewsAdapter
    }

    private fun updateCartBadge(animate: Boolean = false) {
        val count = com.cruceelmilagro.app.data.cart.CartManager.getItemCount()
        if (count > 0) {
            binding.tvCartBadge.text = count.toString()
            if (binding.tvCartBadge.visibility != View.VISIBLE) {
                binding.tvCartBadge.visibility = View.VISIBLE
                if (animate) {
                    binding.tvCartBadge.scaleX = 0f
                    binding.tvCartBadge.scaleY = 0f
                    binding.tvCartBadge.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(300)
                        .start()
                }
            } else if (animate) {
                // Bounce scale pop micro-animation!
                binding.tvCartBadge.animate()
                    .scaleX(1.3f)
                    .scaleY(1.3f)
                    .setDuration(150)
                    .withEndAction {
                        binding.tvCartBadge.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(150)
                            .start()
                    }
                    .start()
            }
        } else {
            binding.tvCartBadge.visibility = View.GONE
        }
    }

    private fun loadProductDetails(idProducto: String) {
        if (idProducto.isBlank()) {
            binding.swipeRefreshLayout.isRefreshing = false
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Fetch real product details from Firestore!
                val doc = firestore.collection("productos").document(idProducto).get().await()
                // `fromDocument`, no `toObject`: la versión y el número de fotos van con @Exclude y solo `fromDocument` las lee (sin ellas el detalle no pinta ninguna foto)
                val prod = Producto.fromDocument(doc)
                
                if (prod != null) {
                    currentProductName = prod.nombre
                    binding.tvNombre.text = prod.nombre
                    if (prod.tieneOferta()) {
                        // Oferta + precio original tachado en la misma línea.
                        val sb = android.text.SpannableStringBuilder()
                        sb.append("S/ ${prod.precioOferta}   ")
                        val start = sb.length
                        sb.append("S/ ${prod.precio}")
                        sb.setSpan(android.text.style.StrikethroughSpan(), start, sb.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(android.text.style.ForegroundColorSpan(requireContext().cruceColor(R.color.cruce_text_secondary)), start, sb.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(android.text.style.RelativeSizeSpan(0.7f), start, sb.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                        binding.tvPrecio.text = sb
                    } else {
                        binding.tvPrecio.text = "S/ ${prod.precio}"
                    }
                    binding.tvDescripcion.text = prod.descripcion.ifBlank { "Sin descripción" }

                    // Fetch the seller's actual name/business name from 'users' collection dynamically for privacy!
                    var storeName = "Tienda Local"
                    try {
                        val userDoc = firestore.collection("users").document(prod.uidVendedor).get().await()
                        val nombreNegocio = userDoc.getString("nombreNegocio")
                        val nombreVecino = userDoc.getString("nombre")
                        
                        storeName = when {
                            !nombreNegocio.isNullOrBlank() -> nombreNegocio
                            !nombreVecino.isNullOrBlank() -> nombreVecino
                            else -> prod.vendedorNombre
                        }
                        
                        if (storeName.isBlank() || storeName.matches(Regex("\\d+"))) {
                            storeName = if (!nombreVecino.isNullOrBlank()) "Tienda de $nombreVecino" else "Tienda Local"
                        }
                    } catch (e: Exception) {
                        storeName = if (prod.vendedorNombre.matches(Regex("\\d+"))) "Tienda Local" else prod.vendedorNombre
                    }

                    binding.tvVendedorNombre.text = storeName
                    binding.tvVendedorInitial.text = storeName.firstOrNull()?.toString()?.uppercase() ?: "V"

                    // Sin fotos no se muestra una imagen de stock inventada: queda el fondo neutro
                    // Spec 022: las completas `1..numImagenes` (con caché por versión); sin fotos, solo el fondo neutro
                    binding.vpImagenes.adapter = ProductImagesAdapter(prod.imagenesCompletas())

                    // Valoración real de la tienda (resenas_tiendas); si aún no tiene, no se muestra nada
                    firestore.collection("resenas_tiendas").whereEqualTo("uidVendedor", prod.uidVendedor).get()
                        .addOnSuccessListener { snap ->
                            if (_binding == null) return@addOnSuccessListener
                            val notas = snap.documents.mapNotNull { it.getDouble("calificacion") }
                            if (notas.isNotEmpty()) {
                                binding.tvVendedorRating.text = String.format(java.util.Locale.US, "⭐ %.1f (%d valoraciones)", notas.average(), notas.size)
                                binding.tvVendedorRating.visibility = View.VISIBLE
                            }
                        }

                    // Check if current user is the owner of this product to establish coherence
                    val isOwner = auth.currentUser?.uid == prod.uidVendedor

                    if (isOwner) {
                        // Apply self-purchase and self-contact visual and logical restrictions
                        binding.btnLlamar.isEnabled = false
                        binding.btnWhatsApp.isEnabled = false
                        binding.btnAgregarAlCarrito.isEnabled = false
                        binding.btnWhatsApp.text = "Tu Propio Producto"
                        binding.btnWhatsApp.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_text_hint))
                        binding.btnAgregarAlCarrito.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_text_hint))
                        
                        Toast.makeText(context, "Eres dueño de este producto. No puedes auto-comprarlo.", Toast.LENGTH_LONG).show()
                    } else {
                        binding.btnAgregarAlCarrito.setOnClickListener {
                            com.cruceelmilagro.app.data.cart.CartManager.addItem(prod)
                            Toast.makeText(context, "¡${prod.nombre} añadido al carrito! 🛒", Toast.LENGTH_SHORT).show()
                            updateCartBadge(animate = true)
                        }

                        // Spec 010: el teléfono del vendedor no es legible fuera de un pedido (antes aquí había un número de
                        // demostración). Se contacta por el chat de la tienda; el teléfono se comparte dentro del pedido.
                        binding.btnLlamar.visibility = View.GONE
                        binding.btnWhatsApp.text = "Escribir al vendedor"
                        binding.btnWhatsApp.setOnClickListener {
                            val me = auth.currentUser?.uid ?: return@setOnClickListener
                            val chatId = if (me < prod.uidVendedor) "${me}_${prod.uidVendedor}_store" else "${prod.uidVendedor}_${me}_store"
                            val bundle = Bundle().apply {
                                putString("chatId", chatId)
                                putString("peerUid", prod.uidVendedor)
                                putString("peerName", storeName)
                                putBoolean("isSeller", false)
                                putBoolean("isStoreChat", true)
                            }
                            findNavController().navigate(R.id.chatFragment, bundle)
                        }
                    }

                    // Setup click navigation to the Store Profile screen! (AliExpress style!)
                    binding.llVendedorPerfil.setOnClickListener {
                        val bundle = Bundle().apply {
                            putString("uidVendedor", prod.uidVendedor)
                            putString("nombreTienda", storeName)
                        }
                        findNavController().navigate(R.id.perfilTiendaFragment, bundle)
                    }
                }
            } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
                // Spec 023: las reglas niegan el producto de una tienda con la membresía vencida
                if (e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    Toast.makeText(context, "Este producto ya no está disponible.", Toast.LENGTH_LONG).show()
                    findNavController().navigateUp()
                } else {
                    Toast.makeText(context, "Error al cargar detalles: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error al cargar detalles: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                _binding?.swipeRefreshLayout?.isRefreshing = false
            }
        }
    }

    private fun loadProductReviews(idProducto: String) {
        if (idProducto.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val querySnapshot = firestore.collection("resenas_productos")
                    .whereEqualTo("idProducto", idProducto)
                    .get()
                    .await()

                val reviewsList = querySnapshot.toObjects(ResenaProducto::class.java)

                // Sort reviews by date descending
                val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                val sortedReviews = reviewsList.sortedWith(Comparator { r1, r2 ->
                    try {
                        val d1 = sdf.parse(r1.fecha) ?: Date(0)
                        val d2 = sdf.parse(r2.fecha) ?: Date(0)
                        d2.compareTo(d1) // descending order
                    } catch (e: Exception) {
                        0
                    }
                })

                if (sortedReviews.isEmpty()) {
                    binding.tvNoResenas.visibility = View.VISIBLE
                    binding.rvResenas.visibility = View.GONE
                } else {
                    binding.tvNoResenas.visibility = View.GONE
                    binding.rvResenas.visibility = View.VISIBLE
                    reviewsAdapter.submitList(sortedReviews)
                }
            } catch (e: Exception) {
                // handle error silently
            }
        }
    }

    private suspend fun checkIfUserPurchasedProduct(idProducto: String, nombreProducto: String): Boolean {
        val currentUser = auth.currentUser ?: return false
        try {
            val completedOrders = firestore.collection("pedidos")
                .whereEqualTo("uidComprador", currentUser.uid)
                .whereEqualTo("estado", "completado")
                .get()
                .await()

            for (doc in completedOrders.documents) {
                val items = doc.get("items") as? List<Map<String, Any>> ?: continue
                for (item in items) {
                    val itemProdId = item["idProducto"] as? String
                    val itemNombre = item["nombre"] as? String
                    if ((!itemProdId.isNullOrBlank() && itemProdId == idProducto) ||
                        (!itemNombre.isNullOrBlank() && itemNombre.equals(nombreProducto, ignoreCase = true))) {
                        return true
                    }
                }
            }
        } catch (e: Exception) {
            // silent fail
        }
        return false
    }

    private fun showLeaveReviewDialog(idProducto: String) {
        val currentUser = auth.currentUser ?: return

        val builder = AlertDialog.Builder(requireContext())
        val dialogBinding = DialogDejarResenaBinding.inflate(layoutInflater)
        builder.setView(dialogBinding.root)

        // Customize the title for products
        dialogBinding.tvTitle.text = "Calificar Producto"

        val dialog = builder.create()

        dialogBinding.btnCancel.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnSubmit.setOnClickListener {
            val stars = dialogBinding.ratingBar.rating.toDouble()
            val comment = dialogBinding.etComment.text.toString().trim()

            if (comment.isEmpty()) {
                Toast.makeText(context, "Por favor ingrese un comentario", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialogBinding.btnSubmit.isEnabled = false
            Toast.makeText(context, "Publicando comentario...", Toast.LENGTH_SHORT).show()

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val userDoc = firestore.collection("users").document(currentUser.uid).get().await()
                    val nombreUsuario = userDoc.getString("nombre") ?: "Vecino de Cruce"

                    val resenaRef = firestore.collection("resenas_productos").document()
                    val resena = ResenaProducto(
                        idResena = resenaRef.id,
                        idProducto = idProducto,
                        uidUsuario = currentUser.uid,
                        nombreUsuario = nombreUsuario,
                        calificacion = stars,
                        comentario = comment,
                        fecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())
                    )

                    resenaRef.set(resena).await()
                    Toast.makeText(context, "¡Opinión publicada con éxito!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    loadProductReviews(idProducto)
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al publicar: ${e.message}", Toast.LENGTH_LONG).show()
                    dialogBinding.btnSubmit.isEnabled = true
                }
            }
        }

        dialog.show()
    }

    private fun showEducationalDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("¡Hola Vecino! 🛍️")
            .setMessage("Solo los vecinos que han completado una compra de este producto pueden dejar su opinión.\n\n¡Anímate a comprarlo para poder comentar!")
            .setPositiveButton("Entendido") { dialog, _ -> dialog.dismiss() }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class ProductImagesAdapter(private val images: List<com.cruceelmilagro.app.data.imagenes.ImagenRemota>) : RecyclerView.Adapter<ProductImagesAdapter.ViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = com.cruceelmilagro.app.databinding.ItemTiendaBannerImageBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        if (images.isEmpty()) {
            holder.imageView.setImageDrawable(null)
            holder.imageView.setOnClickListener(null)
            return
        }
        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(holder.imageView, images[position])
        holder.imageView.setOnClickListener {
            showZoomableImages(holder.imageView.context, images, position)
        }
    }
    override fun getItemCount() = if (images.isEmpty()) 1 else images.size
    inner class ViewHolder(binding: com.cruceelmilagro.app.databinding.ItemTiendaBannerImageBinding) : RecyclerView.ViewHolder(binding.root) {
        val imageView = binding.ivBanner
    }
}

/** Visor de fotos a pantalla completa con zoom y deslizamiento entre imágenes. */
fun showZoomableImages(ctx: android.content.Context, images: List<Any>, start: Int) {
    val mp = android.view.ViewGroup.LayoutParams.MATCH_PARENT
    val dialog = android.app.Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    val container = android.widget.FrameLayout(ctx).apply {
        setBackgroundColor(ctx.cruceColor(R.color.negro))
    }
    val pager = androidx.viewpager2.widget.ViewPager2(ctx).apply {
        layoutParams = android.widget.FrameLayout.LayoutParams(mp, mp)
    }
    pager.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val iv = com.cruceelmilagro.app.utils.ZoomableImageView(parent.context).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(mp, mp)
            }
            return object : RecyclerView.ViewHolder(iv) {}
        }
        override fun getItemCount() = images.size
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val iv = holder.itemView as android.widget.ImageView
            when (val it = images[position]) {
                is com.cruceelmilagro.app.data.imagenes.ImagenRemota -> com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(iv, it)
                else -> com.cruceelmilagro.app.utils.ImageHelper.loadImage(iv, it.toString())
            }
        }
    }
    container.addView(pager)
    pager.setCurrentItem(start, false)

    val d = ctx.resources.displayMetrics.density
    val close = android.widget.ImageView(ctx).apply {
        setImageResource(com.cruceelmilagro.app.R.drawable.ic_close)
        setColorFilter(ctx.cruceColor(R.color.blanco))
        val s = (40 * d).toInt()
        layoutParams = android.widget.FrameLayout.LayoutParams(s, s).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.END
            setMargins(0, (36 * d).toInt(), (16 * d).toInt(), 0)
        }
        setOnClickListener { dialog.dismiss() }
    }
    container.addView(close)
    dialog.setContentView(container)
    dialog.show()
}

class ProductReviewsAdapter : RecyclerView.Adapter<ProductReviewsAdapter.ReviewViewHolder>() {
    private val items = mutableListOf<ResenaProducto>()

    fun submitList(newItems: List<ResenaProducto>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ReviewViewHolder {
        val binding = ItemResenaBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ReviewViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ReviewViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount() = items.size

    inner class ReviewViewHolder(private val binding: ItemResenaBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(resena: ResenaProducto) {
            binding.tvAuthorName.text = resena.nombreUsuario
            binding.tvReviewDate.text = resena.fecha
            binding.ratingBar.rating = resena.calificacion.toFloat()
            binding.tvReviewContent.text = resena.comentario
            
            // Hide store reply components since they are not used for simple product reviews
            binding.cvReply.visibility = View.GONE
            binding.btnReplyAction.visibility = View.GONE
        }
    }
}