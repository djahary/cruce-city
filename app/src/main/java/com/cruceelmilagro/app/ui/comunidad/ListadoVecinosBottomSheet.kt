package com.cruceelmilagro.app.ui.comunidad

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.BottomSheetListadoVecinosBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Vecinos con perfil público que se traen por vez (spec 021). */
internal const val LIMITE_VECINOS = 50L

@AndroidEntryPoint
class ListadoVecinosBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetListadoVecinosBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private lateinit var listAdapter: SocialAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dark theme dialog background styling
        setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetListadoVecinosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnClose.setOnClickListener { dismiss() }

        setupRecyclerView()
        loadNeighbors()
    }

    private fun setupRecyclerView() {
        // Reuse SocialAdapter with isHorizontal = false for vertical full-width cards!
        listAdapter = SocialAdapter(isHorizontal = false) { profile ->
            val bundle = Bundle().apply {
                putString("authorUid", profile.uid)
            }
            findNavController().navigate(R.id.perfilComunidadFragment, bundle)
            dismiss()
        }
        binding.rvListadoVecinos.layoutManager = LinearLayoutManager(requireContext())
        binding.rvListadoVecinos.adapter = listAdapter
    }

    private fun loadNeighbors() {
        val currentUserUid = auth.currentUser?.uid ?: return

        db.collection("users")
            .whereEqualTo("perfilPublicoSocial", true)
            .limit(LIMITE_VECINOS) // spec 021: no leer todos los usuarios (cada uno trae su foto en base64)
            .get()
            .addOnSuccessListener { querySnapshot ->
                if (_binding == null) return@addOnSuccessListener
                val neighborList = mutableListOf<NeighborProfile>()
                for (doc in querySnapshot.documents) {
                    val uid = doc.id
                    if (uid == currentUserUid) continue

                    val nombre = doc.getString("nombre") ?: "Vecino Cruce City"
                    val fotoPerfil = doc.getString("fotoVersion") ?: ""
                    val bio = doc.getString("bio") ?: ""
                    val esAdmin = doc.getBoolean("esAdmin") ?: false
                    val esVendedor = doc.getBoolean("esVendedor") ?: false
                    val esChofer = doc.getBoolean("esChofer") ?: false

                    val rol = when {
                        esAdmin -> "Administrador"
                        esVendedor -> "Vendedor Autorizado"
                        esChofer -> "Chofer Autorizado"
                        else -> "Ciudadano"
                    }

                    neighborList.add(NeighborProfile(uid, nombre, fotoPerfil, bio, rol))
                }

                listAdapter.submitList(neighborList)
            }
            .addOnFailureListener { e ->
                if (_binding == null) return@addOnFailureListener
                Toast.makeText(context, "Error al cargar vecinos: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
