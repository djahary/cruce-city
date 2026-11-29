package com.cruceelmilagro.app.ui.vendedor

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import com.cruceelmilagro.app.R

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.databinding.FragmentPanelMisProductosBinding
import com.cruceelmilagro.app.databinding.ItemVendedorProductoBinding
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class PanelMisProductosFragment : Fragment() {

    private var _binding: FragmentPanelMisProductosBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: MisProductosAdapter
    
    private val productList = mutableListOf<Producto>()

    // Publicidad: imagen seleccionada (base64) + referencia a la vista de preview.
    private var adImageBase64: String? = null
    private var adPreviewRef: android.widget.ImageView? = null
    private var selectedAdProductId: String = ""
    private var isSubmittingAd = false
    // Recorte MANUAL con pantalla propia (botones de Confirmar/Cancelar garantizados).
    // Aspecto objetivo según el tipo de anuncio seleccionado al elegir la foto.
    private var adCropW = 5
    private var adCropH = 2
    private val pickAdImage = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri == null) return@registerForActivityResult
        showAdCropDialog(uri, adCropW, adCropH)
    }

    /** Muestra una pantalla de recorte propia con CropImageView y botón de confirmar. */
    private fun showAdCropDialog(uri: android.net.Uri, w: Int, h: Int) {
        val ctx = context ?: return
        val view = LayoutInflater.from(ctx).inflate(com.cruceelmilagro.app.R.layout.dialog_crop_ad, null)
        val cropView = view.findViewById<com.canhub.cropper.CropImageView>(com.cruceelmilagro.app.R.id.cropView)
        cropView.setImageUriAsync(uri)
        cropView.guidelines = com.canhub.cropper.CropImageView.Guidelines.ON
        cropView.setAspectRatio(w, h)
        cropView.setFixedAspectRatio(true)

        val dialog = android.app.Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(view)

        view.findViewById<View>(com.cruceelmilagro.app.R.id.btnCropCancel).setOnClickListener {
            dialog.dismiss()
        }
        cropView.setOnCropImageCompleteListener { _, result ->
            val cropped = result.uriContent
            if (!result.isSuccessful || cropped == null) {
                Toast.makeText(context, "No se pudo recortar la imagen", Toast.LENGTH_SHORT).show()
                return@setOnCropImageCompleteListener
            }
            dialog.dismiss()
            viewLifecycleOwner.lifecycleScope.launch {
                val b64 = withContext(Dispatchers.IO) {
                    com.cruceelmilagro.app.utils.ImageHelper.uriToBase64(requireContext(), cropped)
                }
                if (b64 != null) {
                    adImageBase64 = b64
                    adPreviewRef?.let {
                        it.visibility = View.VISIBLE
                        com.cruceelmilagro.app.utils.ImageHelper.loadImage(it, b64)
                    }
                } else {
                    Toast.makeText(context, "No se pudo procesar la imagen", Toast.LENGTH_SHORT).show()
                }
            }
        }
        view.findViewById<View>(com.cruceelmilagro.app.R.id.btnCropConfirm).setOnClickListener {
            cropView.croppedImageAsync()
        }
        dialog.show()
    }

    // Comprobante de pago (Yape) para una solicitud aprobada.
    private var comprobanteTargetId: String? = null
    private val pickComprobante = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        val targetId = comprobanteTargetId
        if (uri == null || targetId == null) return@registerForActivityResult
        viewLifecycleOwner.lifecycleScope.launch {
            val b64 = withContext(Dispatchers.IO) {
                com.cruceelmilagro.app.utils.ImageHelper.uriToBase64(requireContext(), uri)
            }
            if (b64 == null) {
                Toast.makeText(context, "No se pudo procesar la imagen", Toast.LENGTH_SHORT).show()
                return@launch
            }
            try {
                firestore.collection("solicitudes_publicidad").document(targetId)
                    .update(mapOf("comprobante" to b64, "estado" to "pagado")).await()
                Toast.makeText(context, "✅ Comprobante enviado. El admin lo revisará para publicar tu anuncio.", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al enviar el comprobante: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Inject
    lateinit var firestore: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPanelMisProductosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        setupRecyclerView()
        setupSwipeToDelete()
        setupListeners()
        loadSellerProducts()
    }

    private fun setupRecyclerView() {
        adapter = MisProductosAdapter(
            items = productList,
            onToggle = { prod, isChecked ->
                // Update product availability in Firebase Firestore!
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        firestore.collection("productos")
                            .document(prod.idProducto)
                            .update("disponible", isChecked)
                            .await()
                        Toast.makeText(context, "${prod.nombre} está ${if (isChecked) "activo" else "inactivo"}", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error al actualizar estado: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDiscountClick = { prod -> handleDiscountClick(prod) }
        )
        
        binding.rvMisProductos.layoutManager = LinearLayoutManager(requireContext())
        binding.rvMisProductos.adapter = adapter
        binding.estados.contenido = binding.rvMisProductos
        binding.estados.alReintentar = { productosCargados = false; loadSellerProducts() }
    }

    private fun setupSwipeToDelete() {
        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(r: RecyclerView, v: RecyclerView.ViewHolder, t: RecyclerView.ViewHolder) = false
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.adapterPosition
                val removed = productList[position]
                
                // Remove locally first
                productList.removeAt(position)
                adapter.notifyItemRemoved(position)
                mostrarEstadoProductos()
                
                // Show Snackbar with Undo option
                Snackbar.make(binding.root, "Producto eliminado", Snackbar.LENGTH_LONG)
                    .setAction("Deshacer") {
                        productList.add(position, removed)
                        adapter.notifyItemInserted(position)
                        mostrarEstadoProductos()
                    }
                    .addCallback(object : Snackbar.Callback() {
                        override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                            if (event != DISMISS_EVENT_ACTION) {
                                // Delete permanently from Firebase Firestore if not undone!
                                viewLifecycleOwner.lifecycleScope.launch {
                                    try {
                                        firestore.collection("productos")
                                            .document(removed.idProducto)
                                            .delete()
                                            .await()
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Error al eliminar: ${e.message}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    })
                    .show()
            }
        })
        itemTouchHelper.attachToRecyclerView(binding.rvMisProductos)
    }

    private fun setupListeners() {
        // Botón de Promociones: elegir entre descuento o comprar publicidad.
        binding.fabAdd.setOnClickListener {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Promociones")
                .setItems(
                    arrayOf(
                        "Aplicar descuento a un producto",
                        "Comprar publicidad",
                        "Mis solicitudes de publicidad"
                    )
                ) { _, which ->
                    when (which) {
                        0 -> showPromoProductPicker()
                        1 -> showComprarPublicidad()
                        else -> showMisSolicitudesPublicidad()
                    }
                }
                .show()
        }
    }

    /** Formulario para solicitar un espacio publicitario (va al panel web). */
    private fun showComprarPublicidad() {
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(com.cruceelmilagro.app.R.layout.bottom_sheet_comprar_publicidad, null)
        sheet.setContentView(view)

        adImageBase64 = null
        selectedAdProductId = ""
        adPreviewRef = view.findViewById(com.cruceelmilagro.app.R.id.ivPreview)

        val rgRuta = view.findViewById<android.widget.RadioGroup>(com.cruceelmilagro.app.R.id.rgRuta)
        val tilRutaValor = view.findViewById<com.google.android.material.textfield.TextInputLayout>(com.cruceelmilagro.app.R.id.tilRutaValor)
        val etRutaValor = view.findViewById<android.widget.EditText>(com.cruceelmilagro.app.R.id.etRutaValor)
        rgRuta.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                com.cruceelmilagro.app.R.id.rbRutaProducto -> {
                    tilRutaValor.visibility = View.VISIBLE
                    tilRutaValor.hint = "Toca para elegir un producto"
                    etRutaValor.setText(if (selectedAdProductId.isBlank()) "" else nombreProducto(selectedAdProductId))
                    etRutaValor.isFocusable = false
                    etRutaValor.isClickable = true
                    etRutaValor.setOnClickListener { showProductPickerForAd(etRutaValor) }
                }
                com.cruceelmilagro.app.R.id.rbRutaUrl -> {
                    tilRutaValor.visibility = View.VISIBLE
                    tilRutaValor.hint = "Pega la URL (https://...)"
                    etRutaValor.setOnClickListener(null)
                    etRutaValor.isFocusableInTouchMode = true
                    etRutaValor.isFocusable = true
                    etRutaValor.setText("")
                }
                else -> tilRutaValor.visibility = View.GONE
            }
        }

        view.findViewById<View>(com.cruceelmilagro.app.R.id.btnSelectImage).setOnClickListener {
            // Aspecto fijo según el tipo; el usuario recorta manualmente a esa medida.
            val (w, h) = when (view.findViewById<android.widget.RadioGroup>(com.cruceelmilagro.app.R.id.rgTipo).checkedRadioButtonId) {
                com.cruceelmilagro.app.R.id.rbInterstitial -> 4 to 5  // pantalla completa (vertical)
                com.cruceelmilagro.app.R.id.rbFeed -> 1 to 1          // producto destacado (cuadrado)
                else -> 5 to 2                                        // banner (apaisado)
            }
            adCropW = w
            adCropH = h
            pickAdImage.launch("image/*")
        }

        view.findViewById<View>(com.cruceelmilagro.app.R.id.btnEnviarSolicitud).setOnClickListener {
            if (isSubmittingAd) return@setOnClickListener
            if (adImageBase64.isNullOrEmpty()) {
                Toast.makeText(context, "Selecciona una imagen para el anuncio.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val tipo = when (view.findViewById<android.widget.RadioGroup>(com.cruceelmilagro.app.R.id.rgTipo).checkedRadioButtonId) {
                com.cruceelmilagro.app.R.id.rbInterstitial -> "interstitial"
                com.cruceelmilagro.app.R.id.rbFeed -> "feed"
                else -> "banner"
            }
            val rutaTipo = when (rgRuta.checkedRadioButtonId) {
                com.cruceelmilagro.app.R.id.rbRutaProducto -> "producto"
                com.cruceelmilagro.app.R.id.rbRutaUrl -> "url"
                com.cruceelmilagro.app.R.id.rbRutaNinguno -> "ninguno"
                else -> "tienda"
            }
            val rutaValor = when (rutaTipo) {
                "producto" -> selectedAdProductId
                "url" -> etRutaValor.text.toString().trim()
                else -> ""
            }
            if (rutaTipo == "producto" && rutaValor.isEmpty()) {
                Toast.makeText(context, "Elige un producto de destino.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (rutaTipo == "url" && rutaValor.isEmpty()) {
                Toast.makeText(context, "Ingresa la URL de destino.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val titulo = ""
            val duracionDias = when (view.findViewById<android.widget.RadioGroup>(com.cruceelmilagro.app.R.id.rgDuracion).checkedRadioButtonId) {
                com.cruceelmilagro.app.R.id.rbDur15 -> 15
                com.cruceelmilagro.app.R.id.rbDur30 -> 30
                else -> 7
            }
            isSubmittingAd = true
            enviarSolicitudPublicidad(tipo, adImageBase64!!, rutaTipo, rutaValor, titulo, duracionDias, sheet)
        }

        sheet.show()
    }

    private fun enviarSolicitudPublicidad(
        tipo: String, imagen: String, rutaTipo: String, rutaValor: String, titulo: String,
        duracionDias: Int,
        sheet: com.google.android.material.bottomsheet.BottomSheetDialog
    ) {
        val uid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val userDoc = firestore.collection("users").document(uid).get().await()
                val tienda = userDoc.getString("nombreNegocio") ?: userDoc.getString("nombre") ?: "Mi tienda"
                val ref = firestore.collection("solicitudes_publicidad").document()
                val data = mapOf(
                    "id" to ref.id,
                    "uidVendedor" to uid,
                    "nombreTienda" to tienda,
                    "tipo" to tipo,
                    "imagen" to imagen,
                    "rutaTipo" to rutaTipo,
                    "rutaValor" to rutaValor,
                    "titulo" to titulo,
                    "duracionDias" to duracionDias,
                    "estado" to "pendiente",
                    "costo" to 0.0,
                    "yapeNumero" to "",
                    "comprobante" to "",
                    "timestamp" to System.currentTimeMillis()
                )
                ref.set(data).await()
                isSubmittingAd = false
                sheet.dismiss()
                Toast.makeText(context, "✅ Solicitud enviada. Te avisaremos cuando esté aprobada.", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                isSubmittingAd = false
                Toast.makeText(context, "Error al enviar la solicitud: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Paso 1: elegir a qué producto aplicar la promoción. */
    private fun showPromoProductPicker() {
        if (productList.isEmpty()) {
            Toast.makeText(context, "Aún no tienes productos publicados.", Toast.LENGTH_SHORT).show()
            return
        }
        val names = productList.map { p ->
            if (p.precioOferta > 0.0 && p.precioOferta < p.precio)
                "${p.nombre}  ·  oferta S/ ${p.precioOferta}"
            else
                "${p.nombre}  ·  S/ ${p.precio}"
        }.toTypedArray()

        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("¿A qué producto aplicar la promoción?")
            .setItems(names) { _, which -> showDiscountDialog(productList[which]) }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    /** Acceso directo desde el producto: agregar, editar o quitar el descuento. */
    private fun handleDiscountClick(prod: Producto) {
        if (prod.tieneOferta()) {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("${prod.nombre} · oferta S/ ${prod.precioOferta}")
                .setItems(arrayOf("Editar descuento", "Quitar descuento")) { _, which ->
                    if (which == 0) showDiscountDialog(prod) else applyOferta(prod, 0.0)
                }
                .setNegativeButton("Cancelar", null)
                .show()
        } else {
            showDiscountDialog(prod)
        }
    }

    /** Paso 2: elegir tipo de descuento (% o precio fijo) y aplicarlo. */
    private fun showDiscountDialog(prod: Producto) {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        val pad = (20 * d).toInt()

        val container = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, (8 * d).toInt(), pad, 0)
        }
        val info = android.widget.TextView(ctx).apply {
            nunito()
            text = "Precio actual: S/ ${prod.precio}"
            setTextColor(com.google.android.material.color.MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
            textSize = 14f
            setPadding(0, 0, 0, (12 * d).toInt())
        }
        val radioGroup = android.widget.RadioGroup(ctx)
        val rbPct = android.widget.RadioButton(ctx).apply {
            text = "Descuento por porcentaje (%)"; id = View.generateViewId(); isChecked = true
        }
        val rbPrice = android.widget.RadioButton(ctx).apply {
            text = "Precio de oferta fijo (S/)"; id = View.generateViewId()
        }
        radioGroup.addView(rbPct); radioGroup.addView(rbPrice)

        val input = android.widget.EditText(ctx).apply {
            nunito()
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "Ej. 20"
        }
        container.addView(info); container.addView(radioGroup); container.addView(input)

        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
            .setTitle("Promoción · ${prod.nombre}")
            .setView(container)
            .setPositiveButton("Aplicar", null)
            .setNegativeButton("Cancelar", null)
        // "Quitar oferta" solo tiene sentido si el producto YA tiene una.
        if (prod.tieneOferta()) {
            builder.setNeutralButton("Quitar oferta") { _, _ -> applyOferta(prod, 0.0) }
        }
        val dialog = builder.create()
        dialog.show()

        // Validamos sin cerrar el diálogo si el valor es inválido.
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = input.text.toString().trim().toDoubleOrNull()
            if (value == null || value <= 0) {
                Toast.makeText(ctx, "Ingresa un valor válido.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val oferta = if (rbPct.isChecked) {
                if (value >= 100) {
                    Toast.makeText(ctx, "El porcentaje debe ser menor a 100.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                prod.precio * (1 - value / 100.0)
            } else {
                if (value >= prod.precio) {
                    Toast.makeText(ctx, "La oferta debe ser menor al precio actual.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                value
            }
            val rounded = Math.round(oferta * 100) / 100.0
            applyOferta(prod, rounded)
            dialog.dismiss()
        }
    }

    /** Guarda la oferta (0.0 = quitar) en Firestore y refresca la lista. */
    private fun applyOferta(prod: Producto, oferta: Double) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                firestore.collection("productos").document(prod.idProducto)
                    .update("precioOferta", oferta).await()
                val idx = productList.indexOfFirst { it.idProducto == prod.idProducto }
                if (idx >= 0) {
                    productList[idx] = productList[idx].copy(precioOferta = oferta)
                    adapter.notifyItemChanged(idx)
                }
                Toast.makeText(
                    context,
                    if (oferta > 0.0) "Oferta aplicada: S/ $oferta" else "Oferta quitada",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al aplicar la oferta: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun nombreProducto(id: String): String =
        productList.firstOrNull { it.idProducto == id }?.nombre ?: ""

    private fun showProductPickerForAd(et: android.widget.EditText) {
        if (productList.isEmpty()) {
            Toast.makeText(context, "No tienes productos para enlazar.", Toast.LENGTH_SHORT).show()
            return
        }
        val names = productList.map { it.nombre }.toTypedArray()
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("Elige el producto de destino")
            .setItems(names) { _, which ->
                val p = productList[which]
                selectedAdProductId = p.idProducto
                et.setText(p.nombre)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showMisSolicitudesPublicidad() {
        val uid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val docs = try {
                firestore.collection("solicitudes_publicidad")
                    .whereEqualTo("uidVendedor", uid).get().await()
                    .documents.mapNotNull {
                        it.toObject(com.cruceelmilagro.app.data.model.SolicitudPublicidad::class.java)?.copy(id = it.id)
                    }.sortedByDescending { it.timestamp }
            } catch (e: Exception) {
                Toast.makeText(context, "Error al cargar tus solicitudes", Toast.LENGTH_SHORT).show()
                return@launch
            }
            // IDs de solicitudes cuyo anuncio sigue existiendo en 'publicidad'.
            val publicadasVivas = try {
                firestore.collection("publicidad").whereEqualTo("uidVendedor", uid).get().await()
                    .documents.mapNotNull { it.getString("solicitudId") }.toSet()
            } catch (e: Exception) { emptySet<String>() }
            val ctx = requireContext()
            val d = resources.displayMetrics.density
            val pad = (16 * d).toInt()
            val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
            val scroll = android.widget.ScrollView(ctx)
            val container = android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad)
                setBackgroundColor(themeColor(this, com.google.android.material.R.attr.colorSurface))
            }
            scroll.addView(container)
            container.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = "Mis solicitudes de publicidad"
                textSize = 18f
                nunito(true)
                setTextColor(themeColor(this, com.google.android.material.R.attr.colorOnSurface))
                setPadding(0, 0, 0, (12 * d).toInt())
            })
            if (docs.isEmpty()) {
                container.addView(android.widget.TextView(ctx).apply {
                    nunito()
                    text = "Aún no has enviado solicitudes de publicidad."
                    setTextColor(themeColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
                })
            } else {
                docs.forEach { s ->
                    // Si dice publicada/pausada pero el anuncio ya no existe → finalizada.
                    val eff = if ((s.estado == "publicado" || s.estado == "pausado") && s.id !in publicadasVivas)
                        s.copy(estado = "finalizado") else s
                    container.addView(buildSolicitudCard(ctx, d, eff, sheet))
                }
            }
            sheet.setContentView(scroll)
            sheet.show()
        }
    }

    private fun themeColor(v: View, attr: Int): Int =
        com.google.android.material.color.MaterialColors.getColor(v, attr)

    private fun buildSolicitudCard(
        ctx: android.content.Context, d: Float,
        s: com.cruceelmilagro.app.data.model.SolicitudPublicidad,
        sheet: com.google.android.material.bottomsheet.BottomSheetDialog
    ): View {
        val card = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((14 * d).toInt(), (12 * d).toInt(), (14 * d).toInt(), (12 * d).toInt())
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * d).toInt() }
            setBackgroundColor(themeColor(this, com.google.android.material.R.attr.colorSurfaceVariant))
        }
        val tipoLabel = when (s.tipo) {
            "interstitial" -> "Pantalla completa"
            "feed" -> "Producto destacado"
            else -> "Banner"
        }
        card.addView(android.widget.TextView(ctx).apply {
            nunito()
            text = "$tipoLabel  ·  ${estadoLabel(s.estado)}"
            nunito(true)
            setTextColor(themeColor(this, com.google.android.material.R.attr.colorOnSurface))
        })
        when (s.estado) {
            "aprobado" -> {
                card.addView(android.widget.TextView(ctx).apply {
                    nunito()
                    text = "Costo: S/ ${s.costo}    Yapea a: ${s.yapeNumero}"
                    setTextColor(themeColor(this, com.google.android.material.R.attr.colorOnSurface))
                    setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
                })
                card.addView(com.google.android.material.button.MaterialButton(ctx).apply {
                    text = "Subir comprobante de pago"
                    setOnClickListener {
                        comprobanteTargetId = s.id
                        sheet.dismiss()
                        pickComprobante.launch("image/*")
                    }
                })
            }
            "pagado" -> card.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = "Comprobante enviado. En revisión para publicar."
                setTextColor(themeColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
            "publicado" -> card.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = "✅ Publicado y activo en la tienda."
                setTextColor(ctx.cruceColor(R.color.cruce_success))
            })
            "pausado" -> card.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = "⏸ Pausado por el administrador (no se muestra ahora)."
                setTextColor(ctx.cruceColor(R.color.cruce_warning))
            })
            "finalizado" -> card.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = "Finalizado. Ya no se muestra en la tienda."
                setTextColor(themeColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
            "rechazado" -> card.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = "Solicitud rechazada."
                setTextColor(ctx.cruceColor(R.color.cruce_error))
            })
            else -> card.addView(android.widget.TextView(ctx).apply {
                nunito()
                text = "En revisión por el equipo."
                setTextColor(themeColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
        }
        return card
    }

    private fun estadoLabel(estado: String): String = when (estado) {
        "aprobado" -> "Aprobada (pendiente de pago)"
        "pagado" -> "Pago en revisión"
        "publicado" -> "Publicada"
        "pausado" -> "Pausada"
        "finalizado" -> "Finalizada"
        "rechazado" -> "Rechazada"
        else -> "En revisión"
    }

    private fun loadSellerProducts() {
        val sellerUid = auth.currentUser?.uid ?: return

        // Esqueleto solo la primera vez; al volver a la pantalla (onResume) se recarga sin parpadear
        if (!productosCargados) binding.estados.cargando()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val snap = firestore.collection("productos")
                    .whereEqualTo("uidVendedor", sellerUid)
                    .get()
                    .await()

                val dbProducts = snap.documents.mapNotNull { Producto.fromDocument(it) }
                if (_binding == null) return@launch
                productList.clear()
                productList.addAll(dbProducts)
                adapter.notifyDataSetChanged()
                productosCargados = true
                mostrarEstadoProductos()
            } catch (e: Exception) {
                if (_binding == null) return@launch
                if (productList.isEmpty()) binding.estados.error("No pudimos cargar tus productos")
            }
        }
    }

    private var productosCargados = false

    /** Lista de productos o su estado vacío («aún no publicas nada»). */
    private fun mostrarEstadoProductos() {
        if (_binding == null || !productosCargados) return
        if (productList.isEmpty()) {
            binding.estados.vacio("Aún no tienes productos", "Agrega tu primer producto desde la pestaña «Agregar Producto» y aparecerá aquí.", com.cruceelmilagro.app.R.drawable.romeo_compras)
        } else {
            binding.estados.conDatos()
        }
    }

    override fun onResume() {
        super.onResume()
        // Reload product list whenever the fragment resumes (e.g. after adding a product)
        loadSellerProducts()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class MisProductosAdapter(
    private val items: MutableList<Producto>,
    private val onToggle: (Producto, Boolean) -> Unit,
    private val onDiscountClick: (Producto) -> Unit = {}
) : RecyclerView.Adapter<MisProductosAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(ItemVendedorProductoBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(private val binding: ItemVendedorProductoBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(prod: Producto) {
            binding.tvNombre.text = prod.nombre
            binding.tvPrecio.text = "S/ ${prod.precio}"

            // Mostrar oferta si existe (precio tachado + precio rebajado).
            if (prod.precioOferta > 0.0 && prod.precioOferta < prod.precio) {
                binding.tvPrecio.paintFlags = binding.tvPrecio.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                binding.tvPrecio.setTextColor(binding.root.cruceColor(R.color.cruce_text_secondary))
                binding.tvPrecioOferta.visibility = View.VISIBLE
                binding.tvPrecioOferta.text = "S/ ${prod.precioOferta}"
            } else {
                binding.tvPrecio.paintFlags = binding.tvPrecio.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                binding.tvPrecio.setTextColor(binding.root.cruceColor(R.color.cruce_success))
                binding.tvPrecioOferta.visibility = View.GONE
            }

            // Real views and likes from Firestore
            val vistas = prod.vistas
            val likes = prod.likes
            binding.tvStats.text = "👁 $vistas  ❤️ $likes"
            
            // Remove listener before binding state to prevent check change callbacks
            binding.switchActivo.setOnCheckedChangeListener(null)
            binding.switchActivo.isChecked = prod.disponible
            
            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivProduct, prod.imagenMini())
            
            binding.switchActivo.setOnCheckedChangeListener { _, isChecked ->
                onToggle(prod, isChecked)
            }

            // Distintivo claro: CON promo = insignia verde rellena; SIN promo = gris plano.
            binding.ibDescuento.setImageResource(com.cruceelmilagro.app.R.drawable.ic_discount)
            val pad = (8 * binding.root.resources.displayMetrics.density).toInt()
            if (prod.tieneOferta()) {
                binding.ibDescuento.setBackgroundResource(com.cruceelmilagro.app.R.drawable.bg_circle_promo_active)
                binding.ibDescuento.setColorFilter(binding.root.cruceColor(R.color.blanco))
                binding.ibDescuento.setPadding(pad, pad, pad, pad)
                binding.ibDescuento.contentDescription = "Editar o quitar descuento"
            } else {
                binding.ibDescuento.setBackgroundResource(0)
                binding.ibDescuento.setColorFilter(binding.root.cruceColor(R.color.cruce_text_secondary))
                binding.ibDescuento.setPadding(pad, pad, pad, pad)
                binding.ibDescuento.contentDescription = "Agregar descuento"
            }
            binding.ibDescuento.setOnClickListener { onDiscountClick(prod) }
        }
    }
}