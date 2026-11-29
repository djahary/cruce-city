package com.cruceelmilagro.app.data.actualizacion

import java.util.Locale

/**
 * Datos de `appConfig/version` (spec 024, decisión 0015 §7). Todo se valida: un documento mal formado nunca bloquea ni ofrece nada.
 * `versionCode` sigue el esquema **AAMMDDNN** (p. ej. 26112501), siempre creciente (lo genera el script `publicar-version`).
 */
data class InfoVersion(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val minimaVersionCode: Long,
    val notas: String,
    /** Tamaño del APK en bytes (campo `tamanoBytes`); `null` si no viene: se usará `Content-Length`. */
    val tamanoBytes: Long?
)

enum class Oferta { NINGUNA, OPCIONAL, OBLIGATORIA }

object VersionLogica {

    const val UMBRAL_DATOS_MOVILES_BYTES = 10L * 1024 * 1024
    const val APLAZAR_MS = 24L * 60 * 60 * 1000
    const val COMPROBAR_CADA_MS = 24L * 60 * 60 * 1000
    /** Con una obligatoria guardada se relee en cada apertura y al volver a primer plano, sin esperar 24 h; esto solo evita lecturas pegadas. */
    const val ENTRE_LECTURAS_OBLIGATORIA_MS = 10_000L

    private val SHA256 = Regex("^[0-9a-f]{64}$")

    fun sha256Valido(s: String) = SHA256.matches(s)

    /** Solo `https://`. En `debug` también `http://` (servidor local de pruebas). */
    fun urlValida(url: String, esDebug: Boolean): Boolean {
        val u = url.trim().lowercase(Locale.ROOT)
        return u.startsWith("https://") && u.length > 12 || (esDebug && u.startsWith("http://") && u.length > 10)
    }

    /**
     * Interpreta el documento tal como llega de Firestore. Devuelve `null` si falta algo esencial o tiene el tipo equivocado:
     * entonces simplemente no hay actualización. El `sha256` se normaliza a minúsculas.
     */
    fun interpretar(datos: Map<String, Any?>?, esDebug: Boolean): InfoVersion? {
        if (datos == null) return null
        fun largo(k: String): Long? = (datos[k] as? Number)?.toLong()
        val codigo = largo("versionCode")?.takeIf { it > 0 } ?: return null
        val url = (datos["apkUrl"] as? String)?.trim().orEmpty()
        val sha = (datos["sha256"] as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (!urlValida(url, esDebug) || !sha256Valido(sha)) return null
        return InfoVersion(
            versionCode = codigo,
            versionName = (datos["versionName"] as? String)?.trim().orEmpty().ifBlank { codigo.toString() },
            apkUrl = url,
            sha256 = sha,
            minimaVersionCode = largo("minimaVersionCode") ?: 0L,
            notas = (datos["notas"] as? String)?.trim().orEmpty(),
            tamanoBytes = largo("tamanoBytes")?.takeIf { it > 0 }
        )
    }

    /**
     * ¿Qué se ofrece? Solo con `versionCode` y `minimaVersionCode` (nunca por el texto):
     *  · instalada ≥ disponible → ninguna;
     *  · instalada < minima → obligatoria;
     *  · si no → opcional (se oculta mientras esté aplazada, [aplazadaHastaMs] para esa misma versión).
     */
    fun oferta(info: InfoVersion?, instaladaCode: Long, ahoraMs: Long, aplazadaVersion: Long = 0L, aplazadaHastaMs: Long = 0L): Oferta {
        if (info == null || instaladaCode >= info.versionCode) return Oferta.NINGUNA
        if (instaladaCode < info.minimaVersionCode) return Oferta.OBLIGATORIA
        if (aplazadaVersion == info.versionCode && ahoraMs < aplazadaHastaMs) return Oferta.NINGUNA
        return Oferta.OPCIONAL
    }

    /**
     * ¿Toca leer `appConfig/version` otra vez? Como mucho cada 24 h; pero **mientras haya una obligatoria guardada** se lee en cada apertura y
     * al volver a primer plano (separadas al menos [ENTRE_LECTURAS_OBLIGATORIA_MS]), para que dejar de bloquear llegue en cuanto el admin la quite.
     */
    fun tocaComprobar(ultimaMs: Long, ahoraMs: Long, obligatoriaGuardada: Boolean = false): Boolean {
        if (ultimaMs <= 0L || ahoraMs < ultimaMs) return true
        val espera = if (obligatoriaGuardada) ENTRE_LECTURAS_OBLIGATORIA_MS else COMPROBAR_CADA_MS
        return ahoraMs - ultimaMs >= espera
    }

    /** Se avisa del gasto de datos si no hay Wi-Fi y la descarga pesa más de 10 MB. */
    fun avisarDatosMoviles(conWifi: Boolean, bytes: Long?): Boolean = !conWifi && (bytes ?: 0L) > UMBRAL_DATOS_MOVILES_BYTES

    /** Espacio libre exigido: el archivo descargado más la copia de la sesión del instalador. */
    fun espacioNecesario(bytes: Long): Long = bytes * 2

    fun formatoTamano(bytes: Long): String = when {
        // Decimales con coma (español); desde 1 GB se cuenta en GB
        bytes >= 1_073_741_824L -> String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0).replace(".0 GB", " GB").replace('.', ',')
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0).replace(".0 MB", " MB").replace('.', ',')
        bytes >= 1024L -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }

    fun porcentaje(descargado: Long, total: Long): Int =
        if (total <= 0) 0 else ((descargado * 100) / total).toInt().coerceIn(0, 100)
}

/** Mensajes al vecino, en español simple y sin códigos técnicos sin una frase útil (spec 024 T7). */
object MensajesActualizacion {
    const val SIN_RED = "No hay conexión a internet. Conéctate a una red y vuelve a intentarlo."
    const val DESCARGA_FALLIDA = "No se pudo descargar la actualización. Revisa tu conexión e inténtalo de nuevo."
    const val ARCHIVO_NO_ESPERADO = "El archivo descargado no es el esperado. No se instaló nada. Inténtalo de nuevo."
    const val FIRMA_DISTINTA = "Esta versión está firmada con otra llave. Para usarla hay que desinstalar la app e instalarla de nuevo."
    const val NO_ES_MAS_NUEVA = "La versión descargada no es más nueva que la que ya tienes. No se instaló nada."
    const val OTRO_PAQUETE = "El archivo descargado no es de esta aplicación. No se instaló nada."
    const val CANCELADO_USUARIO = "Cancelaste la instalación. Puedes actualizar cuando quieras."
    const val ARCHIVO_DANADO = "El archivo está dañado. Vuelve a descargarlo."
    const val BLOQUEADO = "Tu teléfono bloqueó la instalación (Play Protect u otra protección). Mira la guía de instalación en la página de descarga."
    const val PERMISO_TITULO = "Permite instalar actualizaciones"
    const val PERMISO_TEXTO = "Para actualizar sin ir a Play Store, tu teléfono necesita que permitas a Cruce City instalar actualizaciones. Es una sola vez."
    const val PERMISO_RECHAZADO = "Sin ese permiso no podemos instalar la actualización. Puedes darlo después en Ajustes del teléfono, en «Instalar apps desconocidas»."

    fun sinEspacio(faltanBytes: Long) =
        "No hay espacio suficiente. Libera unos ${VersionLogica.formatoTamano(faltanBytes.coerceAtLeast(1_048_576L))} e inténtalo de nuevo."

    fun datosMoviles(bytes: Long) =
        "Se descargarán ${VersionLogica.formatoTamano(bytes)} con tus datos móviles. ¿Continuar?"

    fun otroFallo(codigo: Int) =
        "No se pudo instalar (código $codigo). Inténtalo de nuevo; si sigue, usa la guía de instalación de la página de descarga."

    /** Razón de `DownloadManager.COLUMN_REASON` cuando la descarga falla (valores de `DownloadManager.ERROR_*`). */
    fun fallaDescarga(razon: Int): String = when (razon) {
        1006 -> "No hay espacio suficiente para descargar la actualización. Libera espacio e inténtalo de nuevo." // ERROR_INSUFFICIENT_SPACE
        1007 -> "No se encontró la carpeta de descarga del teléfono. Reinicia el teléfono e inténtalo de nuevo."   // ERROR_DEVICE_NOT_FOUND
        1004, 1005 -> DESCARGA_FALLIDA                                                                             // ERROR_HTTP_DATA_ERROR / TOO_MANY_REDIRECTS
        else -> DESCARGA_FALLIDA
    }

    /**
     * Estado de `PackageInstaller` (`EXTRA_STATUS`) → mensaje. 0 = éxito, -1 = pide confirmación (no es un fallo).
     * Valores: 1 FAILURE, 2 BLOCKED, 3 ABORTED, 4 INVALID, 5 CONFLICT, 6 STORAGE, 7 INCOMPATIBLE, 8 TIMEOUT.
     */
    fun fallaInstalacion(estado: Int): String = when (estado) {
        3 -> CANCELADO_USUARIO
        2 -> BLOQUEADO
        4 -> ARCHIVO_DANADO
        5, 7 -> FIRMA_DISTINTA
        6 -> "No hay espacio suficiente para instalar. Libera espacio e inténtalo de nuevo."
        else -> otroFallo(estado)
    }

    /** `ABORTED` es una decisión de la persona, no un error. */
    fun esCancelacion(estado: Int) = estado == 3
}
