package com.cruceelmilagro.app.ui.itaxi

import com.cruceelmilagro.app.utils.miTelefono

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.model.Viaje
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class ITaxiState {
    object Idle : ITaxiState()
    data class Cotizado(val precio: Double, val minutos: Int) : ITaxiState()
    data class Buscando(val viaje: Viaje) : ITaxiState()
    data class ContraofertaRecibida(val viaje: Viaje) : ITaxiState()
    data class EnCamino(val nombreChofer: String, val placa: String, val viaje: Viaje) : ITaxiState()
    data class CalificarChofer(val uidChofer: String, val nombreChofer: String) : ITaxiState()
}

@HiltViewModel
class ITaxiViewModel @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository
) : ViewModel() {

    private val _viajeState = MutableStateFlow<ITaxiState>(ITaxiState.Idle)
    val viajeState: StateFlow<ITaxiState> = _viajeState

    private var viajeListener: ListenerRegistration? = null
    var currentPrecioPropuesto: Double = 4.50
        private set

    private val currentUid: String
        get() = auth.currentUser?.uid ?: "mock_passenger"

    /** Mi teléfono (de users/{uid}/privado/datos), para copiarlo en el viaje (spec 010). Lo usa también el mapa del chofer. */
    var telefonoPropio: String = ""
        private set

    init {
        val uid = auth.currentUser?.uid
        if (uid != null) viewModelScope.launch { telefonoPropio = db.miTelefono(uid) }
    }

    fun resetViaje() {
        _viajeState.value = ITaxiState.Idle
        viajeListener?.remove()
        viajeListener = null
    }

    fun updatePrecioPropuesto(nuevoPrecio: Double) {
        currentPrecioPropuesto = nuevoPrecio
        val state = _viajeState.value
        if (state is ITaxiState.Cotizado) {
            _viajeState.value = ITaxiState.Cotizado(nuevoPrecio, state.minutos)
        }
    }

    fun calcularRuta(destino: String) {
        if (destino.isNotBlank()) {
            // El tiempo se recalcula con la ruta real (actualizarTiempoEstimado).
            val previo = (_viajeState.value as? ITaxiState.Cotizado)?.minutos ?: 6
            _viajeState.value = ITaxiState.Cotizado(precio = currentPrecioPropuesto, minutos = previo)
        } else {
            _viajeState.value = ITaxiState.Idle
        }
    }

    /** Actualiza el tiempo estimado de llegada calculado desde la ruta real (por distancia). */
    fun actualizarTiempoEstimado(minutos: Int) {
        val state = _viajeState.value
        if (state is ITaxiState.Cotizado) {
            _viajeState.value = ITaxiState.Cotizado(state.precio, minutos.coerceAtLeast(1))
        }
    }

    fun solicitarMototaxi(
        destinoStr: String,
        origenGeo: com.google.firebase.firestore.GeoPoint?,
        destinoGeo: com.google.firebase.firestore.GeoPoint?,
        descripcionStr: String,
        /** Spec 029: si viene un uid, el viaje nace DIRIGIDO a ese chofer (`choferPreferido`); `""` = abierto a todos. */
        choferPreferido: String = ""
    ) {
        val uid = currentUid
        db.collection("users").document(uid).get().addOnSuccessListener { doc ->
            val realName = doc.getString("nombre") ?: auth.currentUser?.displayName ?: "Ciudadano"
            val viaje = Viaje(
                idViaje = uid,
                uidPasajero = uid,
                pasajeroNombre = realName,
                // Un viaje dirigido nace SIN chofer asignado (`uidChofer = ""`): el chofer preferido es quien lo toma al aceptar (reglas de la 029)
                uidChofer = "",
                choferPreferido = choferPreferido,
                origen = origenGeo,
                destino = destinoGeo,
                origenNombre = "Cruce el Milagro",
                destinoNombre = destinoStr,
                descripcion = descripcionStr,
                estado = "Solicitado",
                precioEstimado = 4.50,
                precioPropuestoPasajero = currentPrecioPropuesto,
                historialNegociacion = listOf("Pasajero propuso: S/ %.2f".format(currentPrecioPropuesto)),
                ultimoProponente = "Pasajero",
                telefonoPasajero = telefonoPropio
            )
            
            _viajeState.value = ITaxiState.Buscando(viaje)
            db.collection("viajes").document(uid).set(viaje)
            listenToViaje(uid)
        }.addOnFailureListener {
            val viaje = Viaje(
                idViaje = uid,
                uidPasajero = uid,
                pasajeroNombre = auth.currentUser?.displayName ?: "Ciudadano",
                // Un viaje dirigido nace SIN chofer asignado (`uidChofer = ""`): el chofer preferido es quien lo toma al aceptar (reglas de la 029)
                uidChofer = "",
                choferPreferido = choferPreferido,
                origen = origenGeo,
                destino = destinoGeo,
                origenNombre = "Cruce el Milagro",
                destinoNombre = destinoStr,
                descripcion = descripcionStr,
                estado = "Solicitado",
                precioEstimado = 4.50,
                precioPropuestoPasajero = currentPrecioPropuesto,
                historialNegociacion = listOf("Pasajero propuso: S/ %.2f".format(currentPrecioPropuesto)),
                ultimoProponente = "Pasajero",
                telefonoPasajero = telefonoPropio
            )
            
            _viajeState.value = ITaxiState.Buscando(viaje)
            db.collection("viajes").document(uid).set(viaje)
            listenToViaje(uid)
        }
    }

    fun listenToViaje(viajeId: String) {
        viajeListener?.remove()
        viajeListener = db.collection("viajes").document(viajeId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val viaje = snapshot?.toObject(Viaje::class.java)
                if (viaje != null) {
                    when (viaje.estado) {
                        "Solicitado" -> {
                            _viajeState.value = ITaxiState.Buscando(viaje)
                        }
                        "ContraofertaChofer" -> {
                            _viajeState.value = ITaxiState.ContraofertaRecibida(viaje)
                        }
                        "ContraofertaPasajero" -> {
                            _viajeState.value = ITaxiState.Buscando(viaje)
                        }
                        "Aceptado", "EnCamino" -> {
                            _viajeState.value = ITaxiState.EnCamino(
                                nombreChofer = viaje.choferNombre.ifBlank { "Chofer iTaxi" },
                                placa = viaje.choferPlaca,
                                viaje = viaje
                            )
                        }
                        "Cancelado", "Finalizado" -> {
                            val uid = viaje.uidChofer
                            val nombre = viaje.choferNombre.ifBlank { "Chofer iTaxi" }
                            if (uid.isNotEmpty()) {
                                _viajeState.value = ITaxiState.CalificarChofer(uid, nombre)
                            } else {
                                resetViaje()
                            }
                        }
                    }
                }
            }
    }

    fun aceptarContraoferta() {
        val state = _viajeState.value
        val viaje = when (state) {
            is ITaxiState.ContraofertaRecibida -> state.viaje
            is ITaxiState.Buscando -> state.viaje
            else -> return
        }
        
        val precio = viaje.precioPropuestoChofer
        val nuevoHistorial = viaje.historialNegociacion.toMutableList().apply {
            add("Pasajero aceptó la oferta de S/ %.2f".format(precio))
        }
        
        val viajeActualizado = viaje.copy(
            estado = "Aceptado",
            precioFinal = precio,
            historialNegociacion = nuevoHistorial,
            ultimoProponente = "Pasajero"
        )
        
        db.collection("viajes").document(viaje.idViaje).set(viajeActualizado).addOnSuccessListener {
            if (viaje.uidChofer.isNotEmpty()) {
                notificationsRepository.sendNotification(
                    peerUid = viaje.uidChofer,
                    titulo = "¡Cliente aceptó tu oferta! 🛺",
                    descripcion = "El cliente ${viaje.pasajeroNombre} aceptó tu tarifa de S/ %.2f. ¡Inicia el viaje!".format(precio),
                    tipo = "itaxi"
                )
            }
        }
    }

    fun contraofertarPasajero(precio: Double) {
        val state = _viajeState.value
        val viaje = when (state) {
            is ITaxiState.ContraofertaRecibida -> state.viaje
            is ITaxiState.Buscando -> state.viaje
            else -> return
        }
        
        val nuevoHistorial = viaje.historialNegociacion.toMutableList().apply {
            add("Pasajero contraofertó: S/ %.2f".format(precio))
        }
        
        val viajeActualizado = viaje.copy(
            estado = "ContraofertaPasajero",
            precioPropuestoPasajero = precio,
            historialNegociacion = nuevoHistorial,
            ultimoProponente = "Pasajero"
        )
        
        db.collection("viajes").document(viaje.idViaje).set(viajeActualizado).addOnSuccessListener {
            if (viaje.uidChofer.isNotEmpty()) {
                notificationsRepository.sendNotification(
                    peerUid = viaje.uidChofer,
                    titulo = "iTaxi: Nueva oferta de cliente 🛺",
                    descripcion = "El cliente ${viaje.pasajeroNombre} te ha contraofertado S/ %.2f.".format(precio),
                    tipo = "itaxi"
                )
            }
        }
    }

    fun cancelarViaje() {
        val state = _viajeState.value
        val viajeId = when (state) {
            is ITaxiState.Buscando -> state.viaje.idViaje
            is ITaxiState.ContraofertaRecibida -> state.viaje.idViaje
            is ITaxiState.EnCamino -> state.viaje.idViaje
            else -> null
        }
        
        if (viajeId != null) {
            db.collection("viajes").document(viajeId).update("estado", "Cancelado")
        }
        
        if (state is ITaxiState.EnCamino) {
            val uid = state.viaje.uidChofer
            val nombre = state.nombreChofer
            _viajeState.value = ITaxiState.CalificarChofer(uid, nombre)
        } else {
            resetViaje()
        }
    }

    override fun onCleared() {
        super.onCleared()
        viajeListener?.remove()
    }
}