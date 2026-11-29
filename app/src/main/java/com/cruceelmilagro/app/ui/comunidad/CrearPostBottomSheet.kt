package com.cruceelmilagro.app.ui.comunidad

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.cruceelmilagro.app.data.model.PostComunidad
import com.cruceelmilagro.app.databinding.BottomSheetCrearPostBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class CrearPostBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetCrearPostBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private var selectedImageUri: Uri? = null
    private var cameraImageUri: Uri? = null

    // Register modern Gallery image picker
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
            binding.ivPreview.setImageURI(uri)
            binding.cvPreview.visibility = View.VISIBLE
            binding.tvFileName.text = "Foto de Galería ✓"
        }
    }

    // Register modern Camera image capture
    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success: Boolean ->
        if (success && cameraImageUri != null) {
            selectedImageUri = cameraImageUri
            binding.ivPreview.setImageURI(cameraImageUri)
            binding.cvPreview.visibility = View.VISIBLE
            binding.tvFileName.text = "Foto de Cámara ✓"
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetCrearPostBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        val isPersonalOnly = arguments?.getBoolean("isPersonalOnly", false) ?: false
        
        val tipos = if (isPersonalOnly) {
            arrayOf("Social")
        } else {
            arrayOf("Queja", "Sugerencia", "Reclamo")
        }
        val typesAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, tipos)
        binding.spinnerTipo.setAdapter(typesAdapter)
        
        val animos = arrayOf("Feliz 😊", "Triste 😢", "Enojado 😠", "Motivado 💪", "Cansado 😴", "Agradecido 🙏", "Pensativo 🤔", "Entusiasmado 🎉", "Tranquilo 😌")
        val animosAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, animos)
        binding.spinnerAnimo.setAdapter(animosAdapter)
        
        if (isPersonalOnly) {
            binding.tvLabelTipo.visibility = View.GONE
            binding.tilTipo.visibility = View.GONE
            binding.spinnerTipo.setText("Social", false)
            updateUiForType("Social")
            binding.etContenido.hint = "¿En qué estás pensando?"
        } else {
            binding.tvLabelTipo.visibility = View.VISIBLE
            binding.tilTipo.visibility = View.VISIBLE
            binding.spinnerTipo.setText("Queja", false)
            updateUiForType("Queja")
            binding.etContenido.hint = "¿Qué queja, sugerencia o reclamo deseas reportar?"
        }
        
        binding.spinnerTipo.setOnItemClickListener { _, _, position, _ ->
            val selectedType = tipos[position]
            updateUiForType(selectedType)
        }
        
        binding.btnAddPhoto.setOnClickListener {
            showImagePickerDialog()
        }

        binding.btnRemovePhoto.setOnClickListener {
            selectedImageUri = null
            binding.ivPreview.setImageDrawable(null)
            binding.cvPreview.visibility = View.GONE
            binding.tvFileName.text = ""
        }
        
        binding.btnPublicar.setOnClickListener {
            val content = binding.etContenido.text.toString().trim()
            if (content.isEmpty()) {
                Toast.makeText(context, "El contenido no puede estar vacío", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            binding.btnPublicar.isEnabled = false
            Toast.makeText(context, "Procesando y publicando...", Toast.LENGTH_LONG).show()

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    // Spec 022: la foto sale del documento: miniatura + completa + versión van en el MISMO lote que la publicación
                    val currentUser = auth.currentUser
                    val currentUid = currentUser?.uid ?: ""

                    val selectedType = binding.spinnerTipo.text.toString()
                    val animoValue = if (selectedType == "Social") {
                        binding.spinnerAnimo.text.toString()
                    } else {
                        null
                    }

                    val postRef = db.collection("publicaciones").document()
                    // Los datos de la publicación, SIN campos de imagen (esos los pone `ImagenesUploader`; nunca un `set` entero del modelo)
                    val datos = mapOf<String, Any?>(
                        "idPost" to postRef.id,
                        "uidAutor" to currentUid,
                        "esAnonimo" to (if (selectedType == "Social") false else binding.switchAnonimo.isChecked),
                        "tipo" to selectedType,
                        "contenido" to content,
                        "fecha" to com.google.firebase.Timestamp.now(),
                        "likes" to 0,
                        "likedBy" to emptyList<String>(),
                        "commentCount" to 0,
                        "shareCount" to 0,
                        "animo" to animoValue,
                        "enableDirectChat" to (if (selectedType == "Social") binding.switchChatDirecto.isChecked else false)
                    )
                    val fotos = listOfNotNull(selectedImageUri)
                    val resultado = com.cruceelmilagro.app.data.imagenes.ImagenesUploader(requireContext().applicationContext, db)
                        .subirDocumentoNuevo("publicaciones", postRef, datos, fotos, com.cruceelmilagro.app.data.imagenes.Imagenes.MAX_PUBLICACION)
                    if (resultado is com.cruceelmilagro.app.data.imagenes.ImagenesUploader.Resultado2.NoCabe) {
                        Toast.makeText(context, "La foto es demasiado pesada. Prueba con otra: no se publicó nada.", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    
                    Toast.makeText(context, "¡Publicación creada con éxito!", Toast.LENGTH_SHORT).show()
                    dismiss()
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al publicar: ${e.message}", Toast.LENGTH_SHORT).show()
                } finally {
                    binding.btnPublicar.isEnabled = true
                }
            }
        }
    }

    private fun updateUiForType(type: String) {
        if (type == "Social") {
            binding.switchAnonimo.visibility = View.GONE
            binding.switchAnonimo.isChecked = false
            binding.tvLabelAnimo.visibility = View.VISIBLE
            binding.tilAnimo.visibility = View.VISIBLE
            binding.switchChatDirecto.visibility = View.VISIBLE
        } else {
            binding.switchAnonimo.visibility = View.VISIBLE
            binding.tvLabelAnimo.visibility = View.GONE
            binding.tilAnimo.visibility = View.GONE
            binding.switchChatDirecto.visibility = View.GONE
        }
    }

    private fun showImagePickerDialog() {
        val options = arrayOf("Tomar Foto (Cámara) 📸", "Elegir de Galería 🖼️")
        AlertDialog.Builder(requireContext())
            .setTitle("Adjuntar Imagen")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchCamera()
                    1 -> launchGallery()
                }
            }
            .show()
    }

    private fun launchGallery() {
        pickImageLauncher.launch("image/*")
    }

    private fun launchCamera() {
        try {
            cameraImageUri = createTempImageUri()
            cameraImageUri?.let { takePictureLauncher.launch(it) }
        } catch (e: Exception) {
            Toast.makeText(context, "Error al iniciar cámara: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createTempImageUri(): Uri {
        val tempFile = File(requireContext().cacheDir, "temp_image_${System.currentTimeMillis()}.jpg")
        tempFile.createNewFile()
        return FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            tempFile
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}