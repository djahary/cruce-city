package com.cruceelmilagro.app.data.model

import com.google.firebase.Timestamp

data class User(
    val uid: String = "",
    val nombre: String = "",
    val esVendedor: Boolean = false,
    val esChofer: Boolean = false,
    val esAdmin: Boolean = false,
    val fechaRegistro: Timestamp? = null
)
