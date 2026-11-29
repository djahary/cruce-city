package com.cruceelmilagro.app.data.actualizacion

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File

/** Resultado de una sesión de instalación, ya traducido (spec 024 T4). */
sealed class EventoInstalacion {
    /** El sistema pide un toque de confirmación; la ventana ya se lanzó. */
    object PideConfirmacion : EventoInstalacion()
    object Exito : EventoInstalacion()
    data class Cancelada(val mensaje: String) : EventoInstalacion()
    data class Fallo(val estado: Int, val mensaje: String) : EventoInstalacion()
}

/** Canal entre el receptor del sistema y la pantalla (la instalación termina fuera de la app). */
object ResultadosInstalacion {
    private val _eventos = MutableSharedFlow<EventoInstalacion>(extraBufferCapacity = 8)
    val eventos: SharedFlow<EventoInstalacion> = _eventos.asSharedFlow()
    internal fun emitir(e: EventoInstalacion) { _eventos.tryEmit(e) }
}

/**
 * Instalación con `PackageInstaller` (spec 024 T4): sesión de instalación completa, `USER_ACTION_NOT_REQUIRED` en Android 12+ y
 * `setRequestUpdateOwnership(true)` en Android 14+ (para que esta app sea la propietaria de las actualizaciones). Si el sistema
 * no cumple las condiciones de la instalación silenciosa, devuelve `STATUS_PENDING_USER_ACTION` y la app muestra la ventana de
 * confirmación (un toque). No se promete una actualización 100 % silenciosa.
 */
object InstaladorApk {
    const val ACCION_RESULTADO = "com.cruceelmilagro.app.INSTALACION_RESULTADO"
    private const val TAG = "InstaladorApk"

    /** ¿Puede esta app pedir instalaciones? (Ajustes → «Instalar apps desconocidas»). */
    fun puedeInstalar(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Pantalla de Ajustes de «Instalar apps desconocidas» de esta app. */
    fun intentAjustesPermiso(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Crea la sesión, copia el APK y la confirma. El resultado llega al receptor ([ResultadosInstalacion]). Devuelve el id de sesión. */
    fun instalar(context: Context, archivo: File): Int {
        val instalador = context.packageManager.packageInstaller
        val id = crearSesion(context, instalador, archivo.length(), conPropiedad = Build.VERSION.SDK_INT >= 34)
        instalador.openSession(id).use { sesion ->
            archivo.inputStream().use { entrada ->
                sesion.openWrite("cruce.apk", 0, archivo.length()).use { salida ->
                    entrada.copyTo(salida)
                    sesion.fsync(salida)
                }
            }
            val intent = Intent(context, ResultadoInstalacionReceiver::class.java)
                .setAction(ACCION_RESULTADO).setPackage(context.packageName)
            // Mutable: el sistema añade los extras de estado (obligatorio para recibir EXTRA_STATUS)
            val pendiente = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            sesion.commit(pendiente.intentSender)
        }
        return id
    }

    private fun crearSesion(context: Context, instalador: PackageInstaller, bytes: Long, conPropiedad: Boolean): Int {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(bytes)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (conPropiedad && Build.VERSION.SDK_INT >= 34) setRequestUpdateOwnership(true)
        }
        return try {
            instalador.createSession(params)
        } catch (e: Exception) {
            if (!conPropiedad) throw e
            // Si el sistema no admite pedir la propiedad de las actualizaciones, se instala igual sin pedirla
            Log.w(TAG, "No se pudo pedir la propiedad de actualización: ${e.message}")
            crearSesion(context, instalador, bytes, conPropiedad = false)
        }
    }
}

/** Recibe el resultado de la sesión de instalación (no exportado; el sistema lo invoca con un `PendingIntent`). */
class ResultadoInstalacionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val estado = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (estado) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmacion: Intent? = if (Build.VERSION.SDK_INT >= 33)
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirmacion != null) {
                    try {
                        context.startActivity(confirmacion.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        ResultadosInstalacion.emitir(EventoInstalacion.PideConfirmacion)
                    } catch (e: Exception) {
                        ResultadosInstalacion.emitir(EventoInstalacion.Fallo(estado, MensajesActualizacion.otroFallo(estado)))
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> ResultadosInstalacion.emitir(EventoInstalacion.Exito)
            else -> {
                val mensaje = MensajesActualizacion.fallaInstalacion(estado)
                ResultadosInstalacion.emitir(
                    if (MensajesActualizacion.esCancelacion(estado)) EventoInstalacion.Cancelada(mensaje)
                    else EventoInstalacion.Fallo(estado, mensaje)
                )
            }
        }
    }
}
