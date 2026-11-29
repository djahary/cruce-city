package com.cruceelmilagro.app.ui.chat

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentChatDetailBinding
import com.cruceelmilagro.app.databinding.ItemSharedMediaBinding
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class ChatDetailFragment : Fragment() {

    private var _binding: FragmentChatDetailBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private var chatId: String = ""
    private var peerUid: String = ""
    private var peerName: String = ""
    private var isSocial: Boolean = false
    private var peerFotoPerfil: String = ""

    private var peerListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var chatListener: com.google.firebase.firestore.ListenerRegistration? = null
    private val mediaList = mutableListOf<MessageModel>()
    private lateinit var mediaAdapter: SharedMediaAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChatDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        chatId = arguments?.getString("chatId") ?: ""
        peerUid = arguments?.getString("peerUid") ?: ""
        peerName = arguments?.getString("peerName") ?: "Vecino"
        isSocial = arguments?.getBoolean("isSocial", false) ?: false

        if (chatId.isBlank() || peerUid.isBlank()) {
            Toast.makeText(context, "Error al cargar información del chat", Toast.LENGTH_SHORT).show()
            findNavController().popBackStack()
            return
        }

        setupUI()
        observePeerUser()
        observeChatMutedStatus()
        loadSharedMedia()
    }

    private fun setupUI() {
        binding.btnBack.setOnClickListener {
            findNavController().popBackStack()
        }

        binding.tvPeerName.text = peerName
        binding.tvPeerInitial.text = peerName.firstOrNull()?.toString()?.uppercase(Locale.getDefault()) ?: "V"

        // Spec 013: acciones de llamada y video ocultas mientras las llamadas estén en pausa
        val llamadasActivas = com.cruceelmilagro.app.BuildConfig.FEATURE_LLAMADAS
        binding.btnActionCall.visibility = if (llamadasActivas) View.VISIBLE else View.GONE
        binding.btnActionVideo.visibility = if (llamadasActivas) View.VISIBLE else View.GONE

        // Action: Call
        binding.btnActionCall.setOnClickListener {
            try {
                checkAndStartCall(isVideo = false)
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error al iniciar llamada: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        // Action: Video Call
        binding.btnActionVideo.setOnClickListener {
            try {
                checkAndStartCall(isVideo = true)
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error al iniciar videollamada: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        // Action: Add / Contact
        setupFriendshipButton()

        // Action: Search
        binding.btnActionSearch.setOnClickListener {
            // Pass trigger_search=true back to previous stack entry
            findNavController().previousBackStackEntry?.savedStateHandle?.set("trigger_search", true)
            findNavController().popBackStack()
        }

        // Setting: Mute Notifications
        val prefs = requireContext().getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
        val isMutedLocal = prefs.getBoolean("muted_$chatId", false)
        binding.switchMute.isChecked = isMutedLocal

        binding.switchMute.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("muted_$chatId", isChecked).apply()
            val currentUid = auth.currentUser?.uid ?: return@setOnCheckedChangeListener
            db.collection("chats").document(chatId)
                .update("muted.$currentUid", isChecked)
                .addOnSuccessListener {
                    val msg = if (isChecked) "Chat silenciado" else "Notificaciones activadas"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
        }

        // Setting: Change Theme/Wallpaper
        binding.btnChangeTheme.setOnClickListener {
            showThemeSelectorDialog()
        }

        // Setting: Clear Chat
        binding.btnClearChat.setOnClickListener {
            showClearChatConfirmation()
        }

        // Setting: Report User
        binding.btnReportUser.setOnClickListener {
            showReportUserDialog()
        }

        // Navigation to all shared files
        binding.rlMediaTitleContainer.setOnClickListener {
            val bundle = Bundle().apply {
                putString("chatId", chatId)
            }
            findNavController().navigate(R.id.allFilesFragment, bundle)
        }

        // Setup Media RecyclerView
        mediaAdapter = SharedMediaAdapter(mediaList) { message ->
            handleMediaClick(message)
        }
        binding.rvSharedMedia.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
        binding.rvSharedMedia.adapter = mediaAdapter
    }

    private fun showDeleteFriendDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("Eliminar amigo")
            .setMessage("¿Deseas eliminar a $peerName de tu lista de amigos?")
            .setPositiveButton("Eliminar") { dialog, _ ->
                dialog.dismiss()
                deleteFriend()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun deleteFriend() {
        val currentUid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val batch = db.batch()
                val myFriendRef = db.collection("users").document(currentUid).collection("amigos").document(peerUid)
                val peerFriendRef = db.collection("users").document(peerUid).collection("amigos").document(currentUid)
                batch.delete(myFriendRef)
                batch.delete(peerFriendRef)
                batch.commit().await()
                
                Toast.makeText(context, "Amigo eliminado", Toast.LENGTH_SHORT).show()
                setupFriendshipButton()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al eliminar amigo: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupFriendshipButton() {
        val currentUid = auth.currentUser?.uid ?: return
        
        // Change label to "Vecino" or handle request state
        if (isSocial) {
            db.collection("users").document(currentUid).collection("amigos").document(peerUid).get()
                .addOnSuccessListener { doc ->
                    if (isAdded && _binding != null) {
                        if (doc.exists()) {
                            binding.ivActionAddIcon.setImageResource(R.drawable.ic_check_circle)
                            binding.tvActionAddLabel.text = "Amigo"
                            binding.btnActionAdd.setOnClickListener {
                                showDeleteFriendDialog()
                            }
                        } else {
                            binding.ivActionAddIcon.setImageResource(R.drawable.ic_add)
                            binding.tvActionAddLabel.text = "Añadir"
                            binding.btnActionAdd.setOnClickListener {
                                sendFriendRequest()
                            }
                        }
                    }
                }
        } else {
            binding.tvActionAddLabel.text = "Mensaje"
            binding.ivActionAddIcon.setImageResource(R.drawable.ic_forum)
            binding.btnActionAdd.setOnClickListener {
                findNavController().popBackStack()
            }
        }
    }

    private fun sendFriendRequest() {
        val currentUid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Check if already friends
                val friendDoc = db.collection("users").document(currentUid).collection("amigos").document(peerUid).get().await()
                if (friendDoc.exists()) {
                    Toast.makeText(context, "Ya eres amigo de este vecino", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                // Check pending request
                val pendingDoc = db.collection("users").document(peerUid).collection("solicitudes").document(currentUid).get().await()
                if (pendingDoc.exists()) {
                    Toast.makeText(context, "Solicitud de amistad ya enviada", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                // Send request
                val senderNameDoc = db.collection("users").document(currentUid).get().await()
                val senderName = senderNameDoc.getString("nombre") ?: "Vecino"

                val requestData = mapOf(
                    "senderUid" to currentUid,
                    "senderName" to senderName,
                    "timestamp" to System.currentTimeMillis()
                )

                db.collection("users").document(peerUid)
                    .collection("solicitudes").document(currentUid)
                    .set(requestData)
                    .await()

                Toast.makeText(context, "Solicitud de amistad enviada con éxito", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al enviar solicitud: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observePeerUser() {
        if (peerUid.isBlank()) return

        peerListener = db.collection("users").document(peerUid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null) {
                    error.printStackTrace()
                    return@addSnapshotListener
                }

                if (snapshot != null && snapshot.exists()) {
                    val name = snapshot.getString("nombre") ?: peerName
                    binding.tvPeerName.text = name

                    // Set label text for title and report
                    binding.tvReportTitle.text = "Reportar a $name"

                    // Online/Offline status
                    val online = snapshot.getBoolean("online") ?: false
                    val lastActive = snapshot.getLong("lastActive") ?: 0L
                    if (online) {
                        binding.tvPeerStatus.text = "● En línea"
                        binding.tvPeerStatus.setTextColor(requireContext().cruceColor(R.color.cruce_success))
                    } else {
                        binding.tvPeerStatus.setTextColor(requireContext().cruceColor(R.color.cruce_text_secondary))
                        if (lastActive > 0) {
                            val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                            binding.tvPeerStatus.text = "Desconectado desde ${sdf.format(Date(lastActive))}"
                        } else {
                            binding.tvPeerStatus.text = "Desconectado"
                        }
                    }

                    // Avatar
                    // Spec 022: miniatura con caché por versión; al tocarla se abre la foto grande (`perfil`)
                    val fotoVersion = snapshot.getString("fotoVersion")
                    peerFotoPerfil = ""   // ui/call (intacta) ya no recibe la foto: se muestra sin ella
                    val letra = name.firstOrNull()?.toString()?.uppercase(Locale.getDefault()) ?: "V"
                    binding.tvPeerInitial.text = letra
                    com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(binding.ivPeerAvatar, binding.tvPeerInitial, peerUid, fotoVersion, name)
                    val grande = com.cruceelmilagro.app.data.imagenes.Imagenes.perfil(peerUid, fotoVersion)
                    if (grande != null) binding.ivPeerAvatar.setOnClickListener { showFullscreenRemota(grande) } else binding.ivPeerAvatar.setOnClickListener(null)
                }
            }
    }

    private fun observeChatMutedStatus() {
        val currentUid = auth.currentUser?.uid ?: return
        chatListener = db.collection("chats").document(chatId)
            .addSnapshotListener { snapshot, _ ->
                if (_binding == null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists()) {
                    val mutedMap = snapshot.get("muted") as? Map<String, Any>
                    val isMuted = mutedMap?.get(currentUid) as? Boolean ?: false
                    
                    // Sync switch state if it differs
                    if (binding.switchMute.isChecked != isMuted) {
                        binding.switchMute.isChecked = isMuted
                        val prefs = requireContext().getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
                        prefs.edit().putBoolean("muted_$chatId", isMuted).apply()
                    }
                }
            }
    }

    private fun loadSharedMedia() {
        val currentUid = auth.currentUser?.uid ?: return
        db.collection("chats").document(chatId).get().addOnSuccessListener { chatDoc ->
            if (_binding == null) return@addOnSuccessListener
            val clearedAtMap = chatDoc.get("clearedAt") as? Map<String, Any>
            val clearedTimestamp = clearedAtMap?.get(currentUid)?.toString()?.toLongOrNull() ?: 0L

            db.collection("chats").document(chatId)
                .collection("messages")
                .get()
                .addOnSuccessListener { snapshot ->
                    if (_binding == null) return@addOnSuccessListener
                    try {
                        val files = snapshot.documents.mapNotNull { doc ->
                            doc.toObject(MessageModel::class.java)?.copy(messageId = doc.id)
                        }.filter { msg ->
                            msg.type in listOf("image", "video", "document", "audio") && msg.timestamp > clearedTimestamp
                        }.sortedByDescending { it.timestamp }

                        mediaList.clear()
                        mediaList.addAll(files)
                        mediaAdapter.notifyDataSetChanged()

                        binding.tvMediaCount.text = files.size.toString()
                        if (files.isEmpty()) {
                            binding.tvNoMedia.visibility = View.VISIBLE
                            binding.rvSharedMedia.visibility = View.GONE
                        } else {
                            binding.tvNoMedia.visibility = View.GONE
                            binding.rvSharedMedia.visibility = View.VISIBLE
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                .addOnFailureListener { e ->
                    if (_binding == null) return@addOnFailureListener
                    binding.tvNoMedia.visibility = View.VISIBLE
                    binding.rvSharedMedia.visibility = View.GONE
                }
        }
    }

    private var customWallpaperBase64: String? = null
    private var tempDialogWallpaperImageView: ImageView? = null
    private var tempDialogWallpaperCard: View? = null

    private val pickWallpaperLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val context = requireContext()
                    val base64 = ImageHelper.uriToBase64(context, uri)
                    if (base64 != null) {
                        customWallpaperBase64 = base64
                        tempDialogWallpaperImageView?.let { iv ->
                            ImageHelper.loadImage(iv, base64)
                        }
                        tempDialogWallpaperCard?.visibility = View.VISIBLE
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun showThemeSelectorDialog() {
        val context = requireContext()
        val dialog = android.app.Dialog(context, android.R.style.Theme_DeviceDefault_Dialog)
        dialog.setContentView(R.layout.dialog_theme_selector)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(requireContext().cruceColor(R.color.cruce_surface)))

        val rgThemes = dialog.findViewById<android.widget.RadioGroup>(R.id.rgThemes)
        val rbDefault = dialog.findViewById<android.widget.RadioButton>(R.id.rbDefault)
        val rbSunset = dialog.findViewById<android.widget.RadioButton>(R.id.rbSunset)
        val rbForest = dialog.findViewById<android.widget.RadioButton>(R.id.rbForest)
        val rbMidnight = dialog.findViewById<android.widget.RadioButton>(R.id.rbMidnight)
        val rbCustom = dialog.findViewById<android.widget.RadioButton>(R.id.rbCustom)
        
        val llCustomWallpaperOptions = dialog.findViewById<View>(R.id.llCustomWallpaperOptions)
        val btnSelectWallpaper = dialog.findViewById<View>(R.id.btnSelectWallpaper)
        val cvWallpaperPreview = dialog.findViewById<View>(R.id.cvWallpaperPreview)
        val ivWallpaperPreview = dialog.findViewById<ImageView>(R.id.ivWallpaperPreview)
        
        val tvBlurLabel = dialog.findViewById<android.widget.TextView>(R.id.tvBlurLabel)
        val sbBlur = dialog.findViewById<android.widget.SeekBar>(R.id.sbBlur)
        val tvDimLabel = dialog.findViewById<android.widget.TextView>(R.id.tvDimLabel)
        val sbDim = dialog.findViewById<android.widget.SeekBar>(R.id.sbDim)
        
        val btnCancel = dialog.findViewById<View>(R.id.btnCancel)
        val btnApply = dialog.findViewById<View>(R.id.btnApply)

        val prefs = context.getSharedPreferences("chat_prefs", android.content.Context.MODE_PRIVATE)
        val currentTheme = prefs.getString("theme_$chatId", "default") ?: "default"

        when (currentTheme) {
            "default" -> rbDefault.isChecked = true
            "sunset" -> rbSunset.isChecked = true
            "forest" -> rbForest.isChecked = true
            "midnight" -> rbMidnight.isChecked = true
            "custom" -> rbCustom.isChecked = true
        }

        llCustomWallpaperOptions.visibility = if (currentTheme == "custom") View.VISIBLE else View.GONE

        customWallpaperBase64 = prefs.getString("custom_wallpaper_$chatId", null)
        val savedBlur = prefs.getInt("theme_${chatId}_blur", 0)
        val savedDim = prefs.getInt("theme_${chatId}_dim", 20)

        sbBlur.progress = savedBlur
        tvBlurLabel.text = "Difuminar imagen (Blur): $savedBlur"
        sbDim.progress = savedDim
        tvDimLabel.text = "Disminuir brillo (Opacidad): $savedDim%"

        if (customWallpaperBase64 != null) {
            ImageHelper.loadImage(ivWallpaperPreview, customWallpaperBase64)
            cvWallpaperPreview.visibility = View.VISIBLE
        }

        rgThemes.setOnCheckedChangeListener { _, checkedId ->
            llCustomWallpaperOptions.visibility = if (checkedId == R.id.rbCustom) View.VISIBLE else View.GONE
        }

        btnSelectWallpaper.setOnClickListener {
            tempDialogWallpaperImageView = ivWallpaperPreview
            tempDialogWallpaperCard = cvWallpaperPreview
            pickWallpaperLauncher.launch("image/*")
        }

        sbBlur.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                tvBlurLabel.text = "Difuminar imagen (Blur): $progress"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })

        sbDim.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                tvDimLabel.text = "Disminuir brillo (Opacidad): $progress%"
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnApply.setOnClickListener {
            val selectedTheme = when (rgThemes.checkedRadioButtonId) {
                R.id.rbDefault -> "default"
                R.id.rbSunset -> "sunset"
                R.id.rbForest -> "forest"
                R.id.rbMidnight -> "midnight"
                R.id.rbCustom -> "custom"
                else -> "default"
            }

            val editor = prefs.edit()
            editor.putString("theme_$chatId", selectedTheme)
            if (selectedTheme == "custom") {
                editor.putString("custom_wallpaper_$chatId", customWallpaperBase64)
                editor.putInt("theme_${chatId}_blur", sbBlur.progress)
                editor.putInt("theme_${chatId}_dim", sbDim.progress)
            }
            editor.apply()
            
            Toast.makeText(context, "Configuración de tema guardada", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }

        dialog.show()
    }

    // ─────────────── LLAMADAS ───────────────
    // La llamada vive en CallSessionManager + CallService (no en este
    // Fragment), por eso sigue activa al navegar o minimizar la app.

    private fun checkAndStartCall(isVideo: Boolean) {
        val permissions = mutableListOf(android.Manifest.permission.RECORD_AUDIO)
        if (isVideo) {
            permissions.add(android.Manifest.permission.CAMERA)
        }

        val missingPermissions = permissions.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestPermissions(missingPermissions.toTypedArray(), 101)
        } else {
            startCall(isVideo)
        }
    }

    private fun startCall(isVideo: Boolean) {
        if (com.cruceelmilagro.app.ui.call.CallSessionManager.isBusy) {
            Toast.makeText(context, "Ya tienes una llamada en curso", Toast.LENGTH_SHORT).show()
            return
        }
        val appContext = requireContext().applicationContext

        // No interrumpir a un vecino que ya está en otra llamada
        db.collection("users").document(peerUid).get()
            .addOnSuccessListener { doc ->
                if (doc != null && doc.getBoolean("enLlamada") == true) {
                    Toast.makeText(context, "$peerName está en otra llamada", Toast.LENGTH_SHORT).show()
                } else {
                    com.cruceelmilagro.app.ui.call.CallSessionManager.startOutgoingCall(
                        appContext, chatId, peerUid, peerName, peerFotoPerfil, isVideo
                    )
                }
            }
            .addOnFailureListener {
                // Sin conexión para verificar: intentar la llamada igualmente
                com.cruceelmilagro.app.ui.call.CallSessionManager.startOutgoingCall(
                    appContext, chatId, peerUid, peerName, peerFotoPerfil, isVideo
                )
            }
    }

    private fun showClearChatConfirmation() {
        AlertDialog.Builder(requireContext())
            .setTitle("¿Vaciar este chat?")
            .setMessage("Se vaciará el historial de este chat solo para ti. El otro participante aún podrá ver los mensajes. ¿Deseas continuar?")
            .setPositiveButton("Vaciar") { dialog, _ ->
                dialog.dismiss()
                clearChatMessages()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun clearChatMessages() {
        val loadingDialog = AlertDialog.Builder(requireContext())
            .setMessage("Vaciando chat...")
            .setCancelable(false)
            .create()
        loadingDialog.show()

        val currentUid = auth.currentUser?.uid
        if (currentUid == null) {
            loadingDialog.dismiss()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val timestamp = System.currentTimeMillis()
                
                // Update chat metadata with clearedAt timestamp
                db.collection("chats").document(chatId)
                    .update("clearedAt.$currentUid", timestamp)
                    .await()

                loadingDialog.dismiss()
                Toast.makeText(context, "Conversación vaciada con éxito", Toast.LENGTH_SHORT).show()
                findNavController().popBackStack()
            } catch (e: Exception) {
                loadingDialog.dismiss()
                Toast.makeText(context, "Error al vaciar chat: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showReportUserDialog() {
        val options = arrayOf("SPAM / Publicidad molesta", "Acoso o amenazas", "Contenido inapropiado", "Fraude o estafa", "Otro motivo")
        AlertDialog.Builder(requireContext())
            .setTitle("Reportar Vecino")
            .setItems(options) { dialog, which ->
                dialog.dismiss()
                submitReport(options[which])
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun submitReport(reason: String) {
        val currentUid = auth.currentUser?.uid ?: return
        val reportData = mapOf(
            "reportedBy" to currentUid,
            "reportedUser" to peerUid,
            "chatId" to chatId,
            "reason" to reason,
            "timestamp" to System.currentTimeMillis()
        )

        db.collection("reportes")
            .add(reportData)
            .addOnSuccessListener {
                Toast.makeText(context, "Reporte enviado. Revisaremos este caso.", Toast.LENGTH_LONG).show()
            }
            .addOnFailureListener { e ->
                Toast.makeText(context, "Error al enviar reporte: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun handleMediaClick(msg: MessageModel) {
        when (msg.type) {
            "image" -> showFullscreenImage(msg.fileData)
            "video" -> playVideoMsg(msg)
            "audio" -> playAudioMsg(msg)
            "document" -> openDocumentMsg(msg)
        }
    }

    /** Foto grande del vecino (`users/{uid}/imagenes/perfil`), con la misma caché por versión. */
    private fun showFullscreenRemota(imagen: com.cruceelmilagro.app.data.imagenes.ImagenRemota) {
        try {
            val dialog = android.app.Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(R.layout.dialog_fullscreen_image)
            val iv = dialog.findViewById<android.widget.ImageView>(R.id.ivFullscreen)
            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(iv, imagen)
            dialog.findViewById<android.widget.ImageButton>(R.id.btnClose).setOnClickListener { dialog.dismiss() }
            iv.setOnClickListener { dialog.dismiss() }
            dialog.show()
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo abrir la foto", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showFullscreenImage(imageData: String) {
        try {
            val context = requireContext()
            val dialog = android.app.Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(R.layout.dialog_fullscreen_image)
            
            val ivFullscreen = dialog.findViewById<android.widget.ImageView>(R.id.ivFullscreen)
            val btnClose = dialog.findViewById<android.widget.ImageButton>(R.id.btnClose)
            
            com.cruceelmilagro.app.utils.ImageHelper.loadImage(ivFullscreen, imageData)
            
            btnClose.setOnClickListener { dialog.dismiss() }
            ivFullscreen.setOnClickListener { dialog.dismiss() }
            
            dialog.show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al crear diálogo: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun playVideoMsg(msg: MessageModel) {
        try {
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val tempFile = File.createTempFile("video_play_", ".mp4", requireContext().cacheDir)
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

    private var mediaPlayer: android.media.MediaPlayer? = null
    private var playbackProgressHandler: android.os.Handler? = null
    private var playbackRunnable: Runnable? = null
    private var audioPlayDialog: AlertDialog? = null

    private fun playAudioMsg(msg: MessageModel) {
        try {
            stopAudioPlayback()
            
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val tempFile = File.createTempFile("audio_play_", ".mp4", requireContext().cacheDir)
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
            val tempFile = File.createTempFile("doc_", ".$extension", requireContext().cacheDir)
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

    override fun onDestroyView() {
        super.onDestroyView()
        peerListener?.remove()
        chatListener?.remove()
        stopAudioPlayback()
        _binding = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            val allGranted = grantResults.all { it == android.content.pm.PackageManager.PERMISSION_GRANTED }
            if (allGranted) {
                Toast.makeText(context, "Permisos concedidos, ya puedes iniciar la llamada", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Permisos denegados. No se puede iniciar la llamada.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ─────────────── CAROUSEL ADAPTER ───────────────
    private class SharedMediaAdapter(
        private val list: List<MessageModel>,
        private val onItemClick: (MessageModel) -> Unit
    ) : RecyclerView.Adapter<SharedMediaAdapter.MediaVH>() {

        class MediaVH(val b: ItemSharedMediaBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MediaVH {
            val inflater = LayoutInflater.from(parent.context)
            return MediaVH(ItemSharedMediaBinding.inflate(inflater, parent, false))
        }

        override fun onBindViewHolder(holder: MediaVH, position: Int) {
            val item = list[position]
            val b = holder.b

            // Reset visibilities
            b.ivMediaThumb.visibility = View.GONE
            b.llIconContainer.visibility = View.GONE
            b.ivVideoPlayOverlay.visibility = View.GONE

            when (item.type) {
                "image" -> {
                    b.ivMediaThumb.visibility = View.VISIBLE
                    ImageHelper.loadImage(b.ivMediaThumb, item.fileData)
                }
                "video" -> {
                    b.llIconContainer.visibility = View.VISIBLE
                    b.ivVideoPlayOverlay.visibility = View.VISIBLE
                    b.ivMediaIcon.setImageResource(R.drawable.ic_camera)
                    b.tvMediaExtension.text = "VIDEO"
                }
                "audio" -> {
                    b.llIconContainer.visibility = View.VISIBLE
                    b.ivMediaIcon.setImageResource(R.drawable.ic_mic)
                    b.tvMediaExtension.text = "AUDIO"
                }
                "document" -> {
                    b.llIconContainer.visibility = View.VISIBLE
                    b.ivMediaIcon.setImageResource(R.drawable.ic_doc)
                    val ext = if (item.fileName.contains(".")) item.fileName.substringAfterLast(".").uppercase() else "DOC"
                    b.tvMediaExtension.text = ext
                }
            }

            b.root.setOnClickListener {
                onItemClick(item)
            }
        }

        override fun getItemCount() = list.size
    }
}
