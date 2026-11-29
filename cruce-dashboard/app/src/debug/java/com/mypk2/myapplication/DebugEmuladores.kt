package com.mypk2.myapplication

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File

/**
 * SOLO DEBUG (spec 018, B0). Apunta Auth y Firestore a los emuladores locales.
 *
 * Se activa únicamente si existe `files/usar_emuladores.txt` dentro del almacenamiento de la app
 * (el mismo marcador que usa la app de vecinos; ver `sdd/tools/humo/`). Su contenido opcional es el host
 * (por defecto 10.0.2.2, la PC vista desde el emulador de Android). Sin el archivo no hace nada y la app
 * sigue apuntando a producción. En `release` existe una versión vacía de este objeto.
 *
 * Se llama desde `CruceApp` justo después de inicializar Firebase y antes de cualquier uso de Auth/Firestore.
 */
object DebugEmuladores {
    private const val TAG = "CruceEmu"
    private const val MARCADOR = "usar_emuladores.txt"
    private const val PUERTO_AUTH = 9199       // firebase.json → emulators.auth
    private const val PUERTO_FIRESTORE = 8189  // firebase.json → emulators.firestore

    /** ¿Está el marcador? Con él la app habla con los emuladores; sin él, con el Firebase REAL (la franja roja de [FranjaProduccion] lo avisa). */
    fun conectadoAEmuladores(context: Context): Boolean = File(context.filesDir, MARCADOR).exists()

    fun aplicar(context: Context) {
        val marcador = File(context.filesDir, MARCADOR)
        if (!marcador.exists()) return
        val host = marcador.readText().trim().ifEmpty { "10.0.2.2" }
        try {
            FirebaseAuth.getInstance().useEmulator(host, PUERTO_AUTH)
            FirebaseFirestore.getInstance().useEmulator(host, PUERTO_FIRESTORE)
            Log.w(TAG, "Firebase → EMULADORES en $host (auth:$PUERTO_AUTH, firestore:$PUERTO_FIRESTORE)")
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo apuntar a los emuladores: ${e.message}", e)
        }
    }
}
