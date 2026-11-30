package com.mypk2.myapplication.data.carteles

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

/** `carteles/{id}` (decisión 0034): `titulo`, `desde`/`hasta` (timestamps), `activo`, `imagenVersion` y `destino`. La imagen vive en `imagenes/completa`. */
data class Cartel(
    val id: String,
    val titulo: String,
    val desde: Long,
    val hasta: Long,
    val activo: Boolean,
    val imagenVersion: String,
    val destino: String,
) {
    fun estado(ahora: Long): CartelReglas.Estado = CartelReglas.estado(activo, desde, hasta, ahora)
    fun rango() = CartelReglas.Rango(id, activo, desde, hasta)

    companion object {
        fun from(d: DocumentSnapshot) = Cartel(
            id = d.id,
            titulo = d.getString("titulo").orEmpty(),
            desde = (d.get("desde") as? Timestamp)?.toDate()?.time ?: 0L,
            hasta = (d.get("hasta") as? Timestamp)?.toDate()?.time ?: 0L,
            activo = d.getBoolean("activo") ?: false,
            imagenVersion = d.getString("imagenVersion").orEmpty(),
            destino = d.getString("destino").orEmpty(),
        )
    }
}
