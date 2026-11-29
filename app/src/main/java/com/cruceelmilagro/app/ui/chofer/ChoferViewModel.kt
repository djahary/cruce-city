package com.cruceelmilagro.app.ui.chofer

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

data class ViajeSolicitud(
    val id: String,
    val pasajeroNombre: String,
    val origen: String,
    val destino: String,
    val precio: Double,
    val distanciaStr: String,
    val precioPropuestoPasajero: Double = 0.0,
    val precioPropuestoChofer: Double = 0.0,
    val ultimoProponente: String = "",
    val estado: String = "",
    val historialNegociacion: List<String> = emptyList()
)

data class ChoferState(
    val isDisponible: Boolean = false,
    val gananciasHoy: Double = 0.0,
    val viajesHoy: Int = 0,
    val solicitudes: List<ViajeSolicitud> = emptyList(),
    // true cuando el chofer ya tiene un viaje aceptado/en camino (no puede aceptar otro).
    val hasActiveTrip: Boolean = false,
    // true cuando la escucha de viajes falló (0030, prompt 33): la pantalla lo dice en vez de mostrar «sin solicitudes».
    val errorViajes: Boolean = false
)

@HiltViewModel
class ChoferViewModel @Inject constructor(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val notificationsRepository: com.cruceelmilagro.app.ui.notifications.NotificationsRepository
) : ViewModel() {

    /** Mi teléfono (de users/{uid}/privado/datos), para copiarlo en el viaje al aceptar o contraofertar (spec 010). */
    private var telefonoPropio: String = ""

    init {
        val uid = auth.currentUser?.uid
        if (uid != null) viewModelScope.launch { telefonoPropio = db.miTelefono(uid) }
    }

    private val _choferState = MutableStateFlow(ChoferState())
    val choferState: StateFlow<ChoferState> = _choferState

    private var viajesListener: ListenerRegistration? = null

    fun toggleDisponibilidad(disponible: Boolean) {
        _choferState.value = _choferState.value.copy(isDisponible = disponible)
        
        if (disponible) {
            startListeningViajes()
        } else {
            viajesListener?.remove()
            viajesListener = null
            _choferState.value = _choferState.value.copy(solicitudes = emptyList(), errorViajes = false)
        }
    }

    /** «Reintentar» tras un error de la escucha de viajes: vuelve a escuchar si el chofer sigue disponible. */
    fun reintentarViajes() {
        _choferState.value = _choferState.value.copy(errorViajes = false)
        if (_choferState.value.isDisponible) startListeningViajes()
    }

    private fun startListeningViajes() {
        viajesListener?.remove()
        // Spec 029 (0025 §2): las reglas rechazan listar TODOS los viajes; el chofer pide los abiertos (`""`) y los dirigidos a él.
        // Un viaje sin el campo `choferPreferido` (no hay: la base se limpia en la 020) no aparece en este filtro.
        val miUid = auth.currentUser?.uid ?: return
        viajesListener = db.collection("viajes")
            .whereIn("choferPreferido", listOf("", miUid))
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    android.util.Log.e("ChoferViewModel", "Error al escuchar los viajes: ", error)
                    _choferState.value = _choferState.value.copy(errorViajes = true)
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val list = snapshot.toObjects(Viaje::class.java)
                    val currentUid = auth.currentUser?.uid ?: "mock_driver"

                    // ¿El chofer ya tiene un viaje activo (aceptado o en camino)?
                    val viajeActivo = list.firstOrNull { viaje ->
                        viaje.uidChofer == currentUid &&
                        viaje.uidPasajero != currentUid &&
                        (viaje.estado == "Aceptado" || viaje.estado == "EnCamino")
                    }

                    // Con un viaje activo SOLO se muestra ese viaje (no se aceptan otros).
                    // Sin viaje activo, se muestran las solicitudes pendientes y negociaciones propias.
                    val visibles = if (viajeActivo != null) {
                        listOf(viajeActivo)
                    } else {
                        list.filter { viaje ->
                            viaje.uidPasajero != currentUid && (
                                ((viaje.estado == "Solicitado" || viaje.estado == "ContraofertaPasajero") && (viaje.uidChofer.isEmpty() || viaje.uidChofer == currentUid)) ||
                                (viaje.estado == "ContraofertaChofer" && viaje.uidChofer == currentUid)
                            )
                        }
                    }

                    val solicitudes = visibles.map { viaje ->
                        ViajeSolicitud(
                            id = viaje.idViaje,
                            pasajeroNombre = viaje.pasajeroNombre.ifBlank { "Ciudadano" },
                            origen = viaje.origenNombre.ifBlank { "Cruce el Milagro" },
                            destino = viaje.destinoNombre,
                            precio = if (viaje.precioFinal > 0) viaje.precioFinal else (if (viaje.ultimoProponente == "Chofer") viaje.precioPropuestoChofer else viaje.precioPropuestoPasajero),
                            distanciaStr = "A 1.2 km",
                            precioPropuestoPasajero = viaje.precioPropuestoPasajero,
                            precioPropuestoChofer = viaje.precioPropuestoChofer,
                            ultimoProponente = viaje.ultimoProponente,
                            estado = viaje.estado,
                            historialNegociacion = viaje.historialNegociacion
                        )
                    }

                    _choferState.value = _choferState.value.copy(
                        solicitudes = solicitudes,
                        hasActiveTrip = viajeActivo != null,
                        errorViajes = false
                    )
                }
            }
    }
    
    fun aceptarViaje(viajeId: String, precio: Double, onResult: ((Boolean, String) -> Unit)? = null) {
        val currentUid = auth.currentUser?.uid ?: "mock_driver"

        // Bloqueo: un chofer no puede aceptar un segundo viaje teniendo uno activo.
        if (_choferState.value.hasActiveTrip) {
            onResult?.invoke(false, "Ya tienes un viaje activo. Finalízalo antes de aceptar otro.")
            return
        }
        // Bloqueo optimista para evitar aceptar dos viajes con toques muy rápidos.
        _choferState.value = _choferState.value.copy(hasActiveTrip = true)

        db.collection("users").document(currentUid).get().addOnSuccessListener { userDoc ->
            val realName = userDoc.getString("nombre")
                ?: auth.currentUser?.displayName
                ?: "Chofer iTaxi"

            db.collection("solicitudes_chofer").document(currentUid).get().addOnSuccessListener { solicDoc ->
                val realPlaca = solicDoc.getString("placa") ?: ""
                val modelo = solicDoc.getString("modelo") ?: ""
                val color = solicDoc.getString("color") ?: ""
                val realVehiculo = if (modelo.isNotEmpty() || color.isNotEmpty()) {
                    "$modelo $color".trim()
                } else {
                    ""
                }

                val viajeRef = db.collection("viajes").document(viajeId)
                // Transacción atómica: solo se acepta si nadie más lo tomó.
                db.runTransaction { tx ->
                    val snap = tx.get(viajeRef)
                    val viaje = snap.toObject(Viaje::class.java)
                        ?: throw com.google.firebase.firestore.FirebaseFirestoreException(
                            "no_existe", com.google.firebase.firestore.FirebaseFirestoreException.Code.ABORTED)

                    val yaTomado = viaje.estado == "Aceptado" || viaje.estado == "EnCamino" ||
                            viaje.estado == "Finalizado" ||
                            (viaje.uidChofer.isNotEmpty() && viaje.uidChofer != currentUid)
                    if (yaTomado) {
                        throw com.google.firebase.firestore.FirebaseFirestoreException(
                            "ya_tomado", com.google.firebase.firestore.FirebaseFirestoreException.Code.ABORTED)
                    }

                    val hist = viaje.historialNegociacion.toMutableList().apply {
                        add("Chofer aceptó la oferta de S/ %.2f".format(precio))
                    }
                    val updatedViaje = viaje.copy(
                        estado = "Aceptado",
                        uidChofer = currentUid,
                        choferNombre = realName,
                        choferPlaca = realPlaca,
                        choferVehiculo = realVehiculo,
                        precioFinal = precio,
                        historialNegociacion = hist,
                        ultimoProponente = "Chofer",
                        telefonoChofer = telefonoPropio
                    )
                    tx.set(viajeRef, updatedViaje)
                    viaje // devolvemos el viaje original (para el uidPasajero)
                }.addOnSuccessListener { viaje ->
                    notificationsRepository.sendNotification(
                        peerUid = viaje.uidPasajero,
                        titulo = "¡Tu viaje de iTaxi fue aceptado! 🛺",
                        descripcion = "El chofer $realName ha aceptado tu tarifa de S/ %.2f y va en camino. Placa: $realPlaca.".format(precio),
                        tipo = "itaxi"
                    )
                    _choferState.value = _choferState.value.copy(
                        viajesHoy = _choferState.value.viajesHoy + 1,
                        gananciasHoy = _choferState.value.gananciasHoy + precio
                    )
                    onResult?.invoke(true, "Viaje aceptado")
                }.addOnFailureListener {
                    // Revertir el bloqueo optimista si no se pudo aceptar.
                    _choferState.value = _choferState.value.copy(hasActiveTrip = false)
                    onResult?.invoke(false, "Otro chofer ya tomó este viaje.")
                }
            }.addOnFailureListener {
                _choferState.value = _choferState.value.copy(hasActiveTrip = false)
                onResult?.invoke(false, "No se pudo aceptar el viaje. Intenta de nuevo.")
            }
        }.addOnFailureListener {
            _choferState.value = _choferState.value.copy(hasActiveTrip = false)
            onResult?.invoke(false, "No se pudo aceptar el viaje. Intenta de nuevo.")
        }
    }

    fun contraofertarChofer(viajeId: String, precioContraoferta: Double) {
        val currentUid = auth.currentUser?.uid ?: "mock_driver"
        
        db.collection("users").document(currentUid).get().addOnSuccessListener { userDoc ->
            val realName = userDoc.getString("nombre") 
                ?: auth.currentUser?.displayName 
                ?: "Chofer iTaxi"
                
            db.collection("solicitudes_chofer").document(currentUid).get().addOnSuccessListener { solicDoc ->
                val realPlaca = solicDoc.getString("placa") ?: ""
                val modelo = solicDoc.getString("modelo") ?: ""
                val color = solicDoc.getString("color") ?: ""
                val realVehiculo = if (modelo.isNotEmpty() || color.isNotEmpty()) {
                    "$modelo $color".trim()
                } else {
                    ""
                }
                
                val nuevoHistorialMessage = "Chofer contraofertó: S/ %.2f".format(precioContraoferta)
                db.collection("viajes").document(viajeId).get().addOnSuccessListener { snapshot ->
                    val viaje = snapshot.toObject(Viaje::class.java)
                    if (viaje != null) {
                        val hist = viaje.historialNegociacion.toMutableList().apply {
                            add(nuevoHistorialMessage)
                        }
                        val updatedViaje = viaje.copy(
                            estado = "ContraofertaChofer",
                            uidChofer = currentUid,
                            choferNombre = realName,
                            choferPlaca = realPlaca,
                            choferVehiculo = realVehiculo,
                            precioPropuestoChofer = precioContraoferta,
                            historialNegociacion = hist,
                            ultimoProponente = "Chofer",
                            telefonoChofer = telefonoPropio
                        )
                        db.collection("viajes").document(viajeId).set(updatedViaje).addOnSuccessListener {
                            notificationsRepository.sendNotification(
                                peerUid = viaje.uidPasajero,
                                titulo = "iTaxi: Nueva oferta de viaje 🛺",
                                descripcion = "El chofer $realName te ha contraofertado S/ %.2f.".format(precioContraoferta),
                                tipo = "itaxi"
                            )
                        }
                    }
                }
            }
        }
    }

    fun finalizarViaje(viajeId: String) {
        db.collection("viajes").document(viajeId).get().addOnSuccessListener { snapshot ->
            val viaje = snapshot.toObject(Viaje::class.java)
            if (viaje != null) {
                db.collection("viajes").document(viajeId).update("estado", "Finalizado").addOnSuccessListener {
                    notificationsRepository.sendNotification(
                        peerUid = viaje.uidPasajero,
                        titulo = "¡Viaje finalizado! 🛺",
                        descripcion = "Llegaste a tu destino. Gracias por viajar con iTaxi. ¡Califícanos hoy!",
                        tipo = "itaxi"
                    )
                }
            }
        }
    }

    fun refreshViajes() {
        if (_choferState.value.isDisponible) {
            startListeningViajes()
        }
    }

    /**
     * Asegura que el listener en tiempo real esté activo al abrir el panel
     * cuando el chofer ya está disponible (las solicitudes se actualizan solas).
     */
    fun ensureListening(disponible: Boolean) {
        if (disponible) {
            if (!_choferState.value.isDisponible) {
                _choferState.value = _choferState.value.copy(isDisponible = true)
            }
            if (viajesListener == null) {
                startListeningViajes()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        viajesListener?.remove()
    }
}