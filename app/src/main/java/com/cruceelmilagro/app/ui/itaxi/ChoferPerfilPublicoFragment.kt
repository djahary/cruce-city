package com.cruceelmilagro.app.ui.itaxi

import kotlinx.coroutines.launch

import androidx.lifecycle.lifecycleScope

import kotlinx.coroutines.tasks.await

import com.cruceelmilagro.app.data.membresia.configLista

import com.cruceelmilagro.app.utils.cruceColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentChoferPerfilPublicoBinding
import com.cruceelmilagro.app.ui.chofer.ResenasAdapter
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale

@AndroidEntryPoint
class ChoferPerfilPublicoFragment : Fragment() {

    private var _binding: FragmentChoferPerfilPublicoBinding? = null
    private val binding get() = _binding!!

    @javax.inject.Inject
    lateinit var db: FirebaseFirestore

    @javax.inject.Inject
    lateinit var auth: FirebaseAuth

    @javax.inject.Inject
    lateinit var membresia: com.cruceelmilagro.app.data.membresia.MembresiaRepository

    private lateinit var resenasAdapter: ResenasAdapter
    private var driverUid: String = ""
    private var driverNombre: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChoferPerfilPublicoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Read arguments
        driverUid = arguments?.getString("driverUid") ?: ""
        driverNombre = arguments?.getString("nombre") ?: "Chofer iTaxi"
        val fotoAvatar = arguments?.getString("fotoAvatar") ?: ""
        val fotoVersionUsuario = arguments?.getString("fotoVersion")
        val placa = arguments?.getString("placa") ?: "S/P"
        val vehiculo = arguments?.getString("vehiculo") ?: "Mototaxi Activo"
        val rating = arguments?.getDouble("rating") ?: 0.0
        val resenasCount = arguments?.getInt("resenasCount") ?: 0

        if (driverUid.isEmpty()) {
            Toast.makeText(context, "Información de chofer no válida", Toast.LENGTH_SHORT).show()
            findNavController().navigateUp()
            return
        }

        setupToolbar()
        bindDriverInfo(driverNombre, fotoAvatar, fotoVersionUsuario, placa, vehiculo, rating, resenasCount)
        setupReviewsRecyclerView()
        loadReviewsFromFirestore()
        checkSelfProfileConstraint()
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener {
            findNavController().navigateUp()
        }
    }

    private fun bindDriverInfo(
        nombre: String,
        fotoAvatar: String,
        fotoVersionUsuario: String?,
        placa: String,
        vehiculo: String,
        rating: Double,
        resenasCount: Int
    ) {
        binding.tvDriverName.text = nombre
        binding.tvDriverPlate.text = placa
        binding.tvDriverVehicle.text = "🏍️ " + vehiculo.ifBlank { "Mototaxi" }
        mostrarCalificacion(resenasCount, rating * resenasCount)

        // Foto del chofer (`imagenes/chofer`); si no tiene, su avatar del perfil (`imagenes/avatar`, con caché por versión). Sin ninguna, la silueta.
        val fotoChofer = com.cruceelmilagro.app.data.imagenes.Imagenes.chofer(driverUid, fotoAvatar)
            ?: com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(driverUid, fotoVersionUsuario)
        if (fotoChofer != null) {
            mostrarFoto(fotoChofer)
        } else {
            binding.ivDriverAvatar.setImageResource(R.drawable.ic_person)
            val density = resources.displayMetrics.density
            val p = (20 * density).toInt()
            binding.ivDriverAvatar.setPadding(p, p, p, p)
            binding.ivDriverAvatar.imageTintList = android.content.res.ColorStateList.valueOf(
                requireContext().cruceColor(R.color.cruce_success)
            )
        }
    }

    private var fotoMostrada = false

    private fun mostrarFoto(imagen: com.cruceelmilagro.app.data.imagenes.ImagenRemota) {
        fotoMostrada = true
        binding.ivDriverAvatar.imageTintList = null
        binding.ivDriverAvatar.clearColorFilter()
        binding.ivDriverAvatar.setPadding(0, 0, 0, 0)
        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivDriverAvatar, imagen)
    }

    /** La nota se muestra solo con 3 o más opiniones (con menos, un promedio engaña): «Nuevo» y la cantidad. */
    private fun mostrarCalificacion(cantidad: Int, suma: Double) {
        val promedio = com.cruceelmilagro.app.data.itaxi.ViajeDirigidoLogica.promedioVisible(cantidad, suma)
        binding.tvDriverRating.text = if (promedio != null) String.format(Locale.US, "%.1f", promedio) else "Nuevo"
        binding.tvDriverReviewsCount.text = when (cantidad) {
            0 -> "(sin opiniones)"
            1 -> "(1 opinión)"
            else -> "($cantidad opiniones)"
        }
    }

    private fun setupReviewsRecyclerView() {
        resenasAdapter = ResenasAdapter(db)
        binding.rvReviews.layoutManager = LinearLayoutManager(requireContext())
        binding.rvReviews.adapter = resenasAdapter
    }

    private fun loadReviewsFromFirestore() {
        db.collection("ratings")
            .whereEqualTo("uidChofer", driverUid)
            .get()
            .addOnSuccessListener { snapshot ->
                if (isAdded && _binding != null) {
                    if (snapshot == null || snapshot.isEmpty) {
                        binding.rvReviews.visibility = View.GONE
                        binding.llNoReviews.visibility = View.VISIBLE
                        
                        // Sin opiniones no se inventa una nota de 5.0
                        binding.tvDriverRating.text = "Nuevo"
                        binding.tvDriverReviewsCount.text = "(sin opiniones)"
                    } else {
                        binding.llNoReviews.visibility = View.GONE
                        binding.rvReviews.visibility = View.VISIBLE
                        
                        val list = snapshot.documents.mapNotNull { doc ->
                            val uidPasajero = doc.getString("uidPasajero") ?: ""
                            val ratingVal = doc.getDouble("rating") ?: return@mapNotNull null
                            val comentario = doc.getString("comentario") ?: ""
                            val timestamp = doc.getTimestamp("timestamp")?.toDate()
                            if (uidPasajero.isNotEmpty()) {
                                ResenasAdapter.Resena(uidPasajero, ratingVal, comentario, timestamp)
                            } else {
                                null
                            }
                        }.sortedByDescending { it.timestamp ?: java.util.Date(0) }
                        
                        resenasAdapter.submitList(list)
                        
                        // Recalcular promedio de estrellas y conteo en tiempo real
                        mostrarCalificacion(list.size, list.sumOf { it.rating })
                    }
                }
            }
            .addOnFailureListener {
                if (isAdded && _binding != null) {
                    binding.rvReviews.visibility = View.GONE
                    binding.llNoReviews.visibility = View.VISIBLE
                }
            }
    }

    private fun checkSelfProfileConstraint() {
        val currentUid = auth.currentUser?.uid ?: ""
        if (driverUid == currentUid) {
            // Deshabilitar/Ocultar botón de solicitud si es el mismo chofer
            binding.btnSolicitarPerfil.visibility = View.GONE
        } else {
            binding.btnSolicitarPerfil.visibility = View.VISIBLE
            binding.btnSolicitarPerfil.setOnClickListener {
                solicitarViajeDirecto()
            }
            validarMembresiaDelChofer()
        }
    }

    /**
     * Spec 023: si la membresía de taxi del chofer no está vigente, su perfil se muestra como inválido al pasajero y no se le
     * puede pedir un viaje. Se calcula con el `venceTaxi` de su perfil público y la configuración (las reglas son la barrera real).
     */
    private fun validarMembresiaDelChofer() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val perfilChofer = db.collection("users").document(driverUid).get().await()
                // Desde la lista de choferes no llega la versión del avatar: se aprovecha esta lectura (ya existía) para mostrarlo
                if (_binding != null && !fotoMostrada) {
                    com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(driverUid, perfilChofer.getString("fotoVersion"))?.let { mostrarFoto(it) }
                }
                val venceMs = perfilChofer.getTimestamp("venceTaxi")?.toDate()?.time ?: 0L
                val vigente = com.cruceelmilagro.app.data.membresia.MembresiaLogica.vigente(
                    membresia.configLista(db), venceMs, System.currentTimeMillis()
                )
                if (_binding == null || vigente) return@launch
                binding.tvPerfilInvalido.visibility = View.VISIBLE
                binding.btnSolicitarPerfil.visibility = View.GONE
            } catch (e: Exception) {
                // Sin lectura no se bloquea: las reglas siguen siendo la barrera
            }
        }
    }

    private fun solicitarViajeDirecto() {
        // Retornar la selección directamente al mapa principal
        val navController = findNavController()
        navController.previousBackStackEntry?.savedStateHandle?.set("selectedDriverUid", driverUid)
        navController.previousBackStackEntry?.savedStateHandle?.set("selectedDriverNombre", driverNombre)
        
        // Hacer un popBackStack hasta el fragmento del mapa, saltando ChoferesDisponiblesFragment
        val success = navController.popBackStack(R.id.iTaxiMapFragment, false)
        if (!success) {
            // Fallback si no está en la pila
            navController.navigateUp()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
