package com.cruceelmilagro.app.ui.tienda

import com.cruceelmilagro.app.data.membresia.leerVigentes

import com.cruceelmilagro.app.data.membresia.configLista

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import android.widget.ImageView
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.databinding.FragmentPerfilTiendaBinding
import com.cruceelmilagro.app.databinding.ItemProductoTiendaBinding
import com.cruceelmilagro.app.databinding.ItemGaleriaBinding
import com.cruceelmilagro.app.databinding.ItemResenaBinding
import com.cruceelmilagro.app.databinding.DialogDejarResenaBinding
import com.cruceelmilagro.app.databinding.DialogResponderResenaBinding
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

// Review data class for Firestore ratings
@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class Resena(
    var idResena: String = "",
    val uidVendedor: String = "",
    val uidUsuario: String = "",
    val nombreUsuario: String = "",
    val calificacion: Double = 5.0,
    val comentario: String = "",
    val fecha: String = "",
    val respuestaVendedor: String? = null
)

@AndroidEntryPoint
class PerfilTiendaFragment : Fragment() {

    private var _binding: FragmentPerfilTiendaBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var firestore: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var membresia: com.cruceelmilagro.app.data.membresia.MembresiaRepository

    private lateinit var productsAdapter: SimpleProductsAdapter
    private lateinit var galleryAdapter: GalleryAdapter
    private lateinit var reviewsAdapter: ReviewsAdapter

    private var currentUidVendedor: String = ""
    private var isOwnerOfStore: Boolean = false
    private var isPreviewMode: Boolean = false
    private var currentAvatarUrl: String? = null
    private var currentCoverUrl: String? = null
    private var currentMapUrl: String? = null
    private var currentStatus: String = "ABIERTO"
    private var currentHorarioSemana: String = ""
    private var currentHorarioSabado: String = ""
    private var currentHorarioDomingo: String = ""

    // Image upload contract launchers for cover, avatar and gallery
    private val selectAvatarLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { uploadPhoto(it, isAvatar = true) }
    }

    private val selectCoverLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { uploadPhoto(it, isAvatar = false) }
    }

    private val selectGalleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { addPhotoToGallery(it) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPerfilTiendaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        currentUidVendedor = arguments?.getString("uidVendedor") ?: ""
        val nombreTienda = arguments?.getString("nombreTienda") ?: "Tienda Local"

        val currentUser = auth.currentUser
        isOwnerOfStore = currentUser != null && currentUser.uid == currentUidVendedor

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }
        binding.toolbar.title = nombreTienda
        binding.tvStoreName.text = nombreTienda
        binding.tvStoreInitial.text = nombreTienda.firstOrNull()?.toString()?.uppercase() ?: "T"

        setupRecyclerViews()
        setupTabs()
        loadStoreDetailsAndProducts()
        loadStoreReviews()

        binding.swipeRefreshLayout.setOnRefreshListener {
            loadStoreDetailsAndProducts()
            loadStoreReviews()
        }

        // Configure owner edit shortcuts and Customer View toggle
        if (isOwnerOfStore) {
            binding.btnVistaCliente.visibility = View.VISIBLE
            setEditControlsVisibility(true)

            binding.btnVistaCliente.setOnClickListener {
                isPreviewMode = !isPreviewMode
                if (isPreviewMode) {
                    binding.btnVistaCliente.text = "Vista Propietario"
                    setEditControlsVisibility(false)
                    Toast.makeText(context, "Visualizando como Cliente", Toast.LENGTH_SHORT).show()
                } else {
                    binding.btnVistaCliente.text = "Vista Cliente"
                    setEditControlsVisibility(true)
                    Toast.makeText(context, "Modo Edición Activado", Toast.LENGTH_SHORT).show()
                }
            }

            // Bind pickers
            binding.btnEditCover.setOnClickListener { selectCoverLauncher.launch("image/*") }
            binding.btnEditAvatar.setOnClickListener { selectAvatarLauncher.launch("image/*") }
            binding.btnAddPhotoToGallery.setOnClickListener { selectGalleryLauncher.launch("image/*") }

            // Bind inline edit dialog triggers
            binding.btnEditStoreName.setOnClickListener {
                showEditFieldDialog(
                    title = "Editar Nombre del Negocio",
                    fieldName = "nombreNegocio",
                    currentValue = binding.tvStoreName.text.toString(),
                    onSaved = { loadStoreDetailsAndProducts() }
                )
            }

            binding.btnEditAddress.setOnClickListener {
                showEditAddressAndMapDialog()
            }

            binding.btnEditHours.setOnClickListener {
                showEditHoursPanelDialog()
            }

            binding.btnEditHoursPanel.setOnClickListener {
                showEditHoursPanelDialog()
            }

            binding.btnEditDescription.setOnClickListener {
                showEditFieldDialog(
                    title = "Editar Descripción / Acerca de nosotros",
                    fieldName = "descripcionNegocio",
                    currentValue = binding.tvStoreDescription.text.toString(),
                    onSaved = { loadStoreDetailsAndProducts() }
                )
            }
            
            // In Owner view, they don't buy from themselves
            binding.btnDejarResena.visibility = View.GONE
        } else {
            binding.btnVistaCliente.visibility = View.GONE
            setEditControlsVisibility(false)
            binding.btnDejarResena.visibility = View.VISIBLE
            binding.btnDejarResena.setOnClickListener { showLeaveReviewDialog() }
        }

        // Fullscreen preview and avatar upload logic
        binding.ivCoverPhoto.setOnClickListener {
            showFullscreenImage(currentCoverUrl)
        }

        binding.ivStoreAvatar.setOnClickListener {
            if (isOwnerOfStore && !isPreviewMode && currentAvatarUrl.isNullOrBlank()) {
                selectAvatarLauncher.launch("image/*")
            } else {
                showFullscreenImage(currentAvatarUrl)
            }
        }

        binding.flAvatarContainer.setOnClickListener {
            if (isOwnerOfStore && !isPreviewMode && currentAvatarUrl.isNullOrBlank()) {
                selectAvatarLauncher.launch("image/*")
            } else {
                showFullscreenImage(currentAvatarUrl)
            }
        }

        // Click listeners for Map, Status and Hours Panel
        binding.btnOpenMaps.setOnClickListener {
            val url = currentMapUrl
            if (!url.isNullOrBlank()) {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(context, "No se pudo abrir la ubicación en Google Maps", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.tvStoreHours.setOnClickListener {
            binding.cvStoreHoursPanel.parent?.parent?.let { scrollView ->
                if (scrollView is androidx.core.widget.NestedScrollView) {
                    scrollView.smoothScrollTo(0, binding.cvStoreHoursPanel.top)
                }
            }
        }

        binding.llStoreStatus.setOnClickListener {
            if (isOwnerOfStore && !isPreviewMode) {
                if (currentStatus == "SUSPENDIDO") {
                    Toast.makeText(context, "Tu tienda está suspendida por infringir las Normas Comunitarias. Comunícate con soporte.", Toast.LENGTH_LONG).show()
                } else {
                    val nextStatus = if (currentStatus == "ABIERTO") "CERRADO" else "ABIERTO"
                    val uid = auth.currentUser?.uid ?: return@setOnClickListener
                    viewLifecycleOwner.lifecycleScope.launch {
                        try {
                            firestore.collection("users").document(uid).update("estadoNegocio", nextStatus).await()
                            Toast.makeText(context, "Estado de la tienda cambiado a $nextStatus", Toast.LENGTH_SHORT).show()
                            loadStoreDetailsAndProducts()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Error al actualizar estado: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun setEditControlsVisibility(visible: Boolean) {
        val vis = if (visible) View.VISIBLE else View.GONE
        binding.btnEditCover.visibility = vis
        binding.btnEditAvatar.visibility = vis
        binding.btnEditStoreName.visibility = vis
        binding.btnEditAddress.visibility = vis
        binding.btnEditHours.visibility = vis
        binding.btnEditHoursPanel.visibility = vis
        binding.btnEditDescription.visibility = vis
        
        val isGalleryTab = binding.tabLayout.selectedTabPosition == 1
        binding.btnAddPhotoToGallery.visibility = if (visible && isGalleryTab) View.VISIBLE else View.GONE
    }

    private fun setupTabs() {
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                when (tab?.position) {
                    0 -> {
                        binding.llProductosContainer.visibility = View.VISIBLE
                        binding.llGaleriaContainer.visibility = View.GONE
                        binding.llResenasContainer.visibility = View.GONE
                    }
                    1 -> {
                        binding.llProductosContainer.visibility = View.GONE
                        binding.llGaleriaContainer.visibility = View.VISIBLE
                        binding.llResenasContainer.visibility = View.GONE
                        binding.btnAddPhotoToGallery.visibility = if (isOwnerOfStore && !isPreviewMode) View.VISIBLE else View.GONE
                    }
                    2 -> {
                        binding.llProductosContainer.visibility = View.GONE
                        binding.llGaleriaContainer.visibility = View.GONE
                        binding.llResenasContainer.visibility = View.VISIBLE
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun setupRecyclerViews() {
        // 1. Products list
        productsAdapter = SimpleProductsAdapter { product ->
            val bundle = Bundle().apply { putString("idProducto", product.idProducto) }
            findNavController().navigate(R.id.productoDetalleFragment, bundle)
        }
        binding.rvProductos.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvProductos.adapter = productsAdapter

        // 2. Gallery list
        galleryAdapter = GalleryAdapter()
        binding.rvGaleria.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.rvGaleria.adapter = galleryAdapter

        // 3. Reviews list
        reviewsAdapter = ReviewsAdapter(isOwnerOfStore) { resena ->
            showReplyReviewDialog(resena)
        }
        binding.rvResenas.layoutManager = LinearLayoutManager(requireContext())
        binding.rvResenas.adapter = reviewsAdapter
    }

    private fun loadStoreDetailsAndProducts() {
        if (currentUidVendedor.isBlank()) {
            binding.swipeRefreshLayout.isRefreshing = false
            return
        }

        binding.pbLoading.visibility = View.VISIBLE
        binding.llProductsEmpty.visibility = View.GONE

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // 1. Fetch Store Profile info from the 'users' collection
                val userDoc = firestore.collection("users").document(currentUidVendedor).get().await()
                if (userDoc.exists()) {
                    val storeName = userDoc.getString("nombreNegocio") 
                        ?: userDoc.getString("nombre") 
                        ?: "Tienda Local"
                    
                    binding.toolbar.title = storeName
                    binding.tvStoreName.text = storeName
                    binding.tvStoreInitial.text = storeName.firstOrNull()?.toString()?.uppercase() ?: "T"

                    val address = userDoc.getString("direccionNegocio") 
                        ?: userDoc.getString("direccion") 
                        ?: "Sin dirección"
                    binding.tvStoreAddress.text = address

                    val mapUrl = userDoc.getString("mapUrlNegocio")
                        ?: userDoc.getString("mapUrl")
                    currentMapUrl = mapUrl
                    binding.btnOpenMaps.visibility = if (!mapUrl.isNullOrBlank()) View.VISIBLE else View.GONE

                    val status = userDoc.getString("estadoNegocio")
                        ?: userDoc.getString("estado")
                        ?: "ABIERTO"
                    currentStatus = status

                    // Render status badge
                    when (status) {
                        "ABIERTO" -> {
                            binding.vStatusIndicator.backgroundTintList = ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_success))
                            binding.tvStoreStatus.text = "Abierto"
                            binding.tvStoreStatus.setTextColor(requireContext().cruceColor(R.color.cruce_success))
                        }
                        "CERRADO" -> {
                            binding.vStatusIndicator.backgroundTintList = ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_warning))
                            binding.tvStoreStatus.text = "Cerrado"
                            binding.tvStoreStatus.setTextColor(requireContext().cruceColor(R.color.cruce_warning))
                        }
                        "SUSPENDIDO" -> {
                            binding.vStatusIndicator.backgroundTintList = ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_error))
                            binding.tvStoreStatus.text = "Suspendido por Moderación"
                            binding.tvStoreStatus.setTextColor(requireContext().cruceColor(R.color.cruce_error))
                        }
                    }

                    // Handle suspension state displays
                    if (status == "SUSPENDIDO") {
                        if (isOwnerOfStore && !isPreviewMode) {
                            binding.llSuspensionOwnerBanner.visibility = View.VISIBLE
                            binding.flSuspensionOverlay.visibility = View.GONE
                        } else {
                            binding.llSuspensionOwnerBanner.visibility = View.GONE
                            binding.flSuspensionOverlay.visibility = View.VISIBLE
                        }
                    } else {
                        binding.llSuspensionOwnerBanner.visibility = View.GONE
                        binding.flSuspensionOverlay.visibility = View.GONE
                    }

                    // Spec 023: membresía vencida → los vecinos ven la tienda deshabilitada (el dueño sigue viéndola)
                    val venceTiendaMs = userDoc.getTimestamp("venceTienda")?.toDate()?.time ?: 0L
                    val membresiaVencida = !com.cruceelmilagro.app.data.membresia.MembresiaLogica.vigente(
                        membresia.configLista(firestore), venceTiendaMs, System.currentTimeMillis()
                    )
                    binding.flMembresiaOverlay.visibility =
                        if (membresiaVencida && !(isOwnerOfStore && !isPreviewMode)) View.VISIBLE else View.GONE

                    // Si la tienda no ha indicado su horario no se inventa uno
                    val hSemana = userDoc.getString("horarioSemana")?.takeIf { it.isNotBlank() } ?: "No indicado"
                    val hSabado = userDoc.getString("horarioSabado")?.takeIf { it.isNotBlank() } ?: "No indicado"
                    val hDomingo = userDoc.getString("horarioDomingo")?.takeIf { it.isNotBlank() } ?: "No indicado"

                    currentHorarioSemana = hSemana
                    currentHorarioSabado = hSabado
                    currentHorarioDomingo = hDomingo

                    binding.tvHoursWeekdays.text = hSemana
                    binding.tvHoursSaturdays.text = hSabado
                    binding.tvHoursSundays.text = hDomingo

                    if (hDomingo.equals("Cerrado", ignoreCase = true)) {
                        binding.tvHoursSundays.setTextColor(requireContext().cruceColor(R.color.cruce_error))
                    } else {
                        binding.tvHoursSundays.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
                    }

                    binding.tvStoreHours.text = "⏰ $hSemana"

                    val desc = userDoc.getString("descripcionNegocio") 
                        ?: userDoc.getString("descripcion")
                        ?: "Esta tienda aún no tiene descripción."
                    binding.tvStoreDescription.text = desc

                    // Render Cover Picture
                    val coverUrl = userDoc.getString("fotoCover")
                    currentCoverUrl = coverUrl
                    if (!coverUrl.isNullOrBlank()) {
                        com.cruceelmilagro.app.utils.ImageHelper.loadImage(binding.ivCoverPhoto, coverUrl)
                    } else {
                        binding.ivCoverPhoto.setImageResource(0)
                        binding.ivCoverPhoto.setBackgroundColor(requireContext().cruceColor(R.color.cruce_surface))
                    }

                    // Render Avatar Picture
                    val avatarUrl = userDoc.getString("fotoAvatar")
                    currentAvatarUrl = avatarUrl
                    if (!avatarUrl.isNullOrBlank()) {
                        binding.tvStoreInitial.visibility = View.GONE
                        binding.ivStoreAvatar.visibility = View.VISIBLE
                        binding.ivStoreAvatar.imageTintList = null
                        binding.ivStoreAvatar.clearColorFilter()
                        com.cruceelmilagro.app.utils.ImageHelper.loadImage(binding.ivStoreAvatar, avatarUrl)
                    } else {
                        binding.tvStoreInitial.visibility = View.VISIBLE
                        binding.ivStoreAvatar.visibility = View.GONE
                        binding.ivStoreAvatar.imageTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_text_hint))
                    }
                }

                // 2. Fetch all products belonging to this seller (and filter availability only for customers)
                var baseQuery = firestore.collection("productos")
                    .whereEqualTo("uidVendedor", currentUidVendedor)
                if (!(isOwnerOfStore && !isPreviewMode)) {
                    baseQuery = baseQuery.whereEqualTo("disponible", true)
                }
                // Spec 023: a los vecinos solo se les listan productos de una tienda vigente (filtro + margen de reloj)
                val prodsSnap = if (isOwnerOfStore && !isPreviewMode) baseQuery.get().await()
                else membresia.leerVigentes(firestore) { limite ->
                    if (limite != null) baseQuery.whereGreaterThan("vendedorVenceEl", limite) else baseQuery
                }

                val products = prodsSnap.documents.mapNotNull { Producto.fromDocument(it) }   // `fromDocument`: lee la versión y el número de fotos (van con @Exclude)
                binding.pbLoading.visibility = View.GONE

                if (products.isEmpty()) {
                    binding.llProductsEmpty.visibility = View.VISIBLE
                    binding.tvCountProducts.text = "0 artículos"
                    productsAdapter.submitList(emptyList())
                } else {
                    binding.llProductsEmpty.visibility = View.GONE
                    binding.tvCountProducts.text = "${products.size} artículos"
                    productsAdapter.submitList(products)
                }

                // 3. Populate Gallery: Extract all product images + uploaded gallery photos
                val galleryPhotos = mutableListOf<Any>()   // String (galería de la tienda) o ImagenRemota (miniatura de un producto)
                if (userDoc.exists()) {
                    val userGallery = userDoc.get("galeria") as? List<String>
                    if (userGallery != null) {
                        galleryPhotos.addAll(userGallery)
                    }
                }

                products.forEach { prod ->
                    prod.imagenMini()?.let { galleryPhotos.add(it) }
                }
                
                galleryAdapter.submitList(galleryPhotos.distinct())

            } catch (e: Exception) {
                binding.pbLoading.visibility = View.GONE
                Toast.makeText(context, "Error al cargar la tienda: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.swipeRefreshLayout.isRefreshing = false
            }
        }
    }

    private fun loadStoreReviews() {
        if (currentUidVendedor.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val snap = firestore.collection("resenas_tiendas")
                    .whereEqualTo("uidVendedor", currentUidVendedor)
                    .get()
                    .await()

                val reviews = snap.toObjects(Resena::class.java)

                if (reviews.isEmpty()) {
                    binding.llResenasEmpty.visibility = View.VISIBLE
                    // Sin valoraciones no se inventa una nota de 5.0
                    binding.tvRatingAverage.text = "–"
                    binding.ratingBarAverage.rating = 0f
                    binding.tvStoreRating.text = "Sin valoraciones"
                    binding.tvTotalReviewsLabel.text = "Sin valoraciones aún"
                    reviewsAdapter.submitList(emptyList())
                } else {
                    binding.llResenasEmpty.visibility = View.GONE
                    
                    val total = reviews.sumOf { it.calificacion }
                    val average = total / reviews.size
                    
                    binding.tvRatingAverage.text = String.format(Locale.US, "%.1f", average)
                    binding.ratingBarAverage.rating = average.toFloat()
                    binding.tvTotalReviewsLabel.text = "Basado en ${reviews.size} opiniones de vecinos"
                    binding.tvStoreRating.text = String.format(Locale.US, "⭐ %.1f (%d valoraciones)", average, reviews.size)
                    
                    reviewsAdapter.submitList(reviews.sortedByDescending { it.fecha })
                }
            } catch (e: Exception) {
                // Fail silently
            }
        }
    }

    private fun showEditFieldDialog(title: String, fieldName: String, currentValue: String, onSaved: () -> Unit) {
        val context = requireContext()
        val builder = AlertDialog.Builder(context)
        builder.setTitle(title)

        val inputLayout = TextInputLayout(context).apply {
            setPadding(40, 20, 40, 10)
        }
        val input = TextInputEditText(context).apply {
            nunito()
            setText(currentValue)
        }
        inputLayout.addView(input)
        builder.setView(inputLayout)

        builder.setPositiveButton("Guardar") { dialog, _ ->
            val newValue = input.text.toString().trim()
            if (newValue.isEmpty()) {
                Toast.makeText(context, "El valor no puede quedar vacío", Toast.LENGTH_SHORT).show()
                return@setPositiveButton
            }
            saveProfileField(fieldName, newValue, onSaved)
            dialog.dismiss()
        }
        builder.setNegativeButton("Cancelar") { dialog, _ -> dialog.dismiss() }
        builder.show()
    }

    private fun showEditAddressAndMapDialog() {
        val context = requireContext()
        val builder = AlertDialog.Builder(context)
        builder.setTitle("Editar Dirección y Ubicación")

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
        }

        val addressLayout = TextInputLayout(context).apply {
            hint = "Dirección física (Texto)"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 24
            }
        }
        val addressInput = TextInputEditText(context).apply {
            nunito()
            setText(binding.tvStoreAddress.text.toString())
        }
        addressLayout.addView(addressInput)
        container.addView(addressLayout)

        val mapUrlLayout = TextInputLayout(context).apply {
            hint = "Enlace de Google Maps (URL)"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val mapUrlInput = TextInputEditText(context).apply {
            nunito()
            setText(currentMapUrl ?: "")
        }
        mapUrlLayout.addView(mapUrlInput)
        container.addView(mapUrlLayout)

        builder.setView(container)

        builder.setPositiveButton("Guardar") { dialog, _ ->
            val newAddress = addressInput.text.toString().trim()
            val newMapUrl = mapUrlInput.text.toString().trim()

            if (newAddress.isEmpty()) {
                Toast.makeText(context, "La dirección no puede quedar vacía", Toast.LENGTH_SHORT).show()
                return@setPositiveButton
            }

            val uid = auth.currentUser?.uid ?: return@setPositiveButton
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val updates = mapOf(
                        "direccionNegocio" to newAddress,
                        "mapUrlNegocio" to newMapUrl
                    )
                    firestore.collection("users").document(uid).update(updates).await()
                    Toast.makeText(context, "¡Ubicación actualizada!", Toast.LENGTH_SHORT).show()
                    loadStoreDetailsAndProducts()
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al guardar: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            dialog.dismiss()
        }
        builder.setNegativeButton("Cancelar") { dialog, _ -> dialog.dismiss() }
        builder.show()
    }

    private fun showEditHoursPanelDialog() {
        val context = requireContext()
        val builder = AlertDialog.Builder(context)
        builder.setTitle("Editar Horarios de Atención")

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
        }

        val weekdaysLayout = TextInputLayout(context).apply {
            hint = "Lunes a Viernes"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 16
            }
        }
        val weekdaysInput = TextInputEditText(context).apply {
            nunito()
            setText(currentHorarioSemana)
        }
        weekdaysLayout.addView(weekdaysInput)
        container.addView(weekdaysLayout)

        val saturdaysLayout = TextInputLayout(context).apply {
            hint = "Sábados"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 16
            }
        }
        val saturdaysInput = TextInputEditText(context).apply {
            nunito()
            setText(currentHorarioSabado)
        }
        saturdaysLayout.addView(saturdaysInput)
        container.addView(saturdaysLayout)

        val sundaysLayout = TextInputLayout(context).apply {
            hint = "Domingos"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val sundaysInput = TextInputEditText(context).apply {
            nunito()
            setText(currentHorarioDomingo)
        }
        sundaysLayout.addView(sundaysInput)
        container.addView(sundaysLayout)

        builder.setView(container)

        builder.setPositiveButton("Guardar") { dialog, _ ->
            val newWeekdays = weekdaysInput.text.toString().trim()
            val newSaturdays = saturdaysInput.text.toString().trim()
            val newSundays = sundaysInput.text.toString().trim()

            if (newWeekdays.isEmpty() || newSaturdays.isEmpty() || newSundays.isEmpty()) {
                Toast.makeText(context, "Todos los campos de horario deben tener un valor", Toast.LENGTH_SHORT).show()
                return@setPositiveButton
            }

            val uid = auth.currentUser?.uid ?: return@setPositiveButton
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val updates = mapOf(
                        "horarioSemana" to newWeekdays,
                        "horarioSabado" to newSaturdays,
                        "horarioDomingo" to newSundays,
                        "horarioNegocio" to newWeekdays
                    )
                    firestore.collection("users").document(uid).update(updates).await()
                    Toast.makeText(context, "¡Horarios actualizados!", Toast.LENGTH_SHORT).show()
                    loadStoreDetailsAndProducts()
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al guardar: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            dialog.dismiss()
        }
        builder.setNegativeButton("Cancelar") { dialog, _ -> dialog.dismiss() }
        builder.show()
    }

    private fun saveProfileField(fieldName: String, value: String, onSaved: () -> Unit) {
        val uid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                firestore.collection("users").document(uid).update(fieldName, value).await()
                Toast.makeText(context, "¡Información actualizada!", Toast.LENGTH_SHORT).show()
                onSaved()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al guardar en base de datos: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun uploadPhoto(uri: Uri, isAvatar: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val base64String = if (isAvatar) {
                    com.cruceelmilagro.app.utils.ImageHelper.uriToBase64(requireContext(), uri, 1, 1)
                } else {
                    com.cruceelmilagro.app.utils.ImageHelper.uriToBase64(requireContext(), uri, 16, 9)
                }
                if (base64String == null) {
                    Toast.makeText(context, "Error al procesar la imagen", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val fieldName = if (isAvatar) "fotoAvatar" else "fotoCover"
                firestore.collection("users").document(uid).update(fieldName, base64String).await()
                val message = if (isAvatar) "¡Foto de perfil actualizada!" else "¡Foto de portada actualizada!"
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                loadStoreDetailsAndProducts()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al guardar foto: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showFullscreenImage(imageUrl: String?) {
        if (imageUrl.isNullOrBlank()) {
            Toast.makeText(context, "No hay imagen disponible para mostrar", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val dialog = android.app.Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(R.layout.dialog_fullscreen_image)
            val ivFullscreen = dialog.findViewById<ImageView>(R.id.ivFullscreen)
            val btnClose = dialog.findViewById<ImageButton>(R.id.btnClose)
            com.cruceelmilagro.app.utils.ImageHelper.loadImage(ivFullscreen, imageUrl)
            btnClose.setOnClickListener { dialog.dismiss() }
            ivFullscreen.setOnClickListener { dialog.dismiss() }
            dialog.show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Error al abrir la imagen: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addPhotoToGallery(uri: Uri) {
        val uid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val base64String = com.cruceelmilagro.app.utils.ImageHelper.uriToBase64(requireContext(), uri)
                if (base64String == null) {
                    Toast.makeText(context, "Error al procesar la imagen", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val userDoc = firestore.collection("users").document(uid).get().await()
                val currentGallery = userDoc.get("galeria") as? List<String> ?: emptyList()
                val updatedGallery = currentGallery.toMutableList()
                updatedGallery.add(0, base64String)
                
                firestore.collection("users").document(uid).update("galeria", updatedGallery).await()
                Toast.makeText(context, "¡Foto añadida con éxito a tu galería!", Toast.LENGTH_SHORT).show()
                loadStoreDetailsAndProducts()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al agregar a la galería: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showLeaveReviewDialog() {
        val currentUser = auth.currentUser
        if (currentUser == null) {
            Toast.makeText(context, "Debe iniciar sesión para dejar una reseña", Toast.LENGTH_SHORT).show()
            return
        }

        val builder = AlertDialog.Builder(requireContext())
        val dialogBinding = DialogDejarResenaBinding.inflate(layoutInflater)
        builder.setView(dialogBinding.root)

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
            Toast.makeText(context, "Publicando reseña...", Toast.LENGTH_SHORT).show()

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val userDoc = firestore.collection("users").document(currentUser.uid).get().await()
                    val nombreUsuario = userDoc.getString("nombre") ?: "Vecino de Cruce"

                    val resenaRef = firestore.collection("resenas_tiendas").document()
                    val resena = Resena(
                        idResena = resenaRef.id,
                        uidVendedor = currentUidVendedor,
                        uidUsuario = currentUser.uid,
                        nombreUsuario = nombreUsuario,
                        calificacion = stars,
                        comentario = comment,
                        fecha = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())
                    )

                    resenaRef.set(resena).await()
                    Toast.makeText(context, "¡Reseña publicada con éxito!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    loadStoreReviews()
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al publicar: ${e.message}", Toast.LENGTH_LONG).show()
                    dialogBinding.btnSubmit.isEnabled = true
                }
            }
        }

        dialog.show()
    }

    private fun showReplyReviewDialog(resena: Resena) {
        val builder = AlertDialog.Builder(requireContext())
        val dialogBinding = DialogResponderResenaBinding.inflate(layoutInflater)
        builder.setView(dialogBinding.root)

        val dialog = builder.create()

        dialogBinding.btnCancel.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnSubmit.setOnClickListener {
            val reply = dialogBinding.etReply.text.toString().trim()

            if (reply.isEmpty()) {
                Toast.makeText(context, "Por favor ingrese una respuesta", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialogBinding.btnSubmit.isEnabled = false
            Toast.makeText(context, "Publicando respuesta...", Toast.LENGTH_SHORT).show()

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    firestore.collection("resenas_tiendas")
                        .document(resena.idResena)
                        .update("respuestaVendedor", reply)
                        .await()

                    Toast.makeText(context, "¡Respuesta publicada con éxito!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    loadStoreReviews()
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al responder: ${e.message}", Toast.LENGTH_LONG).show()
                    dialogBinding.btnSubmit.isEnabled = true
                }
            }
        }

        dialog.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    // =================================================================
    // ADAPTER 1: SIMPLE PRODUCTS ADAPTER
    // =================================================================
    private class SimpleProductsAdapter(
        private val onProductClick: (Producto) -> Unit
    ) : RecyclerView.Adapter<SimpleProductsAdapter.ProductViewHolder>() {

        private val items = mutableListOf<Producto>()

        fun submitList(newItems: List<Producto>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ProductViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return ProductViewHolder(ItemProductoTiendaBinding.inflate(inflater, parent, false))
        }

        override fun onBindViewHolder(holder: ProductViewHolder, position: Int) {
            holder.bind(items[position])
        }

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

                binding.root.setOnClickListener { onProductClick(prod) }
            }
        }
    }

    // =================================================================
    // ADAPTER 2: GALLERY ADAPTER
    // =================================================================
    private class GalleryAdapter : RecyclerView.Adapter<GalleryAdapter.ViewHolder>() {

        private val items = mutableListOf<Any>()

        fun submitList(newItems: List<Any>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            return ViewHolder(ItemGaleriaBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            when (val it = items[position]) {
                is com.cruceelmilagro.app.data.imagenes.ImagenRemota -> com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(holder.imageView, it)
                else -> com.cruceelmilagro.app.utils.ImageHelper.loadImage(holder.imageView, it.toString())
            }
        }

        override fun getItemCount() = items.size

        inner class ViewHolder(binding: ItemGaleriaBinding) : RecyclerView.ViewHolder(binding.root) {
            val imageView = binding.ivGaleriaPhoto
        }
    }

    // =================================================================
    // ADAPTER 3: REVIEWS ADAPTER
    // =================================================================
    private class ReviewsAdapter(
        private val showReplyButton: Boolean,
        private val onReplyClick: (Resena) -> Unit
    ) : RecyclerView.Adapter<ReviewsAdapter.ViewHolder>() {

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

                // Reply display
                if (!res.respuestaVendedor.isNullOrBlank()) {
                    binding.cvReply.visibility = View.VISIBLE
                    binding.tvReplyContent.text = res.respuestaVendedor
                    binding.btnReplyAction.visibility = View.GONE
                } else {
                    binding.cvReply.visibility = View.GONE
                    if (showReplyButton) {
                        binding.btnReplyAction.visibility = View.VISIBLE
                        binding.btnReplyAction.setOnClickListener { onReplyClick(res) }
                    } else {
                        binding.btnReplyAction.visibility = View.GONE
                    }
                }
            }
        }
    }
}
