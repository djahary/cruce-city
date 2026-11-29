package com.cruceelmilagro.app.ui.perfil

import com.cruceelmilagro.app.utils.datosPrivados

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.databinding.FragmentEditarPerfilBinding
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import javax.inject.Inject

/**
 * Editar perfil (spec 003, B3). Aquí vive lo que antes estaba en la pantalla única de Perfil:
 * foto (cámara o galería), biografía, interruptores de la red social y los datos personales
 * (DNI y teléfono solo se muestran en esta pantalla: spec 010).
 */
@AndroidEntryPoint
class EditarPerfilFragment : Fragment() {

    private var _binding: FragmentEditarPerfilBinding? = null
    private val binding get() = _binding!!

    @Inject lateinit var auth: FirebaseAuth
    @Inject lateinit var db: FirebaseFirestore

    private var cameraImageUri: Uri? = null
    private var loadedBio: String? = null // null = aún no cargó (no sobrescribir la biografía con vacío)

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) updateProfilePicture(uri)
    }

    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success: Boolean ->
        val uri = cameraImageUri
        if (success && uri != null) updateProfilePicture(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentEditarPerfilBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val uid = auth.currentUser?.uid
        if (uid == null) {
            findNavController().popBackStack()
            return
        }

        binding.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        binding.flUserAvatar.setOnClickListener { showImagePickerDialog() }
        binding.btnCambiarFoto.setOnClickListener { showImagePickerDialog() }
        binding.btnGuardar.setOnClickListener { saveBio(uid) }

        loadUserData(uid)
    }

    private fun loadUserData(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { document ->
                if (_binding == null) return@addOnSuccessListener
                val name = document.getString("nombre") ?: auth.currentUser?.displayName ?: "Vecino"
                binding.tvNombre.text = name
                // DNI y teléfono viven en users/{uid}/privado/datos (spec 010), solo legibles por el dueño
                db.datosPrivados(uid).get()
                    .addOnSuccessListener { privado ->
                        if (_binding == null) return@addOnSuccessListener
                        binding.tvDni.text = privado.getString("dni")?.takeIf { it.isNotBlank() } ?: "No registrado"
                        binding.tvTelefono.text = privado.getString("telefono")?.takeIf { it.isNotBlank() } ?: "No registrado"
                    }
                    .addOnFailureListener {
                        if (_binding == null) return@addOnFailureListener
                        binding.tvDni.text = "No disponible"
                        binding.tvTelefono.text = "No disponible"
                    }
                PerfilAvatar.bind(
                    this, uid, document.getString("fotoVersion"), name,
                    binding.ivUserProfilePic, binding.tvUserInitial
                )

                loadedBio = document.getString("bio") ?: ""
                binding.etUserBio.setText(loadedBio)

                // Los interruptores guardan al instante (igual que antes); se enlazan después de fijar su estado.
                binding.switchPublicSocial.setOnCheckedChangeListener(null)
                binding.switchEnableChat.setOnCheckedChangeListener(null)
                binding.switchPublicSocial.isChecked = document.getBoolean("perfilPublicoSocial") ?: false
                binding.switchEnableChat.isChecked = document.getBoolean("habilitarChatPerfil") ?: true
                binding.switchPublicSocial.setOnCheckedChangeListener { _, isChecked ->
                    updateField(uid, "perfilPublicoSocial", isChecked)
                }
                binding.switchEnableChat.setOnCheckedChangeListener { _, isChecked ->
                    updateField(uid, "habilitarChatPerfil", isChecked)
                }
            }
            .addOnFailureListener {
                if (_binding == null) return@addOnFailureListener
                binding.tvNombre.text = auth.currentUser?.displayName ?: "Vecino"
                binding.tvDni.text = "No disponible"
                binding.tvTelefono.text = "No disponible"
                PerfilAvatar.bind(this, uid, null, binding.tvNombre.text.toString(), binding.ivUserProfilePic, binding.tvUserInitial)
                Toast.makeText(context, "No se pudieron cargar tus datos. Revisa tu conexión.", Toast.LENGTH_LONG).show()
            }
    }

    private fun updateField(uid: String, field: String, value: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("users").document(uid).update(field, value).await()
            } catch (e: Exception) {
                Toast.makeText(context, "No se pudo guardar el cambio. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** El mensaje de éxito solo aparece cuando Firestore confirma la escritura. */
    private fun saveBio(uid: String) {
        val bio = binding.etUserBio.text.toString().trim()
        binding.btnGuardar.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("users").document(uid).update("bio", bio).await()
                Toast.makeText(context, "Cambios guardados", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "No se pudieron guardar los cambios. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
            } finally {
                _binding?.btnGuardar?.isEnabled = true
            }
        }
    }

    private fun updateProfilePicture(uri: Uri) {
        val currentUser = auth.currentUser ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                binding.pbLoading.visibility = View.VISIBLE
                // Spec 022: miniatura (avatar) + foto grande + versión, en UN lote; si algo no cabe, no se escribe nada
                val r = com.cruceelmilagro.app.data.imagenes.ImagenesUploader(requireContext().applicationContext, db).subirAvatar(currentUser.uid, uri)
                when (r) {
                    is com.cruceelmilagro.app.data.imagenes.ImagenesUploader.Resultado2.Ok -> {
                        Toast.makeText(context, "Foto de perfil actualizada", Toast.LENGTH_SHORT).show()
                        if (_binding == null) return@launch
                        val nombre = binding.tvNombre.text.toString()
                        PerfilAvatar.bind(this@EditarPerfilFragment, currentUser.uid, r.version, nombre, binding.ivUserProfilePic, binding.tvUserInitial)
                    }
                    is com.cruceelmilagro.app.data.imagenes.ImagenesUploader.Resultado2.NoCabe ->
                        Toast.makeText(context, "No se pudo procesar la imagen: es demasiado pesada. Prueba con otra.", Toast.LENGTH_LONG).show()
                    else -> Toast.makeText(context, "No se pudo subir la foto. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "No se pudo subir la foto. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
            } finally {
                _binding?.pbLoading?.visibility = View.GONE
            }
        }
    }

    private fun showImagePickerDialog() {
        val options = arrayOf("Tomar foto con la cámara", "Elegir de la galería")
        AlertDialog.Builder(requireContext())
            .setTitle("Cambiar foto de perfil")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchCamera()
                    1 -> pickImageLauncher.launch("image/*")
                }
            }
            .show()
    }

    private fun launchCamera() {
        try {
            val tempFile = File(requireContext().cacheDir, "profile_temp_${System.currentTimeMillis()}.jpg")
            tempFile.createNewFile()
            val uri = FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", tempFile)
            cameraImageUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir la cámara", Toast.LENGTH_SHORT).show()
        }
    }

    /** Como antes de B3: si salió sin pulsar «Guardar», la biografía editada no se pierde. */
    override fun onPause() {
        super.onPause()
        val uid = auth.currentUser?.uid ?: return
        val original = loadedBio ?: return
        val bio = _binding?.etUserBio?.text?.toString()?.trim() ?: return
        if (bio != original) {
            db.collection("users").document(uid).update("bio", bio)
            loadedBio = bio
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
