package com.cruceelmilagro.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.cruceelmilagro.app.fcm.MyFirebaseMessagingService
import com.cruceelmilagro.app.ui.call.IncomingCallWatcher
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class CruceElMilagroApp : Application() {
    override fun onCreate() {
        super.onCreate()

        // Canales de notificación creados al arranque: imprescindible para que
        // los push de FCM en SEGUNDO PLANO (notification messages) se muestren.
        createNotificationChannels()

        // Avisos de vencimiento de la membresía (spec 023): comprobación local diaria, sin servidor
        com.cruceelmilagro.app.data.membresia.MembresiaAvisos.programarDiaria(this)

        // Llamadas entrantes a nivel de aplicación (funciona en segundo plano)
        IncomingCallWatcher.init(this)

        // Los mensajes de chat ahora llegan por Cloud Messaging (FCM) desde el
        // backend (Cloud Functions), por lo que funcionan aunque la app esté
        // cerrada. Ya NO usamos el watcher en proceso para evitar duplicados.
        // com.cruceelmilagro.app.ui.notifications.MessageNotificationWatcher.init(this)

        // Load and apply theme preference
        val sharedPrefs = getSharedPreferences("ThemePrefs", Context.MODE_PRIVATE)
        val themePreference = sharedPrefs.getInt("theme_mode", 0) // 0 = system, 1 = light, 2 = dark
        val mode = when (themePreference) {
            2 -> AppCompatDelegate.MODE_NIGHT_YES
            1 -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = android.media.RingtoneManager.getDefaultUri(
            android.media.RingtoneManager.TYPE_NOTIFICATION
        )
        val audioAttrs = android.media.AudioAttributes.Builder()
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
            .build()

        val defaultChannel = NotificationChannel(
            MyFirebaseMessagingService.CHANNEL_DEFAULT,
            "Notificaciones Cruce City",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Canal de notificaciones oficiales de Cruce City"
            enableLights(true)
            enableVibration(true)
            setSound(soundUri, audioAttrs)
        }
        val messagesChannel = NotificationChannel(
            MyFirebaseMessagingService.CHANNEL_MESSAGES,
            "Mensajes",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Mensajes nuevos de tus chats"
            enableVibration(true)
            setSound(soundUri, audioAttrs)
        }
        nm.createNotificationChannel(defaultChannel)
        nm.createNotificationChannel(messagesChannel)
    }
}
