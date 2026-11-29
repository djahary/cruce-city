package com.cruceelmilagro.app.data.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed class ResultadoIngreso {
    object Ok : ResultadoIngreso()
    data class Error(val motivo: ErrorIngreso) : ResultadoIngreso()
}

/**
 * Ingreso con Google (spec 026): Credential Manager → `GoogleAuthProvider.getCredential` → `signInWithCredential`.
 * Vive fuera de la pantalla. Se descarta FirebaseUI y el ingreso «automático» (`GetGoogleIdOption`): solo el botón explícito.
 * **No verificado en emulador:** el selector real de Google exige una cuenta real en el teléfono y las huellas registradas (🔒).
 */
class IngresoGoogle(private val auth: FirebaseAuth) {

    /** [contexto] debe ser una `Activity` (el selector se dibuja encima). [serverClientId] sale de `default_web_client_id`. */
    suspend fun ingresar(contexto: Context, serverClientId: String): ResultadoIngreso {
        if (serverClientId.isBlank()) return ResultadoIngreso.Error(ErrorIngreso.SIN_CONFIGURAR)
        val opcion = GetSignInWithGoogleOption.Builder(serverClientId).build()
        val pedido = GetCredentialRequest.Builder().addCredentialOption(opcion).build()
        return try {
            val respuesta = CredentialManager.create(contexto).getCredential(contexto, pedido)
            val credencial = respuesta.credential
            if (credencial is CustomCredential && credencial.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val google = GoogleIdTokenCredential.createFrom(credencial.data)
                auth.signInWithCredential(GoogleAuthProvider.getCredential(google.idToken, null)).await()
                ResultadoIngreso.Ok
            } else {
                ResultadoIngreso.Error(ErrorIngreso.FALLO)
            }
        } catch (e: GetCredentialCancellationException) {
            ResultadoIngreso.Error(ErrorIngreso.CANCELADO)
        } catch (e: NoCredentialException) {
            ResultadoIngreso.Error(ErrorIngreso.SIN_CUENTA_GOOGLE)
        } catch (e: GetCredentialProviderConfigurationException) {
            ResultadoIngreso.Error(ErrorIngreso.SIN_PLAY_SERVICES)
        } catch (e: GetCredentialException) {
            ResultadoIngreso.Error(ErrorIngreso.FALLO)
        } catch (e: GoogleIdTokenParsingException) {
            ResultadoIngreso.Error(ErrorIngreso.FALLO)
        } catch (e: FirebaseNetworkException) {
            ResultadoIngreso.Error(ErrorIngreso.SIN_RED)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ResultadoIngreso.Error(ErrorIngreso.FALLO)
        }
    }

    /**
     * Reingreso con Google para una cuenta que **ya tiene sesión** (spec 028): las reglas piden `auth_time` de ≤ 10 min para poner la marca de baja
     * y Firebase lo pide para `user.delete()`. Reautentica y refresca el token. No inicia otra sesión.
     */
    suspend fun reautenticar(contexto: Context, serverClientId: String): ResultadoIngreso {
        if (serverClientId.isBlank()) return ResultadoIngreso.Error(ErrorIngreso.SIN_CONFIGURAR)
        val usuario = auth.currentUser ?: return ResultadoIngreso.Error(ErrorIngreso.FALLO)
        val opcion = GetSignInWithGoogleOption.Builder(serverClientId).build()
        val pedido = GetCredentialRequest.Builder().addCredentialOption(opcion).build()
        return try {
            val credencial = CredentialManager.create(contexto).getCredential(contexto, pedido).credential
            if (credencial is CustomCredential && credencial.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val google = GoogleIdTokenCredential.createFrom(credencial.data)
                usuario.reauthenticate(GoogleAuthProvider.getCredential(google.idToken, null)).await()
                usuario.getIdToken(true).await()
                ResultadoIngreso.Ok
            } else {
                ResultadoIngreso.Error(ErrorIngreso.FALLO)
            }
        } catch (e: GetCredentialCancellationException) {
            ResultadoIngreso.Error(ErrorIngreso.CANCELADO)
        } catch (e: NoCredentialException) {
            ResultadoIngreso.Error(ErrorIngreso.SIN_CUENTA_GOOGLE)
        } catch (e: GetCredentialProviderConfigurationException) {
            ResultadoIngreso.Error(ErrorIngreso.SIN_PLAY_SERVICES)
        } catch (e: GetCredentialException) {
            ResultadoIngreso.Error(ErrorIngreso.FALLO)
        } catch (e: GoogleIdTokenParsingException) {
            ResultadoIngreso.Error(ErrorIngreso.FALLO)
        } catch (e: FirebaseNetworkException) {
            ResultadoIngreso.Error(ErrorIngreso.SIN_RED)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ResultadoIngreso.Error(ErrorIngreso.FALLO)
        }
    }

    companion object {
        /** Cierra la sesión de Firebase **y** el estado de Credential Manager (para que el selector no ofrezca la cuenta anterior de inmediato). */
        fun cerrarSesion(contexto: Context) {
            FirebaseAuth.getInstance().signOut()
            val app = contexto.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
                try {
                    CredentialManager.create(app).clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    // sin Play Services o sin credenciales: no hay nada que limpiar
                }
            }
        }
    }
}
