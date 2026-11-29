package com.cruceelmilagro.app.ui.itaxi

import com.cruceelmilagro.app.data.membresia.MARGENES_RELOJ_MS

import com.cruceelmilagro.app.data.membresia.limiteVigente

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentChoferesDisponiblesBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@AndroidEntryPoint
class ChoferesDisponiblesFragment : Fragment() {

    private var _binding: FragmentChoferesDisponiblesBinding? = null
    private val binding get() = _binding!!

    @javax.inject.Inject
    lateinit var db: FirebaseFirestore

    @javax.inject.Inject
    lateinit var auth: FirebaseAuth

    @javax.inject.Inject
    lateinit var membresia: com.cruceelmilagro.app.data.membresia.MembresiaRepository

    private var activeDriversListener: ListenerRegistration? = null
    private lateinit var adapter: ChoferesDisponiblesAdapter

    private var allDrivers: List<ChoferDisponible> = emptyList()
    private var currentSearchQuery: String = ""
    private var selectedRatingFilterId: Int = R.id.chipAll

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChoferesDisponiblesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupRecyclerView()
        setupFilters()
        startListeningActiveDrivers()
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }
    }

    private fun setupRecyclerView() {
        val currentUid = auth.currentUser?.uid ?: "mock_passenger"
        adapter = ChoferesDisponiblesAdapter(
            currentUid = currentUid,
            onSolicitarClick = { chofer -> solicitarViajeDirecto(chofer) },
            onCardClick = { chofer -> abrirPerfilChofer(chofer) }
        )
        binding.rvChoferes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvChoferes.adapter = adapter
        binding.estados.contenido = binding.rvChoferes
        binding.estados.alReintentar = { startListeningActiveDrivers() }
    }

    private fun setupFilters() {
        binding.etSearchName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                currentSearchQuery = s.toString().trim()
                filterAndSubmit()
            }
        })

        binding.cgRatingFilter.setOnCheckedStateChangeListener { group, checkedIds ->
            selectedRatingFilterId = checkedIds.firstOrNull() ?: R.id.chipAll
            filterAndSubmit()
        }
    }

    private fun filterAndSubmit() {
        var filteredList = allDrivers

        // 1. Filter by Name query
        if (currentSearchQuery.isNotEmpty()) {
            filteredList = filteredList.filter {
                it.nombre.contains(currentSearchQuery, ignoreCase = true)
            }
        }

        // 2. Filter by Rating stars
        filteredList = when (selectedRatingFilterId) {
            R.id.chip5Stars -> filteredList.filter { it.averageRating >= 4.95 }
            R.id.chip4Stars -> filteredList.filter { it.averageRating >= 4.0 }
            R.id.chip3Stars -> filteredList.filter { it.averageRating >= 3.0 }
            else -> filteredList // R.id.chipAll or no selection
        }

        // 3. Estado de la lista: vacío (con o sin filtros) o datos
        if (filteredList.isEmpty()) {
            val conFiltros = currentSearchQuery.isNotEmpty() || selectedRatingFilterId != R.id.chipAll
            if (conFiltros && allDrivers.isNotEmpty()) {
                binding.estados.vacio("Ningún chofer coincide", "Prueba con otro nombre o quita el filtro de calificación.")
            } else {
                binding.estados.vacio("No hay choferes activos", "Por ahora ningún chofer está en línea. Vuelve a intentarlo en unos minutos.", com.cruceelmilagro.app.R.drawable.romeo_durmiendo)
            }
        } else {
            binding.estados.conDatos()
            adapter.submitList(filteredList)
        }
    }

    private fun abrirPerfilChofer(chofer: ChoferDisponible) {
        val bundle = Bundle().apply {
            putString("driverUid", chofer.uid)
            putString("nombre", chofer.nombre)
            putString("fotoAvatar", chofer.fotoAvatar)
            putString("placa", chofer.placa)
            putString("vehiculo", chofer.vehiculo)
            putDouble("rating", chofer.averageRating)
            putInt("resenasCount", chofer.resenasCount)
        }
        findNavController().navigate(R.id.choferPerfilPublicoFragment, bundle)
    }

    private fun solicitarViajeDirecto(chofer: ChoferDisponible) {
        val navController = findNavController()
        navController.previousBackStackEntry?.savedStateHandle?.set("selectedDriverUid", chofer.uid)
        navController.previousBackStackEntry?.savedStateHandle?.set("selectedDriverNombre", chofer.nombre)
        navController.navigateUp()
    }

    private fun startListeningActiveDrivers(nivelMargen: Int = 0) {
        binding.estados.cargando()

        activeDriversListener?.remove()
        viewLifecycleOwner.lifecycleScope.launch {
        // Spec 023: con el cobro activo solo se listan choferes vigentes (filtro + margen de reloj, reintento escalonado)
        val limite = membresia.limiteVigente(db, nivelMargen)
        if (!isAdded || _binding == null) return@launch
        var q: com.google.firebase.firestore.Query = db.collection("choferes_activos").whereEqualTo("online", true)
        if (limite != null) q = q.whereGreaterThan("venceEl", limite)
        activeDriversListener = q.addSnapshotListener { snapshot, error ->
                if (!isAdded || _binding == null) {
                    activeDriversListener?.remove()
                    activeDriversListener = null
                    return@addSnapshotListener
                }

                if (error != null) {
                    if (error.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                        nivelMargen < MARGENES_RELOJ_MS.lastIndex) {
                        startListeningActiveDrivers(nivelMargen + 1)
                    } else {
                        binding.estados.error("No pudimos cargar los choferes")
                    }
                    return@addSnapshotListener
                }

                if (snapshot == null || snapshot.isEmpty) {
                    allDrivers = emptyList()
                    filterAndSubmit()
                    return@addSnapshotListener
                }

                val driverUids = snapshot.documents.map { it.id }
                
                // Fetch driver details asynchronously using coroutines
                viewLifecycleOwner.lifecycleScope.launch {
                    val availableDrivers = mutableListOf<ChoferDisponible>()
                    
                    for (uid in driverUids) {
                        try {
                            // Fetch user info
                            val userDoc = db.collection("users").document(uid).get().await()
                            if (!userDoc.exists()) continue
                            
                            val name = userDoc.getString("nombre") ?: "Chofer iTaxi"
                            val avatar = userDoc.getString("choferVersion") ?: ""   // spec 022: la versión, no la foto

                            // Fetch vehicle info
                            val vehicleDoc = db.collection("solicitudes_chofer").document(uid).get().await()
                            val plate = vehicleDoc.getString("placa") ?: "S/P"
                            val brand = vehicleDoc.getString("modelo") ?: ""
                            val color = vehicleDoc.getString("color") ?: ""
                            val vehicleDesc = if (brand.isNotEmpty() || color.isNotEmpty()) {
                                "$brand $color".trim()
                            } else {
                                "Mototaxi Activo"
                            }

                            // Fetch rating / opinions info
                            val ratingsSnapshot = db.collection("ratings")
                                .whereEqualTo("uidChofer", uid)
                                .get()
                                .await()

                            // Sin calificaciones la nota es 0 y la lista muestra «Nuevo» (antes se inventaba un 5.0)
                            val notas = ratingsSnapshot.documents.mapNotNull { it.getDouble("rating") }
                            val count = notas.size
                            val averageRating = if (count > 0) notas.average() else 0.0

                            availableDrivers.add(
                                ChoferDisponible(
                                    uid = uid,
                                    nombre = name,
                                    fotoAvatar = avatar,
                                    placa = plate,
                                    vehiculo = vehicleDesc,
                                    averageRating = averageRating,
                                    resenasCount = count
                                )
                            )
                        } catch (e: Exception) {
                            android.util.Log.e("CHOFERES_DISP", "Error loading driver $uid", e)
                        }
                    }

                    if (!isAdded || _binding == null) return@launch

                    allDrivers = availableDrivers
                    filterAndSubmit()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        activeDriversListener?.remove()
        _binding = null
    }
}
