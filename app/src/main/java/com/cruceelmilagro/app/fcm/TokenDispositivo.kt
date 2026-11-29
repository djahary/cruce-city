package com.cruceelmilagro.app.fcm

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Guarda el token de notificaciones (FCM) **fuera del perfil público** (decisión 0023; spec 028 D0.1): `users/{uid}/dispositivo/fcm` con
 * exactamente `{fcmToken (20–4096), actualizadoEn: hora del servidor}`. Solo el dueño lo escribe y lo lee; las Functions lo leen con el
 * SDK de administración. El perfil público ya no admite `fcmToken`.
 */
object TokenDispositivo {
    private const val MIN = 20
    private const val MAX = 4096

    /** `true` si el token cumple el contrato (las reglas no explican un rechazo). */
    fun esValido(token: String?): Boolean = token != null && token.length in MIN..MAX

    fun datos(token: String): Map<String, Any> = mapOf("fcmToken" to token, "actualizadoEn" to FieldValue.serverTimestamp())

    fun guardar(token: String?, auth: FirebaseAuth = FirebaseAuth.getInstance(), db: FirebaseFirestore = FirebaseFirestore.getInstance()) {
        val uid = auth.currentUser?.uid ?: return
        if (!esValido(token)) return
        db.collection("users").document(uid).collection("dispositivo").document("fcm").set(datos(token!!))
    }
}
