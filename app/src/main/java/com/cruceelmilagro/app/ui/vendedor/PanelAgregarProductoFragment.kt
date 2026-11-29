package com.cruceelmilagro.app.ui.vendedor

import com.cruceelmilagro.app.data.membresia.MembresiaRepository

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.databinding.FragmentPanelAgregarProductoBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class PanelAgregarProductoFragment : Fragment() {

    private var _binding: FragmentPanelAgregarProductoBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var firestore: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var membresia: com.cruceelmilagro.app.data.membresia.MembresiaRepository

    // Hasta 3 fotos por producto.
    private val selectedImageUris = mutableListOf<Uri>()

    // Selector múltiple: se pueden elegir varias imágenes a la vez (máx 3).
    private val pickImagesLauncher = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        for (u in uris) {
            if (selectedImageUris.size >= 3) break
            selectedImageUris.add(u)
        }
        updatePhotoPreviews()
    }

    private fun updatePhotoPreviews() {
        val previews = listOf(binding.ivPreview1, binding.ivPreview2, binding.ivPreview3)
        for (i in previews.indices) {
            if (i < selectedImageUris.size) {
                previews[i].setImageURI(selectedImageUris[i])
                previews[i].scaleType = ImageView.ScaleType.CENTER_CROP
            } else {
                previews[i].setImageDrawable(null)
            }
        }
        binding.btnAddPhotos.text = when {
            selectedImageUris.size >= 3 -> "Fotos seleccionadas (3/3)"
            selectedImageUris.isNotEmpty() -> "Agregar más fotos (${selectedImageUris.size}/3)"
            else -> "Seleccionar Fotos (Max 3)"
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPanelAgregarProductoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        val categorias = arrayOf("Comida", "Ropa", "Electrónica", "Servicios", "Verduras", "Otros")
        binding.spinnerCategoria.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, categorias)
        
        binding.btnAddPhotos.setOnClickListener {
            if (selectedImageUris.size >= 3) {
                Toast.makeText(context, "Máximo 3 fotos. Quita una si quieres cambiarla.", Toast.LENGTH_SHORT).show()
            } else {
                pickImagesLauncher.launch("image/*")
            }
        }

        // Tocar una miniatura la quita.
        listOf(binding.ivPreview1, binding.ivPreview2, binding.ivPreview3).forEachIndexed { index, iv ->
            iv.setOnClickListener {
                if (index < selectedImageUris.size) {
                    selectedImageUris.removeAt(index)
                    updatePhotoPreviews()
                }
            }
        }
        
        binding.btnPublicar.setOnClickListener {
            val nombre = binding.etNombre.text.toString().trim()
            val precioStr = binding.etPrecio.text.toString().trim()
            val descripcion = binding.etDescripcion.text.toString().trim()
            val categoria = binding.spinnerCategoria.selectedItem.toString()

            if (nombre.isEmpty()) {
                Toast.makeText(context, "Ingrese el nombre del producto", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (precioStr.isEmpty()) {
                Toast.makeText(context, "Ingrese el precio del producto", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val precio = precioStr.toDoubleOrNull() ?: 0.0

            binding.btnPublicar.isEnabled = false
            Toast.makeText(context, "Procesando imagen y publicando...", Toast.LENGTH_LONG).show()

            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    // Spec 022: las fotos (hasta 3) salen del documento: miniatura + completas + versión van en el MISMO lote que el producto
                    // Sin fotos el producto se guarda sin imagen (no se inventa una de stock)

                    val currentUser = auth.currentUser
                    val sellerUid = currentUser?.uid ?: "v1"
                    
                    // Fetch seller name/business name from profile document in Firestore
                    var sellerName = "Vendedor Local"
                    try {
                        val userDoc = firestore.collection("users").document(sellerUid).get().await()
                        val nombreNegocio = userDoc.getString("nombreNegocio")
                        val nombreVecino = userDoc.getString("nombre")
                        
                        sellerName = when {
                            !nombreNegocio.isNullOrBlank() -> nombreNegocio
                            !nombreVecino.isNullOrBlank() -> nombreVecino
                            else -> currentUser?.displayName ?: "Vendedor Local"
                        }
                        
                        if (sellerName.matches(Regex("\\d+"))) {
                            sellerName = nombreVecino ?: "Vendedor Local"
                        }
                    } catch (e: Exception) {
                        val authName = currentUser?.displayName
                        if (!authName.isNullOrBlank() && !authName.matches(Regex("\\d+"))) {
                            sellerName = authName
                        }
                    }

                    // Create the Firebase document
                    val productRef = firestore.collection("productos").document()
                    // Spec 023: el producto nace con el vencimiento de membresía de la tienda (las reglas lo validan)
                    val venceTienda = com.google.firebase.Timestamp(
                        java.util.Date(membresia.perfil.value?.venceTiendaMs
                            ?: (firestore.collection("users").document(sellerUid).get().await().getTimestamp("venceTienda")?.toDate()?.time ?: 0L))
                    )
                    // Los datos del producto (sin campos de imagen: esos los pone `ImagenesUploader`, nunca un `set` entero del modelo)
                    val datos = mapOf<String, Any?>(
                        "idProducto" to productRef.id,
                        "uidVendedor" to sellerUid,
                        "nombre" to nombre,
                        "precio" to precio,
                        "descripcion" to descripcion,
                        "categoria" to categoria,
                        "disponible" to true,
                        "vendedorNombre" to sellerName,
                        "precioOferta" to 0.0,
                        "vendedorVenceEl" to venceTienda
                    )
                    val resultado = com.cruceelmilagro.app.data.imagenes.ImagenesUploader(requireContext().applicationContext, firestore)
                        .subirDocumentoNuevo("productos", productRef, datos, selectedImageUris.toList(), com.cruceelmilagro.app.data.imagenes.Imagenes.MAX_PRODUCTO)
                    if (resultado is com.cruceelmilagro.app.data.imagenes.ImagenesUploader.Resultado2.NoCabe) {
                        Toast.makeText(context, "Una de las fotos es demasiado pesada. Prueba con otra: no se publicó nada.", Toast.LENGTH_LONG).show()
                        return@launch
                    }

                    Toast.makeText(context, "¡Producto publicado con éxito!", Toast.LENGTH_LONG).show()
                    
                    // Reset fields and views
                    binding.etNombre.text?.clear()
                    binding.etPrecio.text?.clear()
                    binding.etDescripcion.text?.clear()
                    selectedImageUris.clear()
                    updatePhotoPreviews()

                    // Return to tab 0 (Mis Productos)
                    val parent = requireParentFragment()
                    if (parent is VendedorPanelFragment) {
                        val viewPager = parent.view?.findViewById<androidx.viewpager2.widget.ViewPager2>(com.cruceelmilagro.app.R.id.viewPager)
                        viewPager?.currentItem = 0
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al publicar: ${e.message}", Toast.LENGTH_LONG).show()
                } finally {
                    binding.btnPublicar.isEnabled = true
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}