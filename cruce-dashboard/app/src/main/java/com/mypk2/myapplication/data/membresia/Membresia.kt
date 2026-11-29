package com.mypk2.myapplication.data.membresia

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.mypk2.myapplication.data.Usuario

/**
 * Modelos de la membresía (spec 023, «Contrato de campos» de `sdd/specs/023-membresia/spec.md`).
 * Las fechas del contrato son `Timestamp` en Firestore; aquí viven como milisegundos (`Long`, 0 = no hay) y solo
 * [MembresiaRepo] vuelve a convertirlas a `Timestamp` al escribir.
 */

/** Los dos roles con membresía; una persona con ambos tiene dos cuentas independientes. */
enum class RolMembresia(val clave: String, val etiqueta: String, val campoVence: String) {
    TIENDA("tienda", "Tienda", "venceTienda"),
    TAXI("taxi", "Taxi", "venceTaxi");

    companion object {
        fun deClave(clave: String?): RolMembresia? = entries.firstOrNull { it.clave == clave }
    }
}

/** Estados de un pago en `membresia_pagos`. */
object EstadoPago {
    const val PENDIENTE = "Pendiente"
    const val APROBADO = "Aprobado"
    const val RECHAZADO = "Rechazado"
}

/** Tope de caracteres de la imagen (QR o captura) en base64, tal como se guarda. */
const val TOPE_IMAGEN = 300_000

/** Timestamp de Firestore, `Date`, número o nada → milisegundos (0 si no hay). */
fun aMs(v: Any?): Long = when (v) {
    null -> 0L
    is Timestamp -> v.seconds * 1000L + v.nanoseconds / 1_000_000
    is java.util.Date -> v.time
    is Double -> if (v.isFinite()) v.toLong() else 0L
    is Number -> v.toLong()
    else -> 0L
}

/** Quita el prefijo `data:image/…;base64,` si lo trae: el contrato guarda base64 SIN prefijo y se tolera el viejo formato. */
fun sinPrefijoBase64(texto: String): String {
    if (!texto.startsWith("data:")) return texto
    val i = texto.indexOf("base64,")
    return if (i >= 0) texto.substring(i + "base64,".length) else texto
}

/** `appConfig/membresia` normalizada. `cobroDesde` es nulo si falta (nunca empieza). */
data class MembresiaConfig(
    val habilitada: Boolean,
    val cobroDesde: Long?,
    val precioTienda: Double,
    val precioTaxi: Double,
    val duracionDias: Int,
    val graciaDias: Int,
    val diasGratisNuevas: Int,
) {
    fun precioDe(rol: RolMembresia): Double = if (rol == RolMembresia.TIENDA) precioTienda else precioTaxi

    companion object {
        /** Valores por defecto del contrato (formulario del primer uso): cobro apagado. */
        val PorDefecto = MembresiaConfig(false, null, 10.0, 8.0, 30, 0, 7)

        private fun entero(v: Any?, porDefecto: Int): Int =
            if (v is Number && v.toDouble() == Math.floor(v.toDouble()) && v.toDouble().isFinite()) v.toInt() else porDefecto

        private fun decimal(v: Any?): Double = if (v is Number && v.toDouble().isFinite()) v.toDouble() else 0.0

        /** Datos crudos de Firestore (o nulo si el documento no existe) → configuración. */
        fun desde(datos: Map<String, Any?>?): MembresiaConfig? {
            if (datos == null) return null
            val desde = datos["cobroDesde"]
            return MembresiaConfig(
                habilitada = datos["habilitada"] == true,
                cobroDesde = if (desde == null) null else aMs(desde),
                precioTienda = decimal(datos["precioTienda"]),
                precioTaxi = decimal(datos["precioTaxi"]),
                duracionDias = entero(datos["duracionDias"], 30),
                graciaDias = entero(datos["graciaDias"], 0),
                diasGratisNuevas = entero(datos["diasGratisNuevas"], 7),
            )
        }
    }
}

/** `membresia_cobro/actual`: QR sin prefijo, beneficiario e instrucciones (sin teléfonos). */
data class MembresiaCobro(val qrYape: String, val beneficiario: String, val instrucciones: String) {
    companion object {
        val Vacio = MembresiaCobro("", "", "")
        fun desde(datos: Map<String, Any?>?): MembresiaCobro? = datos?.let {
            MembresiaCobro(
                qrYape = sinPrefijoBase64(it["qrYape"] as? String ?: ""),
                beneficiario = it["beneficiario"] as? String ?: "",
                instrucciones = it["instrucciones"] as? String ?: "",
            )
        }
    }
}

/** Documento de `membresia_pagos` (id = número de operación). */
data class PagoMembresia(
    val id: String,
    val uid: String,
    val nombre: String,
    val rol: String,
    val codigo: String,
    val monto: Double,
    val operacion: String,
    val captura: String,
    val estado: String,
    val motivo: String,
    val creadoEn: Long,
    val reciboNumero: Long?,
    val aprobadoEn: Long,
    val periodoDesde: Long,
    val periodoHasta: Long,
    val aprobadoPor: String,
    val beneficiario: String,
) {
    val rolMembresia: RolMembresia? get() = RolMembresia.deClave(rol)

    companion object {
        fun desde(id: String, d: Map<String, Any?>): PagoMembresia = PagoMembresia(
            id = id,
            uid = d["uid"] as? String ?: "",
            nombre = d["nombre"] as? String ?: "",
            rol = d["rol"] as? String ?: "",
            codigo = d["codigo"] as? String ?: "",
            monto = (d["monto"] as? Number)?.toDouble() ?: 0.0,
            operacion = d["operacion"] as? String ?: id,
            captura = sinPrefijoBase64(d["captura"] as? String ?: ""),
            estado = d["estado"] as? String ?: "",
            motivo = d["motivo"] as? String ?: "",
            creadoEn = aMs(d["creadoEn"]),
            reciboNumero = (d["reciboNumero"] as? Number)?.toLong()?.takeIf { it >= 1 },
            aprobadoEn = aMs(d["aprobadoEn"]),
            periodoDesde = aMs(d["periodoDesde"]),
            periodoHasta = aMs(d["periodoHasta"]),
            aprobadoPor = d["aprobadoPor"] as? String ?: "",
            beneficiario = d["beneficiario"] as? String ?: "",
        )

        fun from(s: DocumentSnapshot): PagoMembresia = desde(s.id, s.data.orEmpty())
    }
}

/** Documento de `membresia_ajustes` (ajuste manual o regalo de bienvenida). */
data class AjusteMembresia(
    val id: String,
    val uid: String,
    val rol: String,
    val tipo: String,
    val dias: Int,
    val motivo: String,
    val venceAnterior: Long,
    val venceNuevo: Long,
    val adminUid: String,
    val fecha: Long,
) {
    companion object {
        fun desde(id: String, d: Map<String, Any?>): AjusteMembresia = AjusteMembresia(
            id = id,
            uid = d["uid"] as? String ?: "",
            rol = d["rol"] as? String ?: "",
            tipo = d["tipo"] as? String ?: "",
            dias = (d["dias"] as? Number)?.toInt() ?: 0,
            motivo = d["motivo"] as? String ?: "",
            venceAnterior = aMs(d["venceAnterior"]),
            venceNuevo = aMs(d["venceNuevo"]),
            adminUid = d["adminUid"] as? String ?: "",
            fecha = aMs(d["fecha"]),
        )

        fun from(s: DocumentSnapshot): AjusteMembresia = desde(s.id, s.data.orEmpty())
    }
}

/** Una fila por (cuenta, rol): quien tiene los dos roles aparece dos veces. */
data class CuentaMembresia(
    val uid: String,
    val nombre: String,
    val negocio: String,
    val rol: RolMembresia,
    val venceX: Long,
)

/** Qué tiene cada cuenta con rol: una fila por rol. */
fun cuentasConRol(usuarios: List<Usuario>): List<CuentaMembresia> = buildList {
    for (u in usuarios) {
        val nombre = u.nombre.ifBlank { "Vecino sin nombre" }
        if (u.esVendedor) add(CuentaMembresia(u.id, nombre, u.nombreNegocio, RolMembresia.TIENDA, u.venceTienda))
        if (u.esChofer) add(CuentaMembresia(u.id, nombre, u.nombreNegocio, RolMembresia.TAXI, u.venceTaxi))
    }
}
