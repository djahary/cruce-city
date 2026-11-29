package com.cruceelmilagro.app.ui.auth

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.auth.DecisionPerfil
import com.cruceelmilagro.app.data.auth.ErrorIngreso
import com.cruceelmilagro.app.data.auth.IngresoGoogle
import com.cruceelmilagro.app.data.auth.ResultadoIngreso
import com.cruceelmilagro.app.ui.base.BaseViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** Estado de la pantalla de ingreso (spec 026). */
sealed class EstadoIngreso {
    object Reposo : EstadoIngreso()
    object Cargando : EstadoIngreso()
    /** Entró y tiene perfil: a la app. */
    object IrALaApp : EstadoIngreso()
    /** Entró pero el servidor dice que aún no tiene perfil: a completarlo. */
    object IrAPerfilInicial : EstadoIngreso()
    data class Fallo(val motivo: ErrorIngreso) : EstadoIngreso()
}

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : BaseViewModel() {

    private val _estado = MutableStateFlow<EstadoIngreso>(EstadoIngreso.Reposo)
    val estado: StateFlow<EstadoIngreso> = _estado

    private val ingreso = IngresoGoogle(auth)

    fun checkSessionActive(): Boolean = auth.currentUser != null

    /** El selector de Google (necesita una `Activity`) y, al entrar, **una** lectura de `users/{uid}` del servidor para decidir adónde ir. */
    fun ingresar(actividad: Context, serverClientId: String) {
        if (_estado.value is EstadoIngreso.Cargando) return
        _estado.value = EstadoIngreso.Cargando
        viewModelScope.launch {
            when (val r = ingreso.ingresar(actividad, serverClientId)) {
                is ResultadoIngreso.Error -> _estado.value = EstadoIngreso.Fallo(r.motivo)
                ResultadoIngreso.Ok -> _estado.value = decidirDestino()
            }
        }
    }

    private suspend fun decidirDestino(): EstadoIngreso {
        val uid = auth.currentUser?.uid ?: return EstadoIngreso.Fallo(ErrorIngreso.FALLO)
        return try {
            val doc = withTimeout(TIEMPO_LECTURA_MS) { firestore.collection("users").document(uid).get(Source.SERVER).await() }
            when (DecisionPerfil.de(doc.exists(), vieneDeCache = false)) {
                DecisionPerfil.ENTRAR -> EstadoIngreso.IrALaApp
                DecisionPerfil.COMPLETAR_PERFIL -> EstadoIngreso.IrAPerfilInicial
                // con Source.SERVER no ocurre; por si acaso se trata como fallo recuperable
                DecisionPerfil.ESPERAR -> EstadoIngreso.Fallo(ErrorIngreso.FALLO)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sin respuesta del servidor no se puede saber si hay perfil: se cierra la sesión y se pide reintentar (nada a medias)
            auth.signOut()
            EstadoIngreso.Fallo(ErrorIngreso.SIN_RED)
        }
    }

    /** Tras mostrar el mensaje, la pantalla vuelve a reposo (el mensaje no se repite al girar). */
    fun mensajeVisto() {
        if (_estado.value is EstadoIngreso.Fallo) _estado.value = EstadoIngreso.Reposo
    }

    private companion object {
        const val TIEMPO_LECTURA_MS = 15_000L
    }
}
