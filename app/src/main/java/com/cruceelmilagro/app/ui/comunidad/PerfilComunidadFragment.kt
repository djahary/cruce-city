package com.cruceelmilagro.app.ui.comunidad

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.graphics.Color
import com.bumptech.glide.Glide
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
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.PostComunidad
import com.cruceelmilagro.app.databinding.FragmentPerfilComunidadBinding
import com.google.android.material.tabs.TabLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

@AndroidEntryPoint
class PerfilComunidadFragment : Fragment() {

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository

    private var _binding: FragmentPerfilComunidadBinding? = null
    private val binding get() = _binding!!

    private val pickCoverLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                try {
                    // Spec 021: la portada se redimensiona y comprime como toda imagen (antes se subía el archivo crudo,
                    // que podía pasar del límite de 1 MiB de un documento) y respeta el tope MAX_BASE64_CHARS.
                    val uid = auth.currentUser?.uid ?: return@launch
                    // Spec 022: la portada va a users/{uid}/imagenes/portada con su propia versión, en un solo lote
                    val r = com.cruceelmilagro.app.data.imagenes.ImagenesUploader(requireContext().applicationContext, db).subirUnica(uid, uri, "portada", "portadaVersion")
                    if (r is com.cruceelmilagro.app.data.imagenes.ImagenesUploader.Resultado2.Ok) {
                        Toast.makeText(context, "Portada actualizada ✓", Toast.LENGTH_SHORT).show()
                        loadProfileInfo()
                    } else {
                        Toast.makeText(context, "No se pudo usar esa imagen. Prueba con otra.", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Error al cargar la portada: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private var authorUid: String = ""
    private lateinit var adapter: ComunidadAdapter
    private lateinit var friendsListAdapter: SocialAdapter
    private var userNamesCache = mutableMapOf<String, String>()
    private var userPhotosCache = mutableMapOf<String, String>()

    private var postsListener: ListenerRegistration? = null
    private var compartidosListener: ListenerRegistration? = null
    private var savedPostsListener: ListenerRegistration? = null
    private var friendshipListener: ListenerRegistration? = null
    private var sentRequestListener: ListenerRegistration? = null
    private var receivedRequestListener: ListenerRegistration? = null
    private var friendsListener: ListenerRegistration? = null

    enum class FriendState {
        NONE, SENT, RECEIVED, FRIENDS
    }
    private var friendState = FriendState.NONE

    private var myPosts = listOf<Post>()
    private var sharedPosts = listOf<Post>()
    private var savedPosts = listOf<Post>()
    private var friendsList = listOf<NeighborProfile>()
    private var savedIds = setOf<String>()
    private var selectedTab = 0 // 0 = Publicaciones, 1 = Compartidas, 2 = Amigos, 3 = Guardadas
    /** Auditoría 0030: una carga que falla no se muestra como «cero»; la pestaña avisa y deja reintentar. Índice = pestaña. */
    private val falloCarga = BooleanArray(4)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPerfilComunidadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        authorUid = arguments?.getString("authorUid") ?: auth.currentUser?.uid ?: ""
        if (authorUid.isEmpty()) {
            Toast.makeText(context, "Usuario no especificado", Toast.LENGTH_SHORT).show()
            requireActivity().onBackPressed()
            return
        }

        val currentUid = auth.currentUser?.uid ?: ""
        if (currentUid.isNotEmpty()) {
            listenToSavedPosts()
        }
        if (currentUid.isNotEmpty() && authorUid != currentUid) {
            listenToFriendship(currentUid, authorUid)
            binding.btnFriendAction.setOnClickListener {
                handleFriendshipAction(currentUid, authorUid)
            }
        }
        binding.btnReintentarCarga.setOnClickListener { reintentarCarga() }
        binding.tabLayout.removeAllTabs()
        binding.tabLayout.addTab(binding.tabLayout.newTab().setText("Publicaciones"))
        binding.tabLayout.addTab(binding.tabLayout.newTab().setText("Compartidas"))
        binding.tabLayout.addTab(binding.tabLayout.newTab().setText("Amigos"))

        if (authorUid == currentUid) {
            binding.btnSocialSettings.visibility = View.VISIBLE
            binding.btnEditCover.visibility = View.VISIBLE
            
            binding.btnSocialSettings.setOnClickListener {
                val bottomSheet = AjustesRedSocialBottomSheet {
                    loadProfileInfo()
                }
                bottomSheet.show(childFragmentManager, "AjustesRedSocial")
            }
            
            binding.btnEditCover.setOnClickListener {
                pickCoverLauncher.launch("image/*")
            }
            
            binding.tabLayout.addTab(binding.tabLayout.newTab().setText("Guardadas"))
            listenToFriendRequests(currentUid)
        }

        listenToFriendsCountAndList()
        binding.llFriendsCountContainer.setOnClickListener {
            binding.tabLayout.getTabAt(2)?.select()
        }

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }

        setupRecyclerView()
        loadProfileInfo()
        listenToPosts()
        listenToSharedPosts()
        setupTabs()

        // Argumento opcional: abrir directo en una pestaña (p. ej. «Guardadas» desde Perfil → Guardados).
        // Solo existe para mi propio perfil (las ajenas no tienen pestaña de guardadas).
        val initialTab = arguments?.getInt("initialTab", 0) ?: 0
        if (initialTab > 0) binding.tabLayout.getTabAt(initialTab)?.select()
    }

    private fun setupRecyclerView() {
        adapter = ComunidadAdapter(
            currentUid = auth.currentUser?.uid ?: "",
            onPostClick = { post ->
                val bundle = Bundle().apply { putString("postId", post.id) }
                findNavController().navigate(R.id.postDetalleFragment, bundle)
            },
            onLikeClick = { post ->
                toggleLike(post.id)
            },
            onChatDirectoClick = { post ->
                val currentUid = auth.currentUser?.uid ?: ""
                val peerUid = post.authorUid
                val peerName = post.authorName
                val chatId = if (currentUid < peerUid) "${currentUid}_${peerUid}_social" else "${peerUid}_${currentUid}_social"
                
                val bundle = Bundle().apply {
                    putString("chatId", chatId)
                    putString("peerUid", peerUid)
                    putString("peerName", peerName)
                    putString("quotedPostId", post.id)
                    putString("quotedPostContent", post.content)
                    putString("quotedPostAuthorName", post.authorName)
                    putString("quotedPostImageUrl", post.imageUrl ?: "")
                    putString("quotedPostType", post.type)
                }
                findNavController().navigate(R.id.socialChatFragment, bundle)
            },
            onAuthorClick = { post ->
                if (post.authorUid != authorUid) {
                    val bundle = Bundle().apply { putString("authorUid", post.authorUid) }
                    findNavController().navigate(R.id.perfilComunidadFragment, bundle)
                }
            },
            onSharerClick = { post ->
                post.sharedByUid?.let { uid ->
                    if (uid != authorUid) {
                        val bundle = Bundle().apply { putString("authorUid", uid) }
                        findNavController().navigate(R.id.perfilComunidadFragment, bundle)
                    }
                }
            },
            onSaveClick = { post ->
                toggleSavePost(post.id)
                val msg = if (post.isSaved) "Publicación eliminada de guardados" else "Publicación guardada ✓"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        )
        
        friendsListAdapter = SocialAdapter(isHorizontal = false) { profile ->
            if (profile.uid != authorUid) {
                val bundle = Bundle().apply { putString("authorUid", profile.uid) }
                findNavController().navigate(R.id.perfilComunidadFragment, bundle)
            }
        }
        
        binding.rvPerfilComunidad.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPerfilComunidad.adapter = adapter
    }

    private fun loadProfileInfo() {
        lifecycleScope.launch {
            try {
                val userDoc = db.collection("users").document(authorUid).get().await()
                val name = userDoc.getString("nombre") ?: "Vecino"
                val initials = name.firstOrNull()?.uppercase() ?: "V"
                val fotoPerfil = userDoc.getString("fotoVersion") ?: ""
                // Spec 022: la portada sale de users/{uid}/imagenes/portada (caché por `portadaVersion`)
                val portada = com.cruceelmilagro.app.data.imagenes.Imagenes.portada(authorUid, userDoc.getString("portadaVersion"))
                if (portada != null) {
                    com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivCoverImage, portada, alFallar = { binding.ivCoverImage.setImageResource(R.drawable.bg_appbar_gradient) })
                } else {
                    binding.ivCoverImage.setImageResource(R.drawable.bg_appbar_gradient)
                }
                
                val esAdmin = userDoc.getBoolean("esAdmin") ?: false
                val esVendedor = userDoc.getBoolean("esVendedor") ?: false
                val esChofer = userDoc.getBoolean("esChofer") ?: false
                val rol = when {
                    esAdmin -> "Administrador"
                    esVendedor -> "Vendedor Autorizado"
                    esChofer -> "Chofer Autorizado"
                    else -> "Vecino de la Comunidad"
                }

                binding.tvUserName.text = name
                binding.tvUserSubtitle.text = rol
                userNamesCache[authorUid] = name
                userPhotosCache[authorUid] = fotoPerfil

                val habilitarChatPerfil = userDoc.getBoolean("habilitarChatPerfil") ?: true
                val currentUid = auth.currentUser?.uid ?: ""
                
                if (authorUid != currentUid && habilitarChatPerfil) {
                    binding.btnEnviarMensaje.visibility = View.VISIBLE
                    binding.btnEnviarMensaje.setOnClickListener {
                        val bundle = Bundle().apply {
                            putString("peerUid", authorUid)
                            putString("peerName", name)
                        }
                        findNavController().navigate(R.id.socialChatFragment, bundle)
                    }
                } else {
                    binding.btnEnviarMensaje.visibility = View.GONE
                }

                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(binding.ivAvatarImage, binding.tvAvatarInitials, authorUid, fotoPerfil, name)
            } catch (e: Exception) {
                binding.tvUserName.text = "Vecino de Cruce"
                binding.tvAvatarInitials.visibility = View.VISIBLE
                binding.ivAvatarImage.visibility = View.GONE
                binding.tvAvatarInitials.text = "V"
                binding.btnEnviarMensaje.visibility = View.GONE
            }
        }
    }

    private fun listenToPosts() {
        postsListener?.remove()
        postsListener = db.collection("publicaciones")
            .whereEqualTo("uidAutor", authorUid)
            .orderBy("fecha", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("PerfilComunidad", "Error en listenToPosts: ", error)
                    falloCarga[0] = true
                    updateListDisplay()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    falloCarga[0] = false
                    val rawList = snapshot.toObjects(PostComunidad::class.java)
                    
                    val currentUid = auth.currentUser?.uid ?: ""
                    val filteredRaw = rawList.filter { !it.esAnonimo || authorUid == currentUid }
                    
                    binding.tvPostsCount.text = filteredRaw.size.toString()
                    
                    lifecycleScope.launch {
                        myPosts = filteredRaw.map { raw ->
                            val timeStr = formatTime(raw.fecha)
                            val name = userNamesCache[authorUid] ?: try {
                                val userDoc = db.collection("users").document(authorUid).get().await()
                                val cachedName = userDoc.getString("nombre") ?: "Vecino"
                                userNamesCache[authorUid] = cachedName
                                userPhotosCache[authorUid] = userDoc.getString("fotoVersion") ?: ""
                                cachedName
                            } catch (e: Exception) {
                                // Auditoría 0030: sin red o sin permiso, esta lectura lanzaba y cerraba la app (la corrutina no la capturaba).
                                // El nombre de respaldo no se guarda en la caché: se vuelve a pedir en la siguiente carga.
                                android.util.Log.w("PerfilComunidad", "No se pudo leer el nombre del autor: ", e)
                                "Vecino"
                            }
                            
                            Post(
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
                                isSaved = savedIds.contains(raw.idPost)
                            )
                        }
                        updateListDisplay()
                    }
                }
            }
    }

    private fun listenToSharedPosts() {
        compartidosListener?.remove()
        compartidosListener = db.collection("compartidos")
            .whereEqualTo("uidUsuario", authorUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("PerfilComunidad", "Error en listenToSharedPosts: ", error)
                    falloCarga[1] = true
                    updateListDisplay()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    falloCarga[1] = false
                    val sortedDocs = snapshot.documents.sortedByDescending { it.getTimestamp("timestamp")?.seconds ?: 0L }
                    binding.tvSharesCount.text = sortedDocs.size.toString()

                    lifecycleScope.launch {
                        val postsTemp = mutableListOf<Post>()
                        for (doc in sortedDocs) {
                            val pid = doc.getString("postId") ?: continue
                            val desc = doc.getString("descripcion")
                            try {
                                val postDoc = db.collection("publicaciones").document(pid).get().await()
                                if (postDoc.exists()) {
                                    val raw = postDoc.toObject(PostComunidad::class.java)
                                    if (raw != null) {
                                        val autUid = raw.uidAutor ?: ""
                                        val authorName = if (raw.esAnonimo) "Anónimo" else {
                                            userNamesCache[autUid] ?: run {
                                                val userDoc = db.collection("users").document(autUid).get().await()
                                                val cachedName = userDoc.getString("nombre") ?: "Vecino"
                                                userNamesCache[autUid] = cachedName
                                                userPhotosCache[autUid] = userDoc.getString("fotoVersion") ?: ""
                                                cachedName
                                            }
                                        }
                                        val timeStr = formatTime(raw.fecha)
                                        
                                        val sharerName = userNamesCache[authorUid] ?: run {
                                            val userDoc = db.collection("users").document(authorUid).get().await()
                                            val cachedName = userDoc.getString("nombre") ?: "Vecino"
                                            userNamesCache[authorUid] = cachedName
                                            userPhotosCache[authorUid] = userDoc.getString("fotoVersion") ?: ""
                                            cachedName
                                        }

                                        postsTemp.add(
                                            Post(
                                                id = raw.idPost,
                                                authorName = authorName,
                                                isAnonymous = raw.esAnonimo,
                                                type = raw.tipo,
                                                content = raw.contenido,
                                                imageUrl = raw.imagenUrl.ifBlank { null }, imagenesVersion = raw.imagenesVersion.ifBlank { null },
                                                timeAgo = timeStr,
                                                likeCount = raw.likedBy.size,
                                                commentCount = raw.commentCount,
                                                likedBy = raw.likedBy,
                                                shareCount = raw.shareCount,
                                                authorUid = autUid,
                                                authorPhotoUrl = userPhotosCache[autUid],
                                                sharedByComment = desc,
                                                sharedByUserName = sharerName,
                                                sharedByPhotoUrl = userPhotosCache[authorUid],
                                                sharedByUid = authorUid,
                                                animo = raw.animo,
                                                enableDirectChat = raw.enableDirectChat,
                                                isSaved = savedIds.contains(raw.idPost)
                                            )
                                        )
                                    }
                                }
                            } catch (e: Exception) {
                                // Ignore deleted or unreadable posts
                            }
                        }
                        sharedPosts = postsTemp
                        updateListDisplay()
                    }
                }
            }
    }

    private fun setupTabs() {
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                selectedTab = tab?.position ?: 0
                updateListDisplay()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun updateListDisplay() {
        if (_binding == null) return
        
        when (selectedTab) {
            0 -> {
                binding.rvPerfilComunidad.adapter = adapter
                adapter.submitList(myPosts)
                if (myPosts.isEmpty()) {
                    binding.llEmptyState.visibility = View.VISIBLE
                    binding.rvPerfilComunidad.visibility = View.GONE
                    binding.tvEmptyMessage.text = "Este vecino aún no ha publicado nada en la comunidad."
                } else {
                    binding.llEmptyState.visibility = View.GONE
                    binding.rvPerfilComunidad.visibility = View.VISIBLE
                }
            }
            1 -> {
                binding.rvPerfilComunidad.adapter = adapter
                adapter.submitList(sharedPosts)
                if (sharedPosts.isEmpty()) {
                    binding.llEmptyState.visibility = View.VISIBLE
                    binding.rvPerfilComunidad.visibility = View.GONE
                    binding.tvEmptyMessage.text = "Este vecino aún no ha compartido ninguna publicación."
                } else {
                    binding.llEmptyState.visibility = View.GONE
                    binding.rvPerfilComunidad.visibility = View.VISIBLE
                }
            }
            2 -> {
                binding.rvPerfilComunidad.adapter = friendsListAdapter
                friendsListAdapter.submitList(friendsList)
                if (friendsList.isEmpty()) {
                    binding.llEmptyState.visibility = View.VISIBLE
                    binding.rvPerfilComunidad.visibility = View.GONE
                    binding.tvEmptyMessage.text = "Este vecino aún no tiene amigos en Cruce."
                } else {
                    binding.llEmptyState.visibility = View.GONE
                    binding.rvPerfilComunidad.visibility = View.VISIBLE
                }
            }
            3 -> {
                binding.rvPerfilComunidad.adapter = adapter
                adapter.submitList(savedPosts)
                if (savedPosts.isEmpty()) {
                    binding.llEmptyState.visibility = View.VISIBLE
                    binding.rvPerfilComunidad.visibility = View.GONE
                    binding.tvEmptyMessage.text = "Aún no tienes publicaciones guardadas."
                } else {
                    binding.llEmptyState.visibility = View.GONE
                    binding.rvPerfilComunidad.visibility = View.VISIBLE
                }
            }
        }
        // Un fallo de carga no se disfraza de «vacío»: mensaje propio y «Reintentar» (solo si no hay nada que mostrar).
        val sinDatos = binding.llEmptyState.visibility == View.VISIBLE
        val fallo = sinDatos && falloCarga.getOrElse(selectedTab) { false }
        // Romeo (0031): preocupado y chico (72 dp: en su celular se lee «No Signal») si falló; pensando (112 dp) si solo está vacío
        val ladoRomeo = ((if (fallo) 72 else 112) * resources.displayMetrics.density).toInt()
        binding.ivEmptyRomeo.layoutParams = binding.ivEmptyRomeo.layoutParams.apply { width = ladoRomeo; height = ladoRomeo }
        binding.ivEmptyRomeo.setImageResource(if (fallo) R.drawable.romeo_preocupado else R.drawable.romeo_pensando)
        binding.btnReintentarCarga.visibility = if (fallo) View.VISIBLE else View.GONE
        if (fallo) {
            binding.tvEmptyMessage.setText(when (selectedTab) {
                2 -> R.string.comunidad_error_amigos
                3 -> R.string.comunidad_error_guardadas
                else -> R.string.comunidad_error_publicaciones
            })
        }
    }

    private fun reintentarCarga() {
        if (_binding == null) return
        falloCarga[selectedTab] = false
        binding.llEmptyState.visibility = View.GONE
        binding.btnReintentarCarga.visibility = View.GONE
        when (selectedTab) {
            0 -> listenToPosts()
            1 -> listenToSharedPosts()
            2 -> listenToFriendsCountAndList()
            3 -> listenToSavedPosts()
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

    private fun toggleLike(postId: String) {
        val currentUid = auth.currentUser?.uid ?: return
        lifecycleScope.launch {
            try {
                val postRef = db.collection("publicaciones").document(postId)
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

    private fun mostrarOpcionesCompartir(post: Post) {
        val context = requireContext()
        val density = resources.displayMetrics.density
        
        val container = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }
        
        fun createOptionCard(title: String, subtitle: String, iconRes: Int, onClick: () -> Unit): com.google.android.material.card.MaterialCardView {
            val card = com.google.android.material.card.MaterialCardView(context).apply {
                radius = 12 * density
                strokeWidth = 2
                strokeColor = requireContext().cruceColor(R.color.cruce_text_secondary)
                cardElevation = 0f
                setCardBackgroundColor(requireContext().cruceColor(R.color.cruce_surface))
                isClickable = true
                isFocusable = true
                
                val outValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                foreground = androidx.core.content.ContextCompat.getDrawable(context, outValue.resourceId)
                
                val layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (12 * density).toInt()
                }
                this.layoutParams = layoutParams
                this.setOnClickListener { onClick() }
            }
            
            val contentLayout = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
            }
            
            val iconView = android.widget.ImageView(context).apply {
                setImageResource(iconRes)
                imageTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_info))
                layoutParams = android.widget.LinearLayout.LayoutParams((28 * density).toInt(), (28 * density).toInt()).apply {
                    marginEnd = (16 * density).toInt()
                }
            }
            
            val textLayout = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    0,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
            
            val titleView = android.widget.TextView(context).apply {
                nunito()
                text = title
                textSize = 15f
                setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
                nunito(true)
            }
            
            val subtitleView = android.widget.TextView(context).apply {
                nunito()
                text = subtitle
                textSize = 12f
                setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
                setPadding(0, (2 * density).toInt(), 0, 0)
            }
            
            textLayout.addView(titleView)
            textLayout.addView(subtitleView)
            
            contentLayout.addView(iconView)
            contentLayout.addView(textLayout)
            
            card.addView(contentLayout)
            return card
        }
        
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle("Compartir Publicación")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .create()
            
        val internalCard = createOptionCard(
            "Compartir en Muro Comunitario",
            "Publica en el feed interno con tu propio comentario.",
            R.drawable.ic_share
        ) {
            dialog.dismiss()
            mostrarDialogoCompartirInterno(post)
        }
        
        val externalCard = createOptionCard(
            "Compartir en otras aplicaciones",
            "Envía a WhatsApp, Facebook, Telegram, etc.",
            R.drawable.ic_share
        ) {
            dialog.dismiss()
            compartirExternamente(post)
        }
        
        container.addView(internalCard)
        container.addView(externalCard)
        
        dialog.show()
    }

    private fun mostrarDialogoCompartirInterno(post: Post) {
        val actualPostId = if (post.id.contains("_shared_")) post.id.substringBefore("_shared_") else post.id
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
            .setTitle("Añadir comentario")
            .setView(container)
            .setPositiveButton("Compartir") { _, _ ->
                val desc = editText.text.toString().trim()
                sharePost(actualPostId, desc)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun compartirExternamente(post: Post) {
        val shareText = """
            📢 ¡Mira lo que se compartió en Cruce City!
            
            👤 Autor: ${if (post.isAnonymous) "Anónimo" else post.authorName}
            🏷️ Tipo: ${post.type}
            
            "${post.content}"
            
            ---
            ¡Únete a nuestra comunidad y descarga Cruce City ahora! 📲✨
            👉 Disponible para Android y iOS en las tiendas oficiales.
        """.trimIndent()
        
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, shareText)
        }
        startActivity(android.content.Intent.createChooser(intent, "Compartir con"))
    }

    private fun sharePost(postId: String, descripcion: String) {
        val currentUid = auth.currentUser?.uid ?: return
        lifecycleScope.launch {
            try {
                val postRef = db.collection("publicaciones").document(postId)
                db.runTransaction { transaction ->
                    val snapshot = transaction.get(postRef)
                    val currentShareCount = snapshot.getLong("shareCount") ?: 0L
                    transaction.update(postRef, "shareCount", currentShareCount + 1)
                }.await()

                val sharedRef = db.collection("compartidos").document()
                val sharedData = mapOf(
                    "idCompartido" to sharedRef.id,
                    "uidUsuario" to currentUid,
                    "postId" to postId,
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

    private fun listenToSavedPosts() {
        val uid = auth.currentUser?.uid ?: return
 
        savedPostsListener?.remove()
        savedPostsListener = db.collection("users").document(uid).collection("guardados")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("PerfilComunidad", "Error en listenToSavedPosts: ", error)
                    falloCarga[3] = true
                    updateListDisplay()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    falloCarga[3] = false
                    val postIds = snapshot.documents.map { it.id }
                    savedIds = postIds.toSet()
 
                    // Refetch list displays to immediately show correct save stars
                    listenToPosts()
                    listenToSharedPosts()
 
                    if (authorUid == uid) {
                        lifecycleScope.launch {
                            val tempSaved = mutableListOf<Post>()
                            for (pid in postIds) {
                                try {
                                    val postDoc = db.collection("publicaciones").document(pid).get().await()
                                    if (postDoc.exists()) {
                                        val raw = postDoc.toObject(PostComunidad::class.java)
                                        if (raw != null) {
                                            val autUid = raw.uidAutor ?: ""
                                            val authorName = if (raw.esAnonimo) "Anónimo" else {
                                                userNamesCache[autUid] ?: run {
                                                    val userDoc = db.collection("users").document(autUid).get().await()
                                                    val cachedName = userDoc.getString("nombre") ?: "Vecino"
                                                    userNamesCache[autUid] = cachedName
                                                    userPhotosCache[autUid] = userDoc.getString("fotoVersion") ?: ""
                                                    cachedName
                                                }
                                            }
                                            val timeStr = formatTime(raw.fecha)
                                            tempSaved.add(
                                                Post(
                                                    id = raw.idPost,
                                                    authorName = authorName,
                                                    isAnonymous = raw.esAnonimo,
                                                    type = raw.tipo,
                                                    content = raw.contenido,
                                                    imageUrl = raw.imagenUrl.ifBlank { null }, imagenesVersion = raw.imagenesVersion.ifBlank { null },
                                                    timeAgo = timeStr,
                                                    likeCount = raw.likedBy.size,
                                                    commentCount = raw.commentCount,
                                                    likedBy = raw.likedBy,
                                                    shareCount = raw.shareCount,
                                                    authorUid = autUid,
                                                    authorPhotoUrl = userPhotosCache[autUid],
                                                    animo = raw.animo,
                                                    enableDirectChat = raw.enableDirectChat,
                                                    isSaved = true
                                                )
                                            )
                                        }
                                    }
                                } catch (e: Exception) {
                                    // ignore
                                }
                            }
                            savedPosts = tempSaved
                            updateListDisplay()
                        }
                    }
                }
            }
    }

    private fun toggleSavePost(postId: String) {
        val uid = auth.currentUser?.uid ?: return
        val actualPostId = if (postId.contains("_shared_")) postId.substringBefore("_shared_") else postId
        lifecycleScope.launch {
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

    private var isFriends = false
    private var isSent = false
    private var isReceived = false

    private fun listenToFriendship(currentUid: String, authorUid: String) {
        if (currentUid.isEmpty() || authorUid.isEmpty() || currentUid == authorUid) {
            binding.btnFriendAction.visibility = View.GONE
            return
        }

        binding.btnFriendAction.visibility = View.VISIBLE

        friendshipListener?.remove()
        friendshipListener = db.collection("users").document(currentUid).collection("amigos").document(authorUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                isFriends = snapshot != null && snapshot.exists()
                updateFriendshipButtonState()
            }

        receivedRequestListener?.remove()
        receivedRequestListener = db.collection("users").document(currentUid).collection("solicitudes").document(authorUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val exists = snapshot != null && snapshot.exists()
                val status = snapshot?.getString("status") ?: ""
                isReceived = exists && status == "pending"
                isSent = exists && status == "sent"
                updateFriendshipButtonState()
            }
    }

    private fun updateFriendshipButtonState() {
        if (_binding == null) return
        
        when {
            isFriends -> {
                friendState = FriendState.FRIENDS
                binding.btnFriendAction.text = "Vecinos Amigos 🤝"
                binding.btnFriendAction.isEnabled = false
                binding.btnFriendAction.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_success))
            }
            isReceived -> {
                friendState = FriendState.RECEIVED
                binding.btnFriendAction.text = "Aceptar Solicitud ✓"
                binding.btnFriendAction.isEnabled = true
                binding.btnFriendAction.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_success))
            }
            isSent -> {
                friendState = FriendState.SENT
                binding.btnFriendAction.text = "Solicitud Enviada ⏳"
                binding.btnFriendAction.isEnabled = false
                binding.btnFriendAction.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_text_hint))
            }
            else -> {
                friendState = FriendState.NONE
                binding.btnFriendAction.text = "Mandar Solicitud 🤝"
                binding.btnFriendAction.isEnabled = true
                binding.btnFriendAction.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_primary))
            }
        }
    }

    private fun handleFriendshipAction(currentUid: String, authorUid: String) {
        if (currentUid.isEmpty() || authorUid.isEmpty()) return
        
        binding.btnFriendAction.isEnabled = false
        
        lifecycleScope.launch {
            try {
                when (friendState) {
                    FriendState.NONE -> {
                        val currentDoc = db.collection("users").document(currentUid).get().await()
                        val currentName = currentDoc.getString("nombre") ?: "Vecino"
                        
                        val now = com.google.firebase.Timestamp.now()
                        val batch = db.batch()
                        
                        val receiverRequestRef = db.collection("users").document(authorUid).collection("solicitudes").document(currentUid)
                        batch.set(receiverRequestRef, mapOf(
                            "senderUid" to currentUid,
                            "senderName" to currentName,
                            "status" to "pending",
                            "timestamp" to now
                        ))
                        
                        val senderRequestRef = db.collection("users").document(currentUid).collection("solicitudes").document(authorUid)
                        batch.set(senderRequestRef, mapOf(
                            "receiverUid" to authorUid,
                            "status" to "sent",
                            "timestamp" to now
                        ))
                        
                        batch.commit().await()
                        
                        notificationsRepository.sendNotification(
                            peerUid = authorUid,
                            titulo = "Solicitud de Amistad 🤝",
                            descripcion = "$currentName te envió una solicitud de amistad.",
                            tipo = "comunidad"
                        )
                        
                        Toast.makeText(context, "Solicitud enviada ✓", Toast.LENGTH_SHORT).show()
                    }
                    FriendState.RECEIVED -> {
                        val batch = db.batch()
                        
                        val now = com.google.firebase.Timestamp.now()
                        val currentAmigoRef = db.collection("users").document(currentUid).collection("amigos").document(authorUid)
                        val authorAmigoRef = db.collection("users").document(authorUid).collection("amigos").document(currentUid)
                        
                        batch.set(currentAmigoRef, mapOf("friendUid" to authorUid, "timestamp" to now))
                        batch.set(authorAmigoRef, mapOf("friendUid" to currentUid, "timestamp" to now))
                        
                        val currentSolicitudRef = db.collection("users").document(currentUid).collection("solicitudes").document(authorUid)
                        val authorSolicitudRef = db.collection("users").document(authorUid).collection("solicitudes").document(currentUid)
                        
                        batch.delete(currentSolicitudRef)
                        batch.delete(authorSolicitudRef)
                        
                        batch.commit().await()
                        
                        Toast.makeText(context, "¡Ahora son amigos! 🤝", Toast.LENGTH_SHORT).show()
                    }
                    else -> {}
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.btnFriendAction.isEnabled = true
            }
        }
    }

    private var friendRequestsListener: ListenerRegistration? = null

    private fun listenToFriendRequests(currentUid: String) {
        if (currentUid.isEmpty() || authorUid != currentUid) {
            binding.cvFriendRequests.visibility = View.GONE
            return
        }

        friendRequestsListener?.remove()
        friendRequestsListener = db.collection("users").document(currentUid).collection("solicitudes")
            .whereEqualTo("status", "pending")
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null) {
                    val requests = mutableListOf<FriendRequest>()
                    lifecycleScope.launch {
                        for (doc in snapshot.documents) {
                            val senderUid = doc.getString("senderUid") ?: doc.id
                            val senderName = doc.getString("senderName") ?: "Vecino"
                            
                            val photoUrl = userPhotosCache[senderUid] ?: run {
                                try {
                                    val userDoc = db.collection("users").document(senderUid).get().await()
                                    val url = userDoc.getString("fotoVersion") ?: ""
                                    userPhotosCache[senderUid] = url
                                    url
                                } catch (e: Exception) {
                                    ""
                                }
                            }
                            requests.add(FriendRequest(senderUid, senderName, photoUrl))
                        }
                        
                        if (requests.isEmpty()) {
                            binding.cvFriendRequests.visibility = View.GONE
                        } else {
                            binding.cvFriendRequests.visibility = View.VISIBLE
                            setupFriendRequestsRecyclerView(requests, currentUid)
                        }
                    }
                }
            }
    }

    private fun setupFriendRequestsRecyclerView(requests: List<FriendRequest>, currentUid: String) {
        val requestsAdapter = FriendRequestAdapter(requests,
            onAccept = { req -> acceptFriendRequest(currentUid, req.senderUid) },
            onReject = { req -> rejectFriendRequest(currentUid, req.senderUid) }
        )
        binding.rvFriendRequests.layoutManager = LinearLayoutManager(requireContext())
        binding.rvFriendRequests.adapter = requestsAdapter
    }

    private fun acceptFriendRequest(currentUid: String, senderUid: String) {
        lifecycleScope.launch {
            try {
                val batch = db.batch()
                val now = com.google.firebase.Timestamp.now()
                
                val currentAmigoRef = db.collection("users").document(currentUid).collection("amigos").document(senderUid)
                val peerAmigoRef = db.collection("users").document(senderUid).collection("amigos").document(currentUid)
                
                batch.set(currentAmigoRef, mapOf("friendUid" to senderUid, "timestamp" to now))
                batch.set(peerAmigoRef, mapOf("friendUid" to currentUid, "timestamp" to now))
                
                val currentSolicitudRef = db.collection("users").document(currentUid).collection("solicitudes").document(senderUid)
                val peerSolicitudRef = db.collection("users").document(senderUid).collection("solicitudes").document(currentUid)
                
                batch.delete(currentSolicitudRef)
                batch.delete(peerSolicitudRef)
                
                batch.commit().await()
                Toast.makeText(context, "¡Solicitud aceptada! 🤝", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al aceptar: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun rejectFriendRequest(currentUid: String, senderUid: String) {
        lifecycleScope.launch {
            try {
                val batch = db.batch()
                
                val currentSolicitudRef = db.collection("users").document(currentUid).collection("solicitudes").document(senderUid)
                val peerSolicitudRef = db.collection("users").document(senderUid).collection("solicitudes").document(currentUid)
                
                batch.delete(currentSolicitudRef)
                batch.delete(peerSolicitudRef)
                
                batch.commit().await()
                Toast.makeText(context, "Solicitud rechazada", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al rechazar: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun listenToFriendsCountAndList() {
        friendsListener?.remove()
        friendsListener = db.collection("users").document(authorUid).collection("amigos")
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null) {
                    android.util.Log.e("PerfilComunidad", "Error en listenToFriendsCountAndList: ", error)
                    falloCarga[2] = true
                    updateListDisplay()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    falloCarga[2] = false
                    val friendUids = snapshot.documents.map { it.id }
                    binding.tvFriendsCount.text = friendUids.size.toString()
                    
                    lifecycleScope.launch {
                        val listTemp = mutableListOf<NeighborProfile>()
                        for (uid in friendUids) {
                            try {
                                val userDoc = db.collection("users").document(uid).get().await()
                                if (userDoc.exists()) {
                                    val nombre = userDoc.getString("nombre") ?: "Vecino"
                                    val fotoPerfil = userDoc.getString("fotoVersion") ?: ""
                                    val bio = userDoc.getString("bio") ?: ""
                                    val esAdmin = userDoc.getBoolean("esAdmin") ?: false
                                    val esVendedor = userDoc.getBoolean("esVendedor") ?: false
                                    val esChofer = userDoc.getBoolean("esChofer") ?: false
                                    val rol = when {
                                        esAdmin -> "Administrador"
                                        esVendedor -> "Vendedor Autorizado"
                                        esChofer -> "Chofer Autorizado"
                                        else -> "Vecino de la Comunidad"
                                    }
                                    listTemp.add(NeighborProfile(uid, nombre, fotoPerfil, bio, rol))
                                }
                            } catch (e: Exception) {
                                // ignore
                            }
                        }
                        friendsList = listTemp
                        if (selectedTab == 2) {
                            updateListDisplay()
                        }
                    }
                }
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        postsListener?.remove()
        compartidosListener?.remove()
        savedPostsListener?.remove()
        friendshipListener?.remove()
        sentRequestListener?.remove()
        receivedRequestListener?.remove()
        friendRequestsListener?.remove()
        friendsListener?.remove()
        _binding = null
    }
}

data class FriendRequest(
    val senderUid: String,
    val senderName: String,
    val senderPhotoUrl: String? = null
)

class FriendRequestAdapter(
    private val items: List<FriendRequest>,
    private val onAccept: (FriendRequest) -> Unit,
    private val onReject: (FriendRequest) -> Unit
) : RecyclerView.Adapter<FriendRequestAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = com.cruceelmilagro.app.databinding.ItemFriendRequestBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.binding.tvUserName.text = item.senderName
        holder.binding.tvAvatarInitials.text = item.senderName.firstOrNull()?.uppercase() ?: "U"
        
        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(holder.binding.ivAvatarImage, holder.binding.tvAvatarInitials, item.senderUid, item.senderPhotoUrl, item.senderName)

        holder.binding.btnAccept.setOnClickListener { onAccept(item) }
        holder.binding.btnReject.setOnClickListener { onReject(item) }
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(val binding: com.cruceelmilagro.app.databinding.ItemFriendRequestBinding) : RecyclerView.ViewHolder(binding.root)
}
