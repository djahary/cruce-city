package com.mypk2.myapplication.data.privado

import com.mypk2.myapplication.data.membresia.aMs
import java.net.URLEncoder

/**
 * Spec 027 · dirección privada de las solicitudes de chofer y de vendedor, y verificación en persona. Módulo PURO, copia de
 * `cruce-dashboard/src/privado/direccion.js`. Contrato (fuente única: `sdd/specs/027-direccion-en-solicitudes/spec.md`):
 * `solicitudes_chofer/{uid}/documentos/direccion` y `solicitudes_vendedor/{uid}/documentos/direccion` →
 * `{direccion (10–150), referencia (0–100), verificadaPor (uid del admin), verificadaEn (hora del servidor)}`.
 * Aprobar = una transacción con la solicitud (`Aprobado`) y esta marca escritos JUNTOS (una verificación de antes no vale).
 */
object Direccion {
    /** Localidad que se añade a la búsqueda de «Abrir en el mapa» (decisión del dueño, 0021). ÚNICO lugar donde está escrita. */
    const val SUFIJO_MAPA = "Pacasmayo, La Libertad, Perú"

    const val DIRECCION_MIN = 10
    const val DIRECCION_MAX = 150
    const val REFERENCIA_MAX = 100

    /** `documentos/direccion` ya interpretado (fecha en milisegundos). `null` (sin documento) = «Falta la dirección». */
    data class DireccionSolicitud(val direccion: String, val referencia: String, val verificadaPor: String, val verificadaEn: Long) {
        /** ¿Tiene un texto utilizable (al menos el largo mínimo del contrato)? */
        fun util(): Boolean = direccion.trim().codePointCount(0, direccion.trim().length) >= DIRECCION_MIN

        /** ¿Ya tiene una marca de verificación (de antes)? */
        fun yaVerificada(): Boolean = verificadaPor.isNotEmpty() && verificadaEn > 0
    }

    private fun texto(v: Any?): String = if (v is String) v else ""

    /** Datos crudos → [DireccionSolicitud], o `null` si el documento no existe. Tolerante con lo que falte o tenga otro tipo. */
    fun leer(data: Map<String, Any?>?): DireccionSolicitud? {
        if (data == null) return null
        return DireccionSolicitud(texto(data["direccion"]), texto(data["referencia"]), texto(data["verificadaPor"]), aMs(data["verificadaEn"]))
    }

    /**
     * Enlace de «Abrir en el mapa»: búsqueda por TEXTO (la dirección más la localidad), sin coordenadas. La referencia no va en la
     * búsqueda (suele ser «frente al parque» y confunde al buscador). Igual que el web: `encodeURIComponent` (espacio = `%20`).
     */
    fun urlDeMapa(direccion: String?): String {
        val limpia = direccion.orEmpty().replace(Regex("\\s+"), " ").trim()
        // URLEncoder → como `encodeURIComponent`: espacio = %20 y quedan sin codificar `! ' ( ) ~` (y `* - _ .`, que ya respeta).
        val q = URLEncoder.encode("$limpia, $SUFIJO_MAPA", "UTF-8").replace("+", "%20")
            .replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~")
        return "https://www.google.com/maps/search/?api=1&query=$q"
    }

    enum class Fase { CARGANDO, LISTO, FALTANTE, ERROR }

    /** Por qué todavía no se puede aprobar (texto para el administrador), o vacío si ya se puede. */
    fun motivoSinAprobar(fase: Fase, direccion: DireccionSolicitud? = null, verificada: Boolean = false): String = when {
        fase == Fase.CARGANDO -> "Cargando la dirección…"
        fase == Fase.ERROR -> "No se pudo leer la dirección. Cierra y vuelve a abrir la solicitud."
        fase == Fase.FALTANTE -> "Falta la dirección: no se puede aprobar hasta que el vecino la complete (sí puedes rechazarla)."
        direccion == null || !direccion.util() -> "La dirección no tiene un texto válido: no se puede aprobar."
        !verificada -> "Marca «Dirección verificada en persona» para poder aprobar."
        else -> ""
    }

    /** Los campos del `update` que sella la verificación: exactamente `verificadaPor` y `verificadaEn`. */
    fun marcaDeVerificacion(uid: String, marcaDeTiempo: Any): Map<String, Any> = mapOf("verificadaPor" to uid, "verificadaEn" to marcaDeTiempo)

    /** Colección de la solicitud según el tipo (`chofer` | `vendedor`); cualquier otro valor cae en chofer, como el web. */
    fun coleccionDeSolicitud(tipo: String): String = if (tipo == "vendedor") "solicitudes_vendedor" else "solicitudes_chofer"
}
