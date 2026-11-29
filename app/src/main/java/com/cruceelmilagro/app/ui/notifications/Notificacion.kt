package com.cruceelmilagro.app.ui.notifications

data class Notificacion(
    val id: String,
    val titulo: String,
    val descripcion: String,
    val fecha: String,
    val tipo: String, // "obra", "tienda", "alerta", "comunidad"
    var leida: Boolean = false
)
