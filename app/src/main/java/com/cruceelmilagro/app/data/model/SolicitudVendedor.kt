package com.cruceelmilagro.app.data.model

data class SolicitudVendedor(
    val uidUsuario: String = "",
    val nombreNegocio: String = "",
    val dni: String = "",
    val descripcionNegocio: String = "",
    val estado: String = "Pendiente"
)
