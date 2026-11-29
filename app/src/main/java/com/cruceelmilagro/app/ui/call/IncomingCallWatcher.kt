package com.cruceelmilagro.app.ui.call

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import com.cruceelmilagro.app.BuildConfig
import com.cruceelmilagro.app.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/**
 * Vigila llamadas entrantes a nivel de Application (no de Activity), por lo
 * que funciona aunque la app esté minimizada (proceso vivo).
 *
 * - App en primer plano  → abre [CallActivity] directamente.
 * - App en segundo plano → notificación full-screen con Aceptar/Rechazar
 *   (suena y enciende la pantalla incluso bloqueada).
 */
object IncomingCallWatcher {

    private const val TAG = "IncomingCallWatcher"
    private const val CHANNEL_ID = "llamadas_entrantes"
    private const val NOTIFICATION_ID = 2002

    private var callsListener: ListenerRegistration? = null
    private var invitesListener: ListenerRegistration? = null
    private var startedActivities = 0
    private var initialized = false

    /** Visible también para MessageNotificationWatcher. */
    val isAppInForeground: Boolean get() = startedActivities > 0

    fun init(app: Application) {
        if (initialized) return
        initialized = true

        // Rastrear si la app está en primer plano
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { startedActivities++ }
            override fun onActivityStopped(activity: Activity) { startedActivities-- }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        // Spec 013: con las llamadas en pausa no se escucha ninguna llamada ni invitación entrante
        // (el seguimiento de primer plano de arriba se conserva: lo usa MessageNotificationWatcher).
        if (!BuildConfig.FEATURE_LLAMADAS) return

        // (Re)conectar los listeners según la sesión de auth
        FirebaseAuth.getInstance().addAuthStateListener { auth ->
            callsListener?.remove()
            callsListener = null
            invitesListener?.remove()
            invitesListener = null
            val uid = auth.currentUser?.uid ?: return@addAuthStateListener
            CallSessionManager.clearStaleInCallFlag()
            attachListener(app, uid)
            attachInvitesListener(app, uid)
        }
    }

    /** Invitaciones a llamadas grupales: users/{uid}/callInvites. */
    private fun attachInvitesListener(context: Context, currentUid: String) {
        invitesListener = FirebaseFirestore.getInstance()
            .collection("users").document(currentUid)
            .collection("callInvites")
            .whereEqualTo("status", "ringing")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                for (doc in snapshot.documents) {
                    // Invitaciones viejas (>60s) se ignoran y limpian
                    val ts = doc.getLong("timestamp") ?: 0L
                    if (System.currentTimeMillis() - ts > 60_000) {
                        doc.reference.delete()
                        continue
                    }
                    val fromUid = doc.getString("fromUid") ?: ""
                    val fromName = doc.getString("fromName") ?: "Vecino"
                    val isVideo = doc.getString("type") == "video"

                    val handled = CallSessionManager.handleIncomingInvite(
                        context, doc.id, fromUid, fromName, isVideo
                    )
                    if (handled) {
                        if (isAppInForeground) {
                            context.startActivity(
                                Intent(context, CallActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        } else {
                            showIncomingCallNotification(
                                context, "$fromName (llamada grupal)", isVideo
                            )
                        }
                    }
                    break
                }
            }
    }

    private fun attachListener(context: Context, currentUid: String) {
        callsListener = FirebaseFirestore.getInstance().collection("chats")
            .whereArrayContains("participants", currentUid)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                for (doc in snapshot.documents) {
                    val activeCall = doc.get("activeCall") as? Map<*, *> ?: continue
                    val receiverId = activeCall["receiverId"] as? String
                    val status = activeCall["status"] as? String
                    if (receiverId != currentUid || status != "ringing") continue

                    val callerId = activeCall["callerId"] as? String ?: ""
                    val callerName = activeCall["callerName"] as? String ?: "Vecino"
                    val isVideo = (activeCall["type"] as? String) == "video"

                    val handled = CallSessionManager.handleIncomingCall(
                        context, doc.id, callerId, callerName, "", isVideo
                    )
                    if (handled) {
                        if (isAppInForeground) {
                            context.startActivity(
                                Intent(context, CallActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        } else {
                            showIncomingCallNotification(context, callerName, isVideo)
                        }
                    }
                    break
                }
            }
        Log.d(TAG, "Listener de llamadas entrantes activo para $currentUid")
    }

    private fun showIncomingCallNotification(context: Context, callerName: String, isVideo: Boolean) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Llamadas entrantes",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Llamadas y videollamadas entrantes"
                // El ringtone lo reproduce CallSessionManager (en loop);
                // el canal queda silencioso para no duplicar sonido.
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 600, 800, 600, 800)
            }
            nm.createNotificationChannel(channel)
        }

        val fullScreenIntent = PendingIntent.getActivity(
            context, 10,
            Intent(context, CallActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val acceptIntent = PendingIntent.getActivity(
            context, 11,
            Intent(context, CallActivity::class.java).apply {
                action = CallActivity.ACTION_ACCEPT
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = PendingIntent.getBroadcast(
            context, 12,
            Intent(context, CallActionReceiver::class.java).apply {
                action = CallActionReceiver.ACTION_DECLINE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (isVideo) "Videollamada entrante 🎥" else "Llamada entrante 📞"

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_phone)
            .setContentTitle(title)
            .setContentText("$callerName te está llamando...")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .addAction(R.drawable.ic_close, "Rechazar", declineIntent)
            .addAction(R.drawable.ic_phone, "Aceptar", acceptIntent)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    fun cancelIncomingNotification(context: Context?) {
        val ctx = context ?: return
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .cancel(NOTIFICATION_ID)
    }
}
