package com.mypk2.myapplication.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException

/**
 * Inicio de sesión real del panel administrativo (spec 009, S2).
 * Solo entra quien tiene el custom claim `admin: true` (se asigna con functions/scripts/set-admin.js).
 */
object AdminAuth {
    sealed class LoginResult {
        object Ok : LoginResult()
        object NotAdmin : LoginResult()
        data class Failure(val message: String) : LoginResult()
    }

    private val auth get() = FirebaseAuth.getInstance()

    const val DOMINIO_DNI = "cruceapp.pe"

    /** Resultado de interpretar lo que escribió la persona: un correo listo o un mensaje de error. */
    sealed class Usuario {
        data class Correo(val valor: String) : Usuario()
        data class Invalido(val mensaje: String) : Usuario()
    }

    /**
     * Igual que LoginViewModel de la app de vecinos: un DNI de 8 dígitos se vuelve DNI@cruceapp.pe;
     * un correo normal se deja tal cual. Función pura (probada en AdminAuthTest).
     */
    fun aCorreo(entrada: String): Usuario {
        val v = entrada.trim()
        if (v.isEmpty()) return Usuario.Invalido("Escribe tu DNI o tu correo.")
        if (v.all { it in '0'..'9' }) {
            return if (v.length == 8) Usuario.Correo("$v@$DOMINIO_DNI")
            else Usuario.Invalido("El DNI debe tener exactamente 8 dígitos.")
        }
        val partes = v.split("@")
        val valido = partes.size == 2 && partes[0].isNotEmpty() && partes[1].contains(".") &&
            !partes[1].startsWith(".") && !partes[1].endsWith(".") && v.none { it.isWhitespace() }
        return if (valido) Usuario.Correo(v) else Usuario.Invalido("Escribe un DNI de 8 dígitos o un correo válido.")
    }

    /** `usuario` es un DNI de 8 dígitos o un correo. */
    suspend fun signIn(usuario: String, password: String): LoginResult {
        val correo = when (val u = aCorreo(usuario)) {
            is Usuario.Correo -> u.valor
            is Usuario.Invalido -> return LoginResult.Failure(u.mensaje)
        }
        return try {
            val result = auth.signInWithEmailAndPassword(correo, password).await()
            val user = result.user ?: return LoginResult.Failure("No se pudo iniciar sesión. Inténtalo de nuevo.")
            if (hasAdminClaim(user, forceRefresh = true)) {
                LoginResult.Ok
            } else {
                auth.signOut()
                LoginResult.NotAdmin
            }
        } catch (e: Exception) {
            LoginResult.Failure(friendlyMessage(e))
        }
    }

    /**
     * ¿Hay una sesión guardada de un administrador? Si no hay red, se confía en el token
     * guardado (las reglas de Firestore vuelven a comprobar el claim en el servidor).
     */
    suspend fun hasAdminSession(): Boolean {
        val user = auth.currentUser ?: return false
        return try {
            if (hasAdminClaim(user, forceRefresh = true)) {
                true
            } else {
                auth.signOut()
                false
            }
        } catch (e: FirebaseNetworkException) {
            hasAdminClaim(user, forceRefresh = false)
        } catch (e: Exception) {
            false
        }
    }

    fun signOut() = auth.signOut()

    private suspend fun hasAdminClaim(user: com.google.firebase.auth.FirebaseUser, forceRefresh: Boolean): Boolean {
        val token = user.getIdToken(forceRefresh).await()
        return token.claims["admin"] == true
    }

    private fun friendlyMessage(e: Exception): String = when (e) {
        is FirebaseAuthInvalidCredentialsException,
        is FirebaseAuthInvalidUserException -> "DNI, correo o contraseña incorrectos."
        is FirebaseTooManyRequestsException -> "Demasiados intentos. Espera unos minutos e inténtalo de nuevo."
        is FirebaseNetworkException -> "No hay conexión a internet. Revisa tu red e inténtalo de nuevo."
        else -> "No se pudo iniciar sesión. Inténtalo de nuevo."
    }
}
