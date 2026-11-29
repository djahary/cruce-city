package com.mypk2.myapplication.data.auditoria

/**
 * Spec 030 · la entrada de auditoría y su contador. Módulo PURO (sin Firebase), copia de `cruce-dashboard/src/auditoria/entrada.js`.
 * Contrato (`plan-seguridad.md` §2 y §4):
 *  - `auditoria/{adminUid}_{n}` = EXACTAMENTE `{adminUid, accion, ruta, uidAfectado, resumen, en}`;
 *  - `auditoria_contador/{adminUid}` = EXACTAMENTE `{n, ultimoEn}` (`n` sube de uno en uno, en el mismo lote que la entrada).
 */
object EntradaAuditoria {
    const val RUTA_MIN = 1
    const val RUTA_MAX = 200
    const val UID_AFECTADO_MAX = 128
    const val RESUMEN_MAX = 200

    /** Datos de una entrada (sin la hora ni el administrador): lo que decide cada acción. */
    data class Datos(val accion: String, val ruta: String, val uidAfectado: String, val resumen: String)

    /** Resultado de validar: `error` en español, o vacío si vale. */
    data class Validacion(val ok: Boolean, val error: String = "")

    /** Id de la entrada: `{adminUid}_{n}`. */
    fun idDeEntrada(adminUid: String, n: Long): String = "${adminUid}_$n"

    /** El `n` de la próxima entrada: el del contador + 1 (1 si todavía no tiene contador o el valor no sirve). */
    fun siguienteN(contadorN: Any?): Long {
        val actual = when (contadorN) {
            is Long -> contadorN
            is Int -> contadorN.toLong()
            else -> 0L
        }
        return (if (actual >= 0) actual else 0L) + 1
    }

    /** Los campos del contador: SOLO `n` y `ultimoEn`. */
    fun contadorDe(n: Long, marcaDeTiempo: Any): Map<String, Any> = mapOf("n" to n, "ultimoEn" to marcaDeTiempo)

    private fun largo(s: String): Int = s.codePointCount(0, s.length)

    /** Texto libre sin datos personales: sin 9 o más dígitos seguidos (ignorando espacios y guiones) ni arrobas. */
    fun sinDatosPersonales(texto: String?): Boolean {
        val t = texto.orEmpty()
        return !Regex("\\d{9,}").containsMatchIn(t.replace(Regex("[\\s-]"), "")) && !t.contains('@')
    }

    /** Valida los datos de una entrada. */
    fun validar(d: Datos): Validacion = when {
        AccionAuditoria.deCodigo(d.accion) == null -> Validacion(false, "La acción «${d.accion}» no está en la lista del registro.")
        largo(d.ruta) < RUTA_MIN || largo(d.ruta) > RUTA_MAX -> Validacion(false, "La ruta del documento debe tener de 1 a 200 caracteres.")
        largo(d.uidAfectado) > UID_AFECTADO_MAX -> Validacion(false, "El vecino afectado no es válido.")
        largo(d.resumen) > RESUMEN_MAX -> Validacion(false, "El resumen debe tener hasta 200 caracteres.")
        !sinDatosPersonales(d.resumen) -> Validacion(false, "El resumen no puede llevar teléfonos ni correos.")
        else -> Validacion(true)
    }

    /**
     * Los 6 campos de `auditoria/{adminUid}_{n}`. `marcaDeTiempo` es el `serverTimestamp()` (se recibe para que este módulo siga
     * siendo puro). Lanza `IllegalArgumentException` en español si los datos no valen.
     */
    fun entradaDe(d: Datos, adminUid: String, marcaDeTiempo: Any): Map<String, Any> {
        val v = validar(d)
        require(v.ok) { v.error }
        require(adminUid.isNotEmpty()) { "Falta el administrador que hace la acción." }
        return mapOf(
            "adminUid" to adminUid, "accion" to d.accion, "ruta" to d.ruta,
            "uidAfectado" to d.uidAfectado, "resumen" to d.resumen, "en" to marcaDeTiempo,
        )
    }

    /** Recorta a `max` caracteres y quita lo que parecería un teléfono o un correo (red de seguridad). */
    fun sanearResumen(texto: String?, max: Int = RESUMEN_MAX): String {
        val limpio = texto.orEmpty().replace("@", " ").replace(Regex("\\d[\\d\\s-]{7,}\\d"), "…").replace(Regex("\\s+"), " ").trim()
        val puntos = limpio.codePoints().toArray()
        return if (puntos.size <= max) limpio else String(puntos, 0, max)
    }

    /** Lo mínimo que algunos resúmenes necesitan (nunca teléfono, DNI, dirección ni motivo libre). */
    data class DatosResumen(
        val dias: Int? = null,
        /** `esChofer` o `esVendedor` (solo para `rol_cambiado`). */
        val rol: String? = null,
        val valor: Boolean? = null,
        val versionCode: Long? = null,
        val que: String? = null,
        /** Solo para `limpieza_vencidos`: qué se limpió (p. ej. «consentimientos») y cuántos documentos se borraron. */
        val tipo: String? = null,
        val borrados: Int? = null,
    )

    /** Resumen corto de cada acción, SIN datos personales. Una acción desconocida da vacío. */
    fun resumenDe(accion: String, d: DatosResumen = DatosResumen()): String = when (accion) {
        "solicitud_chofer_aprobada", "solicitud_vendedor_aprobada" -> "aprobada con la dirección verificada en persona"
        "solicitud_chofer_rechazada", "solicitud_vendedor_rechazada" -> "rechazada"
        "pago_aprobado" -> "aprobado"
        "pago_rechazado" -> "rechazado"
        "pago_borrado" -> "borrado"
        "cuenta_suspendida" -> "suspendida"
        "cuenta_reactivada" -> "reactivada"
        "rol_cambiado" -> "${if (d.rol == "esChofer") "chofer" else "vendedor"}: ${if (d.valor == true) "activado" else "quitado"}"
        "telefono_corregido" -> "teléfono corregido"
        "dni_liberado" -> "DNI liberado"
        "baja_revertida" -> "baja revertida"
        "baja_completada" -> "baja completada por el administrador"
        "membresia_ajustada" -> d.dias?.let { "${if (it > 0) "+" else ""}$it día(s)" } ?: "ajustada"
        "membresia_config_cambiada" -> "configuración cambiada"
        "contenido_borrado" -> if (!d.que.isNullOrBlank()) "borrado: ${sanearResumen(d.que, 60)}" else "borrado"
        "reporte_resuelto" -> "resuelto"
        "version_publicada" -> d.versionCode?.let { "versión $it" } ?: "versión publicada"
        "auditoria_borrada" -> "entradas de más de 2 años"
        "consentimiento_borrado" -> "constancia vencida"
        "limpieza_vencidos" -> if (d.borrados != null && !d.tipo.isNullOrBlank()) "${sanearResumen(d.tipo, 60)}: ${d.borrados} borrados" else "datos vencidos borrados"
        else -> ""
    }
}
