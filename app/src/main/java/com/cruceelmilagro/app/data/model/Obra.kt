package com.cruceelmilagro.app.data.model

import com.google.firebase.Timestamp

data class Obra(
    val idObra: String = "",
    val titulo: String = "",
    val descripcion: String = "",
    val estado: String = "",
    val fechaActualizacion: Timestamp? = null,
    val imagenUrl: String = ""
)
