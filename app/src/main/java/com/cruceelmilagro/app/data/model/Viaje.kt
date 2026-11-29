package com.cruceelmilagro.app.data.model

import com.google.firebase.firestore.GeoPoint

data class Viaje(
    val idViaje: String = "",
    val uidPasajero: String = "",
    val pasajeroNombre: String = "",
    val uidChofer: String = "",
    val origen: GeoPoint? = null,
    val destino: GeoPoint? = null,
    val estado: String = "Buscando",
    val precioEstimado: Double = 0.0,
    val precioPropuestoPasajero: Double = 0.0,
    val precioPropuestoChofer: Double = 0.0,
    val precioFinal: Double = 0.0,
    val origenNombre: String = "",
    val destinoNombre: String = "",
    val choferNombre: String = "",
    val choferPlaca: String = "",
    val choferVehiculo: String = "",
    val descripcion: String = "",
    val historialNegociacion: List<String> = emptyList(),
    val ultimoProponente: String = "",
    // Spec 010 (opción A): cada parte copia SU teléfono aquí; solo lo leen el pasajero, el chofer y el admin.
    val telefonoPasajero: String = "",
    val telefonoChofer: String = "",
    // Spec 029 (0025 §2): `""` = viaje abierto a todos los choferes (el valor de siempre); un uid = viaje DIRIGIDO a ese chofer, que es el único que lo
    // ve y lo acepta. Va siempre en los viajes nuevos (como la app escribe el viaje entero con `.set(viaje)`, basta este valor por defecto).
    // Solo el pasajero lo cambia (a `""` = «enviar a todos»); el chofer lo conserva tal cual al aceptar.
    val choferPreferido: String = ""
)
