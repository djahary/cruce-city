package com.cruceelmilagro.app.ui.itaxi

data class ChoferDisponible(
    val uid: String,
    val nombre: String,
    /** `choferVersion` del perfil (spec 022): la foto sale de `users/{uid}/imagenes/chofer` con caché por versión. */
    val fotoAvatar: String,
    val placa: String,
    val vehiculo: String,
    val averageRating: Double,
    val resenasCount: Int
)
