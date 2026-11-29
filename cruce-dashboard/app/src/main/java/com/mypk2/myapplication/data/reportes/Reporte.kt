package com.mypk2.myapplication.data.reportes

import com.google.firebase.firestore.DocumentSnapshot
import com.mypk2.myapplication.data.membresia.aMs

/**
 * `reportes_app/{id}` (spec 025, plan-seguridad.md §1.1): 11 campos al crear y 13 tras el primer cambio. Las fechas viven en
 * milisegundos. **Tolerante**: lo que falte o tenga otro tipo queda en su valor neutro (no rompe la lista). El teléfono NO está
 * aquí: nunca se copia al reporte (se lee aparte de `users/{uid}/privado/datos`).
 */
data class ReporteApp(
    val id: String,
    val uid: String,
    val nombre: String,
    val categoria: String,
    val descripcion: String,
    val appVersionName: String,
    val appVersionCode: Int,
    val androidSdk: Int,
    val modelo: String,
    val tieneCaptura: Boolean,
    val estado: String,
    val creadoEn: Long,
    val actualizadoEn: Long,
    val actualizadoPor: String,
) {
    val estadoReporte: EstadoReporte? get() = EstadoReporte.deCodigo(estado)

    companion object {
        private fun texto(v: Any?): String = v as? String ?: ""
        private fun entero(v: Any?): Int = if (v is Number && v.toDouble().isFinite() && v.toDouble() == Math.floor(v.toDouble())) v.toInt() else 0

        fun desde(id: String, d: Map<String, Any?>?): ReporteApp {
            val m = d.orEmpty()
            return ReporteApp(
                id = id,
                uid = texto(m["uid"]),
                nombre = texto(m["nombre"]),
                categoria = texto(m["categoria"]),
                descripcion = texto(m["descripcion"]),
                appVersionName = texto(m["appVersionName"]),
                appVersionCode = entero(m["appVersionCode"]),
                androidSdk = entero(m["androidSdk"]),
                modelo = texto(m["modelo"]),
                tieneCaptura = m["tieneCaptura"] == true,
                estado = texto(m["estado"]),
                creadoEn = aMs(m["creadoEn"]),
                actualizadoEn = aMs(m["actualizadoEn"]),
                actualizadoPor = texto(m["actualizadoPor"]),
            )
        }

        fun from(s: DocumentSnapshot): ReporteApp = desde(s.id, s.data)
    }
}
