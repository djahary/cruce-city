package com.mypk2.myapplication.data.auditoria

import com.mypk2.myapplication.data.membresia.aMs

/**
 * Spec 030 · lo que se lee del registro, ya interpretado, y los filtros del «Historial de acciones». Módulo PURO, copia de
 * `cruce-dashboard/src/auditoria/lectura.js`.
 */
data class EntradaLeida(
    val id: String,
    val adminUid: String,
    val accion: String,
    val ruta: String,
    val uidAfectado: String,
    val resumen: String,
    /** Hora del servidor en milisegundos (0 si falta). */
    val en: Long,
) {
    companion object {
        private fun texto(v: Any?): String = if (v is String) v else ""

        /** `auditoria/{id}` (datos crudos) → objeto plano; tolerante con lo que falte o tenga otro tipo. */
        fun desde(id: String, d: Map<String, Any?>?): EntradaLeida {
            val m = d ?: emptyMap()
            return EntradaLeida(id, texto(m["adminUid"]), texto(m["accion"]), texto(m["ruta"]), texto(m["uidAfectado"]), texto(m["resumen"]), aMs(m["en"]))
        }
    }
}

/** Consulta del historial: pares campo-valor con `==` (siempre se ordena por `en` descendente) y el índice que pide. */
data class ConsultaAuditoria(val donde: List<Pair<String, String>>, val indice: String?)

/** Filtros del historial: `null` = sin filtro. */
data class FiltrosAuditoria(val admin: String? = null, val accion: AccionAuditoria? = null) {
    fun consulta(): ConsultaAuditoria {
        val donde = buildList {
            if (!admin.isNullOrEmpty()) add("adminUid" to admin)
            accion?.let { add("accion" to it.codigo) }
        }
        val campos = donde.map { it.first }
        return ConsultaAuditoria(donde, if (campos.isEmpty()) null else campos.joinToString(" + ") + " + en")
    }
}

object LecturaAuditoria {
    const val PAGINA = 20

    private val NOMBRES = mapOf(
        "solicitudes_chofer" to "Solicitud de chofer", "solicitudes_vendedor" to "Solicitud de vendedor", "membresia_pagos" to "Pago de membresía",
        "users" to "Vecino", "dnis" to "DNI", "publicaciones" to "Publicación", "productos" to "Producto", "noticias" to "Noticia",
        "reportes_app" to "Reporte de la app", "reportes" to "Denuncia", "appConfig" to "Configuración", "membresia_cobro" to "Cobro de la membresía",
        "auditoria" to "Registro", "consentimientos" to "Consentimiento",
    )

    /** Qué documento tocó la acción, en lenguaje simple, a partir de su `ruta` (id corto; el DNI nunca se muestra). */
    fun rutaEnLenguajeSimple(ruta: String?): String {
        val r = ruta.orEmpty()
        val partes = r.split("/")
        val col = partes.getOrElse(0) { "" }
        val id = partes.getOrElse(1) { "" }
        val corto = if (id.length > 10) id.take(8) + "…" else id
        val nombre = NOMBRES[col] ?: col.ifEmpty { "Documento" }
        return if (id.isNotEmpty() && col != "dnis") "$nombre ($corto)" else nombre
    }

    /** Su nombre si se pudo leer de `users/{uid}`; si no, los 8 primeros caracteres del uid. */
    fun nombreDeAdmin(adminUid: String?, nombres: Map<String, String> = emptyMap()): String {
        val uid = adminUid.orEmpty()
        nombres[uid]?.takeIf { it.isNotEmpty() }?.let { return it }
        val base = uid.take(8).ifEmpty { "desconocido" }
        return base + if (uid.length > 8) "…" else ""
    }

    /** Administradores distintos que aparecen en una lista de entradas, en orden de aparición. */
    fun administradoresDe(entradas: List<EntradaLeida>): List<String> = entradas.map { it.adminUid }.filter { it.isNotEmpty() }.distinct()
}
