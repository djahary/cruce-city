package com.mypk2.myapplication.data.usuarios

/**
 * Spec 028 · cuentas con la baja a medias («atascadas») y «Completar baja» del administrador. Módulo PURO, copia de
 * `cruce-dashboard/src/usuarios/baja.js`. Contrato (028 plan-seguridad §1 y §4): `users/{uid}.enBaja` = hora del servidor, puesta por el
 * dueño; si la baja no avanza, el administrador la completa con UNA transacción que borra `users/{uid}`, `users/{uid}/privado/datos` y
 * `dnis/{dni}`, escribe la constancia `consentimientos/{uid}` (decisión 0027, punto 4) y deja UNA entrada `baja_completada` (spec 030).
 */
object Baja {
    /** Una baja con más de 1 hora sin terminar se considera atascada (la app la reanuda sola al abrir; la hora le da margen). */
    const val UMBRAL_ATASCADA_MS: Long = 60L * 60 * 1000

    enum class EstadoDeBaja { NINGUNA, EN_PROCESO, ATASCADA }

    /** `enBaja` en milisegundos, o `null` si la cuenta no tiene la marca. */
    fun bajaDe(enBajaMs: Long): Long? = if (enBajaMs > 0) enBajaMs else null

    /** Ninguna, en proceso (≤ 1 h; también con el reloj atrasado) o atascada (> 1 h). */
    fun estadoDeBaja(enBajaMs: Long, ahoraMs: Long): EstadoDeBaja = when {
        enBajaMs <= 0 -> EstadoDeBaja.NINGUNA
        ahoraMs - enBajaMs > UMBRAL_ATASCADA_MS -> EstadoDeBaja.ATASCADA
        else -> EstadoDeBaja.EN_PROCESO
    }

    /** «hace 5 min», «hace 3 h», «hace 2 días». */
    fun antiguedadDe(desdeMs: Long, ahoraMs: Long): String {
        val d = maxOf(0L, ahoraMs - desdeMs)
        val min = d / 60_000
        if (min < 1) return "hace menos de 1 min"
        if (min < 60) return "hace $min min"
        val h = min / 60
        if (h < 24) return "hace $h h"
        val dias = h / 24
        return if (dias == 1L) "hace 1 día" else "hace $dias días"
    }

    /** ¿Se ofrece «Completar baja»? Solo a las atascadas (así no se pisa a un vecino cuya app todavía está borrando sus datos). */
    fun puedeCompletarBaja(enBajaMs: Long, ahoraMs: Long): Boolean = estadoDeBaja(enBajaMs, ahoraMs) == EstadoDeBaja.ATASCADA

    private val DNI = Regex("^[0-9]{8}$")

    /** Documentos que borra «Completar baja»: los datos privados, la reserva del DNI (solo si hay uno de 8 dígitos) y el perfil al final. */
    fun documentosDeLaBaja(uid: String, dni: String?): List<String> = buildList {
        add("users/$uid/privado/datos")
        if (dni != null && DNI.matches(dni)) add("dnis/$dni")
        add("users/$uid")
    }

    /**
     * Constancia del consentimiento que sobrevive a la baja: SOLO `avisoVersion` y `avisoEn`, copia fiel de `privado/datos` (nunca el DNI,
     * el teléfono, el correo ni el nombre). `null` si los datos no traen ninguno de los dos. El `bajaEn` lo pone el servidor al escribirla.
     */
    fun constanciaDeBaja(datos: Map<String, Any?>?): Map<String, Any?>? {
        val d = datos ?: return null
        if (!d.containsKey("avisoVersion") && !d.containsKey("avisoEn")) return null
        return mapOf("avisoVersion" to d["avisoVersion"], "avisoEn" to d["avisoEn"])
    }
}
