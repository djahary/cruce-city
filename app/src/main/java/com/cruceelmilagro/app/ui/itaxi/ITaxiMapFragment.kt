package com.cruceelmilagro.app.ui.itaxi

import com.cruceelmilagro.app.data.membresia.MARGENES_RELOJ_MS

import com.cruceelmilagro.app.data.membresia.limiteVigente

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Geocoder
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentItaxiMapBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.Priority
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.auth.FirebaseAuth
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@AndroidEntryPoint
class ITaxiMapFragment : Fragment() {

    private var _binding: FragmentItaxiMapBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ITaxiViewModel by viewModels()

    @javax.inject.Inject
    lateinit var db: FirebaseFirestore

    @javax.inject.Inject
    lateinit var membresia: com.cruceelmilagro.app.data.membresia.MembresiaRepository

    @javax.inject.Inject
    lateinit var auth: FirebaseAuth

    private var isDriverMode = false
    private var viajeId: String? = null
    private var driverMarker: Marker? = null
    private var driverPolyline: Polyline? = null
    private var driverLocationListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var isFirstCameraUpdate = true
    private var activeViajeListener: com.google.firebase.firestore.ListenerRegistration? = null

    private val activeDriversMarkers = mutableMapOf<String, Marker>()
    private var activeDriversListener: com.google.firebase.firestore.ListenerRegistration? = null
    // 0033: `startListeningActiveDrivers` se llama al crear la vista Y al reanudar; la segunda llamada pisaba la referencia de la primera escucha y esta
    // quedaba viva (sin poder cerrarse) leyendo cada posición de chofer aun fuera del mapa. Cada llamada toma un número y solo la última sigue.
    private var generacionEscuchaChoferes = 0
    private var locationCallback: LocationCallback? = null
    
    private lateinit var map: MapView
    private var destinationMarker: Marker? = null
    private var routePolyline: Polyline? = null
    private var startMarker: Marker? = null
    private lateinit var bottomSheetBehavior: BottomSheetBehavior<View>
    
    // Cliente de localización de Google Play Services
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    
    // Ubicación del usuario (por defecto Cruce el Milagro como fallback robusto)
    private var userLocation: GeoPoint = GeoPoint(-7.3986, -79.4971)

    // 0033, punto 3: `userLocation` solo es el punto de partida real cuando llegó una posición FRESCA del GPS (no la guardada, que puede ser de otra casa).
    // Mientras tanto se muestra «Buscando tu ubicación…» y no se deja pedir el viaje con la posición por omisión.
    private var tieneUbicacionReal = false
    private var pidiendoUbicacion = false
    private var tokenUbicacion: com.google.android.gms.tasks.CancellationTokenSource? = null

    // Lanzador dinámico para solicitar permisos de ubicación en tiempo de ejecución
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            enableMyLocation()
        } else {
            Toast.makeText(context, "Permiso de ubicación denegado. Se usará la ubicación predeterminada de Cruce el Milagro.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentItaxiMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        // Romeo busca con su mapa (0031): balanceo suave mientras la tarjeta «Buscando mototaxi…» está en pantalla; nada con animaciones apagadas
        com.cruceelmilagro.app.ui.components.RomeoUi.balancear(binding.ivRomeoBuscando)

        // Configurar User Agent para OsmDroid (requerido para descargar mosaicos correctamente)
        Configuration.getInstance().userAgentValue = requireContext().packageName
        
        // Inicializar Fused Location Provider Client
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        
        // Inicializar OsmDroid MapView
        map = binding.map
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        
        // Ocultar los botones nativos de zoom para una apariencia premium minimalista (estilo Uber)
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        
        val mapController = map.controller
        mapController.setZoom(16.0)
        mapController.setCenter(userLocation)
        
        isDriverMode = arguments?.getBoolean("isDriverMode", false) ?: false
        viajeId = arguments?.getString("viajeId")

        if (isDriverMode) {
            setupDriverModeUi()
            startListeningActiveViaje()
        } else {
            // Crear marcador de origen de forma dinámica ("Tú estás aquí") con pin vectorial tintado de azul
            val startPinDrawable = ResourcesCompat.getDrawable(resources, R.drawable.ic_pin, null)?.mutate()?.apply {
                DrawableCompat.setTint(this, requireContext().cruceColor(R.color.cruce_primary)) // Azul Premium
            }
            
            startMarker = Marker(map).apply {
                position = userLocation
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Tú estás aquí"
                icon = startPinDrawable
            }
            map.overlays.add(startMarker)
            cargarMiFoto()   // spec 029 (M3.4): el vecino se ve con su foto, solo en su teléfono
            
            // Configurar receptor de eventos de clic en el mapa
            val mapEventsReceiver = object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                    onMapClicked(p)
                    return true
                }
                override fun longPressHelper(p: GeoPoint): Boolean = false
            }
            val mapEventsOverlay = MapEventsOverlay(mapEventsReceiver)
            map.overlays.add(mapEventsOverlay)
            
            bottomSheetBehavior = BottomSheetBehavior.from(binding.bottomSheet)
            
            binding.fabBack.setOnClickListener {
                if (isAdded) {
                    findNavController().navigateUp()
                }
            }

            // Contador de choferes activos → abre la lista de choferes disponibles.
            binding.cvChoferesActivos.setOnClickListener {
                if (isAdded) findNavController().navigate(R.id.choferesDisponiblesFragment)
            }

            // Botón dinámico: "Ser chofer" (cuestionario) o "Mi taxi" (panel del chofer).
            setupChoferButton()

            setupInputListeners()
            setupObservers()
            
            // Botón «volver a mi ubicación»: vuelve a centrar el mapa (y pide una posición fresca si aún no hay)
            binding.fabMiUbicacion.setOnClickListener {
                if (tieneUbicacionReal) {
                    map.controller.animateTo(userLocation)
                    map.controller.setZoom(16.0)
                } else if (tienePermisoDeUbicacion()) {
                    mostrarBuscandoUbicacion(true)
                    pedirUbicacionFresca(centrar = true)
                } else {
                    checkLocationPermissions()
                }
            }

            // Solicitar/Validar permisos y centrar ubicación real
            checkLocationPermissions()

            // Escuchar y dibujar choferes activos en tiempo real
            startListeningActiveDrivers()

            // Recuperar y reanudar viaje activo o pendiente al entrar (Evita viajes fantasmas o huérfanos)
            val currentUid = auth.currentUser?.uid
            if (currentUid != null) {
                db.collection("viajes").document(currentUid).get().addOnSuccessListener { doc ->
                    if (isAdded && _binding != null && doc != null && doc.exists()) {
                        val viaje = doc.toObject(com.cruceelmilagro.app.data.model.Viaje::class.java)
                        if (viaje != null && viaje.estado != "Finalizado" && viaje.estado != "Cancelado") {
                            viewModel.listenToViaje(viaje.idViaje)
                        }
                    }
                }
            }
        }
    }

    private fun startListeningActiveDrivers(nivelMargen: Int = 0) {
        activeDriversListener?.remove()
        activeDriversListener = null
        val generacion = ++generacionEscuchaChoferes
        viewLifecycleOwner.lifecycleScope.launch {
            // Spec 023: con el cobro activo solo se listan choferes vigentes (filtro + margen de reloj, reintento escalonado)
            val limite = membresia.limiteVigente(db, nivelMargen)
            if (!isAdded || _binding == null || generacion != generacionEscuchaChoferes) return@launch
            var q: com.google.firebase.firestore.Query = db.collection("choferes_activos").whereEqualTo("online", true)
            if (limite != null) q = q.whereGreaterThan("venceEl", limite)
            var registro: com.google.firebase.firestore.ListenerRegistration? = null
            registro = q.addSnapshotListener { snapshot, error ->
                if (!isAdded || _binding == null || generacion != generacionEscuchaChoferes) {
                    registro?.remove()   // se cierra ESTA escucha (antes se cerraba la que hubiera en el campo, y esta seguía viva)
                    return@addSnapshotListener
                }
                if (error != null) {
                    android.util.Log.e("ITAXI_MAP", "Error listening to active drivers: ${error.message}")
                    if (error.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                        nivelMargen < MARGENES_RELOJ_MS.lastIndex) {
                        startListeningActiveDrivers(nivelMargen + 1)
                    }
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val activeCount = snapshot.size()
                    binding.tvChoferesActivosCount.text = if (activeCount == 1) "1 Activo" else "$activeCount Activos"

                    if (::map.isInitialized) {
                        val activeUids = mutableSetOf<String>()
                        
                        for (doc in snapshot.documents) {
                            val uid = doc.id
                            activeUids.add(uid)
                            val lat = doc.getDouble("latitude")
                            val lng = doc.getDouble("longitude")
                            val nombre = doc.getString("nombre") ?: "Chofer iTaxi"
                            val placa = doc.getString("placa") ?: ""
                            
                            if (lat != null && lng != null) {
                                val point = GeoPoint(lat.toDouble(), lng.toDouble())
                                val marker = activeDriversMarkers[uid]
                                if (marker != null) {
                                    moverSuave(marker, point)
                                    marker.title = "🛺 $nombre ($placa)"
                                } else {
                                    // Spec 029: círculo con la foto (o la inicial), borde de la marca y el nombre; se dibuja UNA vez y solo se mueve
                                    val newMarker = Marker(map).apply {
                                        position = point
                                        setAnchor(Marker.ANCHOR_CENTER, MarcadorChofer.ANCLA_Y)
                                        title = "🛺 $nombre ($placa)"
                                        icon = MarcadorChofer.crear(requireContext(), nombre, null)
                                        setOnMarkerClickListener { _, _ -> mostrarHojaChofer(uid, nombre); true }
                                    }
                                    map.overlays.add(newMarker)
                                    activeDriversMarkers[uid] = newMarker
                                    cargarFotoChofer(uid, nombre, newMarker, point)
                                }
                            }
                        }
                        
                        // Remove offline drivers
                        val currentDrivers = activeDriversMarkers.keys.toSet()
                        for (uid in currentDrivers) {
                            if (!activeUids.contains(uid)) {
                                activeDriversMarkers[uid]?.let { map.overlays.remove(it) }
                                activeDriversMarkers.remove(uid)
                            }
                        }
                        
                        map.invalidate()
                    }
                }
            }
            if (generacion == generacionEscuchaChoferes) activeDriversListener = registro else registro?.remove()
        }
    }

    // ───────────── Spec 029: fotos de los choferes, hoja del chofer y viaje dirigido de 60 s ─────────────

    /** `fotoVersion` de cada chofer, leída UNA vez por sesión (opción A de la 0026, punto 7: `choferes_activos` no lleva la versión). */
    private val versionesAvatarChofer = mutableMapOf<String, String?>()
    private val fotoSolicitada = mutableSetOf<String>()
    private var esperaJob: kotlinx.coroutines.Job? = null
    private var dialogoEnviarATodos: androidx.appcompat.app.AlertDialog? = null

    /** Ícono del propio vecino (foto o inicial, aro de la marca, «Tú»), creado una vez por vista; solo se dibuja en su teléfono. */
    private var iconoVecino: android.graphics.drawable.Drawable? = null
    private val fotoDePasajeroPuesta = mutableSetOf<String>()

    private fun cargarMiFoto() {
        val miUid = auth.currentUser?.uid ?: return
        iconoDeUsuario(miUid, "", R.color.cruce_primary, getString(R.string.mapa_tu)) { icono ->
            iconoVecino = icono
            startMarker?.let {
                it.icon = icono
                it.setAnchor(Marker.ANCHOR_CENTER, MarcadorChofer.ANCLA_Y)
                it.title = getString(R.string.mapa_tu_descripcion)
            }
        }
    }

    /**
     * Ícono circular de un usuario (su avatar con la caché por versión, o su inicial). Lee `users/{uid}` **una vez por sesión** (se reutiliza la versión ya leída
     * del chofer) y el avatar sale de la caché de disco de Glide. [alListo] se llama en el hilo principal, solo si la vista sigue viva.
     */
    private fun iconoDeUsuario(uid: String, nombreRespaldo: String, colorAro: Int, etiqueta: String?, alListo: (android.graphics.drawable.Drawable) -> Unit) {
        viewLifecycleOwner.lifecycleScope.launch {
            var nombre = nombreRespaldo
            val version = if (versionesAvatarChofer.containsKey(uid)) versionesAvatarChofer[uid] else try {
                val doc = db.collection("users").document(uid).get().await()
                if (nombre.isBlank()) nombre = doc.getString("nombre").orEmpty()
                doc.getString("fotoVersion")
            } catch (e: Exception) { null }.also { versionesAvatarChofer[uid] = it }
            if (!isAdded || _binding == null) return@launch
            fun poner(foto: android.graphics.Bitmap?) {
                if (!isAdded || _binding == null) return
                alListo(MarcadorChofer.crear(requireContext(), nombre, foto, colorAro, etiqueta))
                if (::map.isInitialized) map.invalidate()
            }
            val imagen = com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(uid, version)
            if (imagen == null) { poner(null); return@launch }
            com.bumptech.glide.Glide.with(this@ITaxiMapFragment).asBitmap().load(imagen)
                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.DATA)
                .into(object : com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>(96, 96) {
                    override fun onResourceReady(resource: android.graphics.Bitmap, transition: com.bumptech.glide.request.transition.Transition<in android.graphics.Bitmap>?) = poner(resource)
                    override fun onLoadFailed(errorDrawable: android.graphics.drawable.Drawable?) = poner(null)
                    override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) = Unit
                })
        }
    }

    /** Durante un viaje aceptado, el chofer ve al pasajero con su foto en el punto de recojo (una vez por pasajero y vista). */
    private fun ponerFotoPasajero(uidPasajero: String, nombre: String) {
        if (uidPasajero.isBlank() || !fotoDePasajeroPuesta.add(uidPasajero)) return
        iconoDeUsuario(uidPasajero, nombre, R.color.cruce_primary, null) { icono ->
            startMarker?.let { it.icon = icono; it.setAnchor(Marker.ANCHOR_CENTER, MarcadorChofer.ANCLA_Y) }
        }
    }

    private fun cargarFotoChofer(uid: String, nombre: String, marcador: Marker, punto: GeoPoint) {
        // Tope de marcadores con foto (rendimiento): los primeros 30; el resto queda con la inicial
        if (fotoSolicitada.size >= com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.TOPE_MARCADORES_CON_FOTO || !fotoSolicitada.add(uid)) return
        viewLifecycleOwner.lifecycleScope.launch {
            val version = if (versionesAvatarChofer.containsKey(uid)) versionesAvatarChofer[uid] else try {
                db.collection("users").document(uid).get().await().getString("fotoVersion")
            } catch (e: Exception) { null }.also { versionesAvatarChofer[uid] = it }
            val imagen = com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(uid, version) ?: return@launch
            if (!isAdded || _binding == null) return@launch
            com.bumptech.glide.Glide.with(this@ITaxiMapFragment).asBitmap().load(imagen)
                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.DATA)
                .into(object : com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>(96, 96) {
                    override fun onResourceReady(resource: android.graphics.Bitmap, transition: com.bumptech.glide.request.transition.Transition<in android.graphics.Bitmap>?) {
                        if (!isAdded || _binding == null) return
                        marcador.icon = MarcadorChofer.crear(requireContext(), nombre, resource)   // el ícono se cambia UNA vez
                        if (::map.isInitialized) map.invalidate()
                    }
                    override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) = Unit
                })
        }
    }

    /** Hoja inferior al tocar un chofer: foto, nombre, vehículo, calificación (≥ 3 opiniones), «Pedir viaje» y «Abrir perfil». No lee nada privado. */
    private fun mostrarHojaChofer(uid: String, nombre: String) {
        if (!isAdded || _binding == null || isDriverMode) return
        val hoja = com.google.android.material.bottomsheet.BottomSheetDialog(requireContext())
        val v = com.cruceelmilagro.app.databinding.SheetChoferMapaBinding.inflate(layoutInflater)
        hoja.setContentView(v.root)
        v.tvChoferHojaNombre.text = nombre
        v.tvChoferHojaVehiculo.setText(R.string.mapa_sin_vehiculo)
        v.btnPedirViajeHoja.setOnClickListener { hoja.dismiss(); pedirViajeDirigido(uid, nombre, exigirDestino = true) }
        v.btnAbrirPerfilHoja.isEnabled = false
        hoja.show()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val u = db.collection("users").document(uid).get().await()
                val fotoVersion = u.getString("fotoVersion")
                versionesAvatarChofer[uid] = fotoVersion
                com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(uid, fotoVersion)?.let {
                    com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(v.ivChoferHoja, it, circulo = true)
                }
                val sol = db.collection("solicitudes_chofer").document(uid).get().await()
                val placa = sol.getString("placa").orEmpty()
                val vehiculo = listOf(sol.getString("modelo").orEmpty(), sol.getString("color").orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
                v.tvChoferHojaVehiculo.text = listOf(vehiculo.ifBlank { getString(R.string.mapa_sin_vehiculo) }, placa).filter { it.isNotBlank() }.joinToString(" · ")
                // Consulta de agregación: cuenta y promedio sin traer las reseñas (1 lectura por cada 1 000 documentos)
                val campoPromedio = com.google.firebase.firestore.AggregateField.average("rating")
                val agregado = db.collection("ratings").whereEqualTo("uidChofer", uid)
                    .aggregate(com.google.firebase.firestore.AggregateField.count(), campoPromedio)
                    .get(com.google.firebase.firestore.AggregateSource.SERVER).await()
                val cantidad = agregado.getLong(com.google.firebase.firestore.AggregateField.count())?.toInt() ?: 0
                val media = agregado.getDouble(campoPromedio) ?: 0.0
                val promedio = com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.promedioVisible(cantidad, media * cantidad)
                if (promedio != null) {
                    v.tvChoferHojaCalificacion.text = getString(R.string.mapa_calificacion, promedio, cantidad)
                    v.tvChoferHojaCalificacion.visibility = View.VISIBLE
                }
                v.btnAbrirPerfilHoja.isEnabled = true
                v.btnAbrirPerfilHoja.setOnClickListener {
                    hoja.dismiss()
                    findNavController().navigate(R.id.choferPerfilPublicoFragment, Bundle().apply {
                        putString("driverUid", uid)
                        putString("nombre", nombre)
                        putString("fotoAvatar", u.getString("choferVersion").orEmpty())
                        putString("placa", placa.ifBlank { "S/P" })
                        putString("vehiculo", vehiculo.ifBlank { "Mototaxi Activo" })
                        putString("fotoVersion", fotoVersion.orEmpty())
                        putDouble("rating", media)
                        putInt("resenasCount", cantidad)
                    })
                }
            } catch (e: Exception) {
                v.btnAbrirPerfilHoja.isEnabled = false
            }
        }
    }

    private fun prefsDirigido() = requireContext().getSharedPreferences("viaje_dirigido", android.content.Context.MODE_PRIVATE)

    /** «Pedir viaje» a un chofer concreto: el viaje nace con `choferPreferido` = su uid y empieza la espera de 60 s (guardada en el teléfono). */
    private fun pedirViajeDirigido(driverUid: String, driverNombre: String, exigirDestino: Boolean) {
        val destino = destinationMarker?.position
        if (destino == null && exigirDestino) {
            Toast.makeText(context, R.string.mapa_elige_destino, Toast.LENGTH_LONG).show()
            return
        }
        if (esperarUbicacionAntesDePedir()) return
        val origenGeo = com.google.firebase.firestore.GeoPoint(userLocation.latitude, userLocation.longitude)
        val destinoGeo = destino?.let { com.google.firebase.firestore.GeoPoint(it.latitude, it.longitude) }
            ?: com.google.firebase.firestore.GeoPoint(-7.3986, -79.4971)
        val descripcionStr = binding.etDescripcionViaje.text.toString()
        val miUid = auth.currentUser?.uid ?: return
        prefsDirigido().edit().putLong("inicio_$miUid", System.currentTimeMillis()).apply()
        Toast.makeText(context, "Solicitando viaje directo a: $driverNombre", Toast.LENGTH_SHORT).show()
        viewModel.solicitarMototaxi(binding.etDestino.text.toString(), origenGeo, destinoGeo, descripcionStr, driverUid)
    }

    /** En «Buscando» con un chofer preferido: «Esperando a <nombre> (n s)»; a los 60 s pregunta «¿Enviar a todos los choferes cercanos?». */
    private fun iniciarEsperaDirigida(viaje: com.cruceelmilagro.app.data.model.Viaje) {
        if (!com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.esperandoAlPreferido(viaje.choferPreferido, viaje.uidChofer, viaje.estado)) {
            detenerEsperaDirigida(); return
        }
        if (esperaJob?.isActive == true) return
        val clave = "inicio_${viaje.idViaje}"
        val prefs = prefsDirigido()
        if (!prefs.contains(clave)) prefs.edit().putLong(clave, System.currentTimeMillis()).apply()   // al reabrir sin la marca, cuenta desde ahora
        esperaJob = viewLifecycleOwner.lifecycleScope.launch {
            val nombre = try { db.collection("users").document(viaje.choferPreferido).get().await().getString("nombre") } catch (e: Exception) { null } ?: "el chofer"
            while (true) {
                if (_binding == null) return@launch
                when (val e = com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.estado(prefs.getLong(clave, System.currentTimeMillis()), System.currentTimeMillis())) {
                    is com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.Estado.Esperando ->
                        binding.tvBuscandoTexto.text = getString(R.string.mapa_esperando_a, nombre, e.segundos)
                    com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.Estado.Preguntar -> preguntarEnviarATodos(viaje, nombre, clave)
                }
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    private fun preguntarEnviarATodos(viaje: com.cruceelmilagro.app.data.model.Viaje, nombre: String, clave: String) {
        if (dialogoEnviarATodos?.isShowing == true || !isAdded) return
        binding.tvBuscandoTexto.text = getString(R.string.mapa_esperando_a, nombre, 0)
        dialogoEnviarATodos = androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.mapa_enviar_a_todos_titulo)
            .setMessage(getString(R.string.mapa_enviar_a_todos_texto, nombre))
            .setCancelable(false)
            .setPositiveButton(R.string.mapa_enviar_a_todos_si) { _, _ ->
                // Solo el pasajero puede quitar el chofer preferido; el viaje pasa a ser abierto
                db.collection("viajes").document(viaje.idViaje).update("choferPreferido", "")
                prefsDirigido().edit().remove(clave).apply()
                Toast.makeText(context, R.string.mapa_enviado_a_todos, Toast.LENGTH_LONG).show()
            }
            .setNeutralButton(R.string.mapa_enviar_a_todos_esperar) { _, _ ->
                prefsDirigido().edit().putLong(clave, System.currentTimeMillis()).apply()   // otros 60 s
            }
            .setNegativeButton(R.string.mapa_enviar_a_todos_cancelar) { _, _ ->
                prefsDirigido().edit().remove(clave).apply()
                viewModel.cancelarViaje()
            }
            .show()
    }

    private fun detenerEsperaDirigida() {
        esperaJob?.cancel(); esperaJob = null
        dialogoEnviarATodos?.dismiss(); dialogoEnviarATodos = null
        _binding?.tvBuscandoTexto?.setText(R.string.mapa_buscando)
    }

    private fun stopListeningActiveDrivers() {
        generacionEscuchaChoferes++   // invalida cualquier escucha que todavía se esté preparando
        activeDriversListener?.remove()
        activeDriversListener = null
        for (marker in activeDriversMarkers.values) {
            map.overlays.remove(marker)
        }
        activeDriversMarkers.clear()
        if (::map.isInitialized) {
            map.invalidate()
        }
    }

    /** Configura el botón superior según si el usuario ya es chofer autorizado. */
    private fun setupChoferButton() {
        // Estado por defecto: aún no es chofer → cuestionario.
        applyChoferButton(esChofer = false)
        val uid = auth.currentUser?.uid ?: return
        db.collection("users").document(uid).get().addOnSuccessListener { doc ->
            if (!isAdded || _binding == null) return@addOnSuccessListener
            val esChofer = doc.getBoolean("esChofer") ?: false
            applyChoferButton(esChofer)
        }
    }

    private fun applyChoferButton(esChofer: Boolean) {
        if (_binding == null) return
        if (esChofer) {
            binding.tvRegistrarChofer.text = "Mi taxi"
            binding.cvRegistrarChofer.setOnClickListener {
                if (isAdded) findNavController().navigate(R.id.choferPanelFragment)
            }
        } else {
            binding.tvRegistrarChofer.text = "Ser chofer"
            binding.cvRegistrarChofer.setOnClickListener {
                if (isAdded) findNavController().navigate(R.id.solicitudChoferFragment)
            }
        }
    }

    private fun checkLocationPermissions() {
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
            enableMyLocation()
        } else {
            requestPermissionLauncher.launch(permissions)
        }
    }

    private fun enableMyLocation() {
        try {
            val fineGranted = ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            
            val coarseGranted = ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            
            if (fineGranted || coarseGranted) {
                if (!tieneUbicacionReal && !isDriverMode) mostrarBuscandoUbicacion(true)
                // La posición guardada solo vale si es reciente (≤ 2 min) y precisa: si no, se espera la fresca (getCurrentLocation)
                fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    if (location != null && _binding != null) {
                        val edadNs = android.os.SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
                        if (UbicacionFresca.esUtil(edadNs, location.accuracy)) aplicarUbicacion(location.latitude, location.longitude, centrar = !tieneUbicacionReal)
                    }
                }
                pedirUbicacionFresca(centrar = !tieneUbicacionReal)
                // Iniciar actualizaciones de ubicación continuas en tiempo real
                startLocationUpdates()
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    /** Una posición fresca del GPS (alta precisión): la primera vez fija el punto de partida y centra el mapa. */
    private fun pedirUbicacionFresca(centrar: Boolean) {
        if (pidiendoUbicacion) return
        try {
            pidiendoUbicacion = true
            val token = com.google.android.gms.tasks.CancellationTokenSource()
            tokenUbicacion = token
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, token.token)
                .addOnSuccessListener { location ->
                    pidiendoUbicacion = false
                    if (location != null && _binding != null) aplicarUbicacion(location.latitude, location.longitude, centrar)
                }
                .addOnFailureListener { pidiendoUbicacion = false }
                .addOnCanceledListener { pidiendoUbicacion = false }
        } catch (e: SecurityException) {
            pidiendoUbicacion = false
        }
    }

    /** Fija la posición del pasajero (punto de partida), mueve su marcador y, si toca, centra el mapa; redibuja la ruta si ya hay destino. */
    private fun aplicarUbicacion(lat: Double, lng: Double, centrar: Boolean) {
        val nuevo = GeoPoint(lat, lng)
        userLocation = nuevo
        tieneUbicacionReal = true
        mostrarBuscandoUbicacion(false)
        startMarker?.position = nuevo
        startMarker?.setVisible(true)
        if (centrar) {
            map.controller.animateTo(nuevo)
            map.controller.setZoom(16.0)
            isFirstCameraUpdate = false
        }
        destinationMarker?.let { dest -> fetchRealRoute(nuevo, dest.position, updateEta = true) }
        map.invalidate()
    }

    /** «Buscando tu ubicación…»: se ve solo mientras se espera la primera posición fresca, y el pin de partida no se muestra en un lugar que no es el real. */
    private fun mostrarBuscandoUbicacion(buscando: Boolean) {
        val b = _binding ?: return
        b.cvBuscandoUbicacion.visibility = if (buscando) View.VISIBLE else View.GONE
        if (buscando) startMarker?.setVisible(false)
        map.invalidate()
    }

    private fun tienePermisoDeUbicacion(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Con permiso pero sin posición fresca todavía: no se pide el viaje (saldría de la posición por omisión). `true` = hay que esperar. */
    private fun esperarUbicacionAntesDePedir(): Boolean {
        if (isDriverMode || tieneUbicacionReal || !tienePermisoDeUbicacion()) return false
        Toast.makeText(context, R.string.mapa_espera_ubicacion, Toast.LENGTH_LONG).show()
        pedirUbicacionFresca(centrar = true)
        return true
    }

    private fun startLocationUpdates() {
        if (locationCallback != null) return // Ya está activo
        
        val fineGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        
        val coarseGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        
        if (!fineGranted && !coarseGranted) return
        
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000)
            .setMinUpdateIntervalMillis(3000)
            .build()

        // La creación del documento es del servicio del chofer (nombre y placa): aquí la primera escritura es update() y un set()
        // completo solo se usa de respaldo (NOT_FOUND o PERMISSION_DENIED, una vez; si falla, pausa)
        val planPosicion = com.cruceelmilagro.app.ui.chofer.PlanEscrituraPosicion(primeraEsSet = false)
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                if (!isAdded || _binding == null) {
                    stopLocationUpdates()
                    return
                }
                val location = locationResult.lastLocation ?: return
                val newPoint = GeoPoint(location.latitude, location.longitude)
                
                if (isDriverMode) {
                    // Conductor: Actualizar ubicación en Firebase para que el pasajero la vea en tiempo real
                    val uid = auth.currentUser?.uid
                    if (uid != null) {
                        val updates = hashMapOf<String, Any>(
                            "latitude" to location.latitude,
                            "longitude" to location.longitude,
                            "updatedAt" to System.currentTimeMillis()
                        )
                        val refChofer = db.collection("choferes_activos").document(uid)
                        // 20 m o 15 s, nunca más de una vez cada 5 s; el filtro es el mismo del servicio del chofer (no se suman)
                        val ahoraPos = System.currentTimeMillis()
                        val filtroPos = com.cruceelmilagro.app.ui.chofer.FiltroPosicion.compartido
                        if (filtroPos.toca(location.latitude, location.longitude, ahoraPos) && planPosicion.elegir(ahoraPos) != null) {
                            filtroPos.registrar(location.latitude, location.longitude, ahoraPos)
                            refChofer.update(updates)
                            .addOnFailureListener { e ->
                                // Solo si el documento no existe (el chofer se desconectó, o el admin lo borró por vencimiento) o las
                                // reglas lo niegan: UN set() de respaldo; un fallo de red no se respalda
                                if (!planPosicion.fallaUpdate(com.cruceelmilagro.app.ui.chofer.PosicionChofer.clasificar(e))) return@addOnFailureListener
                                val data = hashMapOf<String, Any>(
                                    "venceEl" to com.google.firebase.Timestamp(java.util.Date(membresia.perfil.value?.venceTaxiMs ?: 0L)),
                                    "uid" to uid,
                                    "latitude" to location.latitude,
                                    "longitude" to location.longitude,
                                    "online" to true,
                                    "updatedAt" to System.currentTimeMillis()
                                )
                                refChofer.set(data).addOnCompleteListener {
                                    planPosicion.terminoRespaldo(it.isSuccessful, System.currentTimeMillis())
                                }
                            }
                        }
                    }
                    
                    // Actualizar el marcador del conductor localmente
                    updateDriverMarker(newPoint)
                } else {
                    // Pasajero
                    // Evitar saturar la red (OSRM) recalculando ruta ante micromovimientos menores a 10 metros
                    val latDiff = Math.abs(userLocation.latitude - newPoint.latitude)
                    val lngDiff = Math.abs(userLocation.longitude - newPoint.longitude)
                    val movedSignificantly = latDiff > 0.00009 || lngDiff > 0.00009
                    
                    val eraLaPrimera = !tieneUbicacionReal
                    userLocation = newPoint
                    tieneUbicacionReal = true
                    if (eraLaPrimera) mostrarBuscandoUbicacion(false)
                    startMarker?.position = newPoint
                    startMarker?.setVisible(true)

                    if (isFirstCameraUpdate || eraLaPrimera) {
                        map.controller.animateTo(newPoint)
                        map.controller.setZoom(16.0)
                        isFirstCameraUpdate = false
                    }
                    
                    if (movedSignificantly) {
                        destinationMarker?.let { dest ->
                            fetchRealRoute(newPoint, dest.position, updateEta = true)
                        }
                    }
                }
                map.invalidate()
            }
        }
        
        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback!!,
                android.os.Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    private fun stopLocationUpdates() {
        locationCallback?.let { callback ->
            try {
                fusedLocationClient.removeLocationUpdates(callback)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            locationCallback = null
        }
    }

    private fun setMapLocked(locked: Boolean) {
        if (::map.isInitialized) {
            if (locked) {
                map.setOnTouchListener { _, _ -> true }
                map.setMultiTouchControls(false)
            } else {
                map.setOnTouchListener(null)
                map.setMultiTouchControls(true)
            }
        }
    }

    private fun drawRouteFallback(start: GeoPoint, end: GeoPoint) {
        routePolyline?.let { map.overlays.remove(it) }
        val polyline = Polyline(map)
        
        // Calcular punto medio con ligera curvatura para dar un estilo premium de ruta
        val midLat = (start.latitude + end.latitude) / 2.0
        val midLng = (start.longitude + end.longitude) / 2.0
        val midPoint = GeoPoint(midLat, midLng + 0.0015)
        
        polyline.setPoints(listOf(start, midPoint, end))
        polyline.outlinePaint.color = requireContext().cruceColor(R.color.cruce_primary) // Azul Premium
        polyline.outlinePaint.strokeWidth = 10f
        map.overlays.add(polyline)
        routePolyline = polyline
        
        // Reencuadrar cámara con zoom automático
        val points = listOf(start, end)
        val box = BoundingBox.fromGeoPoints(points)
        map.zoomToBoundingBox(box, true, 130)
        map.invalidate()
    }

    private fun fetchRealRoute(start: GeoPoint, end: GeoPoint, updateEta: Boolean = false) {
        lifecycleScope.launch {
            // Duración (segundos) de la ruta real, para calcular el ETA por distancia.
            var routeDurationSec = 0.0
            val points = withContext(Dispatchers.IO) {
                var conn: HttpURLConnection? = null
                try {
                    val urlString = String.format(
                        Locale.US,
                        "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                        start.longitude, start.latitude, end.longitude, end.latitude
                    )
                    val url = URL(urlString)
                    conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 6000
                    conn.readTimeout = 6000
                    
                    // Configurar headers para cumplir con la política de OSRM y evitar bloqueo 403
                    conn.setRequestProperty("User-Agent", "CruceElMilagroApp/${com.cruceelmilagro.app.BuildConfig.VERSION_NAME} (Android; com.cruceelmilagro.app)")
                    conn.setRequestProperty("Accept", "application/json")
                    
                    val responseCode = conn.responseCode
                    if (responseCode == 200) {
                        val text = conn.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(text)
                        val routes = json.optJSONArray("routes")
                        if (routes != null && routes.length() > 0) {
                            val route = routes.getJSONObject(0)
                            routeDurationSec = route.optDouble("duration", 0.0)
                            val geometry = route.getJSONObject("geometry")
                            val coordinates = geometry.getJSONArray("coordinates")
                            val geoPoints = mutableListOf<GeoPoint>()
                            for (i in 0 until coordinates.length()) {
                                val coord = coordinates.getJSONArray(i)
                                val lng = coord.getDouble(0)
                                val lat = coord.getDouble(1)
                                geoPoints.add(GeoPoint(lat, lng))
                            }
                            geoPoints
                        } else {
                            android.util.Log.e("OSRM_ROUTING", "No routes found in response")
                            null
                        }
                    } else {
                        android.util.Log.e("OSRM_ROUTING", "OSRM server returned error code: $responseCode")
                        val errorText = conn.errorStream?.bufferedReader()?.use { it.readText() }
                        android.util.Log.e("OSRM_ROUTING", "OSRM error body: $errorText")
                        null
                    }
                } catch (e: Exception) {
                    android.util.Log.e("OSRM_ROUTING", "Error fetching real route: ${e.message}", e)
                    null
                } finally {
                    conn?.disconnect()
                }
            }

            if (points != null && points.isNotEmpty()) {
                routePolyline?.let { map.overlays.remove(it) }
                val polyline = Polyline(map)
                polyline.setPoints(points)
                polyline.outlinePaint.color = requireContext().cruceColor(R.color.cruce_primary) // Azul Premium
                polyline.outlinePaint.strokeWidth = 10f
                map.overlays.add(polyline)
                routePolyline = polyline

                // Reencuadrar cámara con zoom automático
                val box = BoundingBox.fromGeoPoints(points)
                map.zoomToBoundingBox(box, true, 130)
                map.invalidate()

                if (updateEta) {
                    // Tiempo real de la ruta (OSRM) o, si falta, estimado por distancia.
                    val minutos = if (routeDurationSec > 0) {
                        Math.ceil(routeDurationSec / 60.0).toInt()
                    } else {
                        estimarMinutosPorDistancia(start, end)
                    }
                    viewModel.actualizarTiempoEstimado(minutos)
                }
            } else {
                // Fallback a trazado directo si la API OSRM falla o no hay conexión
                drawRouteFallback(start, end)
                if (updateEta) {
                    viewModel.actualizarTiempoEstimado(estimarMinutosPorDistancia(start, end))
                }
            }
        }
    }

    /** Estima minutos de viaje en mototaxi a partir de la distancia en línea recta. */
    private fun estimarMinutosPorDistancia(start: GeoPoint, end: GeoPoint): Int {
        val resultados = FloatArray(1)
        android.location.Location.distanceBetween(
            start.latitude, start.longitude, end.latitude, end.longitude, resultados
        )
        val metros = resultados[0]
        // Factor 1.3 para aproximar el recorrido por calles; velocidad media mototaxi ~22 km/h.
        val km = (metros / 1000.0) * 1.3
        val minutos = Math.ceil(km / 22.0 * 60.0).toInt()
        return minutos.coerceIn(1, 120)
    }

    private fun onMapClicked(p: GeoPoint) {
        // Solo permitir cambiar destino si el estado actual es Idle o Cotizado
        val currentState = viewModel.viajeState.value
        if (currentState !is ITaxiState.Idle && currentState !is ITaxiState.Cotizado) {
            return
        }

        // Remover el marcador de destino previo
        destinationMarker?.let { map.overlays.remove(it) }
        
        // Crear nuevo marcador de destino rojo con pin vectorial estilizado
        val destPinDrawable = ResourcesCompat.getDrawable(resources, R.drawable.ic_pin, null)?.mutate()?.apply {
            DrawableCompat.setTint(this, requireContext().cruceColor(R.color.cruce_error)) // Rojo Acento
        }
        
        val marker = Marker(map).apply {
            position = p
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            title = "🏁 Destino Seleccionado"
            icon = destPinDrawable
        }
        map.overlays.add(marker)
        destinationMarker = marker
        
        // Trazar ruta real por calles (o fallback) al destino cliqueado
        fetchRealRoute(userLocation, p, updateEta = true)
        
        // Obtener dirección con Geocoder y fallback geográfico robusto
        val address = try {
            val geocoder = Geocoder(requireContext(), Locale.getDefault())
            val addresses = geocoder.getFromLocation(p.latitude, p.longitude, 1)
            if (!addresses.isNullOrEmpty()) {
                addresses[0].getAddressLine(0) ?: "${addresses[0].thoroughfare ?: ""}, ${addresses[0].locality ?: ""}"
            } else {
                val city = getClosestCity(p.latitude, p.longitude)
                "$city - Punto (${String.format(Locale.US, "%.4f, %.4f", p.latitude, p.longitude)})"
            }
        } catch (e: Exception) {
            val city = getClosestCity(p.latitude, p.longitude)
            "$city - Punto (${String.format(Locale.US, "%.4f, %.4f", p.latitude, p.longitude)})"
        }
        
        binding.etDestino.setText(address)
    }

    private fun getClosestCity(lat: Double, lng: Double): String {
        // Coordenadas de los centros urbanos permitidos
        val milagroLat = -7.3986
        val milagroLng = -79.4971
        val pacasmayoLat = -7.4006
        val pacasmayoLng = -79.5718
        val sanPedroLat = -7.4333
        val sanPedroLng = -79.5050
        
        val distMilagro = Math.hypot(lat - milagroLat, lng - milagroLng)
        val distPacasmayo = Math.hypot(lat - pacasmayoLat, lng - pacasmayoLng)
        val distSanPedro = Math.hypot(lat - sanPedroLat, lng - sanPedroLng)
        
        return when {
            distMilagro < distPacasmayo && distMilagro < distSanPedro -> "Cruce el Milagro"
            distPacasmayo < distMilagro && distPacasmayo < distSanPedro -> "Pacasmayo"
            else -> "San Pedro de Lloc"
        }
    }

    private fun setupInputListeners() {
        binding.etDestino.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val destino = s.toString()
                if (destino.length > 3) {
                    viewModel.calcularRuta(destino)
                } else {
                    viewModel.resetViaje()
                }
            }
        })

        binding.btnPrecioMenos.setOnClickListener {
            val nuevoPrecio = (viewModel.currentPrecioPropuesto - 0.50).coerceAtLeast(2.50)
            viewModel.updatePrecioPropuesto(nuevoPrecio)
        }

        binding.btnPrecioMas.setOnClickListener {
            val nuevoPrecio = viewModel.currentPrecioPropuesto + 0.50
            viewModel.updatePrecioPropuesto(nuevoPrecio)
        }

        binding.btnSolicitar.setOnClickListener {
            if (esperarUbicacionAntesDePedir()) return@setOnClickListener
            val origenGeo = com.google.firebase.firestore.GeoPoint(userLocation.latitude, userLocation.longitude)
            val destinoGeo = destinationMarker?.position?.let {
                com.google.firebase.firestore.GeoPoint(it.latitude, it.longitude)
            } ?: com.google.firebase.firestore.GeoPoint(-7.3986, -79.4971)
            val descripcionStr = binding.etDescripcionViaje.text.toString()
            viewModel.solicitarMototaxi(binding.etDestino.text.toString(), origenGeo, destinoGeo, descripcionStr)
        }

        binding.btnPasajeroAceptarChofer.setOnClickListener {
            viewModel.aceptarContraoferta()
        }

        binding.btnPasajeroContraofertar.setOnClickListener {
            val defaultPrice = viewModel.currentPrecioPropuesto
            val inputEdit = android.widget.EditText(requireContext()).apply {
                nunito()
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                setText(String.format(Locale.US, "%.2f", defaultPrice))
                setSelection(text.length)
                setPadding(48, 40, 48, 40)
            }
            androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle("Tu contraoferta")
                .setMessage("Ingresa el precio que deseas proponer al chofer:")
                .setView(inputEdit)
                .setPositiveButton("Enviar") { _, _ ->
                    val typedPrice = inputEdit.text.toString().toDoubleOrNull()
                    if (typedPrice != null && typedPrice > 0) {
                        viewModel.contraofertarPasajero(typedPrice)
                    } else {
                        Toast.makeText(context, "Precio inválido", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        
        binding.btnCancelarBusqueda.setOnClickListener {
            viewModel.cancelarViaje()
        }
        
        binding.btnCancelarViaje.setOnClickListener {
            viewModel.cancelarViaje()
        }

        binding.btnBuscarManual.setOnClickListener {
            findNavController().navigate(R.id.choferesDisponiblesFragment)
        }

        // Escuchar el chofer seleccionado de la lista manual
        findNavController().currentBackStackEntry?.savedStateHandle?.getLiveData<String>("selectedDriverUid")
            ?.observe(viewLifecycleOwner) { driverUid ->
                if (!driverUid.isNullOrEmpty()) {
                    val driverNombre = findNavController().currentBackStackEntry?.savedStateHandle?.get<String>("selectedDriverNombre") ?: ""
                    
                    // Limpiar la selección de vuelta para evitar re-gatillar
                    findNavController().currentBackStackEntry?.savedStateHandle?.remove<String>("selectedDriverUid")
                    findNavController().currentBackStackEntry?.savedStateHandle?.remove<String>("selectedDriverNombre")
                    
                    // Proceder con la solicitud directa de viaje (spec 029: viaje dirigido con 60 s de espera)
                    pedirViajeDirigido(driverUid, driverNombre, exigirDestino = false)
                }
            }
    }

    private fun setupObservers() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.viajeState.collect { state ->
                if (isDriverMode) return@collect
                if (state !is ITaxiState.Buscando) detenerEsperaDirigida()
                when (state) {
                    is ITaxiState.Idle -> {
                        binding.llCotizacion.visibility = View.GONE
                        binding.btnPrecioMenos.visibility = View.VISIBLE
                        binding.btnPrecioMas.visibility = View.VISIBLE
                        binding.btnSolicitar.isEnabled = false
                        binding.btnSolicitar.visibility = View.VISIBLE
                        binding.btnBuscarManual.isEnabled = false
                        binding.btnBuscarManual.visibility = View.VISIBLE
                        binding.btnCancelarBusqueda.visibility = View.GONE
                        binding.cvBuscandoStatus.visibility = View.GONE
                        binding.llRequestRide.visibility = View.VISIBLE
                        binding.llActiveRide.visibility = View.GONE
                        binding.llNegociacion.visibility = View.GONE
                        binding.etDestino.isEnabled = true
                        binding.etDescripcionViaje.setText("")
                        
                        driverLocationListener?.remove()
                        driverLocationListener = null
                        
                        setMapLocked(false)
                        
                        // Limpiar marcadores de destino y polylines de ruta al regresar a reposo
                        if (::map.isInitialized) {
                            destinationMarker?.let { 
                                map.overlays.remove(it)
                                destinationMarker = null
                            }
                            routePolyline?.let { 
                                map.overlays.remove(it)
                                routePolyline = null
                            }
                            driverPolyline?.let {
                                map.overlays.remove(it)
                                driverPolyline = null
                            }
                            driverMarker?.let {
                                map.overlays.remove(it)
                                driverMarker = null
                            }
                            map.controller.animateTo(userLocation)
                            map.controller.setZoom(16.0)
                            map.invalidate()
                        }
                    }
                    is ITaxiState.Cotizado -> {
                        binding.llCotizacion.visibility = View.VISIBLE
                        binding.btnPrecioMenos.visibility = View.VISIBLE
                        binding.btnPrecioMas.visibility = View.VISIBLE
                        binding.tvPrecio.text = "S/ %.2f".format(state.precio)
                        binding.tvTiempo.text = "${state.minutos} min"
                        binding.btnSolicitar.isEnabled = true
                        binding.btnSolicitar.visibility = View.VISIBLE
                        binding.btnBuscarManual.isEnabled = true
                        binding.btnBuscarManual.visibility = View.VISIBLE
                        binding.btnCancelarBusqueda.visibility = View.GONE
                        binding.llNegociacion.visibility = View.GONE
                        bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
                        binding.etDestino.isEnabled = true
                        
                        setMapLocked(false)
                    }
                    is ITaxiState.Buscando -> {
                        iniciarEsperaDirigida(state.viaje)
                        binding.cvBuscandoStatus.visibility = View.VISIBLE
                        binding.btnSolicitar.visibility = View.GONE
                        binding.btnBuscarManual.visibility = View.GONE
                        binding.btnCancelarBusqueda.visibility = View.VISIBLE
                        binding.etDestino.isEnabled = false
                        
                        binding.llCotizacion.visibility = View.GONE
                        binding.llNegociacion.visibility = View.VISIBLE
                        binding.llContraofertaPasajeroControles.visibility = View.GONE
                        
                        val histText = state.viaje.historialNegociacion.joinToString("\n")
                        binding.tvHistorialNegociacion.text = histText
                        
                        setMapLocked(true)
                        
                        // Asegurar visualización de marcadores y ruta azul en búsqueda activa
                        val origenGeo = state.viaje.origen
                        val destinoGeo = state.viaje.destino
                        if (origenGeo != null && destinoGeo != null) {
                            val startPt = GeoPoint(origenGeo.latitude, origenGeo.longitude)
                            val endPt = GeoPoint(destinoGeo.latitude, destinoGeo.longitude)
                            drawPoint1AndPoint2(startPt, endPt)
                        }
                    }
                    is ITaxiState.ContraofertaRecibida -> {
                        binding.cvBuscandoStatus.visibility = View.GONE
                        binding.btnSolicitar.visibility = View.GONE
                        binding.btnBuscarManual.visibility = View.GONE
                        binding.btnCancelarBusqueda.visibility = View.VISIBLE
                        binding.etDestino.isEnabled = false
                        
                        binding.llCotizacion.visibility = View.GONE
                        binding.llNegociacion.visibility = View.VISIBLE
                        binding.llContraofertaPasajeroControles.visibility = View.VISIBLE
                        
                        val propChofer = state.viaje.precioPropuestoChofer
                        binding.tvOfertaChoferMensaje.text = "¡El chofer propone S/ %.2f!".format(propChofer)
                        binding.btnPasajeroAceptarChofer.text = "Aceptar S/ %.2f".format(propChofer)
                        
                        val histText = state.viaje.historialNegociacion.joinToString("\n")
                        binding.tvHistorialNegociacion.text = histText
                        
                        setMapLocked(true)
                        
                        // Asegurar visualización de marcadores y ruta azul en contraoferta recibida
                        val origenGeo = state.viaje.origen
                        val destinoGeo = state.viaje.destino
                        if (origenGeo != null && destinoGeo != null) {
                            val startPt = GeoPoint(origenGeo.latitude, origenGeo.longitude)
                            val endPt = GeoPoint(destinoGeo.latitude, destinoGeo.longitude)
                            drawPoint1AndPoint2(startPt, endPt)
                        }
                    }
                    is ITaxiState.EnCamino -> {
                        binding.cvBuscandoStatus.visibility = View.GONE
                        binding.llRequestRide.visibility = View.GONE
                        binding.llActiveRide.visibility = View.VISIBLE
                        binding.tvEstadoViaje.text = "🛺 Chofer en camino"
                        binding.tvChoferNombre.text = state.nombreChofer
                        binding.tvChoferPlaca.text = state.placa
                        binding.tvChoferVehiculo.text = "🏍️ " + state.viaje.choferVehiculo.ifBlank { "Mototaxi" }
                        
                        binding.btnContactarChofer.setOnClickListener {
                            Toast.makeText(context, "Obteniendo datos de contacto del chofer...", Toast.LENGTH_SHORT).show()
                        }
                        
                        // Cargar la foto de perfil del chofer desde Firestore
                        val choferUid = state.viaje.uidChofer
                        if (choferUid.isNotEmpty()) {
                            db.collection("users").document(choferUid).get().addOnSuccessListener { uDoc ->
                                if (isAdded && _binding != null && uDoc != null && uDoc.exists()) {
                                    val fotoChofer = com.cruceelmilagro.app.data.imagenes.Imagenes.chofer(choferUid, uDoc.getString("choferVersion"))
                                    if (fotoChofer != null) {
                                        binding.ivChoferAvatar.imageTintList = null
                                        binding.ivChoferAvatar.clearColorFilter()
                                        binding.ivChoferAvatar.setPadding(0, 0, 0, 0)
                                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivChoferAvatar, fotoChofer)
                                    } else {
                                        binding.ivChoferAvatar.setImageResource(R.drawable.ic_person)
                                        val p = (12 * resources.displayMetrics.density).toInt()
                                        binding.ivChoferAvatar.setPadding(p, p, p, p)
                                        binding.ivChoferAvatar.imageTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_success))
                                    }
                                    
                                    // Spec 010: el teléfono del chofer viene del viaje (lo copia él al aceptar), no de su perfil
                                    val telefono = state.viaje.telefonoChofer
                                    binding.btnContactarChofer.visibility = if (telefono.isNotEmpty()) View.VISIBLE else View.GONE
                                    binding.btnContactarChofer.setOnClickListener {
                                        if (telefono.isNotEmpty()) {
                                            Toast.makeText(context, "Llamando al chofer...", Toast.LENGTH_SHORT).show()
                                            try {
                                                val intent = android.content.Intent(android.content.Intent.ACTION_DIAL).apply {
                                                    data = android.net.Uri.parse("tel:$telefono")
                                                }
                                                startActivity(intent)
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "No se pudo abrir el teclado de marcación", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            Toast.makeText(context, "El chofer no tiene un teléfono registrado", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        }
                        
                        setMapLocked(false)
                        
                        // Detener escucha de otros choferes
                        stopListeningActiveDrivers()
                        
                        // Extraer coordenadas del viaje y dibujar en el mapa
                        val origenGeo = state.viaje.origen
                        val destinoGeo = state.viaje.destino
                        if (origenGeo != null && destinoGeo != null) {
                            val startPt = GeoPoint(origenGeo.latitude, origenGeo.longitude)
                            val endPt = GeoPoint(destinoGeo.latitude, destinoGeo.longitude)
                            
                            drawPoint1AndPoint2(startPt, endPt)
                            
                            if (state.viaje.uidChofer.isNotEmpty()) {
                                startTrackingDriverLocation(state.viaje.uidChofer, startPt, endPt, state.viaje.choferNombre)
                            }
                        }
                    }
                    is ITaxiState.CalificarChofer -> {
                        binding.cvBuscandoStatus.visibility = View.GONE
                        binding.llRequestRide.visibility = View.GONE
                        binding.llActiveRide.visibility = View.GONE
                        binding.llNegociacion.visibility = View.GONE
                        
                        driverLocationListener?.remove()
                        driverLocationListener = null
                        
                        setMapLocked(false)
                        
                        showRatingDialog(state.uidChofer, state.nombreChofer)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::map.isInitialized) {
            map.onResume()
        }
        // Recargar ubicación real al resumir
        if (::fusedLocationClient.isInitialized) {
            enableMyLocation()
        }
        startListeningActiveDrivers()
    }

    override fun onPause() {
        stopLocationUpdates()
        stopListeningActiveDrivers()
        driverLocationListener?.remove()
        driverLocationListener = null
        activeViajeListener?.remove()
        activeViajeListener = null
        super.onPause()
        if (::map.isInitialized) {
            map.onPause()
        }
    }

    private fun setupDriverModeUi() {
        binding.llRequestRide.visibility = View.GONE
        binding.llActiveRide.visibility = View.VISIBLE
        binding.cvBuscandoStatus.visibility = View.GONE
        
        binding.tvEstadoViaje.text = "Navegación del Viaje"
        binding.tvChoferNombre.text = "Pasajero"
        binding.tvChoferPlaca.text = "S/ 0.00"
        
        // Style right button as Finalizar Viaje
        binding.btnCancelarViaje.text = "Finalizar Viaje"
        estiloBoton(binding.btnCancelarViaje, R.color.cruce_error, R.color.cruce_on_error)
        
        binding.btnCancelarViaje.setOnClickListener {
            viajeId?.let { vId ->
                db.collection("viajes").document(vId).update("estado", "Finalizado")
                    .addOnSuccessListener {
                        Toast.makeText(context, "Viaje Finalizado", Toast.LENGTH_SHORT).show()
                        if (isAdded) {
                            findNavController().navigateUp()
                        }
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(context, "Error al finalizar viaje: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
            }
        }
        
        // Spec 010: el botón solo aparece cuando el viaje trae el teléfono de la otra parte (antes marcaba un número fijo)
        binding.btnContactarChofer.text = "Contactar"
        binding.btnContactarChofer.visibility = View.GONE
        
        bottomSheetBehavior = BottomSheetBehavior.from(binding.bottomSheet)
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
        
        binding.fabBack.setOnClickListener {
            if (isAdded) {
                findNavController().navigateUp()
            }
        }
    }

    private fun startListeningActiveViaje() {
        val vId = viajeId ?: return
        activeViajeListener?.remove()
        activeViajeListener = db.collection("viajes").document(vId)
            .addSnapshotListener { snapshot, error ->
                if (!isAdded || _binding == null) {
                    activeViajeListener?.remove()
                    activeViajeListener = null
                    return@addSnapshotListener
                }
                if (error != null) return@addSnapshotListener
                val viaje = snapshot?.toObject(com.cruceelmilagro.app.data.model.Viaje::class.java)
                if (viaje != null) {
                    if (viaje.estado == "Finalizado" || viaje.estado == "Cancelado") {
                        Toast.makeText(context, "El viaje ha sido finalizado o cancelado.", Toast.LENGTH_SHORT).show()
                        if (isAdded) {
                            findNavController().navigateUp()
                        }
                        return@addSnapshotListener
                    }
                    
                    val isPending = viaje.estado == "Solicitado" || viaje.estado == "ContraofertaPasajero" || viaje.estado == "ContraofertaChofer"
                    
                    if (isPending) {
                        // Modo Previsualización / Negociación antes de aceptar
                        binding.tvEstadoViaje.text = "Previsualización del Viaje"
                        
                        val precioPropuesto = if (viaje.ultimoProponente == "Chofer") viaje.precioPropuestoChofer else viaje.precioPropuestoPasajero
                        binding.tvChoferPlaca.text = "S/ %.2f".format(precioPropuesto)
                        binding.tvChoferVehiculo.text = "📝 " + viaje.descripcion.ifBlank { "Sin descripción" }
                        
                        if (viaje.estado == "ContraofertaChofer") {
                            // Esperando respuesta del pasajero
                            binding.btnContactarChofer.visibility = View.GONE
                            binding.btnCancelarViaje.text = "Esperando cliente..."
                            estiloBoton(binding.btnCancelarViaje, R.color.cruce_surface_variant, R.color.cruce_text_secondary)
                            binding.btnCancelarViaje.setOnClickListener(null)
                            binding.btnCancelarViaje.isEnabled = false
                        } else {
                            // Solicitado o ContraofertaPasajero -> Mostrar Contraofertar y Aceptar
                            binding.btnContactarChofer.visibility = View.VISIBLE
                            binding.btnContactarChofer.text = "Contraofertar"
                            estiloBoton(binding.btnContactarChofer, R.color.cruce_primary_container, R.color.cruce_on_primary_container)
                            binding.btnContactarChofer.setOnClickListener {
                                val defaultPrice = if (viaje.ultimoProponente == "Chofer") viaje.precioPropuestoChofer else viaje.precioPropuestoPasajero
                                val inputEdit = android.widget.EditText(requireContext()).apply {
                                    nunito()
                                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                                    setText(String.format(Locale.US, "%.2f", defaultPrice))
                                    setSelection(text.length)
                                    setPadding(48, 40, 48, 40)
                                }
                                androidx.appcompat.app.AlertDialog.Builder(requireContext())
                                    .setTitle("Proponer Contraoferta")
                                    .setMessage("Ingresa el precio que deseas proponer al cliente:")
                                    .setView(inputEdit)
                                    .setPositiveButton("Enviar") { _, _ ->
                                        val typedPrice = inputEdit.text.toString().toDoubleOrNull()
                                        if (typedPrice != null && typedPrice > 0) {
                                            enviarContraofertaDesdeMapa(viaje, typedPrice)
                                        } else {
                                            Toast.makeText(context, "Precio inválido", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .setNegativeButton("Cancelar", null)
                                    .show()
                            }
                            
                            binding.btnCancelarViaje.isEnabled = true
                            binding.btnCancelarViaje.text = "Aceptar S/ %.2f".format(precioPropuesto)
                            estiloBoton(binding.btnCancelarViaje, R.color.cruce_primary, R.color.cruce_on_primary)
                            binding.btnCancelarViaje.setOnClickListener {
                                aceptarViajeDesdeMapa(viaje, precioPropuesto)
                            }
                        }
                    } else {
                        // Viaje Activo (Aceptado o EnCamino)
                        if (isDriverMode) {
                            binding.tvEstadoViaje.text = "Navegación del Viaje"
                            binding.tvChoferVehiculo.text = "📝 " + viaje.descripcion.ifBlank { "Sin descripción" }
                        } else {
                            binding.tvEstadoViaje.text = "🛺 Chofer en camino"
                            binding.tvChoferVehiculo.text = "🏍️ " + viaje.choferVehiculo.ifBlank { "Mototaxi" }
                        }
                        
                        val precio = viaje.precioFinal
                        binding.tvChoferPlaca.text = "S/ %.2f".format(precio)
                        
                        binding.btnContactarChofer.visibility = View.VISIBLE
                        binding.btnContactarChofer.text = "Contactar"
                        estiloBoton(binding.btnContactarChofer, R.color.cruce_surface_variant, R.color.cruce_text_primary)
                        binding.btnContactarChofer.setOnClickListener {
                            Toast.makeText(context, "Obteniendo datos de contacto del pasajero...", Toast.LENGTH_SHORT).show()
                        }
                        
                        binding.btnCancelarViaje.isEnabled = true
                        binding.btnCancelarViaje.text = "Finalizar Viaje"
                        estiloBoton(binding.btnCancelarViaje, R.color.cruce_error, R.color.cruce_on_error)
                        binding.btnCancelarViaje.setOnClickListener {
                            db.collection("viajes").document(viaje.idViaje).update("estado", "Finalizado")
                                .addOnSuccessListener {
                                    Toast.makeText(context, "Viaje Finalizado", Toast.LENGTH_SHORT).show()
                                    if (isAdded) {
                                        findNavController().navigateUp()
                                    }
                                }
                                .addOnFailureListener { e ->
                                    Toast.makeText(context, "Error al finalizar viaje: ${e.message}", Toast.LENGTH_SHORT).show()
                                }
                        }
                    }
                    
                    db.collection("users").document(viaje.uidPasajero).get()
                        .addOnSuccessListener { uDoc ->
                            if (isAdded && _binding != null && uDoc != null && uDoc.exists()) {
                                binding.tvChoferNombre.text = uDoc.getString("nombre") ?: "Pasajero"
                                
                                // Cargar la foto de perfil del PASAJERO (perfil de ciudadano) en modo chofer
                                if (isDriverMode) {
                                    val fotoPasajero = com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(viaje.uidPasajero, uDoc.getString("fotoVersion"))
                                    if (fotoPasajero != null) {
                                        binding.ivChoferAvatar.imageTintList = null
                                        binding.ivChoferAvatar.clearColorFilter()
                                        binding.ivChoferAvatar.setPadding(0, 0, 0, 0)
                                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivChoferAvatar, fotoPasajero, circulo = true)
                                    } else {
                                        binding.ivChoferAvatar.setImageResource(R.drawable.ic_person)
                                        val p = (12 * resources.displayMetrics.density).toInt()
                                        binding.ivChoferAvatar.setPadding(p, p, p, p)
                                        binding.ivChoferAvatar.imageTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_success))
                                    }
                                }
                                
                                // Spec 010: el teléfono del pasajero viene del viaje (lo copia él al solicitar), no de su perfil
                                val telefono = viaje.telefonoPasajero
                                binding.btnContactarChofer.visibility = if (telefono.isNotEmpty()) View.VISIBLE else View.GONE
                                binding.btnContactarChofer.setOnClickListener {
                                    if (telefono.isNotEmpty()) {
                                        Toast.makeText(context, "Llamando al pasajero...", Toast.LENGTH_SHORT).show()
                                        try {
                                            val intent = android.content.Intent(android.content.Intent.ACTION_DIAL).apply {
                                                data = android.net.Uri.parse("tel:$telefono")
                                            }
                                            startActivity(intent)
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "No se pudo abrir el teclado de marcación", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        Toast.makeText(context, "El pasajero no tiene un teléfono registrado", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    
                    val origenGeo = viaje.origen
                    val destinoGeo = viaje.destino
                    if (origenGeo != null && destinoGeo != null) {
                        val startPt = GeoPoint(origenGeo.latitude, origenGeo.longitude)
                        val endPt = GeoPoint(destinoGeo.latitude, destinoGeo.longitude)
                        
                        drawPoint1AndPoint2(startPt, endPt)
                        ponerFotoPasajero(viaje.uidPasajero, viaje.pasajeroNombre)
                        
                        // Centrar la cámara inmediatamente al cargar los datos del viaje activo
                        if (isFirstCameraUpdate) {
                            adjustCameraToFitPoints(listOf(startPt, endPt))
                            isFirstCameraUpdate = false
                        }
                        
                        // En modo chofer, driverUid es el del usuario actual
                        val currentUid = auth.currentUser?.uid ?: "mock_driver"
                        startTrackingDriverLocation(currentUid, startPt, endPt)
                    }
                }
            }
    }

    private fun aceptarViajeDesdeMapa(viaje: com.cruceelmilagro.app.data.model.Viaje, precio: Double) {
        val currentUid = auth.currentUser?.uid ?: "mock_driver"
        
        db.collection("users").document(currentUid).get().addOnSuccessListener { userDoc ->
            val realName = userDoc.getString("nombre") 
                ?: auth.currentUser?.displayName 
                ?: "Chofer iTaxi"
                
            db.collection("solicitudes_chofer").document(currentUid).get().addOnSuccessListener { solicDoc ->
                val realPlaca = solicDoc.getString("placa") ?: ""
                val modelo = solicDoc.getString("modelo") ?: ""
                val color = solicDoc.getString("color") ?: ""
                val realVehiculo = if (modelo.isNotEmpty() || color.isNotEmpty()) {
                    "$modelo $color".trim()
                } else {
                    ""
                }
                
                val nuevoHistorialMessage = "Chofer aceptó la oferta de S/ %.2f desde el mapa".format(precio)
                val hist = viaje.historialNegociacion.toMutableList().apply {
                    add(nuevoHistorialMessage)
                }
                val updatedViaje = viaje.copy(
                    estado = "Aceptado",
                    uidChofer = currentUid,
                    choferNombre = realName,
                    choferPlaca = realPlaca,
                    choferVehiculo = realVehiculo,
                    precioFinal = precio,
                    historialNegociacion = hist,
                    ultimoProponente = "Chofer",
                    telefonoChofer = viewModel.telefonoPropio
                )
                db.collection("viajes").document(viaje.idViaje).set(updatedViaje)
                    .addOnSuccessListener {
                        Toast.makeText(context, "Viaje aceptado con éxito", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(context, "Error al aceptar viaje: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
            }
        }
    }

    private fun enviarContraofertaDesdeMapa(viaje: com.cruceelmilagro.app.data.model.Viaje, precioContra: Double) {
        val currentUid = auth.currentUser?.uid ?: "mock_driver"
        
        db.collection("users").document(currentUid).get().addOnSuccessListener { userDoc ->
            val realName = userDoc.getString("nombre") 
                ?: auth.currentUser?.displayName 
                ?: "Chofer iTaxi"
                
            db.collection("solicitudes_chofer").document(currentUid).get().addOnSuccessListener { solicDoc ->
                val realPlaca = solicDoc.getString("placa") ?: ""
                val modelo = solicDoc.getString("modelo") ?: ""
                val color = solicDoc.getString("color") ?: ""
                val realVehiculo = if (modelo.isNotEmpty() || color.isNotEmpty()) {
                    "$modelo $color".trim()
                } else {
                    ""
                }
                
                val nuevoHistorialMessage = "Chofer contraofertó S/ %.2f desde el mapa".format(precioContra)
                val hist = viaje.historialNegociacion.toMutableList().apply {
                    add(nuevoHistorialMessage)
                }
                val updatedViaje = viaje.copy(
                    estado = "ContraofertaChofer",
                    uidChofer = currentUid,
                    choferNombre = realName,
                    choferPlaca = realPlaca,
                    choferVehiculo = realVehiculo,
                    precioPropuestoChofer = precioContra,
                    historialNegociacion = hist,
                    ultimoProponente = "Chofer",
                    telefonoChofer = viewModel.telefonoPropio
                )
                db.collection("viajes").document(viaje.idViaje).set(updatedViaje)
                    .addOnSuccessListener {
                        Toast.makeText(context, "Contraoferta enviada con éxito", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(context, "Error al enviar contraoferta: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
            }
        }
    }

    private fun drawPoint1AndPoint2(startPt: GeoPoint, endPt: GeoPoint) {
        if (startMarker == null) {
            val startPinDrawable = ResourcesCompat.getDrawable(resources, R.drawable.ic_pin, null)?.mutate()?.apply {
                androidx.core.graphics.drawable.DrawableCompat.setTint(this, requireContext().cruceColor(R.color.cruce_primary)) // Azul Premium
            }
            startMarker = Marker(map).apply {
                position = startPt
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "👤 Punto 1 (Origen - Pasajero)"
                icon = startPinDrawable
                iconoVecino?.let { icon = it; setAnchor(Marker.ANCHOR_CENTER, MarcadorChofer.ANCLA_Y) }
            }
            map.overlays.add(startMarker)
        } else {
            startMarker?.position = startPt
            startMarker?.title = "👤 Punto 1 (Origen - Pasajero)"
        }
        
        if (destinationMarker == null) {
            val destPinDrawable = ResourcesCompat.getDrawable(resources, R.drawable.ic_pin, null)?.mutate()?.apply {
                androidx.core.graphics.drawable.DrawableCompat.setTint(this, requireContext().cruceColor(R.color.cruce_error)) // Rojo Acento
            }
            destinationMarker = Marker(map).apply {
                position = endPt
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "🏁 Punto 2 (Destino)"
                icon = destPinDrawable
            }
            map.overlays.add(destinationMarker)
        } else {
            destinationMarker?.position = endPt
            destinationMarker?.title = "🏁 Punto 2 (Destino)"
        }
        
        fetchRealRoute(startPt, endPt)
    }

    private fun startTrackingDriverLocation(driverUid: String, startPt: GeoPoint, endPt: GeoPoint, nombreChofer: String = "") {
        driverLocationListener?.remove()
        driverLocationListener = db.collection("choferes_activos").document(driverUid)
            .addSnapshotListener { snapshot, error ->
                if (!isAdded || _binding == null) {
                    driverLocationListener?.remove()
                    driverLocationListener = null
                    return@addSnapshotListener
                }
                if (error != null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists()) {
                    val lat = snapshot.getDouble("latitude")
                    val lng = snapshot.getDouble("longitude")
                    if (lat != null && lng != null) {
                        val driverPt = GeoPoint(lat, lng)
                        
                        updateDriverMarker(driverPt)
                        if (!isDriverMode) ponerFotoChoferEnViaje(driverUid, nombreChofer)
                        fetchDriverGreenRoute(driverPt, startPt)
                        
                        if (isFirstCameraUpdate) {
                            adjustCameraToFitPoints(listOf(driverPt, startPt, endPt))
                            isFirstCameraUpdate = false
                        }
                    }
                }
            }
    }

    /** El pasajero ve al chofer con su foto mientras se acerca (una vez por chofer y vista; solo se mueve la posición). */
    private fun ponerFotoChoferEnViaje(uidChofer: String, nombre: String) {
        if (uidChofer.isBlank() || !fotoDePasajeroPuesta.add("chofer_$uidChofer")) return
        iconoDeUsuario(uidChofer, nombre, R.color.cruce_warning, null) { icono ->
            driverMarker?.let { it.icon = icono; it.setAnchor(Marker.ANCHOR_CENTER, MarcadorChofer.ANCLA_Y) }
        }
    }

    /**
     * Con la posición del chofer escrita cada 5–15 s (20 m o 15 s: cuota de Spark, prompt 33), el marcador no salta de un punto al
     * siguiente: se desliza en línea recta hasta el nuevo punto durante [DURACION_DESLIZAR_MS] (un tramo nuevo cancela el anterior).
     */
    private val deslizadores = mutableMapOf<Marker, android.animation.ValueAnimator>()
    private fun moverSuave(marcador: Marker, destino: GeoPoint) {
        val origen = marcador.position
        deslizadores.remove(marcador)?.cancel()
        if (origen == null || (origen.latitude == destino.latitude && origen.longitude == destino.longitude)) {
            marcador.position = destino
            return
        }
        val lat0 = origen.latitude; val lng0 = origen.longitude
        val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURACION_DESLIZAR_MS
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val f = it.animatedFraction.toDouble()
                marcador.position = GeoPoint(lat0 + (destino.latitude - lat0) * f, lng0 + (destino.longitude - lng0) * f)
                if (_binding != null && ::map.isInitialized) map.invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { deslizadores.remove(marcador) }
            })
        }
        deslizadores[marcador] = anim
        anim.start()
    }

    private fun updateDriverMarker(driverPt: GeoPoint) {
        if (driverMarker == null) {
            val driverPinDrawable = ResourcesCompat.getDrawable(resources, R.drawable.ic_moto, null)
                ?: ResourcesCompat.getDrawable(resources, R.drawable.ic_pin, null)
            val tintedDrawable = driverPinDrawable?.mutate()?.apply {
                androidx.core.graphics.drawable.DrawableCompat.setTint(this, requireContext().cruceColor(R.color.cruce_warning)) // iTaxi Orange
            }
            driverMarker = Marker(map).apply {
                position = driverPt
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "🛺 Ubicación del Chofer"
                icon = tintedDrawable
            }
            map.overlays.add(driverMarker)
        } else {
            driverMarker?.let { moverSuave(it, driverPt) }
            driverMarker?.title = "🛺 Ubicación del Chofer"
        }
        map.invalidate()
    }

    private fun fetchDriverGreenRoute(start: GeoPoint, end: GeoPoint) {
        lifecycleScope.launch {
            val points = withContext(Dispatchers.IO) {
                var conn: HttpURLConnection? = null
                try {
                    val urlString = String.format(
                        Locale.US,
                        "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                        start.longitude, start.latitude, end.longitude, end.latitude
                    )
                    val url = URL(urlString)
                    conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 6000
                    conn.readTimeout = 6000
                    
                    conn.setRequestProperty("User-Agent", "CruceElMilagroApp/${com.cruceelmilagro.app.BuildConfig.VERSION_NAME} (Android; com.cruceelmilagro.app)")
                    conn.setRequestProperty("Accept", "application/json")
                    
                    val responseCode = conn.responseCode
                    if (responseCode == 200) {
                        val text = conn.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(text)
                        val routes = json.optJSONArray("routes")
                        if (routes != null && routes.length() > 0) {
                            val route = routes.getJSONObject(0)
                            val geometry = route.getJSONObject("geometry")
                            val coordinates = geometry.getJSONArray("coordinates")
                            val geoPoints = mutableListOf<GeoPoint>()
                            for (i in 0 until coordinates.length()) {
                                val coord = coordinates.getJSONArray(i)
                                val lng = coord.getDouble(0)
                                val lat = coord.getDouble(1)
                                geoPoints.add(GeoPoint(lat, lng))
                            }
                            geoPoints
                        } else null
                    } else null
                } catch (e: Exception) {
                    android.util.Log.e("OSRM_ROUTING", "Error fetching driver green route: ${e.message}")
                    null
                } finally {
                    conn?.disconnect()
                }
            }

            if (points != null && points.isNotEmpty()) {
                driverPolyline?.let { map.overlays.remove(it) }
                val polyline = Polyline(map)
                polyline.setPoints(points)
                polyline.outlinePaint.color = requireContext().cruceColor(R.color.cruce_success) // HSL Emerald Green
                polyline.outlinePaint.strokeWidth = 10f
                map.overlays.add(polyline)
                driverPolyline = polyline
                map.invalidate()
            } else {
                driverPolyline?.let { map.overlays.remove(it) }
                val polyline = Polyline(map)
                polyline.setPoints(listOf(start, end))
                polyline.outlinePaint.color = requireContext().cruceColor(R.color.cruce_success)
                polyline.outlinePaint.strokeWidth = 10f
                map.overlays.add(polyline)
                driverPolyline = polyline
                map.invalidate()
            }
        }
    }

    private fun adjustCameraToFitPoints(points: List<GeoPoint>) {
        if (points.isEmpty()) return
        try {
            val box = BoundingBox.fromGeoPoints(points)
            map.zoomToBoundingBox(box, true, 150)
            map.invalidate()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun showRatingDialog(driverUid: String, driverName: String) {
        if (!isAdded) return
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_calificar_chofer, null)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .setCancelable(false)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val tvNombre = dialogView.findViewById<android.widget.TextView>(R.id.tvNombreChoferDialog)
        val ratingBar = dialogView.findViewById<android.widget.RatingBar>(R.id.ratingBar)
        val etComentario = dialogView.findViewById<android.widget.EditText>(R.id.etComentario)
        val btnEnviar = dialogView.findViewById<android.widget.Button>(R.id.btnEnviarCalificacion)
        val btnOmitir = dialogView.findViewById<android.widget.Button>(R.id.btnOmitirCalificacion)

        tvNombre.text = "¿Cómo calificarías tu viaje con $driverName?"

        btnEnviar.setOnClickListener {
            val rating = ratingBar.rating
            val comentario = etComentario.text.toString().trim()
            val ratingData = hashMapOf(
                "uidChofer" to driverUid,
                "nombreChofer" to driverName,
                "uidPasajero" to (auth.currentUser?.uid ?: "mock_passenger"),
                "rating" to rating.toDouble(),
                "comentario" to comentario,
                "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
            )

            db.collection("ratings").add(ratingData)
                .addOnSuccessListener {
                    Toast.makeText(context, "¡Gracias por calificar!", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    Toast.makeText(context, "Error al enviar calificación: ${e.message}", Toast.LENGTH_SHORT).show()
                }

            dialog.dismiss()
            viewModel.resetViaje()
        }

        btnOmitir.setOnClickListener {
            dialog.dismiss()
            viewModel.resetViaje()
        }

        dialog.show()
    }

    /** Botón de acción del viaje con un par relleno/texto del sistema (spec 006): el texto del botón siempre dice qué hace. */
    private fun estiloBoton(boton: android.widget.Button, @androidx.annotation.ColorRes fondo: Int, @androidx.annotation.ColorRes texto: Int) {
        val ctx = requireContext()
        boton.backgroundTintList = android.content.res.ColorStateList.valueOf(ctx.cruceColor(fondo))
        boton.setTextColor(ctx.cruceColor(texto))
        (boton as? com.google.android.material.button.MaterialButton)?.strokeColor = android.content.res.ColorStateList.valueOf(ctx.cruceColor(fondo))
    }

    override fun onDestroyView() {
        esperaJob?.cancel(); esperaJob = null
        dialogoEnviarATodos?.dismiss(); dialogoEnviarATodos = null
        // Los marcadores se recrean con la vista (al volver de la lista o del perfil): la foto se vuelve a pedir; la versión ya leída se conserva
        // (sin releer Firestore) y la imagen sale de la caché de disco de Glide.
        fotoSolicitada.clear()
        iconoVecino = null
        fotoDePasajeroPuesta.clear()
        deslizadores.values.toList().forEach { it.cancel() }; deslizadores.clear()
        stopLocationUpdates()
        tokenUbicacion?.cancel(); tokenUbicacion = null
        pidiendoUbicacion = false
        tieneUbicacionReal = false   // al volver a abrir el mapa se busca la posición otra vez: la de antes puede ser de otro lugar
        super.onDestroyView()
        _binding = null
    }
}
/** Duración del deslizamiento del marcador del chofer hasta su nueva posición (se escribe cada 5–15 s). */
private const val DURACION_DESLIZAR_MS = 4_000L
