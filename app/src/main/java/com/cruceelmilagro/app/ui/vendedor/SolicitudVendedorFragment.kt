package com.cruceelmilagro.app.ui.vendedor

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.solicitudes.DireccionLeida
import com.cruceelmilagro.app.data.solicitudes.DireccionLogica
import com.cruceelmilagro.app.data.solicitudes.DireccionRepository
import com.cruceelmilagro.app.data.solicitudes.EstadoSolicitudVendedor
import com.cruceelmilagro.app.data.solicitudes.TipoSolicitud
import com.cruceelmilagro.app.databinding.FragmentSolicitudVendedorBinding
import com.cruceelmilagro.app.ui.solicitudes.CompletarDireccionDialogFragment
import com.cruceelmilagro.app.ui.solicitudes.DireccionForm
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class SolicitudVendedorFragment : Fragment() {

    private var _binding: FragmentSolicitudVendedorBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var firestore: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private var selectedFotoUri: Uri? = null
    private lateinit var direccionForm: DireccionForm
    private var direccionLeida: DireccionLeida? = null

    // Register image picker for business request photo
    private val pickFotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            selectedFotoUri = uri
            binding.btnFoto.text = "Foto Seleccionada ✓"
            Toast.makeText(context, "Foto de negocio adjuntada correctamente", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSolicitudVendedorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }
        
        val tipos = arrayOf("Comida", "Ropa", "Electrónica", "Servicios", "Verduras", "Otros")
        binding.spinnerTipo.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, tipos)
        
        // Spec 027: «Dirección de tu negocio» y referencia, y la casilla de consentimiento de la solicitud
        direccionForm = DireccionForm(binding.bloqueDireccion, requireContext())
        direccionForm.configurar(R.string.solicitud_direccion_rotulo_vendedor, R.string.solicitud_direccion_consentimiento_vendedor)

        // D2.3: el DNI sale de `privado/datos` (el de la cuenta) y no se edita; si está mal, lo corrige un administrador
        auth.currentUser?.uid?.let { uid ->
            firestore.collection("users").document(uid).collection("privado").document("datos").get().addOnSuccessListener { d ->
                val dni = d.getString("dni").orEmpty()
                if (_binding != null && dni.isNotEmpty()) {
                    binding.etDni.setText(dni)
                    binding.etDni.isEnabled = false
                }
            }
        }

        checkExistingRequest()
        parentFragmentManager.setFragmentResultListener(CompletarDireccionDialogFragment.RESULTADO, viewLifecycleOwner) { _, _ ->
            if (_binding != null) mostrarAvisoDeDireccion()
        }
        binding.btnCompletarDireccion.setOnClickListener {
            val l = direccionLeida ?: return@setOnClickListener
            CompletarDireccionDialogFragment.mostrar(parentFragmentManager, TipoSolicitud.VENDEDOR, l.existe, l.direccion, l.referencia)
        }

        binding.btnFoto.setOnClickListener {
            pickFotoLauncher.launch("image/*")
        }

        binding.btnEnviar.setOnClickListener {
            submitRequest()
        }
        
        binding.btnVolver.setOnClickListener {
            findNavController().popBackStack()
        }
    }

    private fun checkExistingRequest() {
        val currentUser = auth.currentUser ?: return
        
        // Temporarily hide elements while loading status
        binding.svForm.visibility = View.GONE
        binding.llSuccess.visibility = View.GONE
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Adenda 0026 punto 13: aprobar ya NO borra la solicitud (queda en «Aprobado»), así que no basta con que exista:
                // se mira su `estado` y si el perfil ya es de vendedor antes de decir «en revisión».
                val doc = firestore.collection("solicitudes_vendedor").document(currentUser.uid).get().await()
                val esVendedor = firestore.collection("users").document(currentUser.uid).get().await().getBoolean("esVendedor") == true
                when (EstadoSolicitudVendedor.decidir(doc.exists(), doc.getString("estado"), esVendedor)) {
                    EstadoSolicitudVendedor.Pantalla.FORMULARIO -> binding.svForm.visibility = View.VISIBLE   // sin solicitud (o rechazada, que se borra)
                    EstadoSolicitudVendedor.Pantalla.EN_REVISION -> {
                        binding.tvSuccessMensaje.setText(R.string.solicitud_vendedor_en_revision)
                        binding.llSuccess.visibility = View.VISIBLE
                        mostrarAvisoDeDireccion()
                    }
                    EstadoSolicitudVendedor.Pantalla.YA_ES_VENDEDOR -> {
                        binding.tvSuccessMensaje.setText(R.string.solicitud_vendedor_ya_es)
                        binding.llSuccess.visibility = View.VISIBLE
                    }
                    EstadoSolicitudVendedor.Pantalla.APROBADA -> {
                        binding.tvSuccessMensaje.setText(R.string.solicitud_vendedor_aprobada)
                        binding.llSuccess.visibility = View.VISIBLE
                    }
                }
            } catch (e: Exception) {
                // Fallback: show form if offline or checking fails.
                // (Si la pantalla ya se cerró, la corrutina se cancela y la vista no existe: no se toca.)
                _binding?.svForm?.visibility = View.VISIBLE
            }
        }
    }

    /** Solicitud pendiente: si falta la dirección (solicitud antigua) o no está verificada, se ofrece «Completar la dirección». 1 lectura. */
    private fun mostrarAvisoDeDireccion() {
        val uid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val l = DireccionRepository(firestore).leer(TipoSolicitud.VENDEDOR, uid)
                if (_binding == null) return@launch
                direccionLeida = l
                when (l.estado) {
                    DireccionLogica.EstadoDireccion.FALTA -> {
                        binding.tvSuccessMensaje.text = getString(R.string.solicitud_direccion_falta_titulo) + ". " + getString(R.string.solicitud_direccion_falta_subtitulo)
                        binding.btnCompletarDireccion.visibility = View.VISIBLE
                    }
                    DireccionLogica.EstadoDireccion.EN_VERIFICACION -> {
                        binding.tvSuccessMensaje.text = getString(R.string.solicitud_vendedor_en_revision) + " " + getString(R.string.solicitud_direccion_pendiente) + "."
                        binding.btnCompletarDireccion.visibility = View.VISIBLE
                    }
                    DireccionLogica.EstadoDireccion.VERIFICADA -> {
                        binding.tvSuccessMensaje.text = getString(R.string.solicitud_direccion_verificada_subtitulo)
                        binding.btnCompletarDireccion.visibility = View.GONE
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // sin red o sin permiso: la pantalla sigue como estaba, sin el botón
            }
        }
    }

    private fun submitRequest() {
        val nombreNegocio = binding.etNombreNegocio.text.toString().trim()
        val tipo = binding.spinnerTipo.selectedItem.toString()
        val dni = binding.etDni.text.toString().trim()
        val contacto = binding.etContacto.text.toString().trim()
        val descripcion = binding.etDescripcion.text.toString().trim()

        if (nombreNegocio.isEmpty()) {
            Toast.makeText(context, "Ingrese el nombre del negocio", Toast.LENGTH_SHORT).show()
            return
        }
        if (dni.length < 8) {
            Toast.makeText(context, "El DNI debe tener 8 dígitos", Toast.LENGTH_SHORT).show()
            return
        }
        if (contacto.length < 9) {
            Toast.makeText(context, "El número de contacto debe tener 9 dígitos", Toast.LENGTH_SHORT).show()
            return
        }

        // Valida antes: las reglas rechazan sin explicar (dirección 10–150, referencia 0–100, casilla marcada)
        if (!direccionForm.validar()) return

        val currentUser = auth.currentUser
        if (currentUser == null) {
            Toast.makeText(context, "Debe iniciar sesión para enviar una solicitud", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnEnviar.isEnabled = false
        Toast.makeText(context, "Enviando solicitud y procesando foto...", Toast.LENGTH_SHORT).show()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                var fotoBase64 = ""
                val localUri = selectedFotoUri
                if (localUri != null) {
                    // Compress and encrypt the business photo to Base64 in background
                    val converted = com.cruceelmilagro.app.utils.ImageHelper.uriToBase64(requireContext(), localUri)
                    if (converted != null) {
                        fotoBase64 = converted
                    }
                }

                val data = hashMapOf(
                    "uid" to currentUser.uid,
                    "nombreNegocio" to nombreNegocio,
                    "tipo" to tipo,
                    "dni" to dni,
                    "contacto" to contacto,
                    "descripcion" to descripcion,
                    "fotoNegocio" to fotoBase64,
                    "estado" to "PENDIENTE",
                    "fechaEnvio" to com.google.firebase.Timestamp.now()
                )

                // Un LOTE de dos (spec 027): el principal (sin la dirección) y `documentos/direccion`; las reglas exigen los dos juntos
                val principal = firestore.collection("solicitudes_vendedor").document(currentUser.uid)
                firestore.batch()
                    .set(principal, data)
                    .set(principal.collection("documentos").document("direccion"), DireccionLogica.documento(direccionForm.direccion, direccionForm.referencia))
                    .commit()
                    .await()

                Toast.makeText(context, "¡Solicitud guardada con éxito!", Toast.LENGTH_LONG).show()
                binding.svForm.visibility = View.GONE
                binding.llSuccess.visibility = View.VISIBLE
                com.cruceelmilagro.app.ui.components.RomeoUi.saludar(binding.ivRomeoExito)   // Romeo celebra (0031)
            } catch (e: Exception) {
                Toast.makeText(context, "Error al enviar: ${e.message}", Toast.LENGTH_LONG).show()
                binding.btnEnviar.isEnabled = true
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}