package com.cruceelmilagro.app.ui.chat

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentChatListBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class ChatListFragment : Fragment() {

    private var _binding: FragmentChatListBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private lateinit var adapter: ChatListAdapter
    private var chatList = mutableListOf<ChatModel>()
    private var chatsListener: com.google.firebase.firestore.ListenerRegistration? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentChatListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val currentUid = auth.currentUser?.uid ?: return

        setupToolbar()
        setupRecyclerView(currentUid)
        listenToChats(currentUid)
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }
    }

    private fun setupRecyclerView(currentUid: String) {
        adapter = ChatListAdapter(chatList, currentUid, { chat ->
            // Determine the peer (the other person in the conversation)
            val peerUid = when {
                chat.sellerUid == currentUid -> chat.buyerUid   // I am the seller → peer is buyer
                chat.buyerUid  == currentUid -> chat.sellerUid  // I am the buyer  → peer is seller
                else -> chat.participants.firstOrNull { it != currentUid } ?: ""
            }
            val peerName = when {
                chat.sellerUid == currentUid -> chat.buyerName
                chat.buyerUid  == currentUid -> chat.sellerName
                else -> "Usuario"
            }

            if (peerUid.isBlank()) {
                android.widget.Toast.makeText(context, "Error: no se pudo identificar al interlocutor", android.widget.Toast.LENGTH_SHORT).show()
                return@ChatListAdapter
            }

            val bundle = Bundle().apply {
                putString("chatId",  chat.chatId)   // Pass real Firestore chatId
                putString("peerUid", peerUid)
                putString("peerName", peerName.ifBlank { "Usuario" })
                putBoolean("isSeller", currentUid == chat.sellerUid)
                putBoolean("isSocialChat", chat.chatId.endsWith("_social"))
            }
            findNavController().navigate(R.id.chatFragment, bundle)
        }, { peerUid ->
            val bundle = Bundle().apply { putString("authorUid", peerUid) }
            findNavController().navigate(R.id.perfilComunidadFragment, bundle)
        })
        binding.rvChatList.layoutManager = LinearLayoutManager(context)
        binding.rvChatList.adapter = adapter
    }

    private fun listenToChats(currentUid: String) {
        // NOTE: no orderBy here — using it with whereArrayContains requires a composite Firestore index.
        // We sort locally after fetching to avoid FAILED_PRECONDITION errors.
        chatsListener = db.collection("chats")
            .whereArrayContains("participants", currentUid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null) {
                    binding.llEmptyState.visibility = View.VISIBLE
                    binding.rvChatList.visibility = View.GONE
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    chatList.clear()
                    for (doc in snapshot.documents) {
                        val chat = doc.toObject(ChatModel::class.java)?.copy(chatId = doc.id)
                        if (chat != null) {
                            val isStore = chat.chatId.endsWith("_store") || 
                                          chat.isStoreChat ||
                                          chat.lastMessage.lowercase().contains("pedido") ||
                                          chat.lastMessage.contains("🛒")
                            if (isStore) {
                                chatList.add(chat)
                            }
                        }
                    }

                    // Sort by lastMessageTime descending locally
                    chatList.sortByDescending { it.lastMessageTime }

                    if (chatList.isEmpty()) {
                        binding.llEmptyState.visibility = View.VISIBLE
                        binding.rvChatList.visibility = View.GONE
                    } else {
                        binding.llEmptyState.visibility = View.GONE
                        binding.rvChatList.visibility = View.VISIBLE
                        adapter.updateData(chatList)
                    }
                }
            }
    }

    override fun onDestroyView() {
        chatsListener?.remove()
        super.onDestroyView()
        _binding = null
    }
}
