package com.cruceelmilagro.app.ui.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Acciones de llamada desde la notificación (sin abrir la app). */
class CallActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DECLINE = "com.cruceelmilagro.app.call.DECLINE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DECLINE -> {
                CallSessionManager.declineCall()
                IncomingCallWatcher.cancelIncomingNotification(context)
            }
        }
    }
}
