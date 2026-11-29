package com.cruceelmilagro.app.ui.actualizacion

import com.cruceelmilagro.app.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.actualizacion.ActualizacionRepository
import com.cruceelmilagro.app.data.actualizacion.DescargaApk
import com.cruceelmilagro.app.data.actualizacion.EstadoDescarga
import com.cruceelmilagro.app.data.actualizacion.EventoInstalacion
import com.cruceelmilagro.app.data.actualizacion.InfoVersion
import com.cruceelmilagro.app.data.actualizacion.InstaladorApk
import com.cruceelmilagro.app.data.actualizacion.MensajesActualizacion
import com.cruceelmilagro.app.data.actualizacion.Oferta
import com.cruceelmilagro.app.data.actualizacion.ResultadoVerificacion
import com.cruceelmilagro.app.data.actualizacion.ResultadosInstalacion
import com.cruceelmilagro.app.data.actualizacion.VerificadorApk
import com.cruceelmilagro.app.data.actualizacion.VersionLogica
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class Fase {
    /** Hay una versión: se muestra con Actualizar ahora (y Más tarde si es opcional). */
    OFRECIDA,
    /** Sin Wi-Fi y > 10 MB: se pide confirmar el gasto de datos. */
    AVISO_DATOS,
    DESCARGANDO,
    VERIFICANDO,
    /** Falta el permiso «Instalar apps desconocidas»: se explica y se lleva a Ajustes. */
    PERMISO,
    INSTALANDO,
    /** El sistema muestra su ventana de confirmación (un toque). */
    CONFIRMAR_SISTEMA,
    ERROR
}

data class UiActualizacion(
    val fase: Fase = Fase.OFRECIDA,
    val info: InfoVersion? = null,
    val obligatoria: Boolean = false,
    val porcentaje: Int = 0,
    val textoProgreso: String = "",
    val esperandoRed: Boolean = false,
    val mensaje: String? = null
)

/**
 * Orquesta la actualización propia (spec 024): comprobar → ofrecer → descargar → verificar → instalar, con los avisos y errores en
 * español. Una sola instancia por actividad; sobrevive a girar la pantalla. La descarga es del sistema, así que sigue aunque se cierre.
 */
@HiltViewModel
class ActualizacionViewModel @Inject constructor(
    private val app: Application,
    private val repo: ActualizacionRepository
) : AndroidViewModel(app) {

    val oferta = repo.oferta
    val disponible = repo.disponible

    private val descarga = DescargaApk(app)
    private val _ui = MutableStateFlow(UiActualizacion())
    val ui: StateFlow<UiActualizacion> = _ui.asStateFlow()

    /** La pantalla de actualización está en marcha (descargando, verificando o instalando). */
    val enMarcha: Boolean get() = _ui.value.fase in setOf(Fase.DESCARGANDO, Fase.VERIFICANDO, Fase.INSTALANDO, Fase.CONFIRMAR_SISTEMA)

    private var sondeo: Job? = null
    private var archivoListo: File? = null

    init {
        // El resultado de la instalación llega desde el sistema por un receptor
        viewModelScope.launch {
            ResultadosInstalacion.eventos.collect { e ->
                when (e) {
                    is EventoInstalacion.PideConfirmacion -> _ui.value = _ui.value.copy(fase = Fase.CONFIRMAR_SISTEMA, mensaje = null)
                    is EventoInstalacion.Exito -> {
                        descarga.limpiar()
                        repo.recalcular()
                    }
                    is EventoInstalacion.Cancelada -> _ui.value = _ui.value.copy(fase = Fase.OFRECIDA, mensaje = e.mensaje)
                    is EventoInstalacion.Fallo -> _ui.value = _ui.value.copy(fase = Fase.ERROR, mensaje = e.mensaje)
                }
            }
        }
        descarga.limpiar(conservar = descarga.enCurso()?.second ?: 0L)
        descarga.enCurso()?.let { (id, _) -> retomar(id) }
    }

    /** Al abrir la app: lee la versión (como mucho cada 24 h) y deja lista la oferta. */
    fun comprobarAlAbrir() = viewModelScope.launch { repo.comprobar() }

    /** Botón «Buscar actualización» (lee aunque no hayan pasado 24 h). Devuelve si se pudo leer. */
    suspend fun buscarAhora(): Boolean = repo.comprobar(forzar = true)

    fun versionRecienActualizada(): String? = repo.versionRecienActualizada()

    /** Prepara la pantalla con la versión ofrecida (se llama al mostrarla). */
    fun preparar(info: InfoVersion, obligatoria: Boolean) {
        if (enMarcha) return
        _ui.value = UiActualizacion(Fase.OFRECIDA, info, obligatoria)
    }

    fun masTarde() {
        _ui.value.info?.let { repo.aplazar(it.versionCode) }
    }

    // ───────────── Actualizar ahora ─────────────
    fun actualizar() {
        val info = _ui.value.info ?: return
        if (!descarga.hayRed()) { error(MensajesActualizacion.SIN_RED); return }
        val tam = info.tamanoBytes
        if (tam != null) {
            val falta = VersionLogica.espacioNecesario(tam) - descarga.espacioLibre()
            if (falta > 0) { error(MensajesActualizacion.sinEspacio(falta)); return }
        }
        if (VersionLogica.avisarDatosMoviles(descarga.conWifi(), tam)) {
            _ui.value = _ui.value.copy(fase = Fase.AVISO_DATOS, mensaje = MensajesActualizacion.datosMoviles(tam ?: 0L))
            return
        }
        empezarDescarga(info)
    }

    fun confirmarDatosMoviles() {
        _ui.value.info?.let { empezarDescarga(it) }
    }

    private fun empezarDescarga(info: InfoVersion) {
        _ui.value = _ui.value.copy(fase = Fase.DESCARGANDO, porcentaje = 0, textoProgreso = app.getString(R.string.actualizacion_preparando), esperandoRed = false, mensaje = null)
        val id = try { descarga.iniciar(info, "Cruce City") } catch (e: Exception) { error(MensajesActualizacion.DESCARGA_FALLIDA); return }
        retomar(id)
    }

    private fun retomar(id: Long) {
        sondeo?.cancel()
        sondeo = viewModelScope.launch {
            while (true) {
                when (val e = descarga.estado(id)) {
                    is EstadoDescarga.EnCurso -> {
                        val tam = e.total.takeIf { it > 0 } ?: (_ui.value.info?.tamanoBytes ?: 0L)
                        _ui.value = _ui.value.copy(
                            fase = Fase.DESCARGANDO, esperandoRed = e.esperandoRed,
                            porcentaje = VersionLogica.porcentaje(e.descargados, tam),
                            textoProgreso = if (tam > 0) app.getString(R.string.actualizacion_progreso_de, VersionLogica.formatoTamano(e.descargados), VersionLogica.formatoTamano(tam)) else VersionLogica.formatoTamano(e.descargados)
                        )
                    }
                    is EstadoDescarga.Terminada -> { verificarEInstalar(e.archivo); return@launch }
                    is EstadoDescarga.Fallida -> { descarga.olvidar(); error(MensajesActualizacion.fallaDescarga(e.razon)); return@launch }
                    EstadoDescarga.NoExiste -> { descarga.olvidar(); error(MensajesActualizacion.DESCARGA_FALLIDA); return@launch }
                }
                delay(500)
            }
        }
    }

    fun cancelarDescarga() {
        sondeo?.cancel()
        descarga.enCurso()?.let { descarga.cancelar(it.first) }
        descarga.limpiar()
        _ui.value = _ui.value.copy(fase = Fase.OFRECIDA, porcentaje = 0, mensaje = null)
    }

    // ───────────── Verificar e instalar ─────────────
    private suspend fun verificarEInstalar(archivo: File) {
        val info = _ui.value.info ?: return
        _ui.value = _ui.value.copy(fase = Fase.VERIFICANDO, mensaje = null)
        val resultado = withContext(Dispatchers.IO) { VerificadorApk.verificar(app, archivo, info.sha256) }
        descarga.olvidar()
        if (resultado is ResultadoVerificacion.Falla) {
            withContext(Dispatchers.IO) { archivo.delete() }
            error(resultado.mensaje)
            return
        }
        archivoListo = archivo
        instalarSiHayPermiso()
    }

    private fun instalarSiHayPermiso() {
        val archivo = archivoListo ?: return
        if (!InstaladorApk.puedeInstalar(app)) {
            _ui.value = _ui.value.copy(fase = Fase.PERMISO, mensaje = null)
            return
        }
        _ui.value = _ui.value.copy(fase = Fase.INSTALANDO, mensaje = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { InstaladorApk.instalar(app, archivo) }
            } catch (e: Exception) {
                error(MensajesActualizacion.otroFallo(-1))
            }
        }
    }

    /** Al volver de Ajustes: si ya se concedió el permiso, se sigue sola. */
    fun alVolverDeAjustes() {
        if (_ui.value.fase == Fase.PERMISO && InstaladorApk.puedeInstalar(app)) instalarSiHayPermiso()
    }

    fun permisoRechazado() {
        _ui.value = _ui.value.copy(mensaje = MensajesActualizacion.PERMISO_RECHAZADO)
    }

    fun reintentar() {
        val info = _ui.value.info ?: return
        if (archivoListo?.exists() == true && _ui.value.fase == Fase.PERMISO) { instalarSiHayPermiso(); return }
        _ui.value = _ui.value.copy(fase = Fase.OFRECIDA, mensaje = null)
        actualizar()
    }

    private fun error(mensaje: String) {
        _ui.value = _ui.value.copy(fase = Fase.ERROR, mensaje = mensaje)
    }

    /** Hay algo que mostrar de forma obligada (bloquea el uso). */
    fun debeBloquear(): Boolean = oferta.value.oferta == Oferta.OBLIGATORIA
}
