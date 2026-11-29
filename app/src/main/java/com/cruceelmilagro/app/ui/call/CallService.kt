package com.cruceelmilagro.app.ui.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.cruceelmilagro.app.R

/**
 * Servicio foreground que mantiene viva la llamada cuando la app pasa a
 * segundo plano. Sin él, Android 11+ suspende el acceso al micrófono y la
 * cámara al minimizar la app (causa del video congelado / audio mudo).
 */
class CallService : Service() {

    companion object {
        private const val CHANNEL_ID = "llamadas_activas"
        private const val NOTIFICATION_ID = 2001
        const val ACTION_START = "com.cruceelmilagro.app.call.START"
        const val ACTION_HANG_UP = "com.cruceelmilagro.app.call.HANG_UP"

        fun start(context: Context) {
            val intent = Intent(context, CallService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HANG_UP -> {
                CallSessionManager.endCall()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (CallSessionManager.state == CallSessionManager.State.IDLE) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startInForeground()
            }
        }
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (CallSessionManager.isVideo) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, CallActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangUpIntent = PendingIntent.getService(
            this, 1,
            Intent(this, CallService::class.java).apply { action = ACTION_HANG_UP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (CallSessionManager.isVideo) "Videollamada en curso" else "Llamada en curso"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_phone)
            .setContentTitle(title)
            .setContentText("Con ${CallSessionManager.peerName} — toca para volver")
            .setOngoing(true)
            .setSilent(true)
            .setUsesChronometer(CallSessionManager.connectedAt > 0)
            .setWhen(if (CallSessionManager.connectedAt > 0) CallSessionManager.connectedAt else System.currentTimeMillis())
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(contentIntent)
            .addAction(R.drawable.ic_close, "Colgar", hangUpIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Llamadas activas",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notificación persistente durante una llamada"
                setSound(null, null)
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }
}
