package com.cruceelmilagro.app.ui.chofer

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.databinding.FragmentChoferViajesBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class ChoferViajesFragment : Fragment() {

    private var _binding: FragmentChoferViajesBinding? = null
    private val binding get() = _binding!!

    private lateinit var resenasAdapter: ResenasAdapter

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChoferViajesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbarViajes.setNavigationOnClickListener { requireActivity().onBackPressed() }

        resenasAdapter = ResenasAdapter(db)
        binding.rvHistorialViajes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHistorialViajes.adapter = resenasAdapter
        binding.estados.contenido = binding.rvHistorialViajes
        binding.estados.alReintentar = { cargarHistorial() }

        cargarHistorial()
    }

    private fun cargarHistorial() {
        val currentUid = auth.currentUser?.uid ?: return

        binding.estados.cargando()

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

                    if (list.isNotEmpty()) {
                        binding.estados.conDatos()
                        resenasAdapter.submitList(list)
                    } else {
                        binding.estados.vacio("Sin viajes calificados", "Las calificaciones y estrellas de tus pasajeros aparecerán listadas aquí.")
                    }
                }
            }
            .addOnFailureListener { e ->
                if (_binding != null) binding.estados.error("No pudimos cargar tu historial")
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
