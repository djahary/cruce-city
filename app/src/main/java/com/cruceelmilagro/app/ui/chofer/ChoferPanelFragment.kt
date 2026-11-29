package com.cruceelmilagro.app.ui.chofer

import com.cruceelmilagro.app.ui.components.enlazar

import com.cruceelmilagro.app.data.membresia.RolMembresia

import com.cruceelmilagro.app.data.membresia.MembresiaRepository

import com.cruceelmilagro.app.utils.cruceColor

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.databinding.FragmentChoferPanelBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.cruceelmilagro.app.R
import androidx.navigation.fragment.findNavController

@AndroidEntryPoint
class ChoferPanelFragment : Fragment() {

    private var _binding: FragmentChoferPanelBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ChoferViewModel by lazy { androidx.lifecycle.ViewModelProvider(requireActivity())[ChoferViewModel::class.java] }
    private lateinit var adapter: SolicitudesAdapter
    private lateinit var resenasAdapter: ResenasAdapter

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject lateinit var membresia: MembresiaRepository

    private var driverName: String = "Chofer iTaxi"
    private var driverPlaca: String = "M2-1234"

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            subirFotoChofer(uri)
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            startLocationService()
        } else {
            binding.switchDisponible.isChecked = false
            Toast.makeText(context, "Se requiere permiso de ubicación para activarse como disponible", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentChoferPanelBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }

        // Cargar nombre del chofer, avatar, placa y calificaciones
        val currentUid = auth.currentUser?.uid
        if (currentUid != null) {
            db.collection("users").document(currentUid).get().addOnSuccessListener { doc ->
                if (isAdded && _binding != null && doc != null && doc.exists()) {
                    driverName = doc.getString("nombre") ?: "Chofer iTaxi"
                    binding.tvChoferNombrePanel.text = driverName
                    
                    val fotoChofer = com.cruceelmilagro.app.data.imagenes.Imagenes.chofer(currentUid, doc.getString("choferVersion"))
                    if (fotoChofer != null) {
                        binding.ivChoferFoto.imageTintList = null
                        binding.ivChoferFoto.clearColorFilter()
                        binding.ivChoferFoto.setPadding(0, 0, 0, 0)
                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivChoferFoto, fotoChofer)
                    } else {
                        binding.ivChoferFoto.setImageResource(R.drawable.ic_person)
                        val p = (14 * resources.displayMetrics.density).toInt()
                        binding.ivChoferFoto.setPadding(p, p, p, p)
                        binding.ivChoferFoto.imageTintList = android.content.res.ColorStateList.valueOf(
                            requireContext().cruceColor(R.color.cruce_warning)
                        )
                    }
                }
            }
            db.collection("solicitudes_chofer").document(currentUid).get().addOnSuccessListener { doc ->
                if (doc != null && doc.exists()) {
                    driverPlaca = doc.getString("placa") ?: "M2-1234"
                }
            }
            // Consultar calificaciones y reseñas en tiempo real
            db.collection("ratings")
                .whereEqualTo("uidChofer", currentUid)
                .get()
                .addOnSuccessListener { querySnapshot ->
                    if (isAdded && _binding != null && querySnapshot != null) {
                        val count = querySnapshot.size()
                        var sum = 0.0
                        for (d in querySnapshot.documents) {
                            val rVal = d.getDouble("rating") ?: 0.0
                            sum += rVal
                        }
                        val average = if (count > 0) sum / count else 0.0
                        
                        binding.ratingBarChofer.rating = average.toFloat()
                        binding.tvChoferCalificacion.text = String.format(java.util.Locale.US, "%.1f", average)
                        binding.tvChoferResenas.text = "($count ${if (count == 1) "reseña" else "reseñas"})"
                    }
                }
            binding.cvChoferFotoContainer.setOnClickListener {
                pickImageLauncher.launch("image/*")
            }
        }

        binding.llGananciasContainer.setOnClickListener {
            findNavController().navigate(R.id.choferGananciasFragment)
        }

        binding.llViajesContainer.setOnClickListener {
            findNavController().navigate(R.id.choferViajesFragment)
        }

        adapter = SolicitudesAdapter(
            onAceptar = { id, precio ->
                viewModel.aceptarViaje(id, precio) { ok, msg ->
                    if (isAdded) {
                        Toast.makeText(
                            context,
                            if (ok) "✅ Viaje aceptado por S/ %.2f".format(precio) else "⚠️ $msg",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onContraofertar = { id, precioContra ->
                Toast.makeText(context, "Contraoferta enviada: S/ %.2f".format(precioContra), Toast.LENGTH_SHORT).show()
                viewModel.contraofertarChofer(id, precioContra)
            },
            onFinalizar = { id ->
                Toast.makeText(context, "Viaje Finalizado", Toast.LENGTH_SHORT).show()
                viewModel.finalizarViaje(id)
            },
            onItemClick = { id ->
                val bundle = Bundle().apply {
                    putBoolean("isDriverMode", true)
                    putString("viajeId", id)
                }
                findNavController().navigate(R.id.iTaxiMapFragment, bundle)
            }
        )
        
        binding.rvSolicitudes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSolicitudes.adapter = adapter

        resenasAdapter = ResenasAdapter(db)
        binding.rvResenas.layoutManager = LinearLayoutManager(requireContext())
        binding.rvResenas.adapter = resenasAdapter
        binding.estadosResenas.contenido = binding.rvResenas
        binding.cardMembresia.enlazar(this, membresia, RolMembresia.TAXI, compacta = true, soloSiHaceFalta = true)
        binding.estadosResenas.alReintentar = { cargarResenasChofer() }
 
        binding.switchDisponible.setOnTouchListener { _, event ->
            val hasActiveViaje = viewModel.choferState.value.solicitudes.any {
                it.estado == "Aceptado" || it.estado == "EnCamino"
            }
            if (hasActiveViaje) {
                if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                    Toast.makeText(context, "⚠️ No puedes desactivar tu ubicación durante un viaje activo", Toast.LENGTH_SHORT).show()
                }
                true
            } else {
                false
            }
        }

        binding.switchDisponible.isChecked = ChoferLocationService.isRunning
        if (ChoferLocationService.isRunning) {
            binding.tvStatusTexto.text = "Disponible (Buscando...)"
            binding.tvStatusTexto.setTextColor(requireContext().cruceColor(R.color.cruce_success))
            // Reanudar la escucha en tiempo real al reabrir el panel ya disponible.
            viewModel.ensureListening(true)
        } else {
            binding.tvStatusTexto.text = "No Disponible"
            binding.tvStatusTexto.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
        }

        binding.switchDisponible.setOnCheckedChangeListener { boton, isChecked ->
            // Spec 023: un chofer con la membresía vencida no puede activarse (las reglas también lo rechazan)
            if (isChecked && !membresia.vigente(RolMembresia.TAXI)) {
                boton.isChecked = false
                com.google.android.material.snackbar.Snackbar
                    .make(binding.root, "Tu membresía venció: renuévala para conectarte y recibir viajes.", com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                    .setAction("Renovar") {
                        findNavController().navigate(R.id.membresiaFragment, Bundle().apply {
                            putString("rol", RolMembresia.TAXI.id); putBoolean("renovar", true)
                        })
                    }.show()
                return@setOnCheckedChangeListener
            }
            viewModel.toggleDisponibilidad(isChecked)
            if (isChecked) {
                binding.tvStatusTexto.text = "Disponible (Buscando...)"
                binding.tvStatusTexto.setTextColor(requireContext().cruceColor(R.color.cruce_success))
                checkAndStartLocationService()
            } else {
                binding.tvStatusTexto.text = "No Disponible"
                binding.tvStatusTexto.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
                stopLocationService()
            }
        }

        // Initialize Bottom Sheet Behavior for Manual Request Refresh
        val bottomSheetBehavior = com.google.android.material.bottomsheet.BottomSheetBehavior.from(binding.bottomSheetActualizar)
        binding.btnActualizarDatos.setOnClickListener {
            viewModel.refreshViajes()
            Toast.makeText(context, "🔄 Solicitudes actualizadas", Toast.LENGTH_SHORT).show()
        }

        binding.tabLayoutChofer.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab) {
                when (tab.position) {
                    0 -> {
                        binding.rvResenas.visibility = View.GONE
                        binding.estadosResenas.ocultar()
                        binding.bottomSheetActualizar.visibility = View.VISIBLE
                        
                        val state = viewModel.choferState.value
                        textoRadar(state.isDisponible)
                        if (state.isDisponible) {
                            if (state.solicitudes.isEmpty()) {
                                binding.llRadarBuscando.visibility = View.VISIBLE
                                binding.rvSolicitudes.visibility = View.GONE
                            } else {
                                binding.llRadarBuscando.visibility = View.GONE
                                binding.rvSolicitudes.visibility = View.VISIBLE
                            }
                        } else {
                            binding.llRadarBuscando.visibility = View.VISIBLE
                            binding.rvSolicitudes.visibility = View.GONE
                        }
                    }
                    1 -> {
                        binding.llRadarBuscando.visibility = View.GONE
                        binding.rvSolicitudes.visibility = View.GONE
                        binding.bottomSheetActualizar.visibility = View.GONE
                        
                        cargarResenasChofer()
                    }
                }
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab) {}
        })

        // Auditoría 0030 (prompt 33): si la escucha de viajes falla, «No pudimos cargar los viajes» con «Reintentar»
        val tarjetaError = com.cruceelmilagro.app.ui.components.TarjetaErrorCarga(binding.root as android.view.ViewGroup, R.string.chofer_error_viajes) {
            viewModel.reintentarViajes()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.choferState.collect { state ->
                if (state.errorViajes && state.solicitudes.isEmpty()) tarjetaError.mostrar() else tarjetaError.ocultar()
                binding.tvGanancias.text = "S/ ${state.gananciasHoy}"
                binding.tvViajesTotal.text = state.viajesHoy.toString()
                
                textoRadar(state.isDisponible)
                val hasActiveViaje = state.solicitudes.any { it.estado == "Aceptado" || it.estado == "EnCamino" }
                binding.switchDisponible.alpha = if (hasActiveViaje) 0.6f else 1.0f
                
                if (binding.tabLayoutChofer.selectedTabPosition == 0) {
                    if (state.isDisponible) {
                        if (state.solicitudes.isEmpty()) {
                            binding.llRadarBuscando.visibility = View.VISIBLE
                            binding.rvSolicitudes.visibility = View.GONE
                        } else {
                            binding.llRadarBuscando.visibility = View.GONE
                            binding.rvSolicitudes.visibility = View.VISIBLE
                            adapter.submitList(state.solicitudes)
                        }
                    } else {
                        binding.llRadarBuscando.visibility = View.VISIBLE
                        binding.rvSolicitudes.visibility = View.GONE
                    }
                } else {
                    if (state.isDisponible && state.solicitudes.isNotEmpty()) {
                        adapter.submitList(state.solicitudes)
                    }
                }
            }
        }
    }

    private fun checkAndStartLocationService() {
        val permissions = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        val fineGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        
        val coarseGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        
        if (fineGranted || coarseGranted) {
            startLocationService()
        } else {
            requestPermissionLauncher.launch(permissions)
        }
    }

    private fun startLocationService() {
        val intent = android.content.Intent(requireContext(), ChoferLocationService::class.java).apply {
            action = ChoferLocationService.ACTION_START
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            requireContext().startForegroundService(intent)
        } else {
            requireContext().startService(intent)
        }
    }

    private fun stopLocationService() {
        val intent = android.content.Intent(requireContext(), ChoferLocationService::class.java).apply {
            action = ChoferLocationService.ACTION_STOP
        }
        requireContext().startService(intent)
    }

    private fun subirFotoChofer(uri: android.net.Uri) {
        val currentUid = auth.currentUser?.uid ?: return
        Toast.makeText(context, "Procesando imagen...", Toast.LENGTH_SHORT).show()
        
        lifecycleScope.launch {
            // Spec 022: users/{uid}/imagenes/chofer con su propia versión (`choferVersion`), en un solo lote
            val r = com.cruceelmilagro.app.data.imagenes.ImagenesUploader(requireContext().applicationContext, db).subirUnica(currentUid, uri, "chofer", "choferVersion")
            if (r is com.cruceelmilagro.app.data.imagenes.ImagenesUploader.Resultado2.Ok) {
                Toast.makeText(context, "Foto de perfil actualizada con éxito", Toast.LENGTH_SHORT).show()
                if (_binding == null) return@launch
                binding.ivChoferFoto.imageTintList = null
                binding.ivChoferFoto.clearColorFilter()
                binding.ivChoferFoto.setPadding(0, 0, 0, 0)
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivChoferFoto, com.cruceelmilagro.app.data.imagenes.Imagenes.chofer(currentUid, r.version))
            } else {
                Toast.makeText(context, "Error al procesar la imagen seleccionada", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Texto del «radar»: distingue estar desconectado de estar buscando pasajeros (antes decía siempre «Buscando…»). */
    private fun textoRadar(disponible: Boolean) {
        if (_binding == null) return
        if (disponible) {
            binding.tvRadarTitulo.text = "Buscando pasajeros..."
            binding.tvRadarMensaje.text = "Asegúrate de estar en una zona segura."
        } else {
            binding.tvRadarTitulo.text = "Estás desconectado"
            binding.tvRadarMensaje.text = "Activa tu disponibilidad para recibir solicitudes de viaje."
        }
    }

    private fun cargarResenasChofer() {
        val currentUid = auth.currentUser?.uid ?: return
        binding.estadosResenas.cargando()
        
        db.collection("ratings")
            .whereEqualTo("uidChofer", currentUid)
            .get()
            .addOnSuccessListener { querySnapshot ->
                if (isAdded && _binding != null && querySnapshot != null) {
                    val list = mutableListOf<ResenasAdapter.Resena>()
                    for (d in querySnapshot.documents) {
                        val uidPasajero = d.getString("uidPasajero") ?: ""
                        val rating = d.getDouble("rating") ?: 0.0
                        val comentario = d.getString("comentario") ?: ""
                        val timestamp = d.getTimestamp("timestamp")?.toDate()
                        
                        if (uidPasajero.isNotEmpty()) {
                            list.add(ResenasAdapter.Resena(uidPasajero, rating, comentario, timestamp))
                        }
                    }
                    
                    list.sortByDescending { it.timestamp }
                    
                    if (list.isEmpty()) {
                        binding.estadosResenas.vacio("Sin reseñas aún", "Completa viajes para recibir calificaciones y comentarios de tus pasajeros.")
                    } else {
                        binding.estadosResenas.conDatos()
                        resenasAdapter.submitList(list)
                    }
                }
            }
            .addOnFailureListener {
                if (isAdded && _binding != null) {
                    binding.estadosResenas.error("No pudimos cargar tus reseñas")
                }
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}