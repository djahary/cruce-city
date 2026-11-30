package com.cruceelmilagro.app.ui.comunidad

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.model.PostComunidad
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

/** Publicaciones que trae el muro (spec 021). */
internal const val LIMITE_MURO = 30L

@HiltViewModel
class ComunidadViewModel @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository
) : ViewModel() {

    private val _postsState = MutableStateFlow<List<Post>>(emptyList())
    val postsState: StateFlow<List<Post>> = _postsState

    private val _socialPostsState = MutableStateFlow<List<Post>>(emptyList())
    val socialPostsState: StateFlow<List<Post>> = _socialPostsState

    /** Estado de carga del muro (spec 006 B6): esqueleto hasta la primera respuesta, o error con «Reintentar». */
    private val _muroCargado = MutableStateFlow(false)
    val muroCargado: StateFlow<Boolean> = _muroCargado
    private val _muroConError = MutableStateFlow(false)
    val muroConError: StateFlow<Boolean> = _muroConError

    fun filtroActual(): String = currentFiltro

    /** «Reintentar» tras un error de lectura del muro. */
    fun reintentarMuro() {
        _muroConError.value = false
        _muroCargado.value = false
        listenToPosts()
    }

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    private val _savedPostIds = MutableStateFlow<Set<String>>(emptySet())
    val savedPostIds: StateFlow<Set<String>> = _savedPostIds

    fun getCurrentUid(): String = auth.currentUser?.uid ?: ""

    private var postsListener: ListenerRegistration? = null
    private var compartidosListener: ListenerRegistration? = null
    private var savedListener: ListenerRegistration? = null
    private val userNamesCache = mutableMapOf<String, String>()
    private val userPhotosCache = mutableMapOf<String, String>()
    private var currentFiltro: String = "Todos"
    private var rawPostsList = emptyList<PostComunidad>()
    private var rawSharesList = emptyList<SharedPostDoc>()
    var selectedTabPosition: Int = 0

    init {
        listenToPosts()
        listenToSharedPosts()
        listenToSavedPosts()
    }

    private fun listenToPosts() {
        postsListener?.remove()
        postsListener = db.collection("publicaciones")
            .orderBy("fecha", Query.Direction.DESCENDING)
            .limit(LIMITE_MURO) // spec 021: el muro trae las más recientes, no toda la colección
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    _muroConError.value = true
                    _muroCargado.value = true
                    _isRefreshing.value = false
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    _muroConError.value = false
                    val rawList = snapshot.toObjects(PostComunidad::class.java)
                    rawPostsList = rawList
                    updatePostsState()
                }
            }
    }

    private fun listenToSharedPosts() {
        compartidosListener?.remove()
        compartidosListener = db.collection("compartidos")
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val rawList = snapshot.toObjects(SharedPostDoc::class.java)
                    rawSharesList = rawList
                    updatePostsState()
                }
            }
    }

    private fun updatePostsState() {
        viewModelScope.launch {
            // 1. Gather all unique UIDs that need to be displayed
            val uidsToFetch = mutableSetOf<String>()
            for (raw in rawPostsList) {
                if (!raw.esAnonimo && !raw.uidAutor.isNullOrEmpty()) {
                    uidsToFetch.add(raw.uidAutor)
                }
            }
            for (share in rawSharesList) {
                if (!share.uidUsuario.isNullOrEmpty()) {
                    uidsToFetch.add(share.uidUsuario)
                }
                val originalRaw = rawPostsList.find { it.idPost == share.postId }
                if (originalRaw != null && !originalRaw.esAnonimo && !originalRaw.uidAutor.isNullOrEmpty()) {
                    uidsToFetch.add(originalRaw.uidAutor)
                }
            }

            // Filter out UIDs already cached
            val missingUids = uidsToFetch.filter { !userNamesCache.containsKey(it) }

            // 2. Fetch missing UIDs in parallel (concurrently)
            if (missingUids.isNotEmpty()) {
                val jobs = missingUids.map { uid ->
                    viewModelScope.launch {
                        try {
                            val userDoc = db.collection("users").document(uid).get().await()
                            val name = userDoc.getString("nombre") ?: "Vecino"
                            val fotoPerfil = userDoc.getString("fotoVersion") ?: ""
                            userNamesCache[uid] = name
                            userPhotosCache[uid] = fotoPerfil
                        } catch (e: Exception) {
                            userNamesCache[uid] = "Vecino"
                            userPhotosCache[uid] = ""
                        }
                    }
                }
                jobs.forEach { it.join() } // Wait for all asynchronous fetches to complete
            }

            // 3. Map list items - Cache is completely filled, so no placeholders!
            val normalPosts = rawPostsList.map { raw ->
                val authorUid = raw.uidAutor ?: ""
                var name = "Anónimo"
                if (!raw.esAnonimo && authorUid.isNotEmpty()) {
                    name = userNamesCache[authorUid] ?: "Vecino"
                }
                
                val timeStr = formatTime(raw.fecha)
                val post = Post(
                    id = raw.idPost,
                    authorName = name,
                    isAnonymous = raw.esAnonimo,
                    type = raw.tipo,
                    content = raw.contenido,
                    imageUrl = raw.imagenUrl.ifBlank { null }, imagenesVersion = raw.imagenesVersion.ifBlank { null },
                    timeAgo = timeStr,
                    likeCount = raw.likedBy.size,
                    commentCount = raw.commentCount,
                    likedBy = raw.likedBy,
                    shareCount = raw.shareCount,
                    authorUid = authorUid,
                    authorPhotoUrl = userPhotosCache[authorUid],
                    animo = raw.animo,
                    enableDirectChat = raw.enableDirectChat,
                    isSaved = _savedPostIds.value.contains(raw.idPost),
                    timestampMillis = raw.fecha?.toDate()?.time ?: 0L
                )
                val timeMillis = raw.fecha?.toDate()?.time ?: 0L
                post to timeMillis
            }

            val sharedPosts = rawSharesList.mapNotNull { share ->
                val originalRaw = rawPostsList.find { it.idPost == share.postId } ?: return@mapNotNull null
                
                val sharerUid = share.uidUsuario
                val sharerName = userNamesCache[sharerUid] ?: "Vecino"

                val authorUid = originalRaw.uidAutor ?: ""
                var authorName = "Anónimo"
                if (!originalRaw.esAnonimo && authorUid.isNotEmpty()) {
                    authorName = userNamesCache[authorUid] ?: "Vecino"
                }

                val timeStr = formatTime(originalRaw.fecha)
                val post = Post(
                    id = "${originalRaw.idPost}_shared_${share.idCompartido}",
                    authorName = authorName,
                    isAnonymous = originalRaw.esAnonimo,
                    type = originalRaw.tipo,
                    content = originalRaw.contenido,
                    imageUrl = originalRaw.imagenUrl.ifBlank { null }, imagenesVersion = originalRaw.imagenesVersion.ifBlank { null },
                    timeAgo = timeStr,
                    likeCount = originalRaw.likedBy.size,
                    commentCount = originalRaw.commentCount,
                    likedBy = originalRaw.likedBy,
                    shareCount = originalRaw.shareCount,
                    authorUid = authorUid,
                    authorPhotoUrl = userPhotosCache[authorUid],
                    sharedByComment = share.descripcion,
                    sharedByUserName = sharerName,
                    sharedByPhotoUrl = userPhotosCache[sharerUid],
                    sharedByUid = sharerUid,
                    animo = originalRaw.animo,
                    enableDirectChat = originalRaw.enableDirectChat,
                    isSaved = _savedPostIds.value.contains(originalRaw.idPost),
                    timestampMillis = share.timestamp?.toDate()?.time ?: 0L
                )
                val timeMillis = share.timestamp?.toDate()?.time ?: 0L
                post to timeMillis
            }

            val mergedList = (normalPosts + sharedPosts)
                .sortedByDescending { it.second }
                .map { it.first }

            if (currentFiltro == "Todos") {
                _postsState.value = mergedList.filter { it.type != "Social" }
            } else {
                _postsState.value = mergedList.filter { it.type == currentFiltro }
            }
            _socialPostsState.value = mergedList.filter { it.type == "Social" }
            _muroCargado.value = true
            _isRefreshing.value = false
        }
    }

    private fun formatTime(timestamp: com.google.firebase.Timestamp?): String {
        if (timestamp == null) return "Reciente"
        val diff = System.currentTimeMillis() - timestamp.toDate().time
        val minutes = diff / (60 * 1000)
        val hours = minutes / 60
        val days = hours / 24
        return when {
            minutes < 1 -> "Hace un momento"
            minutes < 60 -> "Hace $minutes min"
            hours < 24 -> "Hace $hours horas"
            else -> "Hace $days días"
        }
    }

    private suspend fun fetchAndCacheName(uid: String) {
        try {
            val userDoc = db.collection("users").document(uid).get().await()
            val name = userDoc.getString("nombre") ?: "Vecino"
            val fotoPerfil = userDoc.getString("fotoVersion") ?: ""
            userNamesCache[uid] = name
            userPhotosCache[uid] = fotoPerfil
        } catch (e: Exception) {
            userNamesCache[uid] = "Vecino"
            userPhotosCache[uid] = ""
        }
    }

    fun setFiltro(tipo: String) {
        currentFiltro = tipo
        updatePostsState()
    }

    fun refreshData() {
        _isRefreshing.value = true
        listenToPosts()
        listenToSharedPosts()
    }

    fun toggleLike(postId: String) {
        val currentUid = auth.currentUser?.uid ?: return
        val actualPostId = if (postId.contains("_shared_")) postId.substringBefore("_shared_") else postId
        viewModelScope.launch {
            try {
                val postRef = db.collection("publicaciones").document(actualPostId)
                var authorUid = ""
                var content = ""
                var isNewLike = false
                db.runTransaction { transaction ->
                    val snapshot = transaction.get(postRef)
                    val likedBy = snapshot.get("likedBy") as? List<*> ?: emptyList<Any>()
                    val list = likedBy.map { it.toString() }.toMutableList()
                    authorUid = snapshot.getString("uidAutor") ?: ""
                    content = snapshot.getString("contenido") ?: ""
                    
                    if (list.contains(currentUid)) {
                        list.remove(currentUid)
                        isNewLike = false
                    } else {
                        list.add(currentUid)
                        isNewLike = true
                    }
                    transaction.update(postRef, "likedBy", list)
                    transaction.update(postRef, "likes", list.size)
                }.await()
                
                if (isNewLike && authorUid.isNotEmpty() && authorUid != currentUid) {
                    val likerName = userNamesCache[currentUid] ?: "Un vecino"
                    notificationsRepository.sendNotification(
                        peerUid = authorUid,
                        titulo = "¡Le gustó tu publicación! ❤️",
                        descripcion = "A $likerName le gustó tu publicación: \"${content.take(35)}...\"",
                        tipo = "comunidad"
                    )
                }
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    fun sharePost(postId: String, descripcion: String) {
        val currentUid = auth.currentUser?.uid ?: return
        val actualPostId = if (postId.contains("_shared_")) postId.substringBefore("_shared_") else postId
        viewModelScope.launch {
            try {
                val postRef = db.collection("publicaciones").document(actualPostId)
                var authorUid = ""
                var content = ""
                db.runTransaction { transaction ->
                    val snapshot = transaction.get(postRef)
                    authorUid = snapshot.getString("uidAutor") ?: ""
                    content = snapshot.getString("contenido") ?: ""
                    val currentShareCount = snapshot.getLong("shareCount") ?: 0L
                    transaction.update(postRef, "shareCount", currentShareCount + 1)
                }.await()

                val sharedRef = db.collection("compartidos").document()
                val sharedData = mapOf(
                    "idCompartido" to sharedRef.id,
                    "uidUsuario" to currentUid,
                    "postId" to actualPostId,
                    "descripcion" to descripcion,
                    "timestamp" to com.google.firebase.Timestamp.now()
                )
                sharedRef.set(sharedData).await()
                
                if (authorUid.isNotEmpty() && authorUid != currentUid) {
                    val sharerName = userNamesCache[currentUid] ?: "Un vecino"
                    notificationsRepository.sendNotification(
                        peerUid = authorUid,
                        titulo = "¡Compartieron tu publicación! 📢",
                        descripcion = "$sharerName compartió tu publicación: \"${content.take(35)}...\"",
                        tipo = "comunidad"
                    )
                }
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    fun listenToSavedPosts() {
        val uid = auth.currentUser?.uid ?: return
        if (savedListener != null) return
        
        savedListener = db.collection("users").document(uid).collection("guardados")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("ComunidadViewModel", "Error listening to saved posts: ", error)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val ids = snapshot.documents.map { it.id }.toSet()
                    _savedPostIds.value = ids
                    updatePostsState()
                }
            }
    }

    fun toggleSavePost(postId: String) {
        val uid = auth.currentUser?.uid ?: return
        val actualPostId = if (postId.contains("_shared_")) postId.substringBefore("_shared_") else postId
        viewModelScope.launch {
            try {
                val saveRef = db.collection("users").document(uid).collection("guardados").document(actualPostId)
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

    override fun onCleared() {
        postsListener?.remove()
        compartidosListener?.remove()
        savedListener?.remove()
        super.onCleared()
    }
}

@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class SharedPostDoc(
    val idCompartido: String = "",
    val uidUsuario: String = "",
    val postId: String = "",
    val descripcion: String? = null,
    val timestamp: com.google.firebase.Timestamp? = null
)