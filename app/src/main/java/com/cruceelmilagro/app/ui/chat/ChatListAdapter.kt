package com.cruceelmilagro.app.ui.chat

import com.cruceelmilagro.app.utils.cruceColor

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.ItemChatBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class ChatModel(
    val chatId: String = "",
    val lastMessage: String = "",
    val lastMessageTime: Long = 0L,
    val participants: List<String> = emptyList(),
    val buyerName: String = "",
    val sellerName: String = "",
    val buyerUid: String = "",
    val sellerUid: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageSeen: Boolean = true,
    val isStoreChat: Boolean = false
)

class ChatListAdapter(
    private var chats: List<ChatModel>,
    private val currentUserId: String,
    private val onChatClick: (ChatModel) -> Unit,
    private val onAvatarClick: (String) -> Unit
) : RecyclerView.Adapter<ChatListAdapter.ViewHolder>() {

    private val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
    private val profileCache = mutableMapOf<String, Pair<String, String>>() // peerUid -> Pair(nombre, fotoPerfilBase64)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemChatBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val chat = chats[position]
        holder.bind(chat)
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        holder.cleanup()
    }

    override fun getItemCount(): Int = chats.size

    fun updateData(newChats: List<ChatModel>) {
        chats = newChats
        notifyDataSetChanged()
    }

    inner class ViewHolder(private val binding: ItemChatBinding) : RecyclerView.ViewHolder(binding.root) {
        private var peerStatusListener: com.google.firebase.firestore.ListenerRegistration? = null

        fun cleanup() {
            peerStatusListener?.remove()
            peerStatusListener = null
        }

        fun bind(chat: ChatModel) {
            val peerUid = if (chat.buyerUid == currentUserId) chat.sellerUid else chat.buyerUid
            
            // Set default / fallback values first
            val initialPeerName = if (chat.buyerUid == currentUserId) chat.sellerName else chat.buyerName
            binding.tvChatName.text = if (initialPeerName.isBlank()) "Usuario de Cruce City" else initialPeerName
            binding.tvChatInitial.text = initialPeerName.firstOrNull()?.toString()?.uppercase(Locale.getDefault()) ?: "C"
            binding.tvChatInitial.visibility = android.view.View.VISIBLE
            binding.ivChatAvatar.visibility = android.view.View.GONE
            
            binding.tvLastMessage.text = chat.lastMessage
            binding.tvChatTime.text = formatTimestamp(chat.lastMessageTime)

            // Escuchar el estado en línea en tiempo real
            peerStatusListener?.remove()
            peerStatusListener = null
            if (peerUid.isNotBlank()) {
                peerStatusListener = db.collection("users").document(peerUid)
                    .addSnapshotListener { userDoc, _ ->
                        if (userDoc != null && userDoc.exists()) {
                            val isOnline = userDoc.getBoolean("online") ?: false
                            binding.vOnlineIndicator.visibility = if (isOnline) android.view.View.VISIBLE else android.view.View.GONE
                        } else {
                            binding.vOnlineIndicator.visibility = android.view.View.GONE
                        }
                    }
            } else {
                binding.vOnlineIndicator.visibility = android.view.View.GONE
            }

            // Dynamic User Info fetching (WhatsApp style: real photo & real name)
            if (peerUid.isNotBlank()) {
                val cached = profileCache[peerUid]
                if (cached != null) {
                    val (nombre, fotoVersion) = cached
                    binding.tvChatName.text = nombre.ifBlank { "Usuario de Cruce City" }
                    com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(binding.ivChatAvatar, binding.tvChatInitial, peerUid, fotoVersion, nombre.ifBlank { "C" })
                } else {
                    db.collection("users").document(peerUid).get()
                        .addOnSuccessListener { doc ->
                            val nombre = doc.getString("nombre") ?: initialPeerName
                            val fotoVersion = doc.getString("fotoVersion") ?: ""
                            profileCache[peerUid] = Pair(nombre, fotoVersion)

                            // Rebind if this ViewHolder is still showing this same chat
                            binding.tvChatName.text = nombre.ifBlank { "Usuario de Cruce City" }
                            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.avatar(binding.ivChatAvatar, binding.tvChatInitial, peerUid, fotoVersion, nombre.ifBlank { "C" })
                        }
                }
            }

            // Unread messages styling
            val isUnread = chat.lastMessageSenderId.isNotEmpty() &&
                    chat.lastMessageSenderId != currentUserId &&
                    !chat.lastMessageSeen

            if (isUnread) {
                binding.tvChatName.setTypeface(null, android.graphics.Typeface.BOLD)
                binding.tvLastMessage.setTypeface(null, android.graphics.Typeface.BOLD)

                // Color de alto contraste según el tema (texto primario), para que
                // los mensajes nuevos se vean tanto en tema claro como oscuro.
                val tv = android.util.TypedValue()
                binding.tvLastMessage.context.theme
                    .resolveAttribute(android.R.attr.textColorPrimary, tv, true)
                val unreadColor = androidx.core.content.ContextCompat.getColor(
                    binding.tvLastMessage.context, tv.resourceId
                )
                binding.tvLastMessage.setTextColor(unreadColor)
                
                // Show green unread badge (WhatsApp style)
                binding.tvUnreadBadge.text = "1"
                binding.tvUnreadBadge.visibility = android.view.View.VISIBLE
                binding.ivMessageStatus.visibility = android.view.View.GONE
            } else {
                binding.tvChatName.setTypeface(null, android.graphics.Typeface.NORMAL)
                binding.tvLastMessage.setTypeface(null, android.graphics.Typeface.NORMAL)
                
                binding.tvLastMessage.setTextColor(binding.root.cruceColor(R.color.cruce_text_secondary))
                
                binding.tvUnreadBadge.visibility = android.view.View.GONE
                
                // Show ticks/double ticks if the last message was sent by the current user
                val isSentByMe = chat.lastMessageSenderId == currentUserId
                if (isSentByMe && chat.lastMessage.isNotEmpty()) {
                    binding.ivMessageStatus.visibility = android.view.View.VISIBLE
                    if (chat.lastMessageSeen) {
                        // Double blue ticks (WhatsApp read style)
                        binding.ivMessageStatus.setImageResource(R.drawable.ic_check_double)
                        binding.ivMessageStatus.imageTintList = android.content.res.ColorStateList.valueOf(
                            binding.root.cruceColor(R.color.cruce_info)
                        )
                    } else {
                        // Double gray ticks (WhatsApp delivered style)
                        binding.ivMessageStatus.setImageResource(R.drawable.ic_check_double)
                        binding.ivMessageStatus.imageTintList = android.content.res.ColorStateList.valueOf(
                            binding.root.cruceColor(R.color.cruce_text_secondary)
                        )
                    }
                } else {
                    binding.ivMessageStatus.visibility = android.view.View.GONE
                }
            }

            binding.root.setOnClickListener {
                onChatClick(chat)
            }

            // Click en el avatar redirige al perfil
            binding.flAvatarContainer.setOnClickListener {
                if (peerUid.isNotBlank()) {
                    onAvatarClick(peerUid)
                }
            }
        }
    }

    private fun formatTimestamp(timestamp: Long): String {
        if (timestamp == 0L) return ""
        return try {
            val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
            sdf.format(Date(timestamp))
        } catch (e: Exception) {
            ""
        }
    }
}
