package com.mypk2.myapplication.data

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Instancia única de Firestore (proyecto crucecity, inicializado en CruceApp). */
val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

/**
 * Convierte un Task de Firebase en función suspendida sin depender de
 * kotlinx-coroutines-play-services.
 */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
    addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
    addOnCanceledListener { if (cont.isActive) cont.cancel() }
}

/**
 * Envía una notificación a la subcolección "notificaciones" de TODOS los usuarios.
 * Equivalente exacto al notifyAllUsers del dashboard web.
 */
suspend fun notifyAllUsers(titulo: String, descripcion: String, tipo: String) {
    try {
        val usersSnapshot = db.collection("users").get().await()
        val tasks = usersSnapshot.documents.map { userDoc ->
            val notifRef = db.collection("users").document(userDoc.id)
                .collection("notificaciones").document()
            notifRef.set(
                mapOf(
                    "titulo" to titulo,
                    "descripcion" to descripcion,
                    "timestamp" to System.currentTimeMillis(),
                    "tipo" to tipo,
                    "leida" to false
                )
            )
        }
        tasks.forEach { it.await() }
    } catch (_: Exception) {
        // Silencioso, igual que el web (solo log)
    }
}

/** Envía una notificación a un único vendedor/usuario. */
suspend fun notifyUser(uid: String, titulo: String, descripcion: String, tipo: String = "tienda") {
    if (uid.isBlank()) return
    try {
        db.collection("users").document(uid).collection("notificaciones").document()
            .set(
                mapOf(
                    "titulo" to titulo,
                    "descripcion" to descripcion,
                    "timestamp" to System.currentTimeMillis(),
                    "tipo" to tipo,
                    "leida" to false
                )
            ).await()
    } catch (_: Exception) {
    }
}
