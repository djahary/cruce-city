package com.cruceelmilagro.app.ui.chat

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.core.content.ContextCompat
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentSocialChatBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale
import javax.inject.Inject
import androidx.appcompat.app.AlertDialog
import androidx.navigation.fragment.findNavController
import android.net.Uri
import android.provider.OpenableColumns
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.SeekBar
import android.widget.ImageButton
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.ArrayAdapter
import java.text.SimpleDateFormat
import java.util.Date

@AndroidEntryPoint
class SocialChatFragment : Fragment() {

    private var _binding: FragmentSocialChatBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    @Inject
    lateinit var notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository

    private lateinit var adapter: ChatAdapter
    private var chatMessages = mutableListOf<MessageModel>()
    private var messagesListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var parentChatListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var clearedTimestamp: Long = 0L
    private val rawChatMessages = mutableListOf<MessageModel>()
    /** Auditoría 0030 (prompt 33): si la escucha de mensajes falla, no se deja el chat vacío sin decir por qué. */
    private var tarjetaError: com.cruceelmilagro.app.ui.components.TarjetaErrorCarga? = null
    private var peerStatusListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var friendshipListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var sentRequestListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var receivedRequestListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var peerConfigListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var isSearchActive = false

    private var isFriends = false
    private var isSent = false
    private var isReceived = false
    private var peerRestrictsChat = false

    enum class FriendState {
        NONE, SENT, RECEIVED, FRIENDS
    }
    private var friendState = FriendState.NONE

    private var chatId: String = ""
    private var peerUid: String = ""
    private var peerName: String = ""
    private var peerPhoto: String = ""

    // Temp state variables to hold quoted post details
    private var quotedPostId: String = ""
    private var quotedPostContent: String = ""
    private var quotedPostAuthorName: String = ""
    private var quotedPostImageUrl: String = ""
    private var quotedPostType: String = ""

    // Media picking launchers
    private val pickImageLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            processAndSendImage(uri)
        }
    }

    private val pickVideoLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            processAndSendVideo(uri)
        }
    }

    private val pickDocLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            processAndSendDoc(uri)
        }
    }

    private val requestAudioPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            startRecordingAudio()
        } else {
            Toast.makeText(context, "Permiso de audio denegado", Toast.LENGTH_SHORT).show()
        }
    }

    private var tempCameraUri: Uri? = null

    private val takePictureLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            tempCameraUri?.let { uri ->
                processAndSendImage(uri)
            }
        }
    }

    private val requestCameraPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            launchCamera()
        } else {
            Toast.makeText(context, "Permiso de cámara denegado", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchCamera() {
        try {
            val context = requireContext()
            val tempFile = java.io.File.createTempFile("camera_capture_", ".jpg", context.cacheDir)
            val authority = "com.cruceelmilagro.app.fileprovider"
            val uri = androidx.core.content.FileProvider.getUriForFile(context, authority, tempFile)
            tempCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al abrir la cámara: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkCameraPermissionAndLaunch() {
        val context = requireContext()
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            launchCamera()
        } else {
            requestCameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    // Audio recording & playback variables
    private var mediaRecorder: android.media.MediaRecorder? = null
    private var audioFile: java.io.File? = null
    private var recordStartTime: Long = 0L
    private var recordingTimer: android.os.Handler? = null
    private var recordingRunnable: Runnable? = null
    private var waveformRunnable: Runnable? = null
    private var dotBlinkRunnable: Runnable? = null
    private var isRecordingPaused = false
    private var recordingElapsedMillis = 0L

    private var mediaPlayer: android.media.MediaPlayer? = null
    private var playbackProgressHandler: android.os.Handler? = null
    private var playbackRunnable: Runnable? = null
    private var audioPlayDialog: AlertDialog? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSocialChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onPause() {
        super.onPause()
        if (ChatPresence.currentChatId == chatId) ChatPresence.currentChatId = null
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val comunidadTabPrefs = requireContext().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        comunidadTabPrefs.edit().putInt("last_comunidad_tab", 2).apply()

        val currentUid = auth.currentUser?.uid ?: return

        peerUid = arguments?.getString("peerUid") ?: ""
        peerName = arguments?.getString("peerName") ?: "Vecino"
        
        if (peerUid.isBlank()) {
            Toast.makeText(context, "Error: Usuario no especificado", Toast.LENGTH_SHORT).show()
            requireActivity().onBackPressed()
            return
        }

        // Determinate chatId with _social suffix
        val passedChatId = arguments?.getString("chatId") ?: ""
        chatId = if (passedChatId.isNotBlank()) {
            passedChatId
        } else {
            if (currentUid < peerUid) "${currentUid}_${peerUid}_social" else "${peerUid}_${currentUid}_social"
        }

        // Extract quoted post arguments if they were passed
        quotedPostId = arguments?.getString("quotedPostId") ?: ""
        quotedPostContent = arguments?.getString("quotedPostContent") ?: ""
        quotedPostAuthorName = arguments?.getString("quotedPostAuthorName") ?: ""
        quotedPostImageUrl = arguments?.getString("quotedPostImageUrl") ?: ""
        quotedPostType = arguments?.getString("quotedPostType") ?: ""

        setupToolbar()
        setupRecyclerView(currentUid)

        // Initialize and apply chat theme
        val prefs = requireContext().getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
        val savedTheme = prefs.getString("theme_$chatId", "default") ?: "default"
        applyThemeBackground(savedTheme)

        tarjetaError = com.cruceelmilagro.app.ui.components.TarjetaErrorCarga(binding.root, R.string.chat_error_mensajes) {
            messagesListener?.remove()
            listenToMessages()
        }
        listenToMessages()
        listenToPeerStatus()
        markChatAsSeen(currentUid)
        setupReplyPreview()
        checkFriendshipAndSetupRestrictions(currentUid)

        binding.btnBlockBannerFriendAction.setOnClickListener {
            handleBannerFriendshipAction(currentUid)
        }

        // Dynamic Send/Mic button toggling
        binding.etMessage.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val isBlank = s.toString().trim().isEmpty()
                if (isBlank) {
                    binding.btnSend.setIconResource(R.drawable.ic_chat_mic)
                } else {
                    binding.btnSend.setIconResource(R.drawable.ic_chat_send)
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        binding.btnSend.setIconResource(R.drawable.ic_chat_mic)

        binding.btnSend.setOnClickListener {
            val text = binding.etMessage.text?.toString()?.trim() ?: ""
            if (text.isNotBlank()) {
                sendMessage()
            } else {
                if (androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    startRecordingAudio()
                } else {
                    requestAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                }
            }
        }

        binding.btnAttach.setOnClickListener {
            val bottomSheet = ChatAttachmentBottomSheet(
                onOptionSelected = { optionIndex ->
                    when (optionIndex) {
                        0 -> pickImageLauncher.launch("image/*")
                        1 -> checkCameraPermissionAndLaunch()
                        4 -> pickDocLauncher.launch("*/*")
                    }
                },
                onQuickImageSelected = { uri ->
                    processAndSendImage(uri)
                }
            )
            bottomSheet.show(parentFragmentManager, "ChatAttachmentBottomSheet")
        }

        binding.btnCamera.setOnClickListener {
            checkCameraPermissionAndLaunch()
        }

        binding.btnSmiley.setOnClickListener {
            toggleEmojiPanel()
        }

        binding.etMessage.setOnTouchListener { _, _ ->
            if (binding.llEmojiPanel.visibility == View.VISIBLE) {
                binding.llEmojiPanel.visibility = View.GONE
                binding.btnSmiley.setImageResource(R.drawable.ic_smiley)
            }
            false
        }

        setupEmojiTabs()
        loadEmojiCategory(0)

        binding.ibDiscardRecord.setOnClickListener {
            stopRecordingAudio(shouldSend = false)
        }
        binding.ibPauseRecord.setOnClickListener {
            toggleRecordingPause()
        }
        binding.btnSendRecord.setOnClickListener {
            stopRecordingAudio(shouldSend = true)
        }

        binding.btnMoreOptions.setOnClickListener {
            val bundle = Bundle().apply {
                putString("chatId", chatId)
                putString("peerUid", peerUid)
                putString("peerName", binding.tvPeerName.text.toString())
                putBoolean("isSocial", true)
            }
            findNavController().navigate(R.id.chatDetailFragment, bundle)
        }

        // Spec 013: botones de llamada ocultos mientras las llamadas estén en pausa
        binding.btnVoiceCall.visibility = if (com.cruceelmilagro.app.BuildConfig.FEATURE_LLAMADAS) View.VISIBLE else View.GONE
        binding.btnVideoCall.visibility = if (com.cruceelmilagro.app.BuildConfig.FEATURE_LLAMADAS) View.VISIBLE else View.GONE
        binding.btnVoiceCall.setOnClickListener { startCallToPeer(isVideo = false) }
        binding.btnVideoCall.setOnClickListener { startCallToPeer(isVideo = true) }

        parentChatListener?.remove()
        parentChatListener = db.collection("chats").document(chatId)
            .addSnapshotListener { chatSnapshot, _ ->
                if (isAdded && _binding != null) {
                    val currentUid = auth.currentUser?.uid
                    if (currentUid != null) {
                        val clearedAtMap = chatSnapshot?.get("clearedAt") as? Map<String, Any>
                        val newClearedTimestamp = clearedAtMap?.get(currentUid)?.toString()?.toLongOrNull() ?: 0L
                        if (newClearedTimestamp != clearedTimestamp) {
                            clearedTimestamp = newClearedTimestamp
                            filterAndDisplayMessages()
                        }
                        val seenAtMap = chatSnapshot?.get("seenAt") as? Map<String, Any>
                        val peerSeen = seenAtMap?.get(peerUid)?.toString()?.toLongOrNull() ?: 0L
                        if (peerSeen > 0L && ::adapter.isInitialized) adapter.peerSeenAt = peerSeen
                    }
                }
            }

        // Search Bar listeners
        binding.btnCancelSearch.setOnClickListener {
            stopSearchMode()
        }
        binding.btnClearSearch.setOnClickListener {
            binding.etSearchMessages.text?.clear()
        }
        binding.etSearchMessages.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterMessages(s.toString())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        binding.rvMessages.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (bottom != oldBottom && chatMessages.isNotEmpty()) {
                binding.rvMessages.post { binding.rvMessages.scrollToPosition(chatMessages.size - 1) }
            }
        }

        // Listen for search trigger from ChatDetailFragment
        findNavController().currentBackStackEntry?.savedStateHandle?.getLiveData<Boolean>("trigger_search")
            ?.observe(viewLifecycleOwner) { trigger ->
                if (trigger == true) {
                    startSearchMode()
                    findNavController().currentBackStackEntry?.savedStateHandle?.remove<Boolean>("trigger_search")
                }
            }
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { requireActivity().onBackPressed() }
        binding.tvPeerName.text = peerName
        binding.tvPeerInitial.text = peerName.firstOrNull()?.toString()?.uppercase() ?: "V"
        binding.tvPeerInitial.visibility = View.VISIBLE
        binding.ivPeerAvatar.visibility = View.GONE

        val clickListener = View.OnClickListener {
            val bundle = Bundle().apply {
                putString("chatId", chatId)
                putString("peerUid", peerUid)
                putString("peerName", binding.tvPeerName.text.toString())
                putBoolean("isSocial", true)
            }
            findNavController().navigate(R.id.chatDetailFragment, bundle)
        }
        binding.ivPeerAvatar.setOnClickListener(clickListener)
        binding.tvPeerName.setOnClickListener(clickListener)
        binding.tvPeerInitial.setOnClickListener(clickListener)

        if (peerUid.isNotEmpty()) {
            db.collection("users").document(peerUid).get()
                .addOnSuccessListener { doc ->
                    if (isAdded && _binding != null) {
                        val name = doc.getString("nombre") ?: peerName
                        binding.tvPeerName.text = name
                        binding.tvPeerInitial.text = name.firstOrNull()?.toString()?.uppercase(Locale.getDefault()) ?: "V"
                        
                        // Spec 022: miniatura con caché por versión (la pantalla de llamada, intacta, ya no recibe la foto)
                        peerPhoto = ""
                        com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(binding.ivPeerAvatar, binding.tvPeerInitial, peerUid, doc.getString("fotoVersion"), name)
                    }
                }
        }
    }

    private fun setupRecyclerView(currentUid: String) {
        adapter = ChatAdapter(
            messages = chatMessages,
            currentUserId = currentUid,
            onOrderAction = { _, _ -> },
            onReactionClick = { message, emoji ->
                handleReactionClick(message, emoji)
            },
            onMediaClick = { message ->
                handleMediaClick(message)
            },
            onDeleteForMe = { message ->
                deleteMessageForMe(message)
            }
        )
        binding.rvMessages.layoutManager = LinearLayoutManager(context).apply {
            stackFromEnd = true
        }
        binding.rvMessages.adapter = adapter
    }

    private fun filterAndDisplayMessages() {
        chatMessages.clear()
        for (msg in rawChatMessages) {
            if (msg.timestamp > clearedTimestamp) {
                chatMessages.add(msg)
            }
        }
        if (isSearchActive) {
            filterMessages(binding.etSearchMessages.text.toString())
        } else {
            adapter.updateData(chatMessages)
        }
        if (chatMessages.isNotEmpty()) {
            binding.rvMessages.smoothScrollToPosition(chatMessages.size - 1)
            val lastMsg = chatMessages.lastOrNull()
            if (lastMsg != null && lastMsg.senderId != "system" && lastMsg.senderId != auth.currentUser?.uid) {
                markChatAsSeen(auth.currentUser?.uid ?: "")
            }
        }
    }

    /** Inicia una llamada/videollamada con el interlocutor de este chat. */
    private fun startCallToPeer(isVideo: Boolean) {
        val ctx = context ?: return
        if (peerUid.isBlank()) {
            Toast.makeText(ctx, "No se puede llamar a este contacto", Toast.LENGTH_SHORT).show()
            return
        }
        if (com.cruceelmilagro.app.ui.call.CallSessionManager.isBusy) {
            Toast.makeText(ctx, "Ya estás en una llamada", Toast.LENGTH_SHORT).show()
            return
        }
        val displayName = binding.tvPeerName.text?.toString()?.ifBlank { peerName } ?: peerName
        com.cruceelmilagro.app.ui.call.CallSessionManager.startOutgoingCall(
            ctx, chatId, peerUid, displayName, peerPhoto, isVideo
        )
    }

    /** Elimina el mensaje SOLO para el usuario actual (el otro lo sigue viendo). */
    private fun deleteMessageForMe(message: MessageModel) {
        val me = auth.currentUser?.uid ?: return
        if (message.messageId.isBlank()) return
        rawChatMessages.removeAll { it.messageId == message.messageId }
        filterAndDisplayMessages()
        db.collection("chats").document(chatId)
            .collection("messages").document(message.messageId)
            .update("deletedFor", com.google.firebase.firestore.FieldValue.arrayUnion(me))
            .addOnFailureListener {
                if (isAdded) Toast.makeText(context, "No se pudo eliminar el mensaje", Toast.LENGTH_SHORT).show()
            }
    }

    private fun listenToMessages() {
        messagesListener = db.collection("chats").document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null) {
                    android.util.Log.e("SocialChat", "Error al escuchar los mensajes: ", error)
                    if (rawChatMessages.isEmpty()) tarjetaError?.mostrar()
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    tarjetaError?.ocultar()
                    val me = auth.currentUser?.uid
                    rawChatMessages.clear()
                    for (doc in snapshot.documents) {
                        val msg = doc.toObject(MessageModel::class.java)?.copy(messageId = doc.id)
                        if (msg != null && !(me != null && msg.deletedFor.contains(me))) {
                            rawChatMessages.add(msg)
                        }
                    }
                    filterAndDisplayMessages()
                }
            }
    }

    private fun setupReplyPreview() {
        if (quotedPostId.isNotEmpty()) {
            binding.llReplyPreviewContainer.visibility = View.VISIBLE
            binding.tvReplyTitle.text = "Respondiendo a la publicación de ${quotedPostAuthorName.ifBlank { "Vecino" }}"
            binding.tvReplyContent.text = quotedPostContent.ifBlank { "..." }
            binding.btnCancelReply.setOnClickListener {
                clearQuotedPost()
            }

            if (quotedPostImageUrl.isNotEmpty()) {
                binding.cvReplyPreviewImage.visibility = View.VISIBLE
                try {
                    if (quotedPostImageUrl.startsWith("data:image") || quotedPostImageUrl.length > 1000) {
                        val base64Image = if (quotedPostImageUrl.contains(",")) quotedPostImageUrl.substringAfter(",") else quotedPostImageUrl
                        val imageBytes = android.util.Base64.decode(base64Image, android.util.Base64.DEFAULT)
                        com.bumptech.glide.Glide.with(this)
                            .asBitmap()
                            .load(imageBytes)
                            .into(binding.ivReplyPreviewImage)
                    } else {
                        com.bumptech.glide.Glide.with(this)
                            .load(quotedPostImageUrl)
                            .into(binding.ivReplyPreviewImage)
                    }
                } catch (e: Exception) {
                    binding.cvReplyPreviewImage.visibility = View.GONE
                }
            } else {
                binding.cvReplyPreviewImage.visibility = View.GONE
            }
        } else {
            binding.llReplyPreviewContainer.visibility = View.GONE
        }
    }

    private fun clearQuotedPost() {
        quotedPostId = ""
        quotedPostContent = ""
        quotedPostAuthorName = ""
        quotedPostImageUrl = ""
        quotedPostType = ""
        binding.llReplyPreviewContainer.visibility = View.GONE
        binding.cvReplyPreviewImage.visibility = View.GONE
    }

    private fun sendMessage() {
        val text = binding.etMessage.text?.toString()?.trim() ?: ""
        if (text.isBlank()) return

        val currentUid = auth.currentUser?.uid ?: return
        val timestamp = System.currentTimeMillis()

        val message = MessageModel(
            senderId = currentUid,
            text = text,
            timestamp = timestamp,
            quotedPostId = quotedPostId,
            quotedPostContent = quotedPostContent,
            quotedPostAuthorName = quotedPostAuthorName,
            quotedPostImageUrl = quotedPostImageUrl,
            quotedPostType = quotedPostType
        )

        binding.etMessage.text?.clear()
        clearQuotedPost()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(message)

                val currentDoc = db.collection("users").document(currentUid).get().await()
                val peerDoc = db.collection("users").document(peerUid).get().await()

                val currentName = currentDoc.getString("nombre") ?: "Vecino"
                val peerNameFetched = peerDoc.getString("nombre") ?: "Vecino"

                val chatData = mapOf(
                    "chatId" to chatId,
                    "lastMessage" to text,
                    "lastMessageTime" to timestamp,
                    "participants" to listOf(currentUid, peerUid),
                    "buyerUid" to currentUid,
                    "sellerUid" to peerUid,
                    "buyerName" to currentName,
                    "sellerName" to peerNameFetched,
                    "lastMessageSenderId" to currentUid,
                    "lastMessageSeen" to false
                )

                db.collection("chats").document(chatId).set(chatData, com.google.firebase.firestore.SetOptions.merge())
                sendChatNotification(peerUid, currentName, text)
            } catch (e: Exception) {
                Toast.makeText(context, "Error al enviar mensaje: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun sendChatNotification(peerUid: String, senderName: String, messageText: String) {
        // El push de mensajes lo envía exclusivamente la Cloud Function
        // `onNewChatMessage` (con deep-link al chat y respetando el silenciado).
        // No escribimos aquí ninguna notificación para evitar DUPLICADOS.
    }

    private fun listenToPeerStatus() {
        if (peerUid.isBlank()) return
        peerStatusListener = db.collection("users").document(peerUid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists()) {
                    val online = snapshot.getBoolean("online") ?: false
                    val lastActive = snapshot.getLong("lastActive") ?: 0L

                    if (online) {
                        binding.tvPeerStatus.text = "● En línea"
                        binding.tvPeerStatus.setTextColor(requireContext().cruceColor(R.color.cruce_success))
                    } else {
                        val statusText = if (lastActive > 0L) {
                            val relativeTime = formatRelativeTimeShort(lastActive)
                            "● Desconectado hace $relativeTime"
                        } else {
                            "● Desconectado"
                        }
                        binding.tvPeerStatus.text = statusText
                        binding.tvPeerStatus.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
                    }
                }
            }
    }

    private fun formatRelativeTimeShort(timestamp: Long): String {
        val diff = System.currentTimeMillis() - timestamp
        if (diff <= 0) return "un momento"
        val seconds = diff / 1000
        val minutes = seconds / 60
        val hours = minutes / 60
        val days = hours / 24

        return when {
            seconds < 60 -> "un momento"
            minutes < 60 -> "$minutes min"
            hours < 24 -> "$hours h"
            else -> "$days d"
        }
    }

    private fun markChatAsSeen(currentUid: String) {
        if (chatId.isBlank()) return
        // Usamos el timestamp del último mensaje (mismo dominio de reloj que el emisor)
        // para que las palomitas de "visto" no dependan de la hora local de cada dispositivo.
        val latestTs = rawChatMessages.maxOfOrNull { it.timestamp } ?: System.currentTimeMillis()
        val seenValue = maxOf(latestTs, System.currentTimeMillis())
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("chats").document(chatId)
                    .set(mapOf("seenAt" to mapOf(currentUid to seenValue)),
                        com.google.firebase.firestore.SetOptions.merge())
                val chatDoc = db.collection("chats").document(chatId).get().await()
                if (chatDoc.exists()) {
                    val lastSender = chatDoc.getString("lastMessageSenderId") ?: ""
                    val seen = chatDoc.getBoolean("lastMessageSeen") ?: true
                    if (lastSender.isNotEmpty() && lastSender != currentUid && !seen) {
                        db.collection("chats").document(chatId).update("lastMessageSeen", true).await()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun checkFriendshipAndSetupRestrictions(currentUid: String) {
        if (currentUid.isEmpty() || peerUid.isEmpty()) return

        friendshipListener?.remove()
        friendshipListener = db.collection("users").document(currentUid).collection("amigos").document(peerUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                isFriends = snapshot != null && snapshot.exists()
                updateRestrictionsState(currentUid)
            }

        receivedRequestListener?.remove()
        receivedRequestListener = db.collection("users").document(currentUid).collection("solicitudes").document(peerUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val exists = snapshot != null && snapshot.exists()
                val status = snapshot?.getString("status") ?: ""
                isReceived = exists && status == "pending"
                isSent = exists && status == "sent"
                updateRestrictionsState(currentUid)
            }

        peerConfigListener?.remove()
        peerConfigListener = db.collection("users").document(peerUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                peerRestrictsChat = snapshot?.getBoolean("chatearSoloConAmigos") ?: false
                updateRestrictionsState(currentUid)
            }
    }

    private fun updateRestrictionsState(currentUid: String) {
        if (_binding == null) return

        if (isFriends) {
            friendState = FriendState.FRIENDS
            binding.llChatBlockBanner.visibility = View.GONE
            binding.etMessage.isEnabled = true
            binding.btnSend.isEnabled = true
            binding.etMessage.hint = "Escribe un mensaje social..."
            return
        }

        friendState = when {
            isSent -> FriendState.SENT
            isReceived -> FriendState.RECEIVED
            else -> FriendState.NONE
        }

        binding.llChatBlockBanner.visibility = View.VISIBLE

        if (peerRestrictsChat) {
            binding.llChatBlockBanner.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_error_container))
            binding.tvBlockBannerText.text = "Este vecino solo permite mensajes de sus amigos. Envía una solicitud para chatear."
            binding.tvBlockBannerText.setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
            
            binding.etMessage.isEnabled = false
            binding.btnSend.isEnabled = false
            binding.etMessage.hint = "Chat bloqueado (Solo amigos)"
        } else {
            binding.llChatBlockBanner.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_info_container))
            binding.tvBlockBannerText.text = "Te recomendamos enviar una solicitud de amistad a este vecino."
            // Letra grande (0033): el botón pasa debajo del texto en vez de dejarlo en una columna de una letra
            com.cruceelmilagro.app.ui.components.LetraGrande.apilarSiHaceFalta(binding.llChatBlockBanner, 0)
            if (com.cruceelmilagro.app.ui.components.LetraGrande.activa(requireContext())) {
                (binding.btnBlockBannerFriendAction.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let {
                    it.width = android.view.ViewGroup.LayoutParams.WRAP_CONTENT; it.gravity = android.view.Gravity.END; it.topMargin = 4
                    binding.btnBlockBannerFriendAction.layoutParams = it
                }
            }
            binding.tvBlockBannerText.setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
            
            binding.etMessage.isEnabled = true
            binding.btnSend.isEnabled = true
            binding.etMessage.hint = "Escribe un mensaje social..."
        }

        when (friendState) {
            FriendState.SENT -> {
                binding.btnBlockBannerFriendAction.text = "Solicitud Enviada ⏳"
                binding.btnBlockBannerFriendAction.isEnabled = false
                binding.btnBlockBannerFriendAction.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
            }
            FriendState.RECEIVED -> {
                binding.btnBlockBannerFriendAction.text = "Aceptar Amistad ✓"
                binding.btnBlockBannerFriendAction.isEnabled = true
                binding.btnBlockBannerFriendAction.setTextColor(requireContext().cruceColor(R.color.cruce_success))
            }
            else -> {
                binding.btnBlockBannerFriendAction.text = "Mandar Solicitud 🤝"
                binding.btnBlockBannerFriendAction.isEnabled = true
                binding.btnBlockBannerFriendAction.setTextColor(requireContext().cruceColor(R.color.cruce_info))
            }
        }
    }

    private fun handleBannerFriendshipAction(currentUid: String) {
        if (currentUid.isEmpty() || peerUid.isEmpty()) return
        binding.btnBlockBannerFriendAction.isEnabled = false

        lifecycleScope.launch {
            try {
                when (friendState) {
                    FriendState.NONE -> {
                        val currentDoc = db.collection("users").document(currentUid).get().await()
                        val currentName = currentDoc.getString("nombre") ?: "Vecino"
                        
                        val now = com.google.firebase.Timestamp.now()
                        val batch = db.batch()
                        
                        val receiverRequestRef = db.collection("users").document(peerUid).collection("solicitudes").document(currentUid)
                        batch.set(receiverRequestRef, mapOf(
                            "senderUid" to currentUid,
                            "senderName" to currentName,
                            "status" to "pending",
                            "timestamp" to now
                        ))
                        
                        val senderRequestRef = db.collection("users").document(currentUid).collection("solicitudes").document(peerUid)
                        batch.set(senderRequestRef, mapOf(
                            "receiverUid" to peerUid,
                            "status" to "sent",
                            "timestamp" to now
                        ))
                        
                        batch.commit().await()
                        
                        notificationsRepository.sendNotification(
                            peerUid = peerUid,
                            titulo = "Solicitud de Amistad 🤝",
                            descripcion = "$currentName te envió una solicitud de amistad.",
                            tipo = "comunidad"
                        )
                        
                        Toast.makeText(context, "Solicitud enviada ✓", Toast.LENGTH_SHORT).show()
                    }
                    FriendState.RECEIVED -> {
                        val batch = db.batch()
                        val now = com.google.firebase.Timestamp.now()
                        
                        val currentAmigoRef = db.collection("users").document(currentUid).collection("amigos").document(peerUid)
                        val peerAmigoRef = db.collection("users").document(peerUid).collection("amigos").document(currentUid)
                        
                        batch.set(currentAmigoRef, mapOf("friendUid" to peerUid, "timestamp" to now))
                        batch.set(peerAmigoRef, mapOf("friendUid" to currentUid, "timestamp" to now))
                        
                        val currentSolicitudRef = db.collection("users").document(currentUid).collection("solicitudes").document(peerUid)
                        val peerSolicitudRef = db.collection("users").document(peerUid).collection("solicitudes").document(currentUid)
                        
                        batch.delete(currentSolicitudRef)
                        batch.delete(peerSolicitudRef)
                        
                        batch.commit().await()
                        
                        Toast.makeText(context, "¡Ahora son amigos! 🤝", Toast.LENGTH_SHORT).show()
                    }
                    else -> {}
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                binding.btnBlockBannerFriendAction.isEnabled = true
            }
        }
    }

    private fun showAttachMenu() {
        val options = arrayOf("📷 Imagen", "🎥 Video", "📄 Documento", "🎙️ Nota de Voz")
        AlertDialog.Builder(requireContext())
            .setTitle("Compartir Archivo")
            .setItems(options) { dialog, which ->
                when (which) {
                    0 -> pickImageLauncher.launch("image/*")
                    1 -> pickVideoLauncher.launch("video/*")
                    2 -> pickDocLauncher.launch("*/*")
                    3 -> {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            startRecordingAudio()
                        } else {
                            requestAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun processAndSendImage(uri: Uri) {
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val base64 = com.cruceelmilagro.app.utils.ImageHelper.uriToBase64(context, uri)
                if (base64.isNullOrBlank()) {
                    Toast.makeText(context, "Error al procesar la imagen", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                sendMediaMessage("image", base64, "Imagen.jpg")
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun processAndSendVideo(uri: Uri) {
        val context = requireContext()
        val size = getUriSize(context, uri)
        if (size > com.cruceelmilagro.app.utils.ImageHelper.MAX_ADJUNTO_BYTES) {
            Toast.makeText(context, "El video es demasiado grande (máximo 600 KB)", Toast.LENGTH_SHORT).show()
            return
        }
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val base64 = uriToBase64(context, uri)
                if (base64.isNullOrBlank()) {
                    Toast.makeText(context, "Error al procesar el video", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val fileName = getUriFileName(context, uri)
                sendMediaMessage("video", base64, fileName)
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun processAndSendDoc(uri: Uri) {
        val context = requireContext()
        val size = getUriSize(context, uri)
        if (size > com.cruceelmilagro.app.utils.ImageHelper.MAX_ADJUNTO_BYTES) {
            Toast.makeText(context, "El documento es demasiado grande (máximo 600 KB)", Toast.LENGTH_SHORT).show()
            return
        }
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val base64 = uriToBase64(context, uri)
                if (base64.isNullOrBlank()) {
                    Toast.makeText(context, "Error al procesar el documento", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val fileName = getUriFileName(context, uri)
                sendMediaMessage("document", base64, fileName)
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun getUriSize(context: android.content.Context, uri: Uri): Long {
        return try {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            val sizeIndex = cursor?.getColumnIndex(android.provider.OpenableColumns.SIZE)
            var size = -1L
            if (cursor != null && cursor.moveToFirst() && sizeIndex != null && sizeIndex != -1) {
                size = cursor.getLong(sizeIndex)
            }
            cursor?.close()
            if (size == -1L) {
                val assetFileDescriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
                size = assetFileDescriptor?.length ?: -1L
                assetFileDescriptor?.close()
            }
            size
        } catch (e: Exception) {
            -1L
        }
    }

    private fun getUriFileName(context: android.content.Context, uri: Uri): String {
        var result: String? = null
        if (uri.scheme == "content") {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            try {
                if (cursor != null && cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index != -1) {
                        result = cursor.getString(index)
                    }
                }
            } finally {
                cursor?.close()
            }
        }
        if (result == null) {
            val path = uri.path
            if (path != null) {
                val cut = path.lastIndexOf('/')
                result = if (cut != -1) path.substring(cut + 1) else path
            }
        }
        return result ?: "Archivo"
    }

    private fun uriToBase64(context: android.content.Context, uri: Uri): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val bytes = inputStream.readBytes()
            inputStream.close()
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun startRecordingAudio() {
        try {
            val cacheDir = requireContext().cacheDir
            audioFile = java.io.File.createTempFile("audio_record_", ".mp4", cacheDir)
            
            mediaRecorder = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.media.MediaRecorder(requireContext())
            } else {
                @Suppress("DEPRECATION")
                android.media.MediaRecorder()
            }.apply {
                setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                setOutputFile(audioFile?.absolutePath)
                prepare()
                start()
            }
            recordStartTime = System.currentTimeMillis()
            recordingElapsedMillis = 0L
            isRecordingPaused = false

            // Update UI to recording panel
            binding.llMessageInputRow.visibility = View.GONE
            binding.llRecordingPanel.visibility = View.VISIBLE
            binding.tvRecordTimer.text = "0:00"
            binding.ibPauseRecord.setIconResource(R.drawable.ic_chat_pause)
            binding.ibPauseRecord.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_error))
            binding.waveformRecord.reset()
            startRecordDotBlink()

            startRecordingTimer()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al iniciar grabación: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startRecordingTimer() {
        recordingRunnable?.let { recordingTimer?.removeCallbacks(it) }
        waveformRunnable?.let { recordingTimer?.removeCallbacks(it) }
        recordingTimer = android.os.Handler(android.os.Looper.getMainLooper())
        recordingRunnable = object : Runnable {
            override fun run() {
                if (!isRecordingPaused) {
                    recordingElapsedMillis += 500
                    val seconds = (recordingElapsedMillis / 1000) % 60
                    val minutes = (recordingElapsedMillis / 1000) / 60
                    binding.tvRecordTimer.text = String.format(Locale.US, "%d:%02d", minutes, seconds)
                }
                recordingTimer?.postDelayed(this, 500)
            }
        }
        // Muestreo de amplitud para la onda en vivo (cada 80 ms).
        waveformRunnable = object : Runnable {
            override fun run() {
                if (_binding != null && !isRecordingPaused) {
                    try {
                        val amp = mediaRecorder?.maxAmplitude ?: 0
                        // Normaliza la voz para que llene bien la onda.
                        val norm = (amp / 11000f).coerceIn(0f, 1f)
                        binding.waveformRecord.addAmplitude(norm)
                    } catch (_: Exception) {}
                }
                recordingTimer?.postDelayed(this, 80)
            }
        }
        recordingTimer?.postDelayed(recordingRunnable!!, 500)
        recordingTimer?.postDelayed(waveformRunnable!!, 80)
    }

    private fun startRecordDotBlink() {
        dotBlinkRunnable?.let { recordingTimer?.removeCallbacks(it) }
        binding.vRecordDot.alpha = 1f
        binding.vRecordDot.animate()
            .alpha(0.2f).setDuration(600)
            .withEndAction(object : Runnable {
                override fun run() {
                    if (_binding == null || isRecordingPaused) return
                    binding.vRecordDot.animate().alpha(1f).setDuration(600)
                        .withEndAction {
                            if (_binding != null && !isRecordingPaused) startRecordDotBlink()
                        }.start()
                }
            }).start()
    }

    private fun toggleRecordingPause() {
        val recorder = mediaRecorder ?: return
        if (isRecordingPaused) {
            try {
                recorder.resume()
                isRecordingPaused = false
                binding.ibPauseRecord.setIconResource(R.drawable.ic_chat_pause)
                binding.ibPauseRecord.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_error))
                binding.waveformRecord.setPaused(false)
                binding.vRecordDot.animate().alpha(1f).setDuration(150).start()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error al reanudar: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        } else {
            try {
                recorder.pause()
                isRecordingPaused = true
                binding.ibPauseRecord.setIconResource(R.drawable.ic_chat_play)
                binding.ibPauseRecord.backgroundTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_success))
                binding.waveformRecord.setPaused(true)
                binding.vRecordDot.animate().cancel()
                binding.vRecordDot.alpha = 0.3f
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error al pausar: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun stopRecordingAudio(shouldSend: Boolean) {
        recordingRunnable?.let { recordingTimer?.removeCallbacks(it) }
        waveformRunnable?.let { recordingTimer?.removeCallbacks(it) }
        recordingRunnable = null
        waveformRunnable = null
        recordingTimer = null
        if (_binding != null) {
            binding.vRecordDot.animate().cancel()
            binding.waveformRecord.reset()
        }

        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        mediaRecorder = null
        
        val duration = recordingElapsedMillis
        
        if (shouldSend && audioFile != null && audioFile!!.exists()) {
            val bytes = audioFile!!.readBytes()
            if (bytes.size > com.cruceelmilagro.app.utils.ImageHelper.MAX_ADJUNTO_BYTES) {
                Toast.makeText(context, "La nota de voz es demasiado larga", Toast.LENGTH_SHORT).show()
            } else {
                val base64Audio = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                sendMediaMessage("audio", base64Audio, "Nota de voz.mp4", duration)
            }
        }
        
        audioFile?.delete()
        audioFile = null

        // Restore UI
        binding.llRecordingPanel.visibility = View.GONE
        binding.llMessageInputRow.visibility = View.VISIBLE
    }

    private fun sendMediaMessage(type: String, base64Data: String, fileName: String, duration: Long = 0L) {
        // Spec 021: un mensaje es un documento de Firestore (máx. 1 MiB): el adjunto en base64 no puede pasar del tope
        if (base64Data.length > com.cruceelmilagro.app.utils.ImageHelper.MAX_ADJUNTO_CHARS) {
            android.widget.Toast.makeText(context, "El archivo es demasiado grande (máximo 600 KB)", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val currentUid = auth.currentUser?.uid ?: return
        val timestamp = System.currentTimeMillis()
        
        val message = MessageModel(
            senderId = currentUid,
            text = if (type == "image") "[Foto]" else if (type == "video") "[Video]" else if (type == "audio") "[Nota de voz]" else "[Documento: $fileName]",
            timestamp = timestamp,
            type = type,
            fileData = base64Data,
            fileName = fileName,
            fileDuration = duration,
            quotedPostId = quotedPostId,
            quotedPostContent = quotedPostContent,
            quotedPostAuthorName = quotedPostAuthorName,
            quotedPostImageUrl = quotedPostImageUrl,
            quotedPostType = quotedPostType
        )
        
        clearQuotedPost()
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(message)
                    
                val currentDoc = db.collection("users").document(currentUid).get().await()
                val peerDoc = db.collection("users").document(peerUid).get().await()
                
                val currentName = currentDoc.getString("nombre") ?: "Vecino"
                val peerNameFetched = peerDoc.getString("nombre") ?: "Vecino"
                
                val lastMsgText = if (type == "image") "📷 Foto" else if (type == "video") "🎥 Video" else if (type == "audio") "🎙️ Nota de voz" else "📄 $fileName"
                
                val chatData = mapOf(
                    "chatId" to chatId,
                    "lastMessage" to lastMsgText,
                    "lastMessageTime" to timestamp,
                    "participants" to listOf(currentUid, peerUid),
                    "buyerUid" to currentUid,
                    "sellerUid" to peerUid,
                    "buyerName" to currentName,
                    "sellerName" to peerNameFetched,
                    "lastMessageSenderId" to currentUid,
                    "lastMessageSeen" to false
                )
                
                db.collection("chats").document(chatId).set(chatData, com.google.firebase.firestore.SetOptions.merge())
                sendChatNotification(peerUid, currentName, lastMsgText)
            } catch (e: Exception) {
                Toast.makeText(context, "Error al enviar archivo: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleReactionClick(msg: MessageModel, emoji: String) {
        if (msg.messageId.isBlank()) return
        val currentUid = auth.currentUser?.uid ?: return
        
        db.collection("chats").document(chatId)
            .collection("messages").document(msg.messageId)
            .update("reactions.$currentUid", emoji)
            .addOnFailureListener { e ->
                Toast.makeText(context, "Error al reaccionar: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun handleMediaClick(msg: MessageModel) {
        when (msg.type) {
            "image" -> showFullscreenImage(msg)
            "video" -> playVideoMsg(msg)
            "audio" -> playAudioMsg(msg)
            "document" -> openDocumentMsg(msg)
        }
    }

    private fun showFullscreenImage(msg: MessageModel) {
        try {
            val context = requireContext()
            val dialog = android.app.Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(R.layout.dialog_fullscreen_image)
            
            val ivFullscreen = dialog.findViewById<android.widget.ImageView>(R.id.ivFullscreen)
            val btnClose = dialog.findViewById<android.widget.ImageButton>(R.id.btnClose)
            
            com.cruceelmilagro.app.utils.ImageHelper.loadImage(ivFullscreen, msg.fileData)
            
            btnClose.setOnClickListener { dialog.dismiss() }
            ivFullscreen.setOnClickListener { dialog.dismiss() }
            
            dialog.show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun playVideoMsg(msg: MessageModel) {
        try {
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val tempFile = java.io.File.createTempFile("video_play_", ".mp4", requireContext().cacheDir)
            tempFile.writeBytes(bytes)
            
            val context = requireContext()
            val builder = AlertDialog.Builder(context)
            builder.setTitle(msg.fileName.ifBlank { "Reproduciendo Video" })
            
            val videoView = android.widget.VideoView(context).apply {
                setVideoPath(tempFile.absolutePath)
                val mediaController = android.widget.MediaController(context)
                mediaController.setAnchorView(this)
                setMediaController(mediaController)
            }
            
            val layout = android.widget.FrameLayout(context).apply {
                addView(videoView, android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    800
                ))
                setPadding(20, 20, 20, 20)
            }
            
            builder.setView(layout)
            builder.setOnDismissListener {
                videoView.stopPlayback()
                tempFile.delete()
            }
            
            builder.create().show()
            videoView.start()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al reproducir video: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun playAudioMsg(msg: MessageModel) {
        try {
            stopAudioPlayback()
            
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val tempFile = java.io.File.createTempFile("audio_play_", ".mp4", requireContext().cacheDir)
            tempFile.writeBytes(bytes)
            
            mediaPlayer = android.media.MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
            }
            
            val context = requireContext()
            val builder = AlertDialog.Builder(context)
            builder.setTitle("Nota de Voz")
            
            val layout = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(50, 40, 50, 40)
            }
            
            val playPauseBtn = android.widget.ImageButton(context).apply {
                setImageResource(android.R.drawable.ic_media_pause)
                background = null
                imageTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.blanco))
            }
            
            val progressSb = android.widget.SeekBar(context).apply {
                max = mediaPlayer!!.duration
                progress = 0
            }
            
            val timeTv = android.widget.TextView(context).apply {
                nunito()
                text = "0:00 / " + formatDuration(mediaPlayer!!.duration.toLong())
                setTextColor(requireContext().cruceColor(R.color.cruce_text_hint))
                gravity = android.view.Gravity.CENTER
                setPadding(0, 10, 0, 0)
            }
            
            val controlLayout = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                addView(playPauseBtn)
                addView(progressSb, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            
            layout.addView(controlLayout)
            layout.addView(timeTv)
            builder.setView(layout)
            
            builder.setOnDismissListener {
                stopAudioPlayback()
                tempFile.delete()
            }
            
            audioPlayDialog = builder.create().apply { show() }
            mediaPlayer!!.start()
            
            playPauseBtn.setOnClickListener {
                val mp = mediaPlayer ?: return@setOnClickListener
                if (mp.isPlaying) {
                    mp.pause()
                    playPauseBtn.setImageResource(android.R.drawable.ic_media_play)
                } else {
                    mp.start()
                    playPauseBtn.setImageResource(android.R.drawable.ic_media_pause)
                }
            }
            
            progressSb.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        mediaPlayer?.seekTo(progress)
                    }
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })
            
            playbackProgressHandler = android.os.Handler(android.os.Looper.getMainLooper())
            playbackRunnable = object : Runnable {
                override fun run() {
                    val mp = mediaPlayer
                    if (mp != null && mp.isPlaying) {
                        progressSb.progress = mp.currentPosition
                        timeTv.text = formatDuration(mp.currentPosition.toLong()) + " / " + formatDuration(mp.duration.toLong())
                    }
                    playbackProgressHandler?.postDelayed(this, 200)
                }
            }
            playbackProgressHandler?.post(playbackRunnable!!)
            
            mediaPlayer!!.setOnCompletionListener {
                stopAudioPlayback()
                audioPlayDialog?.dismiss()
                tempFile.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al reproducir audio: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopAudioPlayback() {
        playbackRunnable?.let { playbackProgressHandler?.removeCallbacks(it) }
        playbackRunnable = null
        playbackProgressHandler = null
        try {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        mediaPlayer = null
    }

    private fun formatDuration(ms: Long): String {
        val sec = (ms / 1000) % 60
        val min = (ms / 1000) / 60
        return String.format(Locale.US, "%d:%02d", min, sec)
    }

    private fun openDocumentMsg(msg: MessageModel) {
        try {
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val extension = if (msg.fileName.contains(".")) msg.fileName.substringAfterLast(".") else "pdf"
            val tempFile = java.io.File.createTempFile("doc_", ".$extension", requireContext().cacheDir)
            tempFile.writeBytes(bytes)
            
            val context = requireContext()
            val authority = "com.cruceelmilagro.app.fileprovider"
            val uri = androidx.core.content.FileProvider.getUriForFile(context, authority, tempFile)
            
            val mimeType = context.contentResolver.getType(uri) ?: when (extension.lowercase(Locale.US)) {
                "pdf" -> "application/pdf"
                "txt" -> "text/plain"
                "doc", "docx" -> "application/msword"
                "xls", "xlsx" -> "application/vnd.ms-excel"
                else -> "*/*"
            }
            
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            
            startActivity(android.content.Intent.createChooser(intent, "Abrir documento con"))
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al abrir documento: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSharedFilesDialog() {
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val snapshot = db.collection("chats").document(chatId)
                    .collection("messages")
                    .whereIn("type", listOf("image", "video", "document", "audio"))
                    .get()
                    .await()
                    
                val filesList = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(MessageModel::class.java)?.copy(messageId = doc.id)
                }.sortedByDescending { it.timestamp }
                
                if (filesList.isEmpty()) {
                    Toast.makeText(context, "No hay archivos compartidos en este chat", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                
                val builder = AlertDialog.Builder(context)
                builder.setTitle("Archivos Compartidos")
                
                val listView = android.widget.ListView(context)
                val fileNames = filesList.map { msg ->
                    val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(msg.timestamp))
                    val typeLabel = when (msg.type) {
                        "image" -> "📷 Imagen"
                        "video" -> "🎥 Video"
                        "audio" -> "🎙️ Nota de voz"
                        "document" -> "📄 Documento"
                        else -> "Archivo"
                    }
                    val details = if (msg.type == "document") msg.fileName else if (msg.type == "audio") formatDuration(msg.fileDuration) else ""
                    "$typeLabel - $details ($date)"
                }
                
                val adapter = object : android.widget.ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, fileNames) {
                    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                        val view = super.getView(position, convertView, parent)
                        val text = view.findViewById<android.widget.TextView>(android.R.id.text1)
                        text.setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
                        return view
                    }
                }
                listView.adapter = adapter
                
                listView.setOnItemClickListener { _, _, position, _ ->
                    val selectedMsg = filesList[position]
                    handleMediaClick(selectedMsg)
                }
                
                builder.setView(listView)
                builder.setNegativeButton("Cerrar", null)
                builder.show()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error al cargar archivos: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showOptionsMenu() {
        val options = arrayOf("Buscar mensaje", "Ver archivos", "Tema del chat")
        AlertDialog.Builder(requireContext())
            .setItems(options) { dialog, which ->
                when (which) {
                    0 -> startSearchMode()
                    1 -> showSharedFilesDialog()
                    2 -> showThemeSelectorDialog()
                }
                dialog.dismiss()
            }
            .show()
    }

    private fun startSearchMode() {
        isSearchActive = true
        binding.llToolbarNormal.visibility = View.GONE
        binding.llToolbarSearch.visibility = View.VISIBLE
        binding.etSearchMessages.requestFocus()
        val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(binding.etSearchMessages, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    private fun stopSearchMode() {
        isSearchActive = false
        binding.llToolbarSearch.visibility = View.GONE
        binding.llToolbarNormal.visibility = View.VISIBLE
        binding.etSearchMessages.text?.clear()
        val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(binding.etSearchMessages.windowToken, 0)
        adapter.updateData(chatMessages)
    }

    private fun filterMessages(query: String) {
        if (query.isBlank()) {
            adapter.updateData(chatMessages)
            return
        }
        val filtered = chatMessages.filter { msg ->
            msg.text.contains(query, ignoreCase = true) || 
            (msg.fileName.contains(query, ignoreCase = true))
        }
        adapter.updateData(filtered)
    }

    private fun showThemeSelectorDialog() {
        val themes = arrayOf("Default", "Sunset Beach", "Forest Green", "Midnight Dark")
        val themeValues = arrayOf("default", "sunset", "forest", "midnight")
        
        val prefs = requireContext().getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
        val currentTheme = prefs.getString("theme_$chatId", "default") ?: "default"
        var checkedItem = themeValues.indexOf(currentTheme)
        if (checkedItem == -1) checkedItem = 0
        
        AlertDialog.Builder(requireContext())
            .setTitle("Seleccionar Tema de Chat")
            .setSingleChoiceItems(themes, checkedItem) { dialog, which ->
                val selectedTheme = themeValues[which]
                prefs.edit().putString("theme_$chatId", selectedTheme).apply()
                applyThemeBackground(selectedTheme)
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun applyThemeBackground(themeName: String) {
        val activeTheme = themeName.lowercase()
        if (::adapter.isInitialized) {
            adapter.updateTheme(activeTheme)
        }
        
        binding.ivChatWallpaper.visibility = View.GONE
        binding.vWallpaperOverlay.visibility = View.GONE

        when (activeTheme) {
            "sunset" -> {
                val gd = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(requireContext().cruceColor(R.color.cruce_error_container), requireContext().cruceColor(R.color.cruce_warning_container))
                )
                binding.rvMessages.background = gd
            }
            "forest" -> {
                val gd = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(requireContext().cruceColor(R.color.cruce_success_container), requireContext().cruceColor(R.color.cruce_background))
                )
                binding.rvMessages.background = gd
            }
            "midnight" -> {
                val gd = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(requireContext().cruceColor(R.color.cruce_info_container), requireContext().cruceColor(R.color.cruce_background))
                )
                binding.rvMessages.background = gd
            }
            "custom" -> {
                binding.rvMessages.background = null
                val prefs = requireContext().getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
                val base64Wallpaper = prefs.getString("custom_wallpaper_$chatId", "") ?: ""
                val blurValue = prefs.getInt("theme_${chatId}_blur", 0)
                val dimValue = prefs.getInt("theme_${chatId}_dim", 0)

                binding.ivChatWallpaper.visibility = View.VISIBLE
                binding.vWallpaperOverlay.visibility = View.VISIBLE
                binding.vWallpaperOverlay.alpha = dimValue / 100f

                if (base64Wallpaper.isNotEmpty()) {
                    com.cruceelmilagro.app.utils.ImageHelper.loadBlurredImage(binding.ivChatWallpaper, base64Wallpaper, blurValue)
                } else {
                    binding.ivChatWallpaper.setImageDrawable(null)
                }
            }
            else -> {
                binding.rvMessages.background = null
            }
        }
    }

    private val emojiCategories = listOf(
        listOf("😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "😇", "🙂", "🙃", "😉", "😌", "😍", "🥰", "😘", "😗", "😙", "😚", "😋", "😛", "😝", "😜", "🤪", "🤨", "🧐", "🤓", "😎", "🥸", "🤩", "🥳", "😏", "😒", "😞", "😔", "😟", "😕", "🙁", "☹️", "😣", "😖", "😫", "😩", "🥺", "😢", "😭", "😤", "😠", "😡", "🤬", "🤯", "😳", "🥵", "🥶", "😱", "😨", "😰", "😥", "😓", "🤔", "🫣", "🤭", "🫢", "🫡", "🤫", "🫠", "✍️", "👍", "👎", "👊", "✊", "🤛", "🤜", "🤝", "🙌", "👏", "🙏", "🙋", "🙋‍♂️", "💁", "💁‍♂️"),
        listOf("🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵", "🐔", "🐧", "🐦", "🦆", "🦅", "🦉", "🦇", "🐺", "🐗", "🐴", "🦄", "🐝", "🪱", "🐛", "🦋", "🐌", "🐞", "🐜", "🦟", "🦗", "🕷️", "🕸️", "🦂", "🐢", "🐍", "🦎", "🦖", "🦕", "🐙", "🦑", "🦐", "🦞", "🦀", "🐡", "🐠", "🐟", "🐬", "🐳", "🐋", "🦈", "🐊", "🐆", "🐅", "🐈", "🐕", "🐓", "🕊️"),
        listOf("🍏", "🍎", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇", "🍓", "🫐", "🍈", "🍒", "🍑", "🥭", "🍍", "🥥", "🥝", "🍅", "🍆", "🥑", "🥦", "🥬", "🥒", "🌶️", "🫑", "🌽", "🥕", "🫒", "🧄", "🧅", "🥔", "🍠", "🥐", "🥯", "🍞", "🥖", "🧀", "🥚", "🍳", "🥞", "🧇", "🥓", "🥩", "🍗", "🍖", "🌭", "🍔", "🍟", "🍕", "🌮", "🌯", "🥗", "🥘", "🍲", "🍣", "🍰", "🎂", "🧁", "🍫", "🍬", "🍭", "🍯"),
        listOf("⚽", "🏀", "🏈", "⚾", "🥎", "🎾", "🏐", "🏉", "🎱", "🪀", "🏓", "🏸", "🏏", "🎯", "🏹", "🎣", "🥋", "🥊", "🎿", "🎮", "🕹️", "🎰", "🧩", "♟️", "🎭", "🎨", "🧵", "🧶"),
        listOf("🚗", "🚕", "🚙", "🚌", "🚎", "🏎️", "🚓", "🚑", "🚒", "🚐", "🛻", "🚚", "🚛", "🚜", "🛵", "🏍️", "🛺", "🚲", "🛴", "🛹", "🚨", "✈️", "🚀", "🛸", "⛵", "🛳️", "🚢"),
        listOf("⌚", "📱", "📲", "💻", "⌨️", "🖥️", "🖨️", "📸", "📹", "🎥", "📞", "☎️", "📻", "🎙️", "⏰", "⏳", "🔋", "🔌", "💡", "🔦", "💸", "💵", "🪙", "💎", "⚖️", "🔧", "🔨", "🔫", "💣", "🪓", "🔪", "🗡️", "🛡️"),
        listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "❤️‍🔥", "❣", "💕", "💞", "💓", "💗", "💖", "💘", "💝", "☮️", "✝️", "☪️", "🕉️", "✡️", "☸️", "☯️", "♈", "♉", "♊", "♋", "♌", "♍", "♎", "♏", "♐", "♑", "♒", "♓", "❓", "❔", "❗", "❕"),
        listOf("🏁", "🚩", "🎌", "🏴", "🏳️", "🏳️‍🌈", "🏳️‍⚧️", "🏴‍☠️", "🇦🇷", "🇧🇷", "🇨🇦", "🇨🇱", "🇨🇳", "🇨🇴", "🇪🇸", "🇫🇷", "🇬🇧", "🇮🇹", "🇯🇵", "🇲🇽", "🇵🇪", "🇺🇸")
    )

    private fun toggleEmojiPanel() {
        if (binding.llEmojiPanel.visibility == View.VISIBLE) {
            binding.llEmojiPanel.visibility = View.GONE
            binding.btnSmiley.setImageResource(R.drawable.ic_smiley)
            binding.etMessage.requestFocus()
            val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(binding.etMessage, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        } else {
            val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(binding.etMessage.windowToken, 0)
            binding.llEmojiPanel.visibility = View.VISIBLE
            binding.btnSmiley.setImageResource(R.drawable.ic_close)
        }
    }

    private fun setupEmojiTabs() {
        val tabIcons = listOf("😀", "🐶", "🍏", "⚽", "🚗", "💡", "❤️", "🏁")
        binding.llEmojiCategoryTabs.removeAllViews()
        tabIcons.forEachIndexed { index, icon ->
            val tv = TextView(context).apply {
                nunito()
                text = icon
                textSize = 20f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                isClickable = true
                focusable = View.FOCUSABLE
                val outValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
                background = ContextCompat.getDrawable(context, outValue.resourceId)
                setOnClickListener {
                    loadEmojiCategory(index)
                }
            }
            binding.llEmojiCategoryTabs.addView(tv)
        }
    }

    private fun loadEmojiCategory(index: Int) {
        binding.rvEmojis.layoutManager = androidx.recyclerview.widget.GridLayoutManager(context, 7)
        binding.rvEmojis.adapter = EmojiAdapter(emojiCategories[index]) { emoji ->
            val start = binding.etMessage.selectionStart
            val end = binding.etMessage.selectionEnd
            if (start >= 0) {
                binding.etMessage.text.replace(start, end, emoji)
                binding.etMessage.setSelection(start + emoji.length)
            } else {
                binding.etMessage.append(emoji)
            }
        }
    }

    private class EmojiAdapter(
        private val emojis: List<String>,
        private val onEmojiClicked: (String) -> Unit
    ) : RecyclerView.Adapter<EmojiAdapter.VH>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val tv = TextView(parent.context).apply {
                nunito()
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                textSize = 28f
                gravity = Gravity.CENTER
                setPadding(0, 8, 0, 8)
                isClickable = true
                focusable = View.FOCUSABLE
                val outValue = android.util.TypedValue()
                parent.context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
                background = ContextCompat.getDrawable(parent.context, outValue.resourceId)
            }
            return VH(tv)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val emoji = emojis[position]
            (holder.itemView as TextView).text = emoji
            holder.itemView.setOnClickListener { onEmojiClicked(emoji) }
        }
        override fun getItemCount() = emojis.size
        class VH(val view: View) : RecyclerView.ViewHolder(view)
    }

    override fun onResume() {
        super.onResume()
        // Estás viendo este chat: FCM no debe notificarte sus mensajes, y
        // quitamos de la bandeja cualquier notificación pendiente de este chat.
        if (chatId.isNotBlank()) {
            ChatPresence.currentChatId = chatId
            (context?.getSystemService(android.content.Context.NOTIFICATION_SERVICE)
                as? android.app.NotificationManager)?.cancel(chatId.hashCode())
        }
        val prefs = requireContext().getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
        val savedTheme = prefs.getString("theme_$chatId", "default") ?: "default"
        applyThemeBackground(savedTheme)
    }

    override fun onDestroyView() {
        if (ChatPresence.currentChatId == chatId) ChatPresence.currentChatId = null
        stopAudioPlayback()
        messagesListener?.remove()
        messagesListener = null
        tarjetaError = null
        peerStatusListener?.remove()
        peerStatusListener = null
        friendshipListener?.remove()
        friendshipListener = null
        sentRequestListener?.remove()
        sentRequestListener = null
        receivedRequestListener?.remove()
        receivedRequestListener = null
        peerConfigListener?.remove()
        peerConfigListener = null
        parentChatListener?.remove()
        parentChatListener = null
        super.onDestroyView()
        _binding = null
    }
}
