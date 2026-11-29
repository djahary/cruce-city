package com.cruceelmilagro.app.debug

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.cruceelmilagro.app.ui.MainActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import org.json.JSONObject
import java.io.File

/**
 * SOLO DEBUG (spec 026, G6.3). «Ingreso de pruebas» contra el emulador de Auth, para las herramientas de humo (`sdd/tools/humo/adb_ui.py`):
 * entra con una credencial **falsa de Google** (el emulador de Auth acepta un `id_token` en JSON y marca `sign_in_provider = google.com`).
 * Solo funciona si existe `files/usar_emuladores.txt` (el mismo marcador que apunta Firebase a los emuladores); sin él no hace nada.
 * **Nunca llega a release** (vive en `src/debug`; el criterio de la spec lo comprueba con `grep` del APK).
 *
 * Uso: `adb shell am start -n com.cruceelmilagro.app/com.cruceelmilagro.app.debug.EntradaPruebaActivity --es uid ana`
 *   - `--es uid ana`  → sub `g-ana`, correo `ana@example.com` (los vecinos de la semilla, como `sdd/tools/humo/google_auth.js`);
 *   - `--es sub g-nuevo --es correo nuevo@example.com --es nombre "Vecino Nuevo"` → una cuenta nueva (sin perfil: va a «Completar tu perfil»).
 * Si ya hay una sesión, se cierra antes. Al terminar abre `MainActivity`, cuya puerta decide si hace falta completar el perfil.
 */
class EntradaPruebaActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!File(filesDir, EmuladoresInitProvider.MARCADOR).exists()) {
            Log.w(TAG, "Sin ${EmuladoresInitProvider.MARCADOR}: el ingreso de pruebas solo funciona contra los emuladores")
            finish()
            return
        }
        val uid = intent.getStringExtra("uid")
        val sub = intent.getStringExtra("sub") ?: uid?.let { "g-$it" }
        val correo = intent.getStringExtra("correo") ?: uid?.let { "$it@example.com" }
        if (sub == null || correo == null) {
            Log.e(TAG, "Falta --es uid <uid> o --es sub <sub> --es correo <correo>")
            finish()
            return
        }
        val nombre = intent.getStringExtra("nombre") ?: uid ?: sub
        val token = JSONObject()
            .put("sub", sub).put("email", correo).put("email_verified", true).put("name", nombre)
            .toString()
        val auth = FirebaseAuth.getInstance()
        auth.signOut()
        auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null))
            .addOnCompleteListener { t ->
                Log.w(TAG, if (t.isSuccessful) "Entró como ${auth.currentUser?.uid} ($correo)" else "Falló: ${t.exception?.message}")
                if (t.isSuccessful) {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
                finish()
            }
    }

    private companion object { const val TAG = "CruceEntradaPrueba" }
}
