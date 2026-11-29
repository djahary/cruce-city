package com.cruceelmilagro.app.ui.comunidad

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.BottomSheetAjustesRedSocialBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class AjustesRedSocialBottomSheet(
    private val onSettingsSaved: () -> Unit
) : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAjustesRedSocialBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetAjustesRedSocialBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val uid = auth.currentUser?.uid ?: return
        
        // Fetch current settings from Firestore
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (_binding == null) return@addOnSuccessListener
                val bio = doc.getString("bio") ?: ""
                val perfilPublicoSocial = doc.getBoolean("perfilPublicoSocial") ?: true
                val habilitarChatPerfil = doc.getBoolean("habilitarChatPerfil") ?: true
                val chatearSoloConAmigos = doc.getBoolean("chatearSoloConAmigos") ?: false

                binding.etUserBio.setText(bio)
                binding.switchPublicSocial.isChecked = perfilPublicoSocial
                binding.switchEnableChat.isChecked = habilitarChatPerfil
                binding.switchChatOnlyFriends.isChecked = chatearSoloConAmigos
            }

        binding.btnSaveSettings.setOnClickListener {
            val newBio = binding.etUserBio.text?.toString()?.trim() ?: ""
            val isPublic = binding.switchPublicSocial.isChecked
            val enableChat = binding.switchEnableChat.isChecked
            val chatOnlyFriends = binding.switchChatOnlyFriends.isChecked

            db.collection("users").document(uid).update(
                mapOf(
                    "bio" to newBio,
                    "perfilPublicoSocial" to isPublic,
                    "habilitarChatPerfil" to enableChat,
                    "chatearSoloConAmigos" to chatOnlyFriends
                )
            ).addOnSuccessListener {
                if (isAdded) {
                    Toast.makeText(context, "Ajustes guardados ✓", Toast.LENGTH_SHORT).show()
                    onSettingsSaved()
                    dismiss()
                }
            }.addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
