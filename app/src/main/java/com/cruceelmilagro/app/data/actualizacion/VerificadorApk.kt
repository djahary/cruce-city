package com.cruceelmilagro.app.data.actualizacion

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

sealed class ResultadoVerificacion {
    object Ok : ResultadoVerificacion()
    data class Falla(val mensaje: String) : ResultadoVerificacion()
}

/** Comprobaciones locales antes de instalar (spec 024, plan §3.5): SHA-256, mismo paquete, versión mayor y mismo certificado. */
object VerificadorApk {

    /** SHA-256 en hexadecimal minúsculas, leyendo en bloques (el APK no se carga entero en memoria). */
    fun sha256(entrada: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = entrada.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
        return hex(md.digest())
    }

    fun sha256(archivo: File): String = archivo.inputStream().use { sha256(it) }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    /** 1) la huella del archivo es la publicada; 2) es esta app, más nueva y firmada con la misma llave. */
    fun verificar(context: Context, archivo: File, shaEsperado: String): ResultadoVerificacion {
        val real = try { sha256(archivo) } catch (e: Exception) { return ResultadoVerificacion.Falla(MensajesActualizacion.DESCARGA_FALLIDA) }
        if (!real.equals(shaEsperado, ignoreCase = true)) return ResultadoVerificacion.Falla(MensajesActualizacion.ARCHIVO_NO_ESPERADO)
        return verificarPaquete(context, archivo)
    }

    @Suppress("DEPRECATION")
    fun verificarPaquete(context: Context, archivo: File): ResultadoVerificacion {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val nuevo = pm.getPackageArchiveInfo(archivo.absolutePath, flags) ?: return ResultadoVerificacion.Falla(MensajesActualizacion.ARCHIVO_DANADO)
        if (nuevo.packageName != context.packageName) return ResultadoVerificacion.Falla(MensajesActualizacion.OTRO_PAQUETE)
        val actual = pm.getPackageInfo(context.packageName, flags)
        if (codigo(nuevo) <= codigo(actual)) return ResultadoVerificacion.Falla(MensajesActualizacion.NO_ES_MAS_NUEVA)
        val a = certificados(nuevo)
        val b = certificados(actual)
        if (a.isEmpty() || b.isEmpty() || a.intersect(b).isEmpty()) return ResultadoVerificacion.Falla(MensajesActualizacion.FIRMA_DISTINTA)
        return ResultadoVerificacion.Ok
    }

    @Suppress("DEPRECATION")
    private fun codigo(i: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else i.versionCode.toLong()

    /** Huellas SHA-256 de los certificados con los que está firmado el paquete. */
    @Suppress("DEPRECATION")
    fun certificados(i: PackageInfo): Set<String> {
        val firmas = if (Build.VERSION.SDK_INT >= 28) {
            val si = i.signingInfo ?: return emptySet()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else i.signatures
        return (firmas ?: emptyArray()).map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }
}
