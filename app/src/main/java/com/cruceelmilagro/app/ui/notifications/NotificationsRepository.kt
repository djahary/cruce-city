package com.cruceelmilagro.app.ui.notifications

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("notifications_prefs", Context.MODE_PRIVATE)

    private val _notifications = MutableStateFlow<List<Notificacion>>(emptyList())
    val notifications: StateFlow<List<Notificacion>> = _notifications.asStateFlow()

    /** Estado de la carga para la pantalla de notificaciones (spec 006 B6): esqueleto, lista/vacío o error con «Reintentar». */
    private val _cargada = MutableStateFlow(false)
    val cargada: StateFlow<Boolean> = _cargada.asStateFlow()
    private val _conError = MutableStateFlow(false)
    val conError: StateFlow<Boolean> = _conError.asStateFlow()

    private var listenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null
    private var authStateListener: FirebaseAuth.AuthStateListener? = null
    
    private var isFirstLoad = true
    private val shownNotifications = mutableSetOf<String>()

    init {
        setupAuthListener()
    }

    private fun setupAuthListener() {
        authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val currentUser = firebaseAuth.currentUser
            if (currentUser != null) {
                setupFirestoreListener(currentUser.uid)
            } else {
                stopFirestoreListener()
                loadMockNotifications()
            }
        }
        auth.addAuthStateListener(authStateListener!!)
    }

    /** Vuelve a abrir la lectura tras un error. */
    fun reintentar() {
        val uid = auth.currentUser?.uid ?: return
        setupFirestoreListener(uid)
    }

    private fun setupFirestoreListener(userId: String) {
        stopFirestoreListener()
        _cargada.value = false
        _conError.value = false
        isFirstLoad = true
        shownNotifications.clear()

        listenerRegistration = db.collection("users").document(userId)
            .collection("notificaciones")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    _conError.value = true
                    _cargada.value = true
                    loadMockNotifications()
                    return@addSnapshotListener
                }

                val realList = mutableListOf<Notificacion>()
                if (snapshot != null) {
                    for (doc in snapshot.documents) {
                        val id = doc.id
                        val titulo = doc.getString("titulo") ?: ""
                        val descripcion = doc.getString("descripcion") ?: ""
                        val timestamp = doc.getLong("timestamp") ?: 0L
                        val tipo = doc.getString("tipo") ?: "comunidad"
                        val leida = doc.getBoolean("leida") ?: false

                        val fecha = formatRelativeTime(timestamp)

                        if (!isFirstLoad && !leida && !shownNotifications.contains(id)) {
                            shownNotifications.add(id)
                            showLocalNotification(titulo, descripcion)
                        } else {
                            shownNotifications.add(id)
                        }

                        val isChatNotif = tipo == "chat" || titulo.startsWith("Mensaje de", ignoreCase = true)
                        if (!isChatNotif) {
                            realList.add(Notificacion(
                                id = id,
                                titulo = titulo,
                                descripcion = descripcion,
                                fecha = fecha,
                                tipo = tipo,
                                leida = leida
                            ))
                        }
                    }
                }

                isFirstLoad = false
                _conError.value = false
                _cargada.value = true
                val mockList = getMockNotifications()
                _notifications.value = realList + mockList
            }
    }

    private fun showLocalNotification(title: String, message: String) {
        val intent = android.content.Intent(context, com.cruceelmilagro.app.ui.MainActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val pendingIntent = android.app.PendingIntent.getActivity(
            context, 0, intent,
            android.app.PendingIntent.FLAG_ONE_SHOT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = "cruce_city_notificaciones"
        val notificationBuilder = androidx.core.app.NotificationCompat.Builder(context, channelId)
            .setSmallIcon(com.cruceelmilagro.app.R.drawable.ic_logo_white)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setDefaults(androidx.core.app.NotificationCompat.DEFAULT_ALL)
            .setVibrate(longArrayOf(100, 200, 300, 400, 500, 400, 300, 200, 400))

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId,
                "Notificaciones Cruce City",
                android.app.NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Canal de notificaciones oficiales de Cruce City"
                enableLights(true)
                enableVibration(true)
                vibrationPattern = longArrayOf(100, 200, 300, 400, 500, 400, 300, 200, 400)
                val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                setSound(soundUri, android.media.AudioAttributes.Builder()
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                    .build())
            }
            notificationManager.createNotificationChannel(channel)
        }

        notificationManager.notify(System.currentTimeMillis().toInt(), notificationBuilder.build())
    }

    private fun stopFirestoreListener() {
        listenerRegistration?.remove()
        listenerRegistration = null
    }

    private fun formatRelativeTime(timestamp: Long): String {
        if (timestamp <= 0) return "Ahora"
        val diff = System.currentTimeMillis() - timestamp
        val seconds = diff / 1000
        val minutes = seconds / 60
        val hours = minutes / 60
        val days = hours / 24

        return when {
            seconds < 60 -> "Hace un momento"
            minutes < 60 -> "Hace $minutes min"
            hours < 24 -> "Hace $hours h"
            days == 1L -> "Ayer"
            days < 7 -> "Hace $days días"
            else -> {
                val sdf = SimpleDateFormat("dd MMM", Locale.getDefault())
                sdf.format(Date(timestamp))
            }
        }
    }

    private fun getMockNotifications(): List<Notificacion> {
        return emptyList()
    }

    private fun loadMockNotifications() {
        _notifications.value = getMockNotifications()
    }

    fun markAsRead(id: String) {
        if (id.startsWith("mock_")) {
            prefs.edit().putBoolean("read_$id", true).apply()
            val currentList = _notifications.value
            val updatedList = currentList.map {
                if (it.id == id) it.copy(leida = true) else it
            }
            _notifications.value = updatedList
        } else {
            val userId = auth.currentUser?.uid ?: return
            db.collection("users").document(userId)
                .collection("notificaciones").document(id)
                .update("leida", true)
        }
    }

    fun markAllAsRead() {
        val currentList = _notifications.value
        val userId = auth.currentUser?.uid
        
        val edit = prefs.edit()
        currentList.forEach { notif ->
            if (notif.id.startsWith("mock_")) {
                edit.putBoolean("read_${notif.id}", true)
            } else if (userId != null) {
                db.collection("users").document(userId)
                    .collection("notificaciones").document(notif.id)
                    .update("leida", true)
            }
        }
        edit.apply()

        val updatedList = currentList.map {
            if (it.id.startsWith("mock_")) it.copy(leida = true) else it
        }
        _notifications.value = updatedList
    }

    fun hasUnreadNotifications(): Boolean {
        return _notifications.value.any { !it.leida }
    }

    fun markCommunityNotificationsAsRead(isFriendRequest: Boolean) {
        val currentList = _notifications.value
        val userId = auth.currentUser?.uid ?: return

        fun isFriendNotif(notif: Notificacion): Boolean =
            notif.titulo.contains("Amistad", ignoreCase = true) ||
            notif.descripcion.contains("amistad", ignoreCase = true)

        // Persistencia en Firestore.
        currentList.forEach { notif ->
            if (!notif.leida && notif.tipo == "comunidad" && isFriendNotif(notif) == isFriendRequest) {
                if (!notif.id.startsWith("mock_")) {
                    db.collection("users").document(userId)
                        .collection("notificaciones").document(notif.id)
                        .update("leida", true)
                }
            }
        }

        // Actualización local inmediata para que el badge desaparezca al instante.
        _notifications.value = currentList.map { notif ->
            if (!notif.leida && notif.tipo == "comunidad" && isFriendNotif(notif) == isFriendRequest) {
                notif.copy(leida = true)
            } else notif
        }
    }

    fun sendNotification(peerUid: String, titulo: String, descripcion: String, tipo: String) {
        val notificationData = mapOf(
            "titulo" to titulo,
            "descripcion" to descripcion,
            "timestamp" to System.currentTimeMillis(),
            "tipo" to tipo,
            "leida" to false
        )
        db.collection("users").document(peerUid)
            .collection("notificaciones")
            .add(notificationData)
    }
}
