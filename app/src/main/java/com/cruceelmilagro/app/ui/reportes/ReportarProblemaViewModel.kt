package com.cruceelmilagro.app.ui.reportes

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.BuildConfig
import com.cruceelmilagro.app.data.reportes.Categoria
import com.cruceelmilagro.app.data.reportes.ReporteLogica
import com.cruceelmilagro.app.data.reportes.ReportesRepository
import com.cruceelmilagro.app.data.reportes.ResultadoEnvio
import com.cruceelmilagro.app.data.reportes.ResultadoTexto
import com.cruceelmilagro.app.utils.ImageHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class UiReportar(
    val categoria: Categoria? = null,
    val descripcion: String = "",
    /** Captura en base64 sin prefijo, ya comprimida a ≤ 200 000 caracteres. */
    val captura: String? = null,
    /** La captura elegida no entró o no se pudo leer: el reporte se enviará sin ella. */
    val avisoCaptura: Boolean = false,
    val errorCategoria: Boolean = false,
    val errorTexto: ResultadoTexto? = null,
    val enviando: Boolean = false,
    val enviado: Boolean = false,
    /** Último resultado distinto de «enviado» (sin red, espera, lleno, rechazado…). */
    val resultado: ResultadoEnvio? = null,
    val datos: ReporteLogica.DatosTecnicos
)

/** Borrador del reporte (sobrevive al giro de pantalla) y envío. El id del intento se conserva si el envío falla, para no duplicar. */
@HiltViewModel
class ReportarProblemaViewModel @Inject constructor(
    private val app: Application,
    private val repo: ReportesRepository
) : AndroidViewModel(app) {

    private val _ui = MutableStateFlow(
        UiReportar(
            datos = ReporteLogica.datosTecnicos(
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong(), Build.VERSION.SDK_INT, Build.MANUFACTURER, Build.MODEL
            )
        )
    )
    val ui: StateFlow<UiReportar> = _ui.asStateFlow()

    private var idIntento: String = repo.idNuevo()

    fun elegirCategoria(c: Categoria?) {
        _ui.value = _ui.value.copy(categoria = c, errorCategoria = false)
    }

    fun escribir(texto: String) {
        if (texto == _ui.value.descripcion) return
        _ui.value = _ui.value.copy(descripcion = texto, errorTexto = null)
    }

    fun adjuntar(uri: Uri) {
        viewModelScope.launch {
            val b64 = withContext(Dispatchers.IO) {
                ImageHelper.uriToBase64(
                    app, uri,
                    ladoMayor = ImageHelper.LADO_MAYOR_CAPTURA_REPORTE,
                    tope = ImageHelper.MAX_CAPTURA_REPORTE_CHARS,
                    soloReducir = true
                )
            }
            // Si no entra o no se lee, el reporte sigue y se envía sin captura (decisión 0018 §2): se avisa
            _ui.value = _ui.value.copy(captura = b64, avisoCaptura = b64 == null)
        }
    }

    fun quitarCaptura() {
        _ui.value = _ui.value.copy(captura = null, avisoCaptura = false)
    }

    fun enviar() {
        val u = _ui.value
        if (u.enviando) return
        val categoria = u.categoria
        if (categoria == null) {
            _ui.value = u.copy(errorCategoria = true)
            return
        }
        val valido = ReporteLogica.validarDescripcion(u.descripcion)
        if (valido != ResultadoTexto.OK) {
            _ui.value = u.copy(errorTexto = valido)
            return
        }
        _ui.value = u.copy(enviando = true, resultado = null, errorTexto = null, errorCategoria = false)
        viewModelScope.launch {
            val r = repo.enviar(idIntento, categoria, u.descripcion, u.datos, u.captura)
            _ui.value = if (r is ResultadoEnvio.Enviado) {
                idIntento = repo.idNuevo()
                _ui.value.copy(enviando = false, enviado = true, resultado = null, descripcion = "", captura = null, categoria = null)
            } else {
                // Un rechazo por el texto (no debería pasar: ya se validó) vuelve a marcar el campo
                _ui.value.copy(enviando = false, resultado = r, errorTexto = (r as? ResultadoEnvio.Invalido)?.motivo)
            }
        }
    }
}
