package com.cruceelmilagro.app.ui.comunidad

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentComunidadBinding
import com.cruceelmilagro.app.databinding.ItemSocialProfileBinding
import com.google.android.material.tabs.TabLayout
import com.cruceelmilagro.app.ui.chat.ChatModel
import com.cruceelmilagro.app.ui.chat.ChatListAdapter
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import android.view.MotionEvent

@AndroidEntryPoint
class ComunidadFragment : Fragment() {

    private var _binding: FragmentComunidadBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ComunidadViewModel by viewModels()
    private lateinit var adapter: ComunidadAdapter
    private lateinit var socialAdapter: ComunidadAdapter
    private lateinit var neighborsAdapter: SocialAdapter
    private lateinit var chatsAdapter: ChatListAdapter
    private lateinit var connectedFriendsAdapter: SocialAdapter
    private var chatList = mutableListOf<ChatModel>()
    // Umbrales para separar publicaciones nuevas/viejas (timestamp de la última visita).
    private var muroNewSince = 0L
    private var socialNewSince = 0L
    private var chatsListener: ListenerRegistration? = null
    private var connectedFriendsListener: ListenerRegistration? = null
    private val friendListeners = mutableListOf<ListenerRegistration>()
    private var fullNeighborsList = listOf<NeighborProfile>()
    private var vecinosCargados = false
    private var chatsCargados = false

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository

    private var muroCount = 0
    private var socialCount = 0
    private var chatsCount = 0

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentComunidadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Cargar umbrales de "última visita" (en la 1ª vez se inicializa a ahora,
        // para no marcar todo como nuevo de golpe).
        val seenPrefs = requireContext().getSharedPreferences("feed_seen", android.content.Context.MODE_PRIVATE)
        muroNewSince = seenPrefs.getLong("muro_last_seen", -1L)
        if (muroNewSince < 0L) {
            muroNewSince = System.currentTimeMillis()
            seenPrefs.edit().putLong("muro_last_seen", muroNewSince).apply()
        }
        socialNewSince = seenPrefs.getLong("social_last_seen", -1L)
        if (socialNewSince < 0L) {
            socialNewSince = System.currentTimeMillis()
            seenPrefs.edit().putLong("social_last_seen", socialNewSince).apply()
        }

        viewModel.listenToSavedPosts()

        setupRecyclerView()
        setupListeners()
        setupObservers()
        setupProfileAvatar()

        binding.etSearchNeighbors.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterNeighbors(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        binding.swipeRefreshLayout.setOnRefreshListener {
            viewModel.refreshData()
        }

        binding.swipeRefreshLayoutSocial.setOnRefreshListener {
            loadSocialNeighbors()
        }


        // Si se pasa un filtro inicial por argumento, lo aplicamos
        arguments?.getString("filtro")?.let { filtro ->
            when (filtro) {
                "Reclamo" -> {
                    binding.cgFiltros.check(R.id.chipReclamos)
                    viewModel.setFiltro("Reclamo")
                }
                "Queja" -> {
                    binding.cgFiltros.check(R.id.chipQuejas)
                    viewModel.setFiltro("Queja")
                }
                "Sugerencia" -> {
                    binding.cgFiltros.check(R.id.chipSugerencias)
                    viewModel.setFiltro("Sugerencia")
                }
            }
        }

        // Restablecer la pestaña previamente seleccionada (por ejemplo, al volver de un chat)
        val prefs = requireContext().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        val savedTab = prefs.getInt("last_comunidad_tab", viewModel.selectedTabPosition)
        if (savedTab != 0) {
            binding.tabLayoutFeedSelection.post {
                if (_binding != null) {
                    binding.tabLayoutFeedSelection.getTabAt(savedTab)?.select()
                }
            }
        } else {
            // Pestaña Muro por defecto: borra su badge de nuevas publicaciones al entrar.
            notificationsRepository.markCommunityNotificationsAsRead(isFriendRequest = false)
        }
        // Aplica el header compacto fijo desde el inicio (también para la pestaña 0).
        binding.clAppBar.post { if (_binding != null) handleScroll(0) }
    }

    private fun setupProfileAvatar() {
        binding.cvProfile.setOnScaleClickListener {
            findNavController().navigate(R.id.perfilComunidadFragment)
        }
        
        val uid = auth.currentUser?.uid
        if (uid != null) {
            db.collection("users").document(uid).get()
                .addOnSuccessListener { doc ->
                    if (isAdded && _binding != null) {
                        val nombre = doc?.getString("nombre") ?: "U"
                        val initials = nombre.firstOrNull()?.toString()?.uppercase() ?: "U"
                        binding.tvShareStatusInitials.text = initials

                        // Spec 022: mi avatar (miniatura con caché por versión) y mi portada
                        val miUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
                        val miAvatar = com.cruceelmilagro.app.data.imagenes.Imagenes.avatar(miUid, doc?.getString("fotoVersion"))
                        if (miAvatar != null) {
                            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivProfile, miAvatar, circulo = true)
                            binding.tvShareStatusInitials.visibility = View.GONE
                            binding.ivShareStatusAvatar.visibility = View.VISIBLE
                            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivShareStatusAvatar, miAvatar, circulo = true)
                        } else {
                            binding.ivProfile.setImageResource(R.drawable.ic_person)
                            binding.tvShareStatusInitials.visibility = View.VISIBLE
                            binding.ivShareStatusAvatar.visibility = View.GONE
                        }

                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivAppBarBgSocial, com.cruceelmilagro.app.data.imagenes.Imagenes.portada(miUid, doc?.getString("portadaVersion")))
                    }
                }
        }
    }

    private fun setupRecyclerView() {
        adapter = ComunidadAdapter(
            currentUid = viewModel.getCurrentUid(),
            onPostClick = { post ->
                val actualPostId = if (post.id.contains("_shared_")) post.id.substringBefore("_shared_") else post.id
                val bundle = Bundle().apply { putString("postId", actualPostId) }
                findNavController().navigate(R.id.postDetalleFragment, bundle)
            },
            onLikeClick = { post ->
                viewModel.toggleLike(post.id)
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
                val bundle = Bundle().apply { putString("authorUid", post.authorUid) }
                findNavController().navigate(R.id.perfilComunidadFragment, bundle)
            },
            onSharerClick = { post ->
                post.sharedByUid?.let { uid ->
                    val bundle = Bundle().apply { putString("authorUid", uid) }
                    findNavController().navigate(R.id.perfilComunidadFragment, bundle)
                }
            },
            onSaveClick = { post ->
                viewModel.toggleSavePost(post.id)
                val msg = if (post.isSaved) "Publicación eliminada de guardados" else "Publicación guardada ✓"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        )
        binding.rvPosts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPosts.adapter = adapter
        binding.estadosMuro.contenido = binding.rvPosts
        binding.estadosMuro.alReintentar = { viewModel.reintentarMuro() }

        socialAdapter = ComunidadAdapter(
            currentUid = viewModel.getCurrentUid(),
            onPostClick = { post ->
                val actualPostId = if (post.id.contains("_shared_")) post.id.substringBefore("_shared_") else post.id
                val bundle = Bundle().apply { putString("postId", actualPostId) }
                findNavController().navigate(R.id.postDetalleFragment, bundle)
            },
            onLikeClick = { post ->
                viewModel.toggleLike(post.id)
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
                val bundle = Bundle().apply { putString("authorUid", post.authorUid) }
                findNavController().navigate(R.id.perfilComunidadFragment, bundle)
            },
            onSharerClick = { post ->
                post.sharedByUid?.let { uid ->
                    val bundle = Bundle().apply { putString("authorUid", uid) }
                    findNavController().navigate(R.id.perfilComunidadFragment, bundle)
                }
            },
            onSaveClick = { post ->
                viewModel.toggleSavePost(post.id)
                val msg = if (post.isSaved) "Publicación eliminada de guardados" else "Publicación guardada ✓"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        )
        binding.rvSocial.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSocial.adapter = socialAdapter

        neighborsAdapter = SocialAdapter(isHorizontal = true) { profile ->
            val bundle = Bundle().apply {
                putString("authorUid", profile.uid)
            }
            findNavController().navigate(R.id.perfilComunidadFragment, bundle)
        }
        binding.rvNeighbors.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvNeighbors.adapter = neighborsAdapter
        binding.estadosVecinos.contenido = binding.rvNeighbors
        binding.estadosVecinos.filasEsqueleto(2)
        binding.estadosVecinos.alReintentar = { loadSocialNeighbors() }
        binding.estadosSocial.contenido = binding.rvSocial
        binding.estadosSocial.filasEsqueleto(3)
        binding.estadosSocial.alReintentar = { viewModel.reintentarMuro() }
        binding.estadosChats.contenido = binding.rvChatsList
        binding.estadosChats.alReintentar = { listenToChats(auth.currentUser?.uid ?: "") }

        chatsAdapter = ChatListAdapter(chatList, auth.currentUser?.uid ?: "", { chat ->
            val currentUid = auth.currentUser?.uid ?: ""
            val peerUid = if (chat.buyerUid == currentUid) chat.sellerUid else chat.buyerUid
            val peerName = if (chat.buyerUid == currentUid) chat.sellerName else chat.buyerName
            
            if (chat.chatId.endsWith("_social")) {
                val bundle = Bundle().apply {
                    putString("chatId", chat.chatId)
                    putString("peerUid", peerUid)
                    putString("peerName", peerName)
                }
                findNavController().navigate(R.id.socialChatFragment, bundle)
            } else {
                val bundle = Bundle().apply {
                    putString("chatId", chat.chatId)
                    putString("peerUid", peerUid)
                    putString("peerName", peerName)
                    putBoolean("isSeller", currentUid == chat.sellerUid)
                    putBoolean("isSocialChat", false)
                }
                findNavController().navigate(R.id.chatFragment, bundle)
            }
        }, { peerUid ->
            val bundle = Bundle().apply { putString("authorUid", peerUid) }
            findNavController().navigate(R.id.perfilComunidadFragment, bundle)
        })
        binding.rvChatsList.layoutManager = LinearLayoutManager(requireContext())
        binding.rvChatsList.adapter = chatsAdapter

        connectedFriendsAdapter = SocialAdapter(isHorizontal = true) { profile ->
            val bundle = Bundle().apply {
                putString("authorUid", profile.uid)
            }
            findNavController().navigate(R.id.perfilComunidadFragment, bundle)
        }
        binding.rvConnectedFriends.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvConnectedFriends.adapter = connectedFriendsAdapter
    }

    private fun setupListeners() {
        binding.tvNeighborsTitle.setOnClickListener {
            val listadoBottomSheet = ListadoVecinosBottomSheet()
            listadoBottomSheet.show(childFragmentManager, "ListadoVecinos")
        }

        binding.fabAddPost.setOnScaleClickListener {
            val bottomSheet = CrearPostBottomSheet().apply {
                arguments = Bundle().apply {
                    putBoolean("isPersonalOnly", false)
                }
            }
            bottomSheet.show(childFragmentManager, "CrearPost")
        }

        binding.cvShareStatus.setOnScaleClickListener {
            val bottomSheet = CrearPostBottomSheet().apply {
                arguments = Bundle().apply {
                    putBoolean("isPersonalOnly", true)
                }
            }
            bottomSheet.show(childFragmentManager, "CrearPost")
        }

        binding.cgFiltros.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                val filtro = when (checkedIds[0]) {
                    R.id.chipTodos -> "Todos"
                    R.id.chipQuejas -> "Queja"
                    R.id.chipSugerencias -> "Sugerencia"
                    R.id.chipReclamos -> "Reclamo"
                    else -> "Todos"
                }
                viewModel.setFiltro(filtro)
            }
        }

        binding.cgChatFilters.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                filterChats()
            }
        }

        binding.tabLayoutFeedSelection.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                val position = tab?.position ?: 0
                viewModel.selectedTabPosition = position
                val prefs = requireContext().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
                prefs.edit().putInt("last_comunidad_tab", position).apply()
                when (position) {
                    0 -> {
                        transitionAppBarBg(toSocial = false)
                        binding.tvTitle.text = "Muro Comunitario"
                        binding.tvPhrase.text = "Espacio de participación vecinal y reportes"
                        binding.hsvFilters.visibility = View.VISIBLE
                        binding.swipeRefreshLayout.visibility = View.VISIBLE
                        binding.fabAddPost.visibility = View.VISIBLE
                        binding.swipeRefreshLayoutSocial.visibility = View.GONE
                        binding.cvShareStatus.visibility = View.GONE
                        binding.swipeRefreshLayoutChats.visibility = View.GONE
                        binding.llConnectedFriendsContainer.visibility = View.GONE
                        binding.fabNewChat.visibility = View.GONE
                        // Borra la notificación de nuevas publicaciones del muro.
                        notificationsRepository.markCommunityNotificationsAsRead(isFriendRequest = false)
                    }
                    1 -> {
                        transitionAppBarBg(toSocial = true)
                        binding.tvTitle.text = "Espacio Social"
                        binding.tvPhrase.text = "Conecta y chatea con tus vecinos de Cruce"
                        binding.hsvFilters.visibility = View.GONE
                        binding.swipeRefreshLayout.visibility = View.GONE
                        binding.fabAddPost.visibility = View.GONE
                        binding.swipeRefreshLayoutSocial.visibility = View.VISIBLE
                        binding.cvShareStatus.visibility = View.VISIBLE
                        binding.swipeRefreshLayoutChats.visibility = View.GONE
                        binding.llConnectedFriendsContainer.visibility = View.GONE
                        binding.fabNewChat.visibility = View.GONE
                        // Borra la notificación de nuevas publicaciones del espacio social.
                        notificationsRepository.markCommunityNotificationsAsRead(isFriendRequest = true)
                        checkSocialDisclaimerAndLoad()
                    }
                    2 -> {
                        transitionAppBarBg(toSocial = true)
                        binding.tvTitle.text = "Mensajes Vecinales"
                        binding.tvPhrase.text = "Mantén el contacto directo con la comunidad"
                        binding.hsvFilters.visibility = View.GONE
                        binding.swipeRefreshLayout.visibility = View.GONE
                        binding.fabAddPost.visibility = View.GONE
                        binding.swipeRefreshLayoutSocial.visibility = View.GONE
                        binding.cvShareStatus.visibility = View.GONE
                        binding.swipeRefreshLayoutChats.visibility = View.VISIBLE
                        binding.fabNewChat.visibility = View.VISIBLE
                        setConnectedFriendsCompact(false)
                        listenToChats(auth.currentUser?.uid ?: "")
                        listenToConnectedFriends(auth.currentUser?.uid ?: "")
                    }
                }
                
                val scrollY = when (position) {
                    0 -> binding.rvPosts.computeVerticalScrollOffset()
                    1 -> binding.nsvSocial.scrollY
                    2 -> binding.rvChatsList.computeVerticalScrollOffset()
                    else -> 0
                }
                handleScroll(scrollY)
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        binding.etSearchChats.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterChats()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        binding.fabNewChat.setOnScaleClickListener {
            showNewChatFriendsDialog()
        }

        binding.rvPosts.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (viewModel.selectedTabPosition == 0) {
                    val scrollOffset = recyclerView.computeVerticalScrollOffset()
                    handleScroll(scrollOffset)
                }
            }
        })

        binding.nsvSocial.setOnScrollChangeListener(androidx.core.widget.NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, _ ->
            if (viewModel.selectedTabPosition == 1) {
                handleScroll(scrollY)
            }
        })

        binding.rvChatsList.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (viewModel.selectedTabPosition == 2) {
                    val scrollOffset = recyclerView.computeVerticalScrollOffset()
                    val canScrollUp = recyclerView.canScrollVertically(-1)
                    // Compacta al bajar; se vuelve a expandir SIEMPRE que la lista esté
                    // en el tope (canScrollVertically es fiable, a diferencia de
                    // exigir offset == 0 exacto, que era lo que dejaba bloqueada la
                    // sección de "Amigos Conectados").
                    when {
                        !canScrollUp -> setConnectedFriendsCompact(false)
                        dy > 0 && scrollOffset > dpToPx(80) -> setConnectedFriendsCompact(true)
                        dy < 0 && scrollOffset <= dpToPx(40) -> setConnectedFriendsCompact(false)
                    }
                    handleScroll(scrollOffset)
                }
            }
        })
    }

    private fun updateBadgeCounts() {
        if (_binding == null) return
        val currentUid = auth.currentUser?.uid ?: return
        
        val notifs = notificationsRepository.notifications.value
        muroCount = notifs.count { !it.leida && it.tipo == "comunidad" && !it.titulo.contains("Amistad", ignoreCase = true) && !it.descripcion.contains("amistad", ignoreCase = true) }
        socialCount = notifs.count { !it.leida && it.tipo == "comunidad" && (it.titulo.contains("Amistad", ignoreCase = true) || it.descripcion.contains("amistad", ignoreCase = true)) }
        chatsCount = chatList.count { !it.lastMessageSeen && it.lastMessageSenderId != currentUid }
        
        updateTabBadges(muroCount, socialCount, chatsCount)
    }

    private fun updateTabBadges(muro: Int, social: Int, chats: Int) {
        if (_binding == null) return
        
        val tabMuro = binding.tabLayoutFeedSelection.getTabAt(0)
        if (tabMuro != null) {
            if (muro > 0) {
                val badge = tabMuro.getOrCreateBadge()
                badge.number = muro
                badge.horizontalOffsetWithText = (-12 * resources.displayMetrics.density).toInt() // evita tapar el nombre de la pestaña
                badge.isVisible = true
            } else {
                tabMuro.removeBadge()
            }
        }

        val tabSocial = binding.tabLayoutFeedSelection.getTabAt(1)
        if (tabSocial != null) {
            if (social > 0) {
                val badge = tabSocial.getOrCreateBadge()
                badge.number = social
                badge.horizontalOffsetWithText = (-12 * resources.displayMetrics.density).toInt() // evita tapar el nombre de la pestaña
                badge.isVisible = true
            } else {
                tabSocial.removeBadge()
            }
        }

        val tabChats = binding.tabLayoutFeedSelection.getTabAt(2)
        if (tabChats != null) {
            if (chats > 0) {
                val badge = tabChats.getOrCreateBadge()
                badge.number = chats
                badge.horizontalOffsetWithText = (-12 * resources.displayMetrics.density).toInt() // evita tapar el nombre de la pestaña
                badge.isVisible = true
            } else {
                tabChats.removeBadge()
            }
        }

        val totalSum = muro + social + chats
        (activity as? com.cruceelmilagro.app.ui.MainActivity)?.updateBottomNavigationBadge(totalSum)
    }

    private fun setupObservers() {
        viewLifecycleOwner.lifecycleScope.launch {
            // Muro: esqueleto → lista / vacío / error (spec 006 B6)
            combine(viewModel.postsState, viewModel.muroCargado, viewModel.muroConError) { posts, cargado, error ->
                Triple(posts, cargado, error)
            }.collect { (posts, cargado, error) ->
                if (_binding == null) return@collect
                val newP = posts.filter { it.timestampMillis > muroNewSince }
                val oldP = posts.filter { it.timestampMillis <= muroNewSince }
                adapter.submitSectioned(newP, oldP)
                val estados = binding.estadosMuro
                when {
                    !cargado -> estados.cargando()
                    error && posts.isEmpty() -> estados.error("No pudimos cargar el muro")
                    posts.isEmpty() && viewModel.filtroActual() != "Todos" ->
                        estados.vacio("Sin publicaciones de este tipo", "Prueba con otro filtro o publica tú algo para el barrio.")
                    posts.isEmpty() -> estados.vacio("Aún no hay publicaciones", "Cuando un vecino publique algo para el barrio, lo verás aquí.")
                    else -> estados.conDatos()
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            combine(viewModel.socialPostsState, viewModel.muroCargado, viewModel.muroConError) { posts, cargado, error ->
                Triple(posts, cargado, error)
            }.collect { (posts, cargado, error) ->
                if (_binding == null) return@collect
                val newP = posts.filter { it.timestampMillis > socialNewSince }
                val oldP = posts.filter { it.timestampMillis <= socialNewSince }
                socialAdapter.submitSectioned(newP, oldP)
                val estados = binding.estadosSocial
                when {
                    !cargado -> estados.cargando()
                    error && posts.isEmpty() -> estados.error("No pudimos cargar el muro social")
                    posts.isEmpty() -> estados.vacio("Aún no hay publicaciones sociales", "Comparte algo con tus vecinos desde el cuadro de arriba.")
                    else -> estados.conDatos()
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.isRefreshing.collect { refreshing ->
                binding.swipeRefreshLayout.isRefreshing = refreshing
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            notificationsRepository.notifications.collect {
                updateBadgeCounts()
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
                viewModel.sharePost(actualPostId, desc)
                android.widget.Toast.makeText(context, "¡Publicación compartida!", android.widget.Toast.LENGTH_SHORT).show()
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

    override fun onResume() {
        super.onResume()
        listenToChats(auth.currentUser?.uid ?: "")
    }

    override fun onDestroyView() {
        // Marca "última visita = ahora" para que, al volver, las publicaciones que ya
        // se mostraron como nuevas pasen a la sección de viejas.
        context?.let { ctx ->
            ctx.getSharedPreferences("feed_seen", android.content.Context.MODE_PRIVATE).edit()
                .putLong("muro_last_seen", System.currentTimeMillis())
                .putLong("social_last_seen", System.currentTimeMillis())
                .apply()
        }
        chatsListener?.remove()
        connectedFriendsListener?.remove()
        friendListeners.forEach { it.remove() }
        friendListeners.clear()
        super.onDestroyView()
        _binding = null
    }

    private fun checkSocialDisclaimerAndLoad() {
        val uid = auth.currentUser?.uid ?: return
        
        binding.swipeRefreshLayoutSocial.isRefreshing = true
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (_binding == null) return@addOnSuccessListener
                
                val aceptoTerminosSocial = doc.getBoolean("aceptoTerminosSocial") ?: false
                if (aceptoTerminosSocial) {
                    loadSocialNeighbors()
                } else {
                    binding.swipeRefreshLayoutSocial.isRefreshing = false
                    showSocialDisclaimerDialog()
                }
            }
            .addOnFailureListener { e ->
                if (_binding == null) return@addOnFailureListener
                binding.swipeRefreshLayoutSocial.isRefreshing = false
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                binding.tabLayoutFeedSelection.getTabAt(0)?.select()
            }
    }

    private fun showSocialDisclaimerDialog() {
        val context = requireContext()
        val density = resources.displayMetrics.density
        
        val container = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((24 * density).toInt(), (16 * density).toInt(), (24 * density).toInt(), (8 * density).toInt())
        }
        
        val tvMessage = android.widget.TextView(context).apply {
            nunito()
            text = "Cruce el Milagro es una comunidad respetuosa. Cada usuario es responsable de las interacciones y mensajes enviados en esta pantalla para garantizar una convivencia sana y segura."
            textSize = 14f
            setTextColor(requireContext().cruceColor(R.color.cruce_text_hint))
            setPadding(0, 0, 0, (16 * density).toInt())
        }
        container.addView(tvMessage)
        
        val switchTerms = com.google.android.material.switchmaterial.SwitchMaterial(context).apply {
            text = "Acepto los términos de responsabilidad y conducta vecinal."
            textSize = 13f
            isChecked = false
            setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
        }
        container.addView(switchTerms)
        
        val switchPublic = com.google.android.material.switchmaterial.SwitchMaterial(context).apply {
            text = "Hacer mi perfil visible públicamente en el Espacio Social."
            textSize = 13f
            isChecked = true
            setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
        }
        container.addView(switchPublic)

        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle("Responsabilidad Vecinal 🤝")
            .setView(container)
            .setCancelable(false)
            .setPositiveButton("Ingresar al Espacio Social", null)
            .setNegativeButton("Cancelar") { _, _ ->
                binding.tabLayoutFeedSelection.getTabAt(0)?.select()
            }
            .create()
            
        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            positiveBtn.isEnabled = false
            
            switchTerms.setOnCheckedChangeListener { _, isChecked ->
                positiveBtn.isEnabled = isChecked
            }
            
            positiveBtn.setOnClickListener {
                val isProfilePublic = switchPublic.isChecked
                val uid = auth.currentUser?.uid ?: return@setOnClickListener
                
                binding.swipeRefreshLayoutSocial.isRefreshing = true
                db.collection("users").document(uid).update(
                    mapOf(
                        "aceptoTerminosSocial" to true,
                        "perfilPublicoSocial" to isProfilePublic
                    )
                ).addOnSuccessListener {
                    dialog.dismiss()
                    loadSocialNeighbors()
                }.addOnFailureListener { e ->
                    binding.swipeRefreshLayoutSocial.isRefreshing = false
                    Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
        dialog.show()
    }

    private fun loadSocialNeighbors() {
        val currentUserUid = auth.currentUser?.uid ?: return
        binding.swipeRefreshLayoutSocial.isRefreshing = true
        vecinosCargados = false
        binding.estadosVecinos.cargando()
        
        db.collection("users")
            .whereEqualTo("perfilPublicoSocial", true)
            .limit(LIMITE_VECINOS) // spec 021: no leer todos los usuarios (cada uno trae su foto en base64)
            .get()
            .addOnSuccessListener { querySnapshot ->
                if (_binding == null) return@addOnSuccessListener
                binding.swipeRefreshLayoutSocial.isRefreshing = false
                
                val neighborList = mutableListOf<NeighborProfile>()
                for (doc in querySnapshot.documents) {
                    val uid = doc.id
                    if (uid == currentUserUid) continue
                    
                    val nombre = doc.getString("nombre") ?: "Vecino Cruce City"
                    val fotoPerfil = doc.getString("fotoVersion") ?: ""
                    val bio = doc.getString("bio") ?: ""
                    val esAdmin = doc.getBoolean("esAdmin") ?: false
                    val esVendedor = doc.getBoolean("esVendedor") ?: false
                    val esChofer = doc.getBoolean("esChofer") ?: false
                    
                    val rol = when {
                        esAdmin -> "Administrador"
                        esVendedor -> "Vendedor Autorizado"
                        esChofer -> "Chofer Autorizado"
                        else -> "Ciudadano"
                    }
                    
                    neighborList.add(NeighborProfile(uid, nombre, fotoPerfil, bio, rol))
                }
                
                fullNeighborsList = neighborList
                vecinosCargados = true
                filterNeighbors(binding.etSearchNeighbors.text.toString())
            }
            .addOnFailureListener { e ->
                if (_binding == null) return@addOnFailureListener
                binding.swipeRefreshLayoutSocial.isRefreshing = false
                binding.estadosVecinos.error("No pudimos cargar a tus vecinos")
            }
    }

    private fun listenToChats(currentUid: String) {
        chatsListener?.remove()
        chatsCargados = false
        binding.estadosChats.cargando()

        chatsListener = db.collection("chats")
            .whereArrayContains("participants", currentUid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                
                if (error != null) {
                    binding.estadosChats.error("No pudimos cargar tus chats")
                    return@addSnapshotListener
                }
                
                if (snapshot != null) {
                    chatList.clear()
                    for (doc in snapshot.documents) {
                        val chat = doc.toObject(ChatModel::class.java)?.copy(chatId = doc.id)
                        if (chat != null) {
                            val isStore = (chat.chatId.endsWith("_store") || 
                                          chat.isStoreChat ||
                                          chat.lastMessage.lowercase().contains("pedido") ||
                                          chat.lastMessage.contains("🛒")) && !chat.chatId.endsWith("_social")
                            if (!isStore) {
                                chatList.add(chat)
                            }
                        }
                    }
                    
                    chatList.sortByDescending { it.lastMessageTime }
                    
                    chatsCargados = true
                    filterChats()
                    updateBadgeCounts()
                }
            }
    }

    private fun filterNeighbors(query: String) {
        val lista = if (query.isBlank()) fullNeighborsList
        else fullNeighborsList.filter { it.nombre.contains(query, ignoreCase = true) }
        neighborsAdapter.submitList(lista)
        if (!vecinosCargados) return
        when {
            lista.isNotEmpty() -> binding.estadosVecinos.conDatos()
            query.isNotBlank() -> binding.estadosVecinos.vacio("Ningún vecino coincide", "Prueba con otro nombre.")
            else -> binding.estadosVecinos.vacio("Aún no hay vecinos visibles", "Cuando un vecino haga público su perfil, lo verás aquí.")
        }
    }

    private fun filterChats() {
        val currentUid = auth.currentUser?.uid ?: return
        val searchQuery = binding.etSearchChats.text.toString().trim()
        
        var filteredList: List<ChatModel> = chatList
        if (searchQuery.isNotEmpty()) {
            filteredList = filteredList.filter { chat ->
                val peerName = if (chat.buyerUid == currentUid) chat.sellerName else chat.buyerName
                peerName.contains(searchQuery, ignoreCase = true)
            }
        }

        if (binding.cgChatFilters.checkedChipId == R.id.chipChatsUnread) {
            val unreadChats = filteredList.filter { chat ->
                !chat.lastMessageSeen && chat.lastMessageSenderId != currentUid
            }
            chatsAdapter.updateData(unreadChats)
            estadoChats(unreadChats.isEmpty(), searchQuery, soloNoLeidos = true)
        } else {
            chatsAdapter.updateData(filteredList)
            estadoChats(filteredList.isEmpty(), searchQuery, soloNoLeidos = false)
        }
    }

    /** Estado de la lista de chats según filtros: datos, vacío (con o sin filtros). Respeta el esqueleto/error mientras carga. */
    private fun estadoChats(vacio: Boolean, busqueda: String, soloNoLeidos: Boolean) {
        if (!chatsCargados) return
        val estados = binding.estadosChats
        when {
            !vacio -> estados.conDatos()
            busqueda.isNotEmpty() -> estados.vacio("Ningún chat coincide", "Prueba con otro nombre.")
            soloNoLeidos -> estados.vacio("No tienes chats sin leer", "Cuando recibas un mensaje nuevo, aparecerá aquí.")
            else -> estados.vacio("Bandeja de entrada vacía", "Ve al Espacio Social para iniciar un chat directo con tus vecinos.")
        }
    }

    private fun transitionAppBarBg(toSocial: Boolean) {
        val duration = 600L
        binding.ivAppBarBg.animate().alpha(if (toSocial) 0f else 1f).setDuration(duration).start()
        binding.ivAppBarBgSocial.animate().alpha(if (toSocial) 1f else 0f).setDuration(duration).start()
    }

    private fun listenToConnectedFriends(currentUid: String) {
        friendListeners.forEach { it.remove() }
        friendListeners.clear()
        
        connectedFriendsListener?.remove()
        connectedFriendsListener = db.collection("users").document(currentUid).collection("amigos")
            .addSnapshotListener amigosListener@{ snapshot, error ->
                if (_binding == null) return@amigosListener
                if (error != null) return@amigosListener
                if (snapshot != null) {
                    val friendUids = snapshot.documents.map { it.id }
                    if (friendUids.isEmpty()) {
                        binding.llConnectedFriendsContainer.visibility = View.GONE
                        connectedFriendsAdapter.submitList(emptyList())
                        return@amigosListener
                    }
                    
                    friendListeners.forEach { it.remove() }
                    friendListeners.clear()
                    
                    val onlineFriendsMap = java.util.Collections.synchronizedMap(mutableMapOf<String, NeighborProfile?>())
                    
                    friendUids.forEach { uid ->
                        val listener = db.collection("users").document(uid)
                            .addSnapshotListener friendListener@{ userSnapshot, _ ->
                                if (_binding == null) return@friendListener
                                if (userSnapshot != null && userSnapshot.exists()) {
                                    val online = userSnapshot.getBoolean("online") ?: false
                                    if (online) {
                                        val nombre = userSnapshot.getString("nombre") ?: "Vecino"
                                        val fotoPerfil = userSnapshot.getString("fotoVersion") ?: ""
                                        val bio = userSnapshot.getString("bio") ?: ""
                                        val esAdmin = userSnapshot.getBoolean("esAdmin") ?: false
                                        val esVendedor = userSnapshot.getBoolean("esVendedor") ?: false
                                        val esChofer = userSnapshot.getBoolean("esChofer") ?: false
                                        val rol = when {
                                            esAdmin -> "Administrador"
                                            esVendedor -> "Vendedor Autorizado"
                                            esChofer -> "Chofer Autorizado"
                                            else -> "Vecino de la Comunidad"
                                        }
                                        onlineFriendsMap[uid] = NeighborProfile(uid, nombre, fotoPerfil, bio, rol)
                                    } else {
                                        onlineFriendsMap.remove(uid)
                                    }
                                } else {
                                    onlineFriendsMap.remove(uid)
                                }
                                
                                val onlineFriendsList = onlineFriendsMap.values.filterNotNull().sortedBy { it.nombre }
                                if (_binding != null) {
                                    if (onlineFriendsList.isEmpty()) {
                                        binding.llConnectedFriendsContainer.visibility = View.GONE
                                    } else {
                                        binding.llConnectedFriendsContainer.visibility = View.VISIBLE
                                        connectedFriendsAdapter.submitList(onlineFriendsList)
                                    }
                                }
                            }
                        friendListeners.add(listener)
                    }
                }
            }
    }

    private fun showNewChatFriendsDialog() {
        val currentUid = auth.currentUser?.uid ?: return
        val context = requireContext()

        val progressDialog = android.app.ProgressDialog(context).apply {
            setMessage("Cargando lista de amigos...")
            setCancelable(false)
            show()
        }

        db.collection("users").document(currentUid).collection("amigos").get()
            .addOnSuccessListener { snapshot ->
                progressDialog.dismiss()
                val friendUids = snapshot.documents.map { it.id }
                if (friendUids.isEmpty()) {
                    Toast.makeText(context, "No tienes amigos agregados aún para chatear.", Toast.LENGTH_LONG).show()
                    return@addOnSuccessListener
                }

                val friendProfiles = mutableListOf<NeighborProfile>()
                var fetchedCount = 0

                friendUids.forEach { friendUid ->
                    db.collection("users").document(friendUid).get()
                        .addOnSuccessListener { userDoc ->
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
                                    else -> "Vecino"
                                }
                                friendProfiles.add(NeighborProfile(friendUid, nombre, fotoPerfil, bio, rol))
                            }
                            fetchedCount++
                            if (fetchedCount == friendUids.size) {
                                showFriendsSelectionList(friendProfiles)
                            }
                        }
                        .addOnFailureListener {
                            fetchedCount++
                            if (fetchedCount == friendUids.size) {
                                showFriendsSelectionList(friendProfiles)
                            }
                        }
                }
            }
            .addOnFailureListener { e ->
                progressDialog.dismiss()
                Toast.makeText(context, "Error al cargar amigos: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun showFriendsSelectionList(friends: List<NeighborProfile>) {
        val context = requireContext()
        val density = resources.displayMetrics.density

        val container = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
        }

        val titleTv = android.widget.TextView(context).apply {
            nunito()
            text = "Iniciar Nuevo Chat"
            textSize = 18f
            setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
            nunito(true)
            setPadding(0, 0, 0, (16 * density).toInt())
        }
        container.addView(titleTv)

        val recyclerView = androidx.recyclerview.widget.RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                (300 * density).toInt()
            )
        }

        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .create()

        val adapter = SocialAdapter(isHorizontal = false) { profile ->
            dialog.dismiss()
            startChatWithPeer(profile.uid, profile.nombre)
        }
        recyclerView.adapter = adapter
        adapter.submitList(friends)

        container.addView(recyclerView)
        dialog.show()
    }

    private fun startChatWithPeer(peerUid: String, peerName: String) {
        val currentUid = auth.currentUser?.uid ?: return
        val chatId = if (currentUid < peerUid) "${currentUid}_${peerUid}_social" else "${peerUid}_${currentUid}_social"
        
        val bundle = Bundle().apply {
            putString("chatId", chatId)
            putString("peerUid", peerUid)
            putString("peerName", peerName)
        }
        findNavController().navigate(R.id.socialChatFragment, bundle)
    }

    private var isFriendsCompact = false

    private fun setConnectedFriendsCompact(compact: Boolean) {
        if (isFriendsCompact == compact) return
        isFriendsCompact = compact
        
        if (_binding != null) {
            val parentView = binding.llConnectedFriendsContainer.parent as? ViewGroup
            if (parentView != null) {
                androidx.transition.TransitionManager.beginDelayedTransition(parentView)
            }
        }
        
        connectedFriendsAdapter.setCompactMode(compact)
        
        if (compact) {
            binding.tvConnectedFriendsTitle.visibility = View.GONE
            binding.vConnectedFriendsDivider.visibility = View.GONE
            
            // Tighten margins to save space
            binding.llConnectedFriendsContainer.setPadding(0, 0, 0, 0)
            (binding.llConnectedFriendsContainer.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = 0
                binding.llConnectedFriendsContainer.layoutParams = lp
            }
            binding.rvConnectedFriends.setPadding(dpToPx(8), 0, dpToPx(8), 0)
            
            (binding.hsvChatFilters.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = 0
                binding.hsvChatFilters.layoutParams = lp
            }
            binding.hsvChatFilters.setPadding(dpToPx(16), dpToPx(4), dpToPx(16), dpToPx(4))
            
            (binding.cvSearchChats.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = dpToPx(4)
                binding.cvSearchChats.layoutParams = lp
            }
        } else {
            binding.tvConnectedFriendsTitle.visibility = View.VISIBLE
            binding.vConnectedFriendsDivider.visibility = View.VISIBLE
            
            val density = resources.displayMetrics.density
            binding.llConnectedFriendsContainer.setPadding(0, (8 * density).toInt(), 0, 0)
            (binding.llConnectedFriendsContainer.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = (8 * density).toInt()
                binding.llConnectedFriendsContainer.layoutParams = lp
            }
            binding.rvConnectedFriends.setPadding(dpToPx(8), 0, dpToPx(8), dpToPx(12))
            
            (binding.hsvChatFilters.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = (8 * density).toInt()
                binding.hsvChatFilters.layoutParams = lp
            }
            binding.hsvChatFilters.setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8))
            
            (binding.cvSearchChats.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = dpToPx(8)
                binding.cvSearchChats.layoutParams = lp
            }
        }
    }

    private fun dpToPx(dp: Int): Int {
        if (!isAdded) return 0
        val density = resources.displayMetrics.density
        return (dp * density).toInt()
    }

    private fun handleScroll(scrollY: Int) {
        if (_binding == null || !isAdded) return
        val maxScroll = dpToPx(100)
        val expandedHeight = dpToPx(180)
        val collapsedHeight = dpToPx(80)

        // Header compacto SIEMPRE fijo: ignoramos el scroll y mantenemos el estado
        // colapsado (logo + título en línea + pestañas) en las tres pestañas.
        val ratio = 0f
        
        // Adjust clAppBar height
        val targetHeight = collapsedHeight + ((expandedHeight - collapsedHeight) * ratio).toInt()
        val params = binding.clAppBar.layoutParams
        if (params.height != targetHeight) {
            params.height = targetHeight
            binding.clAppBar.layoutParams = params
        }
        
        // Adjust tvPhrase alpha and visibility (fade out much faster, gone when < 0.75)
        val phraseAlpha = ((ratio - 0.75f) / 0.25f).coerceIn(0f, 1f)
        binding.tvPhrase.alpha = phraseAlpha
        binding.tvPhrase.visibility = if (phraseAlpha == 0f) View.GONE else View.VISIBLE
        
        // Adjust tvTitle text size and horizontal translation (fast shift next to the logo)
        val shiftRatio = if (ratio > 0.95f) {
            (1.0f - ratio) / 0.05f
        } else {
            1.0f
        }
        val targetTranslationX = dpToPx(44) * shiftRatio
        binding.tvTitle.translationX = targetTranslationX
        
        val textSize = 17f + (5f * ratio) // 17sp collapsed, 22sp expanded
        binding.tvTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, textSize)
        
        // Scale down logo and profile picture slightly for compact mode
        val elementScale = 0.85f + (0.15f * ratio)
        binding.ivLogo.scaleX = elementScale
        binding.ivLogo.scaleY = elementScale
        binding.cvProfile.scaleX = elementScale
        binding.cvProfile.scaleY = elementScale
    }
}

data class NeighborProfile(
    val uid: String,
    val nombre: String,
    /** `fotoVersion` del perfil (spec 022): la foto sale de `users/{uid}/imagenes/avatar` con caché por versión. */
    val fotoVersion: String,
    val bio: String,
    val rol: String
)


@android.annotation.SuppressLint("ClickableViewAccessibility")
private fun View.setOnScaleClickListener(onClick: () -> Unit) {
    this.setOnTouchListener { v, event ->
        when (event.action) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(100).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start()
        }
        false
    }
    this.setOnClickListener { onClick() }
}