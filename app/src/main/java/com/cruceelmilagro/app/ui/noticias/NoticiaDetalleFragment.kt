package com.cruceelmilagro.app.ui.noticias

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.Noticia
import com.cruceelmilagro.app.databinding.FragmentNoticiaDetalleBinding
import com.cruceelmilagro.app.databinding.ItemComunidadComentarioBinding
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class NoticiaDetalleFragment : Fragment() {

    @Inject
    lateinit var firestore: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private var _binding: FragmentNoticiaDetalleBinding? = null
    private val binding get() = _binding!!

    private var commentsListener: ListenerRegistration? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentNoticiaDetalleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        val idNoticia = arguments?.getString("idNoticia") ?: ""
        
        if (idNoticia.isNotEmpty()) {
            loadNewsDetail(idNoticia)
            setupCommentsSection(idNoticia)
        } else {
            Toast.makeText(requireContext(), "Error: Noticia no encontrada", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadNewsDetail(idNoticia: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val docSnapshot = firestore.collection("noticias").document(idNoticia).get().await()
                if (docSnapshot.exists()) {
                    val noticia = docSnapshot.toObject(Noticia::class.java)
                    if (noticia != null) {
                        bindNews(noticia)
                    }
                } else {
                    Toast.makeText(requireContext(), "La noticia no existe en el servidor", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error al cargar noticia: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun bindNews(noticia: Noticia) {
        binding.tvTitle.text = noticia.titulo
        binding.tvContent.text = noticia.contenido
        binding.tvLocationBadge.text = noticia.ubicacion
        binding.tvDate.text = "Publicado recientemente"

        if (noticia.tieneImagen()) {
            // Spec 022: la foto completa (imagenes/1) con caché por versión; una URL `https://` sigue con Glide directo
            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(binding.ivHero, noticia.imagenCompleta(), noticia.imagenUrl)

            // Premium feature: Open cover photo in fullscreen on click
            binding.ivHero.setOnClickListener {
                showFullscreenImage(noticia.imagenCompleta(), noticia.imagenUrl)
            }
        } else {
            binding.ivHero.setImageResource(R.drawable.ic_logo_white)
            binding.ivHero.setOnClickListener(null)
        }

        binding.btnShare.setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, noticia.titulo)
                putExtra(Intent.EXTRA_TEXT, "Mira esta noticia en Cruce City: ${noticia.titulo} \n\n${noticia.contenido.take(150)}...\n\n¡Descarga la app municipal!")
            }
            startActivity(Intent.createChooser(shareIntent, "Compartir noticia vía"))
        }
    }

    private fun showFullscreenImage(imagen: com.cruceelmilagro.app.data.imagenes.ImagenRemota?, imagenUrl: String) {
        try {
            val dialog = Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(R.layout.dialog_fullscreen_image)
            
            val ivFullscreen = dialog.findViewById<ImageView>(R.id.ivFullscreen)
            val btnClose = dialog.findViewById<ImageButton>(R.id.btnClose)
            
            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(ivFullscreen, imagen, imagenUrl)
            
            // Allow close on click of the button or anywhere on the image
            btnClose.setOnClickListener { dialog.dismiss() }
            ivFullscreen.setOnClickListener { dialog.dismiss() }
            
            dialog.show()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Error al abrir la imagen: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupCommentsSection(idNoticia: String) {
        // Set layout manager
        binding.rvComentarios.layoutManager = LinearLayoutManager(requireContext())

        // Fetch comments in real-time
        commentsListener = firestore.collection("noticias")
            .document(idNoticia)
            .collection("comentarios")
            .orderBy("fecha", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    return@addSnapshotListener
                }
                if (snapshot != null && _binding != null) {
                    val commentsList = mutableListOf<ComentarioNews>()
                    for (doc in snapshot.documents) {
                        val comment = doc.toObject(ComentarioNews::class.java)?.copy(id = doc.id)
                        if (comment != null) {
                            commentsList.add(comment)
                        }
                    }
                    binding.rvComentarios.adapter = NewsComentarioAdapter(commentsList)
                }
            }

        // Send comment click listener
        binding.btnEnviarComentario.setOnClickListener {
            val content = binding.etComentario.text.toString().trim()
            if (content.isEmpty()) {
                Toast.makeText(requireContext(), "El comentario no puede estar vacío", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val isAnonimo = binding.switchAnonimo.isChecked
            if (isAnonimo) {
                saveComment(idNoticia, "Vecino Anónimo", content, true)
            } else {
                val currentUser = auth.currentUser
                if (currentUser != null) {
                    // Fetch real name from database if exists
                    firestore.collection("users").document(currentUser.uid).get()
                        .addOnSuccessListener { doc ->
                            val realName = if (doc != null && doc.exists()) {
                                doc.getString("nombre") ?: currentUser.displayName ?: "Vecino de Cruce"
                            } else {
                                currentUser.displayName ?: "Vecino de Cruce"
                            }
                            saveComment(idNoticia, realName, content, false)
                        }
                        .addOnFailureListener {
                            val realName = currentUser.displayName ?: "Vecino de Cruce"
                            saveComment(idNoticia, realName, content, false)
                        }
                } else {
                    saveComment(idNoticia, "Vecino de Cruce", content, false)
                }
            }
        }
    }

    private fun saveComment(idNoticia: String, nombre: String, contenido: String, esAnonimo: Boolean) {
        // Spec 028 D0.2: `uidAutor` (= quien escribe, aunque el comentario sea anónimo) para poder encontrarlos al darse de baja
        val uidAutor = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: return
        val commentData = hashMapOf(
            "uidAutor" to uidAutor,
            "nombreUsuario" to nombre,
            "contenido" to contenido,
            "anonimo" to esAnonimo,
            "fecha" to com.google.firebase.Timestamp.now()
        )

        firestore.collection("noticias")
            .document(idNoticia)
            .collection("comentarios")
            .add(commentData)
            .addOnSuccessListener {
                if (_binding != null) {
                    binding.etComentario.text.clear()
                    Toast.makeText(requireContext(), "Comentario publicado", Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(requireContext(), "Error al publicar comentario: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    override fun onDestroyView() {
        commentsListener?.remove()
        commentsListener = null
        super.onDestroyView()
        _binding = null
    }
}

@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class ComentarioNews(
    val id: String = "",
    val nombreUsuario: String = "",
    val contenido: String = "",
    val anonimo: Boolean = false,
    val fecha: com.google.firebase.Timestamp? = null
)

class NewsComentarioAdapter(private val items: List<ComentarioNews>) : RecyclerView.Adapter<NewsComentarioAdapter.ViewHolder>() {
    
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(
            ItemComunidadComentarioBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
        )
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.binding.tvAuthorName.text = item.nombreUsuario
        holder.binding.tvAvatarInitials.text = item.nombreUsuario.firstOrNull()?.uppercase()?.toString() ?: "V"
        holder.binding.tvContent.text = item.contenido
        
        val dateStr = if (item.fecha != null) {
            val date = item.fecha.toDate()
            val sdf = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault())
            sdf.format(date)
        } else {
            "Reciente"
        }
        holder.binding.tvTime.text = dateStr
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(val binding: ItemComunidadComentarioBinding) : RecyclerView.ViewHolder(binding.root)
}