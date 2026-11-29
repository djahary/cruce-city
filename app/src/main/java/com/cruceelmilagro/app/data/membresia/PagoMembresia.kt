package com.cruceelmilagro.app.data.membresia

import com.google.firebase.firestore.DocumentSnapshot

/** Pago de membresía (`membresia_pagos/{operacion}`, contrato §6). Este mismo documento es el recibo cuando está aprobado. */
data class PagoMembresia(
    val operacion: String,
    val rol: RolMembresia,
    val nombre: String,
    val codigo: String,
    val monto: Double,
    val estado: String,            // Pendiente | Aprobado | Rechazado
    val creadoEnMs: Long,
    val motivo: String,
    val reciboNumero: Long?,
    val aprobadoEnMs: Long?,
    val periodoDesdeMs: Long?,
    val periodoHastaMs: Long?,
    val beneficiario: String
) {
    val aprobado: Boolean get() = estado == "Aprobado"
    val rechazado: Boolean get() = estado == "Rechazado"
    val pendiente: Boolean get() = estado == "Pendiente"
    val reciboTexto: String? get() = reciboNumero?.let { MembresiaLogica.reciboTexto(it) }

    companion object {
        fun desde(d: DocumentSnapshot): PagoMembresia? {
            val rol = when (d.getString("rol")) {
                "tienda" -> RolMembresia.TIENDA
                "taxi" -> RolMembresia.TAXI
                else -> return null
            }
            return PagoMembresia(
                operacion = d.getString("operacion") ?: d.id,
                rol = rol,
                nombre = d.getString("nombre").orEmpty(),
                codigo = d.getString("codigo").orEmpty(),
                monto = d.getDouble("monto") ?: 0.0,
                estado = d.getString("estado") ?: "Pendiente",
                creadoEnMs = d.getTimestamp("creadoEn")?.toDate()?.time ?: 0L,
                motivo = d.getString("motivo").orEmpty(),
                reciboNumero = d.getLong("reciboNumero"),
                aprobadoEnMs = d.getTimestamp("aprobadoEn")?.toDate()?.time,
                periodoDesdeMs = d.getTimestamp("periodoDesde")?.toDate()?.time,
                periodoHastaMs = d.getTimestamp("periodoHasta")?.toDate()?.time,
                beneficiario = d.getString("beneficiario").orEmpty()
            )
        }
    }
}
