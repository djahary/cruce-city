package com.cruceelmilagro.app.ui.tienda

import com.cruceelmilagro.app.data.membresia.leerVigentes

import com.cruceelmilagro.app.data.membresia.MembresiaRepository

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentTiendaBinding
import com.cruceelmilagro.app.ui.base.UiState
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class TiendaFragment : Fragment() {

    private var _binding: FragmentTiendaBinding? = null
    private val binding get() = _binding!!
    private val viewModel: TiendaViewModel by viewModels()
    private lateinit var adapter: TiendaAdapter

    // Estado para reconstruir la lista al combinar productos + anuncios in-feed.
    private var lastCargando = true
    private var lastError = false
    private var lastProducts: List<com.cruceelmilagro.app.data.model.Producto> = emptyList()
    private var lastBanners: List<com.cruceelmilagro.app.data.model.Promocion> = emptyList()
    private var lastCategory: String = "Todos"
    private val feedAds = mutableListOf<com.cruceelmilagro.app.data.model.Anuncio>()
    private val bannerAds = mutableListOf<com.cruceelmilagro.app.data.model.Promocion>()
    private var interstitialShown = false

    @Inject
    lateinit var firestore: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var membresia: com.cruceelmilagro.app.data.membresia.MembresiaRepository

    @Inject
    lateinit var notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentTiendaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        setupRecyclerView()
        setupObservers()
        loadAds()

        binding.swipeRefreshLayout.setOnRefreshListener {
            viewModel.refreshData()
        }

        binding.fabCart.setOnClickListener {
            findNavController().navigate(R.id.carritoFragment)
        }

        // Botón de mensajes de pedidos → bandeja de chats.
        binding.fabOrders.setOnClickListener {
            findNavController().navigate(R.id.chatListFragment)
        }
    }

    override fun onResume() {
        super.onResume()
        updateCartBadge()
    }

    private fun updateCartBadge() {
        val count = com.cruceelmilagro.app.data.cart.CartManager.getItemCount()
        if (count > 0) {
            binding.tvCartBadge.text = count.toString()
            binding.tvCartBadge.visibility = View.VISIBLE
        } else {
            binding.tvCartBadge.visibility = View.GONE
        }
    }

    private fun setupRecyclerView() {
        adapter = TiendaAdapter(
            onVenderClick = { checkSellerAccess() },
            onSearch = { query -> viewModel.searchProducts(query) },
            onCategorySelect = { cat -> viewModel.setCategory(cat) },
            onProductClick = { product ->
                val bundle = Bundle().apply { putString("idProducto", product.idProducto) }
                findNavController().navigate(R.id.productoDetalleFragment, bundle)
            },
            onBannerClick = { promo ->
                if (promo.tipo == BannerAdapter.CTA_TIPO) {
                    // Banner CTA por defecto: lleva a crear tienda o a promocionar.
                    goToPublishOrRequestStore()
                } else if (promo.tipo == "tienda" && promo.targetId.isNotBlank()) {
                    val bundle = Bundle().apply {
                        putString("uidVendedor", promo.targetId)
                        putString("nombreTienda", promo.targetNombre.ifBlank { "Tienda Destacada" })
                    }
                    findNavController().navigate(R.id.perfilTiendaFragment, bundle)
                } else if (promo.tipo == "producto" && promo.targetId.isNotBlank()) {
                    val bundle = Bundle().apply { putString("idProducto", promo.targetId) }
                    findNavController().navigate(R.id.productoDetalleFragment, bundle)
                } else if (promo.tipo == "url" && promo.targetId.isNotBlank()) {
                    try {
                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(promo.targetId)))
                    } catch (e: Exception) {
                        Toast.makeText(context, "No se pudo abrir el enlace", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onLikeToggle = { producto, isLiked ->
                // Sync like count to Firestore atomically — set+merge works even if field doesn't exist yet
                if (producto.idProducto.isNotBlank()) {
                    val delta = if (isLiked) FieldValue.increment(1) else FieldValue.increment(-1)
                    firestore.collection("productos")
                        .document(producto.idProducto)
                        .set(mapOf("likes" to delta), com.google.firebase.firestore.SetOptions.merge())
                        .addOnFailureListener { /* silent — offline */ }
                    
                    val currentUid = auth.currentUser?.uid
                    if (isLiked && producto.uidVendedor.isNotBlank() && producto.uidVendedor != currentUid) {
                        val likerName = auth.currentUser?.displayName ?: "Un vecino"
                        notificationsRepository.sendNotification(
                            peerUid = producto.uidVendedor,
                            titulo = "¡Le interesó tu producto! ⭐",
                            descripcion = "A $likerName le gustó tu producto: \"${producto.nombre}\".",
                            tipo = "tienda"
                        )
                    }
                }
            },
            onAdClick = { ad -> routeAd(ad) },
            onReintentar = { viewModel.refreshData() }
        )
        
        val layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        binding.rvTienda.layoutManager = layoutManager
        binding.rvTienda.adapter = adapter

        // Paginación (spec 021): al acercarse al final se trae la siguiente página de productos
        binding.rvTienda.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val ultimos = layoutManager.findLastVisibleItemPositions(null)
                val ultimo = ultimos.maxOrNull() ?: return
                if (ultimo >= layoutManager.itemCount - 6) viewModel.cargarMas()
            }
        })

        // Búsqueda que viene del Inicio: se aplica una sola vez
        arguments?.getString("busqueda")?.takeIf { it.isNotBlank() }?.let {
            adapter.initialQuery = it
            arguments?.remove("busqueda")
        }
    }

    /**
     * Banner CTA "Publica tus productos": si el usuario ya tiene tienda (esVendedor),
     * lo lleva al panel de vendedor en la pestaña de promociones/productos; si no,
     * lo manda a la encuesta de solicitud de tienda.
     */
    private fun goToPublishOrRequestStore() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            Toast.makeText(context, "Inicia sesión para publicar tu negocio", Toast.LENGTH_SHORT).show()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val doc = firestore.collection("users").document(currentUser.uid).get().await()
                val esVendedor = doc.getBoolean("esVendedor") ?: false
                if (esVendedor) {
                    // Panel de vendedor → pestaña "Mis Productos" (donde está "Comprar espacio publicitario").
                    findNavController().navigate(R.id.vendedorPanelFragment, Bundle().apply {
                        putInt("initialTab", 1)
                    })
                } else {
                    findNavController().navigate(R.id.solicitudVendedorFragment)
                }
            } catch (e: Exception) {
                findNavController().navigate(R.id.solicitudVendedorFragment)
            }
        }
    }

    private fun checkSellerAccess() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            Toast.makeText(context, "Por favor, inicie sesión para vender", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(context, "Verificando acceso de vendedor...", Toast.LENGTH_SHORT).show()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Fetch the user document from the 'users' collection in Firestore
                val doc = firestore.collection("users").document(currentUser.uid).get().await()
                val esVendedor = doc.getBoolean("esVendedor") ?: false
                
                if (esVendedor) {
                    // Access approved by administrator! Navigate directly to the Seller Dashboard.
                    findNavController().navigate(R.id.vendedorPanelFragment)
                } else {
                    // Not approved yet. Redirect to questionnaire or pending request review screen.
                    findNavController().navigate(R.id.solicitudVendedorFragment)
                }
            } catch (e: Exception) {
                // Graceful fallback to request fragment on error (e.g. offline)
                findNavController().navigate(R.id.solicitudVendedorFragment)
            }
        }
    }

    private fun setupObservers() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.tiendaState.collect { state ->
                if (state is UiState.Loading) {
                    lastCargando = true
                    rebuildItems()
                } else if (state is UiState.Success) {
                    lastCargando = false
                    lastError = state.data.error
                    lastProducts = state.data.products
                    lastBanners = state.data.banners
                    lastCategory = state.data.selectedCategory
                    rebuildItems()
                    binding.swipeRefreshLayout.isRefreshing = false
                } else if (state is UiState.Error) {
                    binding.swipeRefreshLayout.isRefreshing = false
                }
            }
        }
    }

    /** Arma la lista combinando productos, banners y anuncios in-feed. */
    private fun rebuildItems() {
        if (_binding == null) return
        val items = mutableListOf<TiendaItem>()
        items.add(TiendaItem.Header)
        items.add(TiendaItem.Categories(lastCategory))

        // Carrusel superior con TODOS los banners (promociones + anuncios banner)
        // + banner CTA por defecto para invitar a publicar productos/negocios.
        val ctaBanner = com.cruceelmilagro.app.data.model.Promocion(
            idPromocion = "cta_publicar",
            tipo = com.cruceelmilagro.app.ui.tienda.BannerAdapter.CTA_TIPO
        )
        val allBanners = lastBanners + bannerAds + ctaBanner
        items.add(TiendaItem.Banners(allBanners))

        // Esqueleto mientras carga, vacío o error amables si no hay productos
        if (lastCargando) {
            items.add(TiendaItem.Skeleton)
            adapter.submitList(items)
            return
        }
        if (lastProducts.isEmpty()) {
            items.add(TiendaItem.Estado(error = lastError))
            adapter.submitList(items)
            return
        }

        var adIndex = 0
        lastProducts.forEachIndexed { index, product ->
            items.add(TiendaItem.Product(product))
            // Inyectar un anuncio in-feed cada 6 productos.
            if ((index + 1) % 6 == 0 && adIndex < feedAds.size) {
                items.add(TiendaItem.AdProduct(feedAds[adIndex])); adIndex++
            }
        }
        // Si hay pocos productos pero sí anuncios, mostrar al menos uno.
        if (adIndex == 0 && feedAds.isNotEmpty()) {
            items.add(TiendaItem.AdProduct(feedAds[0]))
        }
        adapter.submitList(items)
    }

    /** Carga los anuncios publicados (in-feed e interstitial) desde Firestore. */
    private fun loadAds() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Spec 023: los anuncios de un vendedor vencido se ocultan (mismo filtro de vigencia)
                val snap = membresia.leerVigentes(firestore) { limite ->
                    val q = firestore.collection("publicidad").whereEqualTo("activo", true)
                    if (limite != null) q.whereGreaterThan("vendedorVenceEl", limite) else q
                }
                val now = System.currentTimeMillis()
                val rawAds = snap.documents.mapNotNull { d ->
                    try {
                        d.toObject(com.cruceelmilagro.app.data.model.Anuncio::class.java)?.copy(id = d.id)
                    } catch (e: Exception) { null }
                }.filter { it.fechaExpiracion == 0L || it.fechaExpiracion > now } // ocultar expirados

                // Recuperación: si un anuncio "a mi tienda" no trae uidVendedor (no copiado
                // al publicar), lo recuperamos desde la solicitud del propio usuario.
                val uidById = HashMap<String, String>()
                val uidByImagen = HashMap<String, String>()
                val myUid = auth.currentUser?.uid
                if (myUid != null && rawAds.any { it.rutaTipo == "tienda" && it.uidVendedor.isBlank() }) {
                    try {
                        val sols = firestore.collection("solicitudes_publicidad")
                            .whereEqualTo("uidVendedor", myUid).get().await()
                        for (s in sols.documents) {
                            uidById[s.id] = myUid
                            s.getString("imagen")?.let { if (it.isNotBlank()) uidByImagen[it] = myUid }
                        }
                    } catch (_: Exception) { /* sin permisos: se ignora */ }
                }
                val ads = rawAds.map { ad ->
                    if (ad.rutaTipo == "tienda" && ad.uidVendedor.isBlank()) {
                        val recovered = uidById[ad.id] ?: uidByImagen[ad.imagen] ?: ""
                        if (recovered.isNotBlank()) ad.copy(uidVendedor = recovered) else ad
                    } else ad
                }
                feedAds.clear()
                feedAds.addAll(ads.filter { it.tipo == "feed" }.sortedByDescending { it.prioridad })

                // Anuncios tipo banner → se suman al carrusel superior.
                bannerAds.clear()
                bannerAds.addAll(
                    ads.filter { it.tipo == "banner" }.sortedByDescending { it.prioridad }.map { ad ->
                        com.cruceelmilagro.app.data.model.Promocion(
                            idPromocion = ad.id,
                            imagen = ad.imagen,
                            imagenesVersion = ad.imagenesVersion,
                            numImagenes = ad.numImagenes,
                            coleccion = "publicidad",
                            tipo = when (ad.rutaTipo) {
                                "tienda" -> "tienda"; "producto" -> "producto"; "url" -> "url"; else -> "ninguno"
                            },
                            targetId = if (ad.rutaTipo == "tienda") ad.rutaValor.ifBlank { ad.uidVendedor } else ad.rutaValor,
                            targetNombre = ad.nombreTienda,
                            activa = true,
                            prioridad = ad.prioridad.toInt()
                        )
                    }
                )
                rebuildItems()

                if (!interstitialShown) {
                    val inters = ads.filter { it.tipo == "interstitial" }
                        .sortedByDescending { it.prioridad }
                    if (inters.isNotEmpty()) {
                        interstitialShown = true
                        // Rotación: muestra uno diferente cada vez que se entra a la tienda.
                        val prefs = requireContext().getSharedPreferences("tienda_ads", android.content.Context.MODE_PRIVATE)
                        val idx = prefs.getInt("interstitial_idx", 0) % inters.size
                        prefs.edit().putInt("interstitial_idx", idx + 1).apply()
                        showInterstitial(inters[idx])
                    }
                }
            } catch (e: Exception) {
                // Silencioso: si falla, la tienda funciona sin anuncios.
            }
        }
    }

    /**
     * Cartel a pantalla completa: overlay DENTRO del fragment (no tapa la barra
     * inferior, que vive en la Activity), con fondo oscuro y animación.
     */
    private fun showInterstitial(ad: com.cruceelmilagro.app.data.model.Anuncio) {
        if (!isAdded || !ad.tieneImagen() || _binding == null) return
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val parent = binding.root as android.view.ViewGroup

        // Capa oscura que cubre SOLO el área de la tienda.
        val overlay = android.widget.FrameLayout(ctx).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(ctx.cruceColor(R.color.cruce_scrim))
            isClickable = true
            isFocusable = true
        }

        val card = androidx.cardview.widget.CardView(ctx).apply {
            radius = 22 * d
            cardElevation = 16 * d
            setCardBackgroundColor(ctx.cruceColor(R.color.cruce_surface))
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = android.view.Gravity.CENTER
                setMargins((24 * d).toInt(), 0, (24 * d).toInt(), 0)
            }
        }
        val inner = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL }
        val img = android.widget.ImageView(ctx).apply {
            adjustViewBounds = true
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            maxHeight = (resources.displayMetrics.heightPixels * 0.6).toInt()
            setOnClickListener { routeAd(ad); parent.removeView(overlay) }
        }
        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(img, ad.imagenCompleta(), ad.imagen)
        inner.addView(img, android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        if (ad.titulo.isNotBlank()) {
            inner.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = ad.titulo
                setTextColor(ctx.cruceColor(R.color.cruce_text_primary))
                textSize = 15f
                nunito(true)
                gravity = android.view.Gravity.CENTER
                setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
            }, android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        card.addView(inner)
        overlay.addView(card)

        val close = android.widget.ImageView(ctx).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(ctx.cruceColor(R.color.blanco))
            val s = (40 * d).toInt()
            layoutParams = android.widget.FrameLayout.LayoutParams(s, s).apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.END
                setMargins(0, (44 * d).toInt(), (20 * d).toInt(), 0)
            }
            setOnClickListener { parent.removeView(overlay) }
        }
        overlay.addView(close)

        parent.addView(overlay)

        card.scaleX = 0.85f; card.scaleY = 0.85f; card.alpha = 0f
        card.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(300)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.0f))
            .start()
    }

    /** Lleva al destino configurado del anuncio. */
    private fun routeAd(ad: com.cruceelmilagro.app.data.model.Anuncio) {
        try {
            when (ad.rutaTipo) {
                "tienda" -> {
                    // Destino = la tienda del anunciante. Si rutaValor viene vacío,
                    // usamos el uid del vendedor dueño del anuncio.
                    val uidTienda = ad.rutaValor.ifBlank { ad.uidVendedor }
                    if (uidTienda.isBlank()) return
                    findNavController().navigate(R.id.perfilTiendaFragment, Bundle().apply {
                        putString("uidVendedor", uidTienda)
                        putString("nombreTienda", ad.nombreTienda.ifBlank { ad.titulo.ifBlank { "Tienda" } })
                    })
                }
                "producto" -> findNavController().navigate(R.id.productoDetalleFragment, Bundle().apply {
                    putString("idProducto", ad.rutaValor)
                })
                "url" -> if (ad.rutaValor.isNotBlank()) {
                    try {
                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(ad.rutaValor)))
                    } catch (e: Exception) {
                        Toast.makeText(context, "No se pudo abrir el enlace", Toast.LENGTH_SHORT).show()
                    }
                }
                else -> { /* ninguno */ }
            }
        } catch (e: Exception) {
            // Destino inválido: no hacemos nada.
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}