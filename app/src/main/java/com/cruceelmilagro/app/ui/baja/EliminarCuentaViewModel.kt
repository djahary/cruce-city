package com.cruceelmilagro.app.ui.baja

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.auth.IngresoGoogle
import com.cruceelmilagro.app.data.auth.ResultadoIngreso
import com.cruceelmilagro.app.data.baja.BajaCuentaRepository
import com.cruceelmilagro.app.data.baja.BajaEnCurso
import com.cruceelmilagro.app.data.baja.EstadoBaja
import com.cruceelmilagro.app.data.baja.ErrorBaja
import com.cruceelmilagro.app.data.baja.ReingresoReciente
import com.cruceelmilagro.app.ui.base.BaseViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Lo que muestra la pantalla de «Eliminar mi cuenta» (spec 028). */
sealed class PantallaBaja {
    object Cargando : PantallaBaja()
    /** Qué se borra y qué se conserva; casilla y botón rojo. */
    object Confirmacion : PantallaBaja()
    /** Cuenta suspendida: no puede darse de baja sola (0026 punto 4). */
    object Suspendida : PantallaBaja()
    /** Hay que volver a entrar con Google (sesión de más de 10 min). [mensajeDeError] si viene de un fallo del reingreso. */
    data class Reingreso(val errorReingreso: Boolean = false) : PantallaBaja()
    data class Progreso(val estado: EstadoBaja.EnCurso) : PantallaBaja()
    data class Error(val causa: ErrorBaja) : PantallaBaja()
    object Exito : PantallaBaja()
}

@HiltViewModel
class EliminarCuentaViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    firestore: FirebaseFirestore
) : BaseViewModel() {

    private val repo = BajaCuentaRepository(firestore, auth)
    private val ingreso = IngresoGoogle(auth)

    private val _pantalla = MutableStateFlow<PantallaBaja>(PantallaBaja.Cargando)
    val pantalla: StateFlow<PantallaBaja> = _pantalla

    private var trabajo: Job? = null

    /**
     * Al abrir: si el perfil ya tiene la marca `enBaja`, **reanuda sin preguntar** (la marca prueba que la persona lo pidió); si la cuenta está
     * suspendida, no ofrece la baja; si no, pide confirmar.
     */
    fun iniciar() {
        if (_pantalla.value !is PantallaBaja.Cargando) return
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch {
            try {
                when {
                    repo.estaSuspendida(uid) -> _pantalla.value = PantallaBaja.Suspendida
                    repo.tieneMarca(uid) == true -> ejecutar(uid)
                    else -> _pantalla.value = PantallaBaja.Confirmacion
                }
            } catch (e: TimeoutCancellationException) {
                _pantalla.value = PantallaBaja.Error(repo.causa(e))   // tiempo agotado = sin red, no cancelación (D4.2)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _pantalla.value = PantallaBaja.Error(repo.causa(e))
            }
        }
    }

    /** Botón rojo: si la sesión es de ≤ 10 min sigue; si no, pide volver a entrar con Google. */
    fun confirmar() {
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch {
            try {
                val reciente = ReingresoReciente.esReciente(repo.authTimeMs(), System.currentTimeMillis())
                if (reciente) ejecutar(uid) else _pantalla.value = PantallaBaja.Reingreso()
            } catch (e: TimeoutCancellationException) {
                _pantalla.value = PantallaBaja.Error(repo.causa(e))   // tiempo agotado = sin red, no cancelación (D4.2)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _pantalla.value = PantallaBaja.Error(repo.causa(e))
            }
        }
    }

    fun reingresar(actividad: Context, serverClientId: String) {
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch {
            when (ingreso.reautenticar(actividad, serverClientId)) {
                ResultadoIngreso.Ok -> ejecutar(uid)
                is ResultadoIngreso.Error -> _pantalla.value = PantallaBaja.Reingreso(errorReingreso = true)
            }
        }
    }

    /** «Reintentar» tras un error: la baja es idempotente, se repite desde el principio (la marca ya está puesta). */
    fun reintentar() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            // la cuenta de Auth ya no existe: la baja terminó
            _pantalla.value = PantallaBaja.Exito
            return
        }
        viewModelScope.launch { ejecutar(uid) }
    }

    private suspend fun ejecutar(uid: String) {
        // Ejecución única: si ya corre una (p. ej. la pantalla reabierta por la puerta al poner la marca), esta no arranca otra
        if (!BajaEnCurso.tomar()) {
            _pantalla.value = PantallaBaja.Progreso(EstadoBaja.EnCurso(com.cruceelmilagro.app.data.baja.Fase.MARCA, 0, 0))
            return
        }
        _pantalla.value = PantallaBaja.Progreso(EstadoBaja.EnCurso(com.cruceelmilagro.app.data.baja.Fase.MARCA, 0, 0))
        try {
            repo.ejecutar(uid) { estado ->
                when (estado) {
                    is EstadoBaja.EnCurso -> _pantalla.value = PantallaBaja.Progreso(estado)
                    EstadoBaja.Terminada -> { BajaEnCurso.marcarCompletada(); _pantalla.value = PantallaBaja.Exito }
                    is EstadoBaja.Fallida ->
                        _pantalla.value = if (estado.causa == ErrorBaja.SESION_ANTIGUA && estado.fase == null) PantallaBaja.Reingreso() else PantallaBaja.Error(estado.causa)
                    else -> Unit
                }
            }
        } catch (e: TimeoutCancellationException) {
            // el repositorio ya avisó `Fallida` (SIN_RED) por el callback (D4.2)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // el repositorio ya avisó `Fallida` por el callback
        } finally {
            BajaEnCurso.soltar()
        }
    }
}
