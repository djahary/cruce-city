package com.cruceelmilagro.app.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import java.io.File

/**
 * SOLO DEBUG. Apunta Auth y Firestore a los emuladores locales (prueba de humo de la spec 009).
 *
 * Se activa únicamente si existe `files/usar_emuladores.txt` dentro del almacenamiento de la app
 * (lo crea `sdd/tools/humo/`). Su contenido opcional es el host del emulador (por defecto 10.0.2.2,
 * la dirección de la PC vista desde el emulador de Android). Sin ese archivo no hace nada y la app
 * sigue apuntando a producción como siempre.
 *
 * Se ejecuta antes de `Application.onCreate`, así que Hilt/Firestore ya reciben la instancia configurada.
 */
class EmuladoresInitProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        val marcador = File(ctx.filesDir, MARCADOR)
        if (!marcador.exists()) return true

        val host = marcador.readText().trim().ifEmpty { "10.0.2.2" }
        try {
            if (FirebaseApp.getApps(ctx).isEmpty()) FirebaseApp.initializeApp(ctx)
            FirebaseAuth.getInstance().useEmulator(host, PUERTO_AUTH)
            FirebaseFirestore.getInstance().useEmulator(host, PUERTO_FIRESTORE)
            Log.w(TAG, "Firebase → EMULADORES en $host (auth:$PUERTO_AUTH, firestore:$PUERTO_FIRESTORE)")
            // Spec 021: con files/contar_lecturas.txt el SDK escribe sus mensajes de red en logcat (tag «Firestore»),
            // y sdd/tools/lecturas/contar_lecturas.py cuenta los documentos recibidos por pantalla.
            if (File(ctx.filesDir, MARCADOR_LECTURAS).exists()) {
                @Suppress("DEPRECATION")
                FirebaseFirestore.setLoggingEnabled(true)
                // Por defecto, caché solo en memoria: cada arranque lee como un teléfono «frío» (peor caso de lecturas facturables).
                // Con `contar_lecturas.txt` = «persistente» se deja la caché normal del teléfono (spec 022: medir con y sin ella).
                val persistente = File(ctx.filesDir, MARCADOR_LECTURAS).readText().trim() == "persistente"
                if (!persistente) {
                    FirebaseFirestore.getInstance().firestoreSettings = FirebaseFirestoreSettings.Builder()
                        .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                        .build()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo apuntar a los emuladores: ${e.message}", e)
        }
        return true
    }

    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = 0

    companion object {
        const val TAG = "CruceEmu"
        const val MARCADOR = "usar_emuladores.txt"
        const val MARCADOR_LECTURAS = "contar_lecturas.txt"
        const val PUERTO_AUTH = 9199       // firebase.json → emulators.auth
        const val PUERTO_FIRESTORE = 8189  // firebase.json → emulators.firestore
    }
}
