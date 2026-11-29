package com.cruceelmilagro.app.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.cruceelmilagro.app.ui.MainActivity
import com.cruceelmilagro.app.R

class MyFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        const val CHANNEL_DEFAULT = "cruce_city_notificaciones"
        const val CHANNEL_MESSAGES = "mensajes_chat"
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        val data = remoteMessage.data
        val tipo = data["tipo"] ?: data["type"]
        val chatId = data["openChatId"] ?: data["chatId"]

        // Si ya estás viendo ESE chat, no molestamos con la notificación.
        // (En cualquier otro caso —otra pantalla o app cerrada— sí notifica.)
        if (tipo == "chat" && chatId != null &&
            com.cruceelmilagro.app.ui.chat.ChatPresence.currentChatId == chatId
        ) return

        val title = remoteMessage.notification?.title
            ?: data["title"] ?: "Nueva notificación"
        val body = remoteMessage.notification?.body
            ?: data["body"] ?: ""

        val channelId = if (tipo == "chat") CHANNEL_MESSAGES else CHANNEL_DEFAULT
        sendNotification(title, body, channelId, data)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Guardar el token en Firestore para que el backend pueda enviar push.
        // Spec 028 D0.1: fuera del perfil público, en users/{uid}/dispositivo/fcm
        TokenDispositivo.guardar(token)
    }

    private fun sendNotification(
        title: String,
        messageBody: String,
        channelId: String,
        data: Map<String, String>
    ) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            // Reenviar TODO el payload de datos como extras: así MainActivity
            // puede rutear cualquier tipo de notificación a su pantalla.
            for ((k, v) in data) putExtra(k, v)
        }

        // Id único por notificación (o por chat, para que se reemplace).
        val chatId = data["openChatId"] ?: data["chatId"]
        val uniqueKey = chatId ?: data["obraId"] ?: data["idNoticia"]
            ?: data["noticiaId"] ?: System.currentTimeMillis().toString()

        val pendingIntent = PendingIntent.getActivity(
            this, uniqueKey.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notificationBuilder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_logo_white)
            .setContentTitle(title)
            .setContentText(messageBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(messageBody))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannels(notificationManager)

        // Para mensajes de chat reutilizamos un id por chat (se reemplaza el
        // anterior); para el resto, un id único.
        val notifId = if (channelId == CHANNEL_MESSAGES && chatId != null) {
            chatId.hashCode()
        } else {
            System.currentTimeMillis().toInt()
        }
        notificationManager.notify(notifId, notificationBuilder.build())
    }

    private fun ensureChannels(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val soundUri = android.media.RingtoneManager.getDefaultUri(
            android.media.RingtoneManager.TYPE_NOTIFICATION
        )
        val audioAttrs = android.media.AudioAttributes.Builder()
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
            .build()

        val defaultChannel = NotificationChannel(
            CHANNEL_DEFAULT, "Notificaciones Cruce City", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Canal de notificaciones oficiales de Cruce City"
            enableLights(true)
            enableVibration(true)
            vibrationPattern = longArrayOf(100, 200, 300, 400, 500, 400, 300, 200, 400)
            setSound(soundUri, audioAttrs)
        }

        val messagesChannel = NotificationChannel(
            CHANNEL_MESSAGES, "Mensajes", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Mensajes nuevos de tus chats"
            enableVibration(true)
            setSound(soundUri, audioAttrs)
        }

        nm.createNotificationChannel(defaultChannel)
        nm.createNotificationChannel(messagesChannel)
    }
}
