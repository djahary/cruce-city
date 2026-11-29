package com.cruceelmilagro.app.ui.chofer

import com.cruceelmilagro.app.utils.cruceColor

import com.cruceelmilagro.app.R

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.cruceelmilagro.app.data.solicitudes.DireccionLogica
import com.cruceelmilagro.app.databinding.FragmentSolicitudChoferBinding
import com.cruceelmilagro.app.ui.solicitudes.DireccionForm
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class SolicitudChoferFragment : Fragment() {

    private var _binding: FragmentSolicitudChoferBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var db: FirebaseFirestore

    private lateinit var direccionForm: DireccionForm

    private var base64Dni: String? = null
    private var base64Vehiculo: String? = null
    private var base64Licencia: String? = null

    private var activePhotoType: PhotoType? = null
    private var cameraImageUri: Uri? = null

    enum class PhotoType { DNI, VEHICULO, LICENCIA }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { processSelectedImage(it) }
    }

    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success: Boolean ->
        if (success) {
            cameraImageUri?.let { processSelectedImage(it) }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSolicitudChoferBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }

        // Spec 027: dirección y referencia (en privado, junto con la identidad) y la casilla de consentimiento de la solicitud
        direccionForm = DireccionForm(binding.bloqueDireccion, requireContext())
        direccionForm.configurar(R.string.solicitud_direccion_rotulo_chofer, R.string.solicitud_direccion_consentimiento_chofer)

        // D2.3: el DNI sale de `privado/datos` (el de la cuenta) y no se edita; si está mal, lo corrige un administrador
        auth.currentUser?.uid?.let { uid ->
            db.collection("users").document(uid).collection("privado").document("datos").get().addOnSuccessListener { d ->
                val dni = d.getString("dni").orEmpty()
                if (_binding != null && dni.isNotEmpty()) {
                    binding.etDni.setText(dni)
                    binding.etDni.isEnabled = false
                }
            }
        }

        // Pre-cargar nombre del usuario
        val currentUser = auth.currentUser
        if (currentUser != null) {
            db.collection("users").document(currentUser.uid).get()
                .addOnSuccessListener { doc ->
                    if (_binding == null) return@addOnSuccessListener
                    val nombre = doc.getString("nombre") ?: currentUser.displayName ?: "Vecino"
                    binding.etNombre.setText(nombre)
                }
        }
        
        // Manejadores de clic para fotos
        binding.btnFotoDni.setOnClickListener { showPhotoOptions(PhotoType.DNI) }
        binding.btnFotoVehiculo.setOnClickListener { showPhotoOptions(PhotoType.VEHICULO) }
        binding.btnFotoLicencia.setOnClickListener { showPhotoOptions(PhotoType.LICENCIA) }
        
        binding.btnEnviar.setOnClickListener {
            val dni = binding.etDni.text.toString().trim()
            val placa = binding.etPlaca.text.toString().trim()
            val modelo = binding.etModelo.text.toString().trim()
            val color = binding.etColor.text.toString().trim()
            val nombre = binding.etNombre.text.toString().trim()

            if (dni.length != 8) {
                binding.etDni.error = "El DNI debe tener 8 dígitos"
                return@setOnClickListener
            }
            if (placa.isEmpty()) {
                binding.etPlaca.error = "La placa es obligatoria"
                return@setOnClickListener
            }
            if (modelo.isEmpty()) {
                binding.etModelo.error = "El modelo es obligatorio"
                return@setOnClickListener
            }
            if (color.isEmpty()) {
                binding.etColor.error = "El color es obligatorio"
                return@setOnClickListener
            }
            // Valida antes: las reglas rechazan sin explicar (dirección 10–150, referencia 0–100, casilla marcada)
            if (!direccionForm.validar()) return@setOnClickListener
            if (base64Dni == null) {
                Toast.makeText(context, "Por favor adjunta la foto del DNI", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (base64Vehiculo == null) {
                Toast.makeText(context, "Por favor adjunta la foto del Vehículo", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (base64Licencia == null) {
                Toast.makeText(context, "Por favor adjunta la foto de la Licencia", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Deshabilitar botón para evitar envíos dobles
            binding.btnEnviar.isEnabled = false
            Toast.makeText(context, "Enviando solicitud...", Toast.LENGTH_SHORT).show()

            val uid = currentUser?.uid ?: return@setOnClickListener
            // Spec 010: el documento principal es público (vehículo y estado); el DNI y las fotos de documentos van
            // en solicitudes_chofer/{uid}/documentos/identidad (solo dueño y admin). Se guardan en el mismo lote.
            val solicitud = hashMapOf(
                "uid" to uid,
                "nombre" to nombre,
                "placa" to placa,
                "modelo" to modelo,
                "color" to color,
                "fotoVehiculo" to base64Vehiculo,
                "estado" to "Pendiente",
                "fechaSolicitud" to System.currentTimeMillis()
            )
            val identidad = hashMapOf(
                "dni" to dni,
                "fotoDni" to base64Dni,
                "fotoLicencia" to base64Licencia
            )

            val principal = db.collection("solicitudes_chofer").document(uid)
            db.batch()
                .set(principal, solicitud)
                .set(principal.collection("documentos").document("identidad"), identidad)
                // Spec 027: la dirección va en su propio documento privado, en el MISMO lote (las reglas exigen que exista al crear la solicitud)
                .set(principal.collection("documentos").document("direccion"), DireccionLogica.documento(direccionForm.direccion, direccionForm.referencia))
                .commit()
                .addOnSuccessListener {
                    db.collection("users").document(uid).update("choferStatus", "Pendiente")
                        .addOnSuccessListener {
                            if (_binding == null) return@addOnSuccessListener
                            binding.svForm.visibility = View.GONE
                            binding.llSuccess.visibility = View.VISIBLE
                            com.cruceelmilagro.app.ui.components.RomeoUi.saludar(binding.ivRomeoExito)   // Romeo celebra (0031)
                        }
                        .addOnFailureListener { e ->
                            binding.btnEnviar.isEnabled = true
                            Toast.makeText(context, "Error al actualizar rol: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                }
                .addOnFailureListener { e ->
                    binding.btnEnviar.isEnabled = true
                    Toast.makeText(context, "Error al enviar solicitud: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
        
        binding.btnVolver.setOnClickListener {
            findNavController().popBackStack()
        }
    }

    private fun showPhotoOptions(type: PhotoType) {
        activePhotoType = type
        val options = arrayOf("Tomar Foto (Cámara) 📸", "Elegir de Galería 🖼️")
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Seleccionar Imagen")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        try {
                            cameraImageUri = createTempImageUri()
                            cameraImageUri?.let { takePictureLauncher.launch(it) }
                        } catch (e: Exception) {
                            Toast.makeText(context, "Error al abrir cámara: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                    1 -> {
                        pickImageLauncher.launch("image/*")
                    }
                }
            }
            .show()
    }

    private fun createTempImageUri(): Uri {
        val tempFile = File(requireContext().cacheDir, "doc_temp_${System.currentTimeMillis()}.jpg")
        tempFile.createNewFile()
        return FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            tempFile
        )
    }

    private fun processSelectedImage(uri: Uri) {
        val base64 = ImageHelper.uriToBase64(requireContext(), uri)
        if (base64 == null) {
            Toast.makeText(context, "Error al procesar la imagen", Toast.LENGTH_SHORT).show()
            return
        }
        when (activePhotoType) {
            PhotoType.DNI -> {
                base64Dni = base64
                binding.btnFotoDni.text = "Foto del DNI ✓"
                binding.btnFotoDni.setTextColor(requireContext().cruceColor(R.color.cruce_success))
            }
            PhotoType.VEHICULO -> {
                base64Vehiculo = base64
                binding.btnFotoVehiculo.text = "Foto del Vehículo ✓"
                binding.btnFotoVehiculo.setTextColor(requireContext().cruceColor(R.color.cruce_success))
            }
            PhotoType.LICENCIA -> {
                base64Licencia = base64
                binding.btnFotoLicencia.text = "Foto de Licencia ✓"
                binding.btnFotoLicencia.setTextColor(requireContext().cruceColor(R.color.cruce_success))
            }
            else -> {}
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
