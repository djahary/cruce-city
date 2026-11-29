package com.cruceelmilagro.app.ui.notifications

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.ui.MainActivity
import com.cruceelmilagro.app.ui.call.IncomingCallWatcher
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Notificaciones de mensajes de chat a nivel de Application:
 * funcionan con la app abierta o en segundo plano (proceso vivo).
 *
 * Al tocar la notificación se abre DIRECTAMENTE el chat del remitente
 * (deep-link vía extras a MainActivity), no la pantalla de inicio.
 */
object MessageNotificationWatcher {

    private const val TAG = "MsgNotifWatcher"
    private const val CHANNEL_ID = "mensajes_chat"

    private var listener: ListenerRegistration? = null
    private var initialized = false
    private var watchStartTime = 0L
    private val nameCache = mutableMapOf<String, String>()
    private val lastNotifiedTime = mutableMapOf<String, Long>()

    fun init(app: Application) {
        if (initialized) return
        initialized = true

        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            listener?.remove()
            listener = null
            val uid = auth.currentUser?.uid ?: return@addAuthStateListener
            watchStartTime = System.currentTimeMillis()
            attach(app, uid)
        }
    }

    private fun attach(context: Context, currentUid: String) {
        listener = FirebaseFirestore.getInstance().collection("chats")
            .whereArrayContains("participants", currentUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener

                for (change in snapshot.documentChanges) {
                    if (change.type != DocumentChange.Type.MODIFIED &&
                        change.type != DocumentChange.Type.ADDED
                    ) continue

                    val doc = change.document
                    val chatId = doc.id
                    val senderId = doc.getString("lastMessageSenderId") ?: continue
                    val seen = doc.getBoolean("lastMessageSeen") ?: true
                    val msgTime = doc.getLong("lastMessageTime") ?: 0L
                    val lastMessage = doc.getString("lastMessage") ?: ""

                    // Solo mensajes nuevos de OTROS, no vistos,
                    // posteriores al arranque del watcher y no re-notificados
                    if (senderId == currentUid || seen) continue
                    if (msgTime <= watchStartTime) continue
                    if ((lastNotifiedTime[chatId] ?: 0L) >= msgTime) continue

                    // Con la app en primer plano el usuario ya ve el chat/badges
                    if (IncomingCallWatcher.isAppInForeground) continue

                    lastNotifiedTime[chatId] = msgTime
                    notifyMessage(context, chatId, senderId, lastMessage)
                }
            }
        Log.d(TAG, "Watcher de mensajes activo para $currentUid")
    }

    private fun notifyMessage(
        context: Context, chatId: String, senderId: String, message: String
    ) {
        val cached = nameCache[senderId]
        if (cached != null) {
            showNotification(context, chatId, senderId, cached, message)
        } else {
            FirebaseFirestore.getInstance().collection("users").document(senderId).get()
                .addOnSuccessListener { doc ->
                    val name = doc.getString("nombre") ?: "Vecino"
                    nameCache[senderId] = name
                    showNotification(context, chatId, senderId, name, message)
                }
                .addOnFailureListener {
                    showNotification(context, chatId, senderId, "Vecino", message)
                }
        }
    }

    private fun showNotification(
        context: Context, chatId: String, senderId: String, senderName: String, message: String
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Mensajes", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Mensajes nuevos de tus chats"
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }

        // Deep-link: MainActivity navega directo al chat del remitente
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("openChatId", chatId)
            putExtra("openPeerUid", senderId)
            putExtra("openPeerName", senderName)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, chatId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isStore = chatId.endsWith("_store")
        val title = if (isStore) "$senderName (Tienda) 🛒" else senderName

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_logo_white)
            .setContentTitle(title)
            .setContentText(message.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.take(400)))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()

        nm.notify(chatId.hashCode(), notification)
    }
}
