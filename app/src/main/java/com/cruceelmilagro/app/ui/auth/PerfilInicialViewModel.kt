package com.cruceelmilagro.app.ui.auth

import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.auth.PerfilInicialLogica
import com.cruceelmilagro.app.data.model.User
import com.cruceelmilagro.app.ui.base.BaseViewModel
import com.cruceelmilagro.app.utils.datosPrivados
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

sealed class EstadoPerfilInicial {
    object Reposo : EstadoPerfilInicial()
    object Guardando : EstadoPerfilInicial()
    object Creado : EstadoPerfilInicial()
    /** Las reglas lo rechazaron (DNI repetido u otra causa: no lo dicen). */
    object Rechazado : EstadoPerfilInicial()
    object SinRed : EstadoPerfilInicial()
    /** La sesión se perdió: hay que volver a la bienvenida. */
    object SinSesion : EstadoPerfilInicial()
}

/**
 * Crea la cuenta: **un lote** de tres escrituras que las reglas se exigen entre sí (`users/{uid}`, `users/{uid}/privado/datos`,
 * `dnis/{dni}`), todo o nada. **La app no lee `dnis/{dni}`** (decisión 0021: no se puede enumerar DNI); si el lote se rechaza,
 * dice «No pudimos crear tu cuenta…» sin saber el motivo.
 */
@HiltViewModel
class PerfilInicialViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) : BaseViewModel() {

    private val _estado = MutableStateFlow<EstadoPerfilInicial>(EstadoPerfilInicial.Reposo)
    val estado: StateFlow<EstadoPerfilInicial> = _estado

    /** Nombre que trae la cuenta de Google, para prellenar (editable). */
    fun nombreDeGoogle(): String = auth.currentUser?.displayName.orEmpty()

    fun crear(datos: PerfilInicialLogica.Resultado) {
        if (!datos.valido || _estado.value is EstadoPerfilInicial.Guardando) return
        val usuario = auth.currentUser
        val uid = usuario?.uid
        val correo = usuario?.email
        if (uid == null || correo.isNullOrBlank()) {
            _estado.value = EstadoPerfilInicial.SinSesion
            return
        }
        _estado.value = EstadoPerfilInicial.Guardando
        viewModelScope.launch {
            try {
                val lote = firestore.batch()
                lote.set(firestore.collection("users").document(uid), User(uid = uid, nombre = datos.nombre, fechaRegistro = Timestamp.now()))
                lote.set(
                    firestore.datosPrivados(uid), mapOf(
                        "dni" to datos.dni,
                        "telefono" to datos.telefono,
                        "correo" to correo,
                        "avisoVersion" to PerfilInicialLogica.AVISO_VERSION,
                        "avisoEn" to FieldValue.serverTimestamp()
                    )
                )
                lote.set(
                    firestore.collection("dnis").document(datos.dni),
                    mapOf("uid" to uid, "creadoEn" to FieldValue.serverTimestamp())
                )
                withTimeout(TIEMPO_ESCRITURA_MS) { lote.commit().await() }
                _estado.value = EstadoPerfilInicial.Creado
            } catch (e: CancellationException) {
                if (e is kotlinx.coroutines.TimeoutCancellationException) _estado.value = EstadoPerfilInicial.SinRed else throw e
            } catch (e: FirebaseFirestoreException) {
                _estado.value = when (e.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED -> EstadoPerfilInicial.Rechazado
                    FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> EstadoPerfilInicial.SinRed
                    else -> EstadoPerfilInicial.Rechazado
                }
            } catch (e: Exception) {
                _estado.value = EstadoPerfilInicial.Rechazado
            }
        }
    }

    fun mensajeVisto() {
        val e = _estado.value
        if (e is EstadoPerfilInicial.Rechazado || e is EstadoPerfilInicial.SinRed) _estado.value = EstadoPerfilInicial.Reposo
    }

    private companion object {
        /** Sin red el lote queda en cola y `commit()` no termina: se avisa en vez de esperar sin fin. */
        const val TIEMPO_ESCRITURA_MS = 20_000L
    }
}
