package com.mypk2.myapplication.data.solicitudes

/**
 * Spec 026/027 · estado de una solicitud de chofer o de vendedor. Módulo PURO.
 *
 * Con la decisión 0026 (punto 13) una solicitud de vendedor **aprobada ya no se borra**: se queda con `estado: "Aprobado"` (y, si después se
 * le quita el rol, `"Baja"`; spec 031). Por eso las listas y los conteos de «por aprobar» deben mirar SOLO las `Pendiente`.
 */
object EstadoSolicitud {
    const val PENDIENTE = "Pendiente"
    const val APROBADO = "Aprobado"
    const val RECHAZADO = "Rechazado"
    const val BAJA = "Baja"

    /**
     * Las escrituras con que puede estar guardada una solicitud pendiente: la app crea `Pendiente`, pero hay documentos con otra mayúscula
     * (las reglas también comparan sin mayúsculas). Sirve para la consulta del servidor (`whereIn`) y para `count()`.
     */
    val VARIANTES_PENDIENTE = listOf("Pendiente", "pendiente", "PENDIENTE")

    /** ¿Está pendiente? Tolera mayúsculas y espacios (las reglas también comparan sin mayúsculas). `null` o vacío no lo está. */
    fun esPendiente(estado: String?): Boolean = estado?.trim()?.lowercase() == "pendiente"

    /** Deja solo las pendientes de una lista, según `estadoDe`. */
    fun <T> soloPendientes(lista: List<T>, estadoDe: (T) -> String?): List<T> = lista.filter { esPendiente(estadoDe(it)) }
}
