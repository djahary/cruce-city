package com.cruceelmilagro.app.data.actualizacion

import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.StatFs
import java.io.File

/** Estado de una descarga del sistema. */
sealed class EstadoDescarga {
    data class EnCurso(val descargados: Long, val total: Long, val esperandoRed: Boolean) : EstadoDescarga()
    data class Terminada(val archivo: File) : EstadoDescarga()
    data class Fallida(val razon: Int) : EstadoDescarga()
    object NoExiste : EstadoDescarga()
}

/**
 * Descarga del APK con el `DownloadManager` del sistema (decisión 0015 §7): reanuda, reintenta, espera a que vuelva la red y sigue
 * aunque la app se cierre, con su notificación. El archivo va a la carpeta privada de la app (sin permisos de almacenamiento).
 * El identificador se guarda para retomar el progreso si la app se reinicia.
 */
class DescargaApk(private val context: Context) {

    private val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val prefs = context.getSharedPreferences("actualizacion_prefs", Context.MODE_PRIVATE)

    val carpeta: File get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "actualizaciones").apply { mkdirs() }

    fun archivoDe(versionCode: Long) = File(carpeta, "cruce-$versionCode.apk")

    /** Descarga en curso guardada: (id, versionCode) o null. */
    fun enCurso(): Pair<Long, Long>? {
        val id = prefs.getLong("descarga_id", -1L)
        val code = prefs.getLong("descarga_version", 0L)
        return if (id >= 0 && code > 0) id to code else null
    }

    /** Encola la descarga (sustituye una anterior de la misma versión). Devuelve el id del sistema. */
    fun iniciar(info: InfoVersion, titulo: String): Long {
        cancelarTodo()
        val destino = archivoDe(info.versionCode)
        if (destino.exists()) destino.delete()
        val peticion = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle(titulo)
            .setDescription("Versión ${info.versionName}")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(true)
            .setMimeType("application/vnd.android.package-archive")
            .setDestinationUri(Uri.fromFile(destino))
        val id = dm.enqueue(peticion)
        prefs.edit().putLong("descarga_id", id).putLong("descarga_version", info.versionCode).apply()
        return id
    }

    fun estado(id: Long): EstadoDescarga {
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) return EstadoDescarga.NoExiste
            val estado = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val razon = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            val descargados = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (estado) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val code = prefs.getLong("descarga_version", 0L)
                    EstadoDescarga.Terminada(archivoDe(code))
                }
                DownloadManager.STATUS_FAILED -> EstadoDescarga.Fallida(razon)
                DownloadManager.STATUS_PAUSED -> EstadoDescarga.EnCurso(descargados, total, esperandoRed = true)
                else -> EstadoDescarga.EnCurso(descargados, total, esperandoRed = false)
            }
        }
    }

    fun cancelar(id: Long) {
        dm.remove(id)
        olvidar()
    }

    fun olvidar() {
        prefs.edit().remove("descarga_id").remove("descarga_version").apply()
    }

    private fun cancelarTodo() {
        enCurso()?.let { dm.remove(it.first) }
        olvidar()
    }

    /** Borra los APK de la carpeta (tras instalar, tras un fallo de verificación o al arrancar). `conservar` = código que no se toca. */
    fun limpiar(conservar: Long = 0L) {
        carpeta.listFiles()?.forEach { f ->
            if (f.name != "cruce-$conservar.apk") f.delete()
        }
    }

    // ───────────── Comprobaciones previas (red y espacio) ─────────────
    fun hayRed(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Wi-Fi o Ethernet (sin coste de datos móviles). */
    fun conWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun espacioLibre(): Long = try { StatFs(carpeta.absolutePath).availableBytes } catch (e: Exception) { Long.MAX_VALUE }
}
