package com.cruceelmilagro.app.ui.comunidad

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.PostComunidad
import com.cruceelmilagro.app.databinding.FragmentPostDetalleBinding
import com.cruceelmilagro.app.databinding.ItemComunidadComentarioBinding
import com.cruceelmilagro.app.databinding.ItemComunidadPostBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class PostDetalleFragment : Fragment() {

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository

    private var _binding: FragmentPostDetalleBinding? = null
    private val binding get() = _binding!!

    private var postId: String = ""
    private var postListener: ListenerRegistration? = null
    private var comentariosListener: ListenerRegistration? = null
    private var savedPostListener: ListenerRegistration? = null
    private var userNamesCache = mutableMapOf<String, String>()
    private var replyingToCommentId: String? = null
    private var replyingToAuthorName: String? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPostDetalleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        postId = arguments?.getString("postId") ?: ""
        if (postId.isEmpty()) {
            Toast.makeText(context, "Error: Publicación no encontrada", Toast.LENGTH_SHORT).show()
            requireActivity().onBackPressed()
            return
        }

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }
        
        setupPostHeader()
        setupComments()

        binding.btnSend.setOnClickListener {
            sendComment()
        }

        binding.ivCancelReply.setOnClickListener {
            replyingToCommentId = null
            replyingToAuthorName = null
            binding.llReplyIndicator.visibility = View.GONE
        }
    }

    private fun setupPostHeader() {
        val headerBinding = ItemComunidadPostBinding.bind(binding.postHeader.root)
        
        val currentUid = auth.currentUser?.uid ?: ""
        if (currentUid.isNotEmpty()) {
            savedPostListener?.remove()
            savedPostListener = db.collection("users").document(currentUid)
                .collection("guardados").document(postId)
                .addSnapshotListener { snapshot, error ->
                    if (_binding == null) return@addSnapshotListener
                    if (error != null || snapshot == null) return@addSnapshotListener
                    val isSaved = snapshot.exists()
                    if (isSaved) {
                        headerBinding.ivGuardar.setColorFilter(requireContext().cruceColor(R.color.cruce_warning))
                        headerBinding.tvGuardarText.setTextColor(requireContext().cruceColor(R.color.cruce_warning))
                    } else {
                        headerBinding.ivGuardar.setColorFilter(requireContext().cruceColor(R.color.cruce_text_secondary))
                        headerBinding.tvGuardarText.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
                    }
                }
        }
        
        postListener = db.collection("publicaciones").document(postId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val raw = snapshot.toObject(PostComunidad::class.java) ?: return@addSnapshotListener
                
                // Bind post info
                lifecycleScope.launch {
                    val authorUid = raw.uidAutor ?: ""
                    var name = "Anónimo"
                    if (!raw.esAnonimo && authorUid.isNotEmpty()) {
                        name = userNamesCache[authorUid] ?: run {
                            val userDoc = db.collection("users").document(authorUid).get().await()
                            val cachedName = userDoc.getString("nombre") ?: "Vecino"
                            userNamesCache[authorUid] = cachedName
                            cachedName
                        }
                    }
                    
                    headerBinding.tvAuthorName.text = name
                    headerBinding.tvAvatarInitials.text = if (raw.esAnonimo) "?" else name.firstOrNull()?.uppercase() ?: "U"
                }

                val timeStr = if (raw.fecha != null) {
                    val diff = System.currentTimeMillis() - raw.fecha.toDate().time
                    val minutes = diff / (60 * 1000)
                    val hours = minutes / 60
                    val days = hours / 24
                    when {
                        minutes < 1 -> "Hace un momento"
                        minutes < 60 -> "Hace $minutes min"
                        hours < 24 -> "Hace $hours horas"
                        else -> "Hace $days días"
                    }
                } else {
                    "Reciente"
                }
                
                headerBinding.tvTime.text = timeStr
                headerBinding.tvContent.text = raw.contenido
                headerBinding.tvLikeCount.text = raw.likedBy.size.toString()
                headerBinding.tvCommentCount.text = raw.commentCount.toString()
                
                val currentUid = auth.currentUser?.uid ?: ""
                val isLiked = raw.likedBy.contains(currentUid)
                if (isLiked) {
                    headerBinding.ivLike.setImageResource(com.cruceelmilagro.app.R.drawable.ic_favorite_filled)
                    headerBinding.ivLike.setColorFilter(requireContext().cruceColor(R.color.cruce_error))
                    headerBinding.tvLikeCount.setTextColor(requireContext().cruceColor(R.color.cruce_error))
                } else {
                    headerBinding.ivLike.setImageResource(com.cruceelmilagro.app.R.drawable.ic_favorite_border)
                    headerBinding.ivLike.setColorFilter(requireContext().cruceColor(R.color.cruce_text_secondary))
                    headerBinding.tvLikeCount.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
                }

                headerBinding.tvTypeTag.text = raw.tipo
                run {
                    val colores = TipoPublicacion.colores(raw.tipo)
                    headerBinding.tvTypeTag.setTextColor(requireContext().cruceColor(colores.texto))
                    headerBinding.tvTypeTag.setBackgroundColor(requireContext().cruceColor(colores.fondo))
                }

                // Clicks
                headerBinding.llLike.setOnClickListener {
                    toggleLike(raw)
                }

                headerBinding.llGuardar.setOnClickListener {
                    if (currentUid.isNotEmpty()) {
                        lifecycleScope.launch {
                            try {
                                val saveRef = db.collection("users").document(currentUid)
                                    .collection("guardados").document(postId)
                                val exists = saveRef.get().await().exists()
                                if (exists) {
                                    saveRef.delete().await()
                                } else {
                                    saveRef.set(mapOf("savedAt" to com.google.firebase.Timestamp.now())).await()
                                }
                            } catch (e: Exception) {
                                // Ignore
                            }
                        }
                    }
                }

                val isAuthor = currentUid == raw.uidAutor
                val rawEnableDirectChat = raw.enableDirectChat
                if (rawEnableDirectChat && !raw.esAnonimo && !isAuthor) {
                    headerBinding.llChatDirecto.visibility = View.VISIBLE
                    headerBinding.llChatDirecto.setOnClickListener {
                        val peerUid = raw.uidAutor ?: ""
                        lifecycleScope.launch {
                            try {
                                val userDoc = db.collection("users").document(peerUid).get().await()
                                val peerName = userDoc.getString("nombre") ?: "Vecino"
                                val chatId = if (currentUid < peerUid) "${currentUid}_${peerUid}_social" else "${peerUid}_${currentUid}_social"
                                
                                val bundle = Bundle().apply {
                                    putString("chatId", chatId)
                                    putString("peerUid", peerUid)
                                    putString("peerName", peerName)
                                    putString("quotedPostId", raw.idPost)
                                    putString("quotedPostContent", raw.contenido)
                                    putString("quotedPostAuthorName", peerName)
                                    putString("quotedPostImageUrl", raw.imagenUrl ?: "")
                                    putString("quotedPostType", raw.tipo)
                                }
                                findNavController().navigate(R.id.socialChatFragment, bundle)
                            } catch (e: Exception) {
                                // Ignore
                            }
                        }
                    }
                } else {
                    headerBinding.llChatDirecto.visibility = View.GONE
                }

                val authorClickListener = View.OnClickListener {
                    if (!raw.esAnonimo && !raw.uidAutor.isNullOrEmpty()) {
                        val bundle = Bundle().apply { putString("authorUid", raw.uidAutor) }
                        findNavController().navigate(R.id.perfilComunidadFragment, bundle)
                    }
                }
                headerBinding.tvAuthorName.setOnClickListener(authorClickListener)
                headerBinding.tvAvatarInitials.setOnClickListener(authorClickListener)
                headerBinding.flAvatar.setOnClickListener(authorClickListener)
            }
    }

    private fun setupComments() {
        binding.rvDetalle.layoutManager = LinearLayoutManager(requireContext())
        
        comentariosListener = db.collection("publicaciones").document(postId)
            .collection("comentarios")
            .orderBy("fecha", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    // Auditoría 0030: no dejar la lista de comentarios vacía sin decir por qué.
                    android.util.Log.e("PostDetalle", "Error al cargar los comentarios: ", error)
                    context?.let { Toast.makeText(it, R.string.comunidad_error_comentarios, Toast.LENGTH_LONG).show() }
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val commentsList = mutableListOf<ComentarioItem>()
                    for (doc in snapshot.documents) {
                        val id = doc.id
                        val content = doc.getString("contenido") ?: ""
                        val authorUid = doc.getString("uidAutor") ?: ""
                        val parentCommentId = doc.getString("parentCommentId")
                        val timestamp = doc.getTimestamp("fecha")
                        
                        val timeStr = if (timestamp != null) {
                            val diff = System.currentTimeMillis() - timestamp.toDate().time
                            val minutes = diff / (60 * 1000)
                            val hours = minutes / 60
                            val days = hours / 24
                            when {
                                minutes < 1 -> "Ahora"
                                minutes < 60 -> "${minutes}m"
                                hours < 24 -> "${hours}h"
                                else -> "${days}d"
                            }
                        } else {
                            "Ahora"
                        }
                        
                        commentsList.add(ComentarioItem(id, authorUid, content, timeStr, parentCommentId))
                    }

                    // Client-side nesting/threading algorithm
                    val mainComments = commentsList.filter { it.parentCommentId == null }
                    val replies = commentsList.filter { it.parentCommentId != null }

                    val threadedList = mutableListOf<ComentarioItem>()
                    for (main in mainComments) {
                        threadedList.add(main)
                        val mainReplies = replies.filter { it.parentCommentId == main.id }
                        threadedList.addAll(mainReplies)
                    }
                    val orphanedReplies = replies.filter { r -> mainComments.none { m -> m.id == r.parentCommentId } }
                    threadedList.addAll(orphanedReplies)

                    // Pre-fetch all missing authors concurrently to completely avoid "Cargando..."
                    lifecycleScope.launch {
                        val uidsToFetch = threadedList.map { it.authorUid }.distinct().filter { !userNamesCache.containsKey(it) }
                        if (uidsToFetch.isNotEmpty()) {
                            val jobs = uidsToFetch.map { uid ->
                                launch {
                                    try {
                                        val userDoc = db.collection("users").document(uid).get().await()
                                        val name = userDoc.getString("nombre") ?: "Vecino"
                                        userNamesCache[uid] = name
                                    } catch (e: Exception) {
                                        userNamesCache[uid] = "Vecino"
                                    }
                                }
                            }
                            jobs.forEach { it.join() }
                        }

                        if (_binding == null) return@launch

                        if (threadedList.isEmpty()) {
                            binding.tvNoComments.visibility = View.VISIBLE
                            binding.rvDetalle.visibility = View.GONE
                        } else {
                            binding.tvNoComments.visibility = View.GONE
                            binding.rvDetalle.visibility = View.VISIBLE
                            binding.rvDetalle.adapter = ComentarioRealAdapter(
                                threadedList, 
                                db, 
                                lifecycleScope, 
                                userNamesCache, 
                                onReportClick = { comment ->
                                    reportComment(comment)
                                },
                                onReplyClick = { comment ->
                                    replyingToCommentId = comment.id
                                    lifecycleScope.launch {
                                        try {
                                            val authorName = userNamesCache[comment.authorUid] ?: "Vecino"
                                            replyingToAuthorName = authorName
                                            binding.tvReplyIndicatorText.text = "Respondiendo a $authorName..."
                                            binding.llReplyIndicator.visibility = View.VISIBLE
                                            binding.etComment.requestFocus()
                                            
                                            val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                                            imm?.showSoftInput(binding.etComment, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                                        } catch (e: Exception) {
                                            // Ignore
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
    }

    private fun sendComment() {
        val text = binding.etComment.text.toString().trim()
        if (text.isEmpty()) return
        
        val currentUid = auth.currentUser?.uid ?: return
        binding.etComment.text.clear()

        val parentId = replyingToCommentId
        replyingToCommentId = null
        replyingToAuthorName = null
        binding.llReplyIndicator.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val commentRef = db.collection("publicaciones").document(postId)
                    .collection("comentarios").document()
                
                val commentData = mutableMapOf<String, Any>(
                    "idComentario" to commentRef.id,
                    "uidAutor" to currentUid,
                    "contenido" to text,
                    "fecha" to com.google.firebase.Timestamp.now()
                )

                if (parentId != null) {
                    commentData["parentCommentId"] = parentId
                }

                commentRef.set(commentData).await()

                // Increment comment count in transaction
                val postRef = db.collection("publicaciones").document(postId)
                var postAuthorUid = ""
                db.runTransaction { transaction ->
                    val snapshot = transaction.get(postRef)
                    postAuthorUid = snapshot.getString("uidAutor") ?: ""
                    val currentCount = snapshot.getLong("commentCount") ?: 0L
                    transaction.update(postRef, "commentCount", currentCount + 1)
                }.await()

                if (postAuthorUid.isNotEmpty() && postAuthorUid != currentUid) {
                    val commenterName = userNamesCache[currentUid] ?: "Un vecino"
                    notificationsRepository.sendNotification(
                        peerUid = postAuthorUid,
                        titulo = "¡Comentaron tu publicación! 💬",
                        descripcion = "$commenterName comentó: \"$text\"",
                        tipo = "comunidad"
                    )
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error al enviar comentario", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun toggleLike(post: PostComunidad) {
        val currentUid = auth.currentUser?.uid ?: return
        lifecycleScope.launch {
            try {
                val postRef = db.collection("publicaciones").document(post.idPost)
                db.runTransaction { transaction ->
                    val snapshot = transaction.get(postRef)
                    val likedBy = snapshot.get("likedBy") as? List<*> ?: emptyList<Any>()
                    val list = likedBy.map { it.toString() }.toMutableList()
                    if (list.contains(currentUid)) {
                        list.remove(currentUid)
                    } else {
                        list.add(currentUid)
                    }
                    transaction.update(postRef, "likedBy", list)
                    transaction.update(postRef, "likes", list.size)
                }.await()
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private fun mostrarDialogoCompartir(post: PostComunidad) {
        val context = requireContext()
        val container = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(40, 20, 40, 10)
        }
        val inputCard = com.google.android.material.card.MaterialCardView(context).apply {
            radius = 12f
            strokeWidth = 2
            strokeColor = requireContext().cruceColor(R.color.cruce_text_secondary)
            cardElevation = 0f
            setCardBackgroundColor(requireContext().cruceColor(R.color.cruce_surface))
        }
        val editText = android.widget.EditText(context).apply {
            nunito()
            hint = "Escribe un comentario (opcional)..."
            textSize = 14f
            setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
            setHintTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
            background = null
            setPadding(24, 24, 24, 24)
            minLines = 3
            gravity = android.view.Gravity.TOP
        }
        inputCard.addView(editText)
        container.addView(inputCard)

        com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle("Compartir Publicación")
            .setView(container)
            .setPositiveButton("Compartir") { _, _ ->
                val desc = editText.text.toString().trim()
                sharePost(post, desc)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun sharePost(post: PostComunidad, descripcion: String) {
        val currentUid = auth.currentUser?.uid ?: return
        lifecycleScope.launch {
            try {
                val postRef = db.collection("publicaciones").document(post.idPost)
                db.runTransaction { transaction ->
                    val snapshot = transaction.get(postRef)
                    val currentShareCount = snapshot.getLong("shareCount") ?: 0L
                    transaction.update(postRef, "shareCount", currentShareCount + 1)
                }.await()

                val sharedRef = db.collection("compartidos").document()
                val sharedData = mapOf(
                    "idCompartido" to sharedRef.id,
                    "uidUsuario" to currentUid,
                    "postId" to post.idPost,
                    "descripcion" to descripcion,
                    "timestamp" to com.google.firebase.Timestamp.now()
                )
                sharedRef.set(sharedData).await()
                Toast.makeText(context, "¡Publicación compartida!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private fun reportComment(comment: ComentarioItem) {
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle("Reportar Comentario")
            .setMessage("¿Deseas reportar este comentario por contenido inapropiado?\n\nAl acumular 5 reportes, la publicación será eliminada automáticamente.")
            .setPositiveButton("Reportar") { dialog, _ ->
                dialog.dismiss()
                performReportTransaction()
            }
            .setNegativeButton("Cancelar") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun performReportTransaction() {
        lifecycleScope.launch {
            try {
                val postRef = db.collection("publicaciones").document(postId)
                var postDeleted = false
                db.runTransaction { transaction ->
                    val snapshot = transaction.get(postRef)
                    if (snapshot.exists()) {
                        val currentReports = snapshot.getLong("reportes") ?: 0L
                        val newReports = currentReports + 1
                        if (newReports >= 5) {
                            transaction.delete(postRef)
                            postDeleted = true
                        } else {
                            transaction.update(postRef, "reportes", newReports)
                        }
                    }
                }.await()

                if (postDeleted) {
                    Toast.makeText(context, "La publicación ha sido eliminada por acumular 5 reportes comunitarios.", Toast.LENGTH_LONG).show()
                    requireActivity().onBackPressed()
                } else {
                    Toast.makeText(context, "Comentario reportado con éxito.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error al reportar el comentario", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        postListener?.remove()
        comentariosListener?.remove()
        savedPostListener?.remove()
        _binding = null
    }
}

data class ComentarioItem(
    val id: String, 
    val authorUid: String, 
    val content: String, 
    val timeAgo: String, 
    val parentCommentId: String? = null
)

class ComentarioRealAdapter(
    private val items: List<ComentarioItem>,
    private val db: FirebaseFirestore,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val namesCache: MutableMap<String, String>,
    private val onReportClick: (ComentarioItem) -> Unit,
    private val onReplyClick: (ComentarioItem) -> Unit
) : RecyclerView.Adapter<ComentarioRealAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(ItemComunidadComentarioBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.binding.tvContent.text = item.content
        holder.binding.tvTime.text = item.timeAgo

        holder.binding.ivReportComment.setOnClickListener {
            onReportClick(item)
        }

        holder.binding.tvReply.setOnClickListener {
            onReplyClick(item)
        }

        // Apply dynamic margins for nested replies
        val lp = holder.binding.llCommentRoot.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp != null) {
            val density = holder.itemView.context.resources.displayMetrics.density
            if (item.parentCommentId != null) {
                lp.marginStart = (48 * density).toInt() // shift right for reply
                holder.binding.tvReply.visibility = View.GONE
            } else {
                lp.marginStart = (0 * density).toInt() // normal alignment
                holder.binding.tvReply.visibility = View.VISIBLE
            }
            holder.binding.llCommentRoot.layoutParams = lp
        }

        val cachedName = namesCache[item.authorUid]
        if (cachedName != null) {
            holder.binding.tvAuthorName.text = cachedName
            holder.binding.tvAvatarInitials.text = cachedName.firstOrNull()?.uppercase() ?: "U"
        } else {
            holder.binding.tvAuthorName.text = "Vecino"
            holder.binding.tvAvatarInitials.text = "V"
            scope.launch {
                try {
                    val userDoc = db.collection("users").document(item.authorUid).get().await()
                    val name = userDoc.getString("nombre") ?: "Vecino"
                    namesCache[item.authorUid] = name
                    holder.binding.tvAuthorName.text = name
                    holder.binding.tvAvatarInitials.text = name.firstOrNull()?.uppercase() ?: "U"
                } catch (e: Exception) {
                    holder.binding.tvAuthorName.text = "Vecino"
                    holder.binding.tvAvatarInitials.text = "V"
                }
            }
        }
    }

    override fun getItemCount() = items.size
    inner class ViewHolder(val binding: ItemComunidadComentarioBinding) : RecyclerView.ViewHolder(binding.root)
}