package com.cruceelmilagro.app.ui.chat

import com.cruceelmilagro.app.utils.miTelefono
import com.cruceelmilagro.app.utils.telefonoEnPedido

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.core.content.ContextCompat
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentChatBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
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

@AndroidEntryPoint
class ChatFragment : Fragment() {

    private var _binding: FragmentChatBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private lateinit var adapter: ChatAdapter
    private var chatMessages = mutableListOf<MessageModel>()
    private var messagesListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var clearedTimestamp: Long = 0L
    private val rawChatMessages = mutableListOf<MessageModel>()
    /** Auditoría 0030 (prompt 33): si la escucha de mensajes falla, no se deja el chat vacío sin decir por qué. */
    private var tarjetaError: com.cruceelmilagro.app.ui.components.TarjetaErrorCarga? = null

    private var chatId: String = ""
    private var peerUid: String = ""
    private var peerName: String = ""
    private var peerPhoto: String = ""
    private var isSeller: Boolean = false
    
    private var peerStatusListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var activeOrderListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var isStoreChat: Boolean = false
    private var parentChatListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var isSearchActive = false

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
    private var isRecordingPaused = false
    private var recordingElapsedMillis = 0L

    private var mediaPlayer: android.media.MediaPlayer? = null
    private var playbackProgressHandler: android.os.Handler? = null
    private var playbackRunnable: Runnable? = null
    private var audioPlayDialog: AlertDialog? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val comunidadTabPrefs = requireContext().getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE)
        comunidadTabPrefs.edit().putInt("last_comunidad_tab", 2).apply()

        val currentUid = auth.currentUser?.uid ?: return

        // Retrieve arguments
        peerUid = arguments?.getString("peerUid") ?: ""
        peerName = arguments?.getString("peerName") ?: "Vendedor"
        isSeller = arguments?.getBoolean("isSeller") ?: false

        if (peerUid.isBlank()) {
            android.widget.Toast.makeText(context, "Error: Usuario no especificado", android.widget.Toast.LENGTH_SHORT).show()
            requireActivity().onBackPressed()
            return
        }

        // Use the chatId passed from ChatListFragment if available (avoids UID-order mismatch)
        // Fall back to calculating it if opening a new chat directly from product detail
        val passedChatId = arguments?.getString("chatId") ?: ""
        chatId = if (passedChatId.isNotBlank()) {
            passedChatId
        } else {
            // Deterministic ID: sort UIDs so the same pair always gets the same chatId
            val isSocial = arguments?.getBoolean("isSocialChat", false) == true
            val suffix = when {
                isSocial -> "_social"
                isSeller || arguments?.getBoolean("isStoreChat", false) == true -> "_store"
                else -> ""
            }
            if (currentUid < peerUid) "${currentUid}_${peerUid}$suffix" else "${peerUid}_${currentUid}$suffix"
        }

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
                putBoolean("isSocial", false)
            }
            findNavController().navigate(R.id.chatDetailFragment, bundle)
        }

        // Spec 013: botones de llamada ocultos mientras las llamadas estén en pausa
        binding.btnVoiceCall.visibility = if (com.cruceelmilagro.app.BuildConfig.FEATURE_LLAMADAS) View.VISIBLE else View.GONE
        binding.btnVideoCall.visibility = if (com.cruceelmilagro.app.BuildConfig.FEATURE_LLAMADAS) View.VISIBLE else View.GONE
        binding.btnVoiceCall.setOnClickListener { startCallToPeer(isVideo = false) }
        binding.btnVideoCall.setOnClickListener { startCallToPeer(isVideo = true) }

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

        // Configure dynamic/real-time store chat behavior
        isStoreChat = (chatId.endsWith("_store") || arguments?.getBoolean("isStoreChat", false) == true) && !chatId.endsWith("_social")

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
                        // Palomitas: hasta cuándo el otro ha leído el chat.
                        val seenAtMap = chatSnapshot?.get("seenAt") as? Map<String, Any>
                        val peerSeen = seenAtMap?.get(peerUid)?.toString()?.toLongOrNull() ?: 0L
                        if (peerSeen > 0L && ::adapter.isInitialized) adapter.peerSeenAt = peerSeen
                    }

                    val dbIsStoreChat = chatSnapshot?.getBoolean("isStoreChat") ?: false
                    isStoreChat = (chatId.endsWith("_store") || arguments?.getBoolean("isStoreChat", false) == true || dbIsStoreChat) && !chatId.endsWith("_social")
                    
                    // Show/hide seller actions based on both isSeller AND verified store chat
                    if (isSeller && isStoreChat) {
                        binding.llSellerActions.visibility = View.VISIBLE
                    } else {
                        binding.llSellerActions.visibility = View.GONE
                    }
                    
                    // Active order listener only for store chats
                    if (isStoreChat) {
                        listenToActiveOrder()
                    } else {
                        binding.llActiveOrderHeader.visibility = View.GONE
                        binding.vActiveOrderDivider.visibility = View.GONE
                        activeOrderListener?.remove()
                        activeOrderListener = null
                    }
                }
            }

        binding.btnCrearPedido.setOnClickListener {
            val cartMessage = chatMessages.reversed().firstOrNull { msg ->
                msg.text.contains("Nuevo Pedido desde Cruce City App")
            }
            
            val parsed = cartMessage?.let { parseCartMessage(it.text) }
            if (parsed != null) {
                val (productName, total) = parsed
                AlertDialog.Builder(requireContext())
                    .setTitle("Aceptar Pedido del Chat")
                    .setMessage("Se encontró un pedido en el chat:\n\n• Producto: $productName\n• Total: S/ $total\n\n¿Deseas aceptar este pedido y registrarlo como PENDIENTE?")
                    .setPositiveButton("Aceptar Pedido") { dialog, _ ->
                        createAndSendOrderMessage(productName, total)
                        dialog.dismiss()
                    }
                    .setNegativeButton("Ingreso Manual") { dialog, _ ->
                        dialog.dismiss()
                        showCreateOrderDialog()
                    }
                    .setNeutralButton("Cancelar", null)
                    .show()
            } else {
                showCreateOrderDialog()
            }
        }

        binding.btnEnviarPromo.setOnClickListener {
            showUpdatePedidoDialog()
        }

        // If there is a preloaded text order (e.g. sent from shopping cart!), prefill or send immediately!
        val preloadedText = arguments?.getString("preloadedText") ?: ""
        if (preloadedText.isNotBlank()) {
            binding.etMessage.setText(preloadedText)
        }

        migrateLegacyChats()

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
                putBoolean("isSocial", false)
            }
            findNavController().navigate(R.id.chatDetailFragment, bundle)
        }
        binding.ivPeerAvatar.setOnClickListener(clickListener)
        binding.tvPeerName.setOnClickListener(clickListener)
        binding.tvPeerInitial.setOnClickListener(clickListener)

        // Fetch peer photo dynamically from Firestore users collection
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
            onOrderAction = { message, action ->
                handleOrderAction(message, action)
            },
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
            
            // If the last message is from the peer, mark it as seen!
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
        // Quitarlo de inmediato de la vista (respuesta instantánea).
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
                    android.util.Log.e("ChatFragment", "Error al escuchar los mensajes: ", error)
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

    private fun handleOrderAction(message: MessageModel, action: String) {
        if (message.messageId.isBlank() || message.orderId.isBlank()) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // 1. Update or delete order status in the message subcollection
                if (action == "completado") {
                    db.collection("chats").document(chatId)
                        .collection("messages").document(message.messageId)
                        .delete()
                        .await()
                } else {
                    db.collection("chats").document(chatId)
                        .collection("messages").document(message.messageId)
                        .update("orderStatus", action)
                        .await()
                }

                // 2. Update the actual order in /pedidos collection
                db.collection("pedidos").document(message.orderId)
                    .update(mapOf<String, Any>("estado" to action) + db.telefonoEnPedido(auth.currentUser?.uid ?: "", isSeller))
                    .await()

                // 3. Send an automatic system message indicating the change
                val currentUid = auth.currentUser?.uid ?: return@launch
                val senderNameDoc = db.collection("users").document(currentUid).get().await()
                val senderName = senderNameDoc.getString("nombre") ?: "Usuario"
                
                val statusText = when (action) {
                    "enviado" -> "marcado el pedido como ENVIADO 🚚"
                    "completado" -> "confirmado la entrega del pedido ✓ COMPLETADO"
                    "cancelado" -> "CANCELADO el pedido ✕"
                    else -> "actualizado el estado del pedido"
                }
                
                val systemText = "📢 $senderName ha $statusText"
                
                val timestamp = System.currentTimeMillis()
                val systemMessage = MessageModel(
                    senderId = "system",
                    text = systemText,
                    timestamp = timestamp
                )
                
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(systemMessage)

                // 4. Update last message metadata on parent chat entry
                val chatData = mapOf(
                    "lastMessage" to systemText,
                    "lastMessageTime" to timestamp,
                    "lastMessageSenderId" to currentUid,
                    "lastMessageSeen" to false
                )
                db.collection("chats").document(chatId).update(chatData)

                // 5. Send Firestore notification to peer
                val peerId = if (message.orderSellerUid == currentUid) message.orderBuyerUid else message.orderSellerUid
                if (peerId.isNotBlank()) {
                    sendOrderNotification(peerId, message.orderId, message.orderProductName, action)
                }

                Toast.makeText(context, "Pedido actualizado con éxito", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al actualizar pedido: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showCreateOrderDialog() {
        val context = requireContext()
        val builder = AlertDialog.Builder(context)
        builder.setTitle("Crear Nuevo Pedido")

        val layout = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
        }

        val etProduct = com.google.android.material.textfield.TextInputEditText(context).apply {
            hint = "Nombre del Producto/Servicio"
            setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
        }
        val layProduct = com.google.android.material.textfield.TextInputLayout(context).apply {
            addView(etProduct)
            boxStrokeColor = requireContext().cruceColor(R.color.cruce_primary)
            hintTextColor = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_text_secondary))
            setPadding(0, 0, 0, 20)
        }

        val etTotal = com.google.android.material.textfield.TextInputEditText(context).apply {
            hint = "Monto Total (S/)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
        }
        val layTotal = com.google.android.material.textfield.TextInputLayout(context).apply {
            addView(etTotal)
            boxStrokeColor = requireContext().cruceColor(R.color.cruce_primary)
            hintTextColor = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_text_secondary))
        }

        layout.addView(layProduct)
        layout.addView(layTotal)
        builder.setView(layout)

        builder.setPositiveButton("Crear y Enviar") { dialog, _ ->
            val productName = etProduct.text?.toString()?.trim() ?: ""
            val totalStr = etTotal.text?.toString()?.trim() ?: ""
            val total = totalStr.toDoubleOrNull() ?: 0.0

            if (productName.isBlank() || total <= 0.0) {
                Toast.makeText(context, "Por favor ingrese valores válidos", Toast.LENGTH_SHORT).show()
                return@setPositiveButton
            }

            createAndSendOrderMessage(productName, total)
            dialog.dismiss()
        }
        builder.setNegativeButton("Cancelar") { dialog, _ -> dialog.dismiss() }
        builder.show()
    }

    private fun createAndSendOrderMessage(productName: String, total: Double) {
        val currentUid = auth.currentUser?.uid ?: return
        val buyerUid = peerUid // Peer is the buyer

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Fetch details
                val sellerDoc = db.collection("users").document(currentUid).get().await()
                val buyerDoc = db.collection("users").document(buyerUid).get().await()

                val sellerName = sellerDoc.getString("nombreNegocio") 
                    ?: sellerDoc.getString("nombre") 
                    ?: "Vendedor"
                val buyerName = buyerDoc.getString("nombre") ?: "Cliente"
                // Spec 010: el vendedor no puede leer el teléfono del comprador; copia el suyo en el pedido
                val sellerPhone = db.miTelefono(currentUid)

                // 1. Create order in /pedidos
                val orderRef = db.collection("pedidos").document()
                val orderId = orderRef.id
                val fechaHoy = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())

                val orderData = mapOf(
                    "idPedido" to orderId,
                    "uidVendedor" to currentUid,
                    "uidComprador" to buyerUid,
                    "nombreVendedor" to sellerName,
                    "nombreComprador" to buyerName,
                    "telefonoVendedor" to sellerPhone,
                    "total" to total,
                    "estado" to "pendiente",
                    "fecha" to fechaHoy,
                    "timestamp" to System.currentTimeMillis(),
                    "items" to listOf(
                        mapOf(
                            "nombre" to productName,
                            "cantidad" to 1,
                            "precio" to total
                        )
                    )
                )

                orderRef.set(orderData).await()

                // Send notification to buyer
                sendOrderNotification(buyerUid, orderId, productName, "pendiente")

                // 2. Send "order" message in chat
                val timestamp = System.currentTimeMillis()
                val orderMessage = MessageModel(
                    senderId = currentUid,
                    text = "📦 He creado una nueva orden de pedido para ti.",
                    timestamp = timestamp,
                    type = "order",
                    orderId = orderId,
                    orderStatus = "pendiente",
                    orderProductName = productName,
                    orderTotal = total,
                    orderBuyerUid = buyerUid,
                    orderSellerUid = currentUid
                )

                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(orderMessage)

                // 3. Update last message metadata on parent chat entry
                val lastMsgText = "📦 Pedido: $productName (S/ $total)"
                val chatData = mapOf(
                    "chatId" to chatId,
                    "lastMessage" to lastMsgText,
                    "lastMessageTime" to timestamp,
                    "participants" to listOf(currentUid, buyerUid),
                    "buyerUid" to buyerUid,
                    "sellerUid" to currentUid,
                    "buyerName" to buyerName,
                    "sellerName" to sellerName,
                    "lastMessageSenderId" to currentUid,
                    "lastMessageSeen" to false
                )
                db.collection("chats").document(chatId).set(chatData, com.google.firebase.firestore.SetOptions.merge())

                Toast.makeText(context, "Pedido enviado al chat con éxito", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al crear pedido: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showSendPromoDialog() {
        val context = requireContext()
        val builder = AlertDialog.Builder(context)
        builder.setTitle("Enviar Promoción Especial")

        val layout = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
        }

        val etPromoText = com.google.android.material.textfield.TextInputEditText(context).apply {
            hint = "Escribe el mensaje de la promoción..."
            setTextColor(requireContext().cruceColor(R.color.cruce_text_primary))
            setText("🔥 ¡Promoción Especial de Hoy! Llévate un descuento especial en tu próxima compra.")
        }
        val layPromo = com.google.android.material.textfield.TextInputLayout(context).apply {
            addView(etPromoText)
            boxStrokeColor = requireContext().cruceColor(R.color.cruce_primary)
            hintTextColor = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.cruce_text_secondary))
        }

        layout.addView(layPromo)
        builder.setView(layout)

        builder.setPositiveButton("Enviar Oferta") { dialog, _ ->
            val promoText = etPromoText.text?.toString()?.trim() ?: ""
            if (promoText.isBlank()) {
                Toast.makeText(context, "Por favor ingrese un texto de promoción", Toast.LENGTH_SHORT).show()
                return@setPositiveButton
            }

            sendPromoMessage(promoText)
            dialog.dismiss()
        }
        builder.setNegativeButton("Cancelar") { dialog, _ -> dialog.dismiss() }
        builder.show()
    }

    private fun sendPromoMessage(promoText: String) {
        val currentUid = auth.currentUser?.uid ?: return
        val timestamp = System.currentTimeMillis()

        val fullText = "🏷️ *OFERTA EXCLUSIVA* 🏷️\n$promoText"
        val message = MessageModel(
            senderId = currentUid,
            text = fullText,
            timestamp = timestamp
        )

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(message)

                val chatData = mapOf(
                    "lastMessage" to fullText,
                    "lastMessageTime" to timestamp,
                    "lastMessageSenderId" to currentUid,
                    "lastMessageSeen" to false
                )
                db.collection("chats").document(chatId).update(chatData)

                Toast.makeText(context, "Promoción enviada", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al enviar promoción: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun sendMessage() {
        val text = binding.etMessage.text?.toString()?.trim() ?: ""
        if (text.isBlank()) return

        val currentUid = auth.currentUser?.uid ?: return
        val timestamp = System.currentTimeMillis()

        val message = MessageModel(
            senderId = currentUid,
            text = text,
            timestamp = timestamp
        )

        binding.etMessage.text?.clear()

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // 1. Save message inside subcollection
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(message)

                // 2. Fetch both participant profiles to ensure names are 100% synchronized!
                val buyerUid = if (isSeller) peerUid else currentUid
                val sellerUid = if (isSeller) currentUid else peerUid
                
                val currentDoc = db.collection("users").document(currentUid).get().await()
                val peerDoc = db.collection("users").document(peerUid).get().await()

                val currentName = currentDoc.getString("nombre") ?: "Usuario"
                val peerNameFetched = peerDoc.getString("nombre") ?: "Vendedor"

                val buyerName = if (buyerUid == currentUid) currentName else peerNameFetched
                val sellerName = if (sellerUid == currentUid) currentName else peerNameFetched

                // 3. Update parent chat entry with last message metadata
                val chatData = mapOf(
                    "chatId" to chatId,
                    "lastMessage" to text,
                    "lastMessageTime" to timestamp,
                    "participants" to listOf(currentUid, peerUid),
                    "buyerUid" to buyerUid,
                    "sellerUid" to sellerUid,
                    "buyerName" to buyerName,
                    "sellerName" to sellerName,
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

    private fun parseCartMessage(text: String): Pair<String, Double>? {
        if (!text.contains("Nuevo Pedido desde Cruce City App")) return null
        try {
            val totalRegex = Regex("Total a Pagar:\\s*S/\\s*([\\d.]+)", RegexOption.IGNORE_CASE)
            val totalMatch = totalRegex.find(text)
            val total = totalMatch?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

            val productLines = text.lines().filter { it.trim().startsWith("•") }
            val productName = if (productLines.isNotEmpty()) {
                productLines.joinToString(", ") { line ->
                    line.replace("•", "").trim()
                }
            } else {
                "Pedido desde Carrito"
            }

            if (productName.isNotBlank() && total > 0.0) {
                return Pair(productName, total)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return null
    }

    private fun showUpdatePedidoDialog() {
        val currentUid = auth.currentUser?.uid ?: return
        
        val lastOrderMsg = chatMessages.reversed().firstOrNull { it.type == "order" && it.orderId.isNotBlank() }
        if (lastOrderMsg != null) {
            showUpdateOrderStatusDialog(lastOrderMsg.orderId, lastOrderMsg.orderProductName, lastOrderMsg.messageId)
            return
        }
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val snapshot = db.collection("pedidos")
                    .whereEqualTo("uidVendedor", currentUid)
                    .whereEqualTo("uidComprador", peerUid)
                    .get()
                    .await()
                
                val activeOrders = snapshot.documents.filter { doc ->
                    val estado = doc.getString("estado") ?: ""
                    estado == "pendiente" || estado == "confirmado"
                }
                
                if (activeOrders.isNotEmpty()) {
                    val doc = activeOrders.first()
                    val orderId = doc.id
                    val productName = (doc.get("items") as? List<*>)?.firstOrNull()?.let {
                        (it as? Map<*, *>)?.get("nombre") as? String
                    } ?: "Pedido"
                    
                    val msgQuery = db.collection("chats").document(chatId)
                        .collection("messages")
                        .whereEqualTo("orderId", orderId)
                        .get()
                        .await()
                    
                    val messageId = msgQuery.documents.firstOrNull()?.id ?: ""
                    
                    showUpdateOrderStatusDialog(orderId, productName, messageId)
                } else {
                    Toast.makeText(context, "No se encontró ningún pedido activo en este chat", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Error al buscar pedidos: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showUpdateOrderStatusDialog(orderId: String, productName: String, messageId: String) {
        val options = arrayOf("Pendiente ⏳", "Confirmado ✓", "Completado 🎉", "Rechazado ✕")
        val states = arrayOf("pendiente", "confirmado", "completado", "rechazado")
        
        AlertDialog.Builder(requireContext())
            .setTitle("Actualizar Estado del Pedido")
            .setItems(options) { dialog, which ->
                val newStatus = states[which]
                updateOrderStatus(orderId, productName, messageId, newStatus)
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun updateOrderStatus(orderId: String, productName: String, messageId: String, newStatus: String) {
        val currentUid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("pedidos").document(orderId)
                    .update(mapOf<String, Any>("estado" to newStatus) + db.telefonoEnPedido(currentUid, isSeller))
                    .await()
                
                var targetMessageId = messageId
                if (targetMessageId.isBlank()) {
                    val msgQuery = db.collection("chats").document(chatId)
                        .collection("messages")
                        .whereEqualTo("orderId", orderId)
                        .get()
                        .await()
                    targetMessageId = msgQuery.documents.firstOrNull()?.id ?: ""
                }
                
                if (targetMessageId.isNotBlank()) {
                    if (newStatus == "completado") {
                        db.collection("chats").document(chatId)
                            .collection("messages").document(targetMessageId)
                            .delete()
                            .await()
                    } else {
                        db.collection("chats").document(chatId)
                            .collection("messages").document(targetMessageId)
                            .update("orderStatus", newStatus)
                            .await()
                    }
                }
                
                val senderNameDoc = db.collection("users").document(currentUid).get().await()
                val senderName = senderNameDoc.getString("nombre") ?: "Vendedor"
                
                val statusText = when (newStatus) {
                    "confirmado" -> "marcado el pedido como CONFIRMADO ✓"
                    "completado" -> "marcado el pedido como COMPLETADO 🎉"
                    "rechazado"  -> "RECHAZADO el pedido ✕"
                    else         -> "actualizado el pedido a PENDIENTE ⏳"
                }
                
                val systemText = "📢 $senderName ha $statusText"
                val timestamp = System.currentTimeMillis()
                val systemMessage = MessageModel(
                    senderId = "system",
                    text = systemText,
                    timestamp = timestamp
                )
                
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(systemMessage)
                
                val chatData = mapOf(
                    "lastMessage" to systemText,
                    "lastMessageTime" to timestamp,
                    "lastMessageSenderId" to currentUid,
                    "lastMessageSeen" to false
                )
                db.collection("chats").document(chatId).update(chatData)
                
                sendOrderNotification(peerUid, orderId, productName, newStatus)
                
                Toast.makeText(context, "Pedido actualizado con éxito", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al actualizar pedido: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun sendOrderNotification(peerUid: String, orderId: String, productName: String, status: String) {
        db.collection("chats").document(chatId).get()
            .addOnSuccessListener { doc ->
                if (doc != null && doc.exists()) {
                    val mutedMap = doc.get("muted") as? Map<String, Any>
                    val isPeerMuted = mutedMap?.get(peerUid) as? Boolean ?: false
                    if (isPeerMuted) {
                        return@addOnSuccessListener
                    }
                }
                val title = when (status) {
                    "confirmado" -> "Pedido Confirmado ✓"
                    "completado" -> "Pedido Completado 🎉"
                    "rechazado"  -> "Pedido Rechazado ✕"
                    "enviado"    -> "Pedido Enviado 🚚"
                    "cancelado"  -> "Pedido Cancelado ✕"
                    else         -> "Pedido Pendiente ⏳"
                }
                val description = when (status) {
                    "confirmado" -> "Tu pedido de '$productName' ha sido confirmado por el vendedor."
                    "completado" -> "¡Buenas noticias! Tu pedido de '$productName' ha sido completado y entregado."
                    "rechazado"  -> "Lo sentimos, tu pedido de '$productName' ha sido rechazado por el vendedor."
                    "enviado"    -> "Tu pedido de '$productName' ha sido enviado y va en camino."
                    "cancelado"  -> "Tu pedido de '$productName' ha sido cancelado."
                    else         -> "Tu pedido de '$productName' se encuentra en estado pendiente de atención."
                }
                
                val notificationData = mapOf(
                    "titulo" to title,
                    "descripcion" to description,
                    "timestamp" to System.currentTimeMillis(),
                    "tipo" to "tienda",
                    "pedidoId" to orderId,
                    "leida" to false
                )
                
                db.collection("users").document(peerUid)
                    .collection("notificaciones")
                    .add(notificationData)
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
                if (error != null) {
                    error.printStackTrace()
                    return@addSnapshotListener
                }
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

    private fun listenToActiveOrder() {
        if (!isStoreChat) {
            binding.llActiveOrderHeader.visibility = View.GONE
            binding.vActiveOrderDivider.visibility = View.GONE
            activeOrderListener?.remove()
            activeOrderListener = null
            return
        }
        val currentUid = auth.currentUser?.uid ?: return
        val sellerUid = if (isSeller) currentUid else peerUid
        val buyerUid = if (isSeller) peerUid else currentUid

        activeOrderListener?.remove()
        activeOrderListener = db.collection("pedidos")
            .whereEqualTo("uidVendedor", sellerUid)
            .whereEqualTo("uidComprador", buyerUid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null) {
                    error.printStackTrace()
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    val activeDoc = snapshot.documents.firstOrNull { doc ->
                        val estado = doc.getString("estado") ?: ""
                        estado == "pendiente" || estado == "confirmado" || estado == "enviado"
                    }

                    if (activeDoc != null) {
                        val orderId = activeDoc.id
                        val estado = activeDoc.getString("estado") ?: "pendiente"
                        val total = activeDoc.getDouble("total") ?: 0.0
                        
                        val items = activeDoc.get("items") as? List<*>
                        val productName = items?.firstOrNull()?.let {
                            (it as? Map<*, *>)?.get("nombre") as? String
                        } ?: "Pedido"

                        val formattedStatus = when (estado) {
                            "confirmado" -> "Confirmado"
                            "enviado" -> "Enviado 🚚"
                            else -> "Pendiente"
                        }
                        val detailText = "📦 $productName • S/ $total ($formattedStatus)"
                        
                        binding.tvActiveOrderDetails.text = detailText
                        binding.llActiveOrderHeader.visibility = View.VISIBLE
                        binding.vActiveOrderDivider.visibility = View.VISIBLE
                        
                        binding.btnCancelActiveOrder.setOnClickListener {
                            AlertDialog.Builder(requireContext())
                                .setTitle("Cancelar Pedido")
                                .setMessage("¿Estás seguro de que deseas CANCELAR este pedido?\n\n• Producto: $productName\n• Total: S/ $total")
                                .setPositiveButton("Sí, Cancelar") { dialog, _ ->
                                    cancelOrder(orderId, productName)
                                    dialog.dismiss()
                                }
                                .setNegativeButton("No", null)
                                .show()
                        }
                    } else {
                        binding.llActiveOrderHeader.visibility = View.GONE
                        binding.vActiveOrderDivider.visibility = View.GONE
                    }
                }
            }
    }

    private fun cancelOrder(orderId: String, productName: String) {
        val currentUid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("pedidos").document(orderId)
                    .update(mapOf<String, Any>("estado" to "cancelado") + db.telefonoEnPedido(currentUid, isSeller))
                    .await()
                
                val msgQuery = db.collection("chats").document(chatId)
                    .collection("messages")
                    .whereEqualTo("orderId", orderId)
                    .get()
                    .await()
                
                val messageId = msgQuery.documents.firstOrNull()?.id ?: ""
                if (messageId.isNotBlank()) {
                    db.collection("chats").document(chatId)
                        .collection("messages").document(messageId)
                        .update("orderStatus", "cancelado")
                        .await()
                }

                val senderNameDoc = db.collection("users").document(currentUid).get().await()
                val senderName = senderNameDoc.getString("nombre") ?: "Usuario"
                val systemText = "📢 $senderName ha CANCELADO el pedido ✕"
                val timestamp = System.currentTimeMillis()
                val systemMessage = MessageModel(
                    senderId = "system",
                    text = systemText,
                    timestamp = timestamp
                )

                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(systemMessage)

                val chatData = mapOf(
                    "lastMessage" to systemText,
                    "lastMessageTime" to timestamp
                )
                db.collection("chats").document(chatId).update(chatData)

                sendOrderNotification(peerUid, orderId, productName, "cancelado")

                Toast.makeText(context, "Pedido cancelado con éxito", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al cancelar el pedido: ${e.message}", Toast.LENGTH_SHORT).show()
            }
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
                // Marca el momento en que leí el chat (para las palomitas del otro).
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

    private fun migrateLegacyChats() {
        val currentUid = auth.currentUser?.uid ?: return
        db.collection("chats")
            .whereArrayContains("participants", currentUid)
            .get()
            .addOnSuccessListener { snapshot ->
                if (_binding == null) return@addOnSuccessListener
                for (doc in snapshot.documents) {
                    val chatId = doc.id
                    val isStoreChat = doc.getBoolean("isStoreChat") ?: false
                    if (!chatId.endsWith("_store") && !isStoreChat) {
                        // Check if it has any order messages in subcollection
                        db.collection("chats").document(chatId)
                            .collection("messages")
                            .whereEqualTo("type", "order")
                            .limit(1)
                            .get()
                            .addOnSuccessListener { msgSnapshot ->
                                if (_binding == null) return@addOnSuccessListener
                                if (!msgSnapshot.isEmpty) {
                                    // Mark as store chat in Firestore!
                                    db.collection("chats").document(chatId)
                                        .update("isStoreChat", true)
                                }
                            }
                    }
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
        if (_binding == null) return
        binding.vRecordDot.alpha = 1f
        binding.vRecordDot.animate()
            .alpha(0.2f).setDuration(600)
            .withEndAction {
                if (_binding == null || isRecordingPaused) return@withEndAction
                binding.vRecordDot.animate().alpha(1f).setDuration(600)
                    .withEndAction {
                        if (_binding != null && !isRecordingPaused) startRecordDotBlink()
                    }.start()
            }.start()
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
                startRecordDotBlink()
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
            // Sin caption "[Foto]"/"[Video]": la burbuja ya muestra el medio.
            text = "",
            timestamp = timestamp,
            type = type,
            fileData = base64Data,
            fileName = fileName,
            fileDuration = duration
        )
        
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                db.collection("chats").document(chatId)
                    .collection("messages")
                    .add(message)
                    
                val buyerUid = if (isSeller) peerUid else currentUid
                val sellerUid = if (isSeller) currentUid else peerUid
                
                val currentDoc = db.collection("users").document(currentUid).get().await()
                val peerDoc = db.collection("users").document(peerUid).get().await()
                
                val currentName = currentDoc.getString("nombre") ?: "Usuario"
                val peerNameFetched = peerDoc.getString("nombre") ?: "Vendedor"
                
                val buyerName = if (buyerUid == currentUid) currentName else peerNameFetched
                val sellerName = if (sellerUid == currentUid) currentName else peerNameFetched
                
                val lastMsgText = if (type == "image") "📷 Foto" else if (type == "video") "🎥 Video" else if (type == "audio") "🎙️ Nota de voz" else "📄 $fileName"
                
                val chatData = mapOf(
                    "chatId" to chatId,
                    "lastMessage" to lastMsgText,
                    "lastMessageTime" to timestamp,
                    "participants" to listOf(currentUid, peerUid),
                    "buyerUid" to buyerUid,
                    "sellerUid" to sellerUid,
                    "buyerName" to buyerName,
                    "sellerName" to sellerName,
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
        // Estás viendo este chat: FCM no debe notificarte sus mensajes.
        ChatPresence.currentChatId = chatId
        // Quitar de la bandeja cualquier notificación de este chat.
        if (chatId.isNotBlank()) {
            (context?.getSystemService(android.content.Context.NOTIFICATION_SERVICE)
                as? android.app.NotificationManager)?.cancel(chatId.hashCode())
        }
        val prefs = requireContext().getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
        val savedTheme = prefs.getString("theme_$chatId", "default") ?: "default"
        applyThemeBackground(savedTheme)
    }

    override fun onPause() {
        super.onPause()
        if (ChatPresence.currentChatId == chatId) ChatPresence.currentChatId = null
    }

    override fun onDestroyView() {
        if (ChatPresence.currentChatId == chatId) ChatPresence.currentChatId = null
        stopAudioPlayback()
        messagesListener?.remove()
        messagesListener = null
        tarjetaError = null
        peerStatusListener?.remove()
        peerStatusListener = null
        activeOrderListener?.remove()
        activeOrderListener = null
        parentChatListener?.remove()
        parentChatListener = null
        super.onDestroyView()
        _binding = null
    }
}
