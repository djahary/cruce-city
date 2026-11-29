package com.cruceelmilagro.app.ui.reportes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.reportes.ReporteApp
import com.cruceelmilagro.app.data.reportes.ReportesRepository
import com.cruceelmilagro.app.data.reportes.ResultadoLista
import com.google.firebase.firestore.DocumentSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class EstadoLista { CARGANDO, CON_DATOS, VACIO, ERROR, SIN_RED }

data class UiMisReportes(
    val estado: EstadoLista = EstadoLista.CARGANDO,
    val reportes: List<ReporteApp> = emptyList(),
    val hayMas: Boolean = false,
    val cargandoMas: Boolean = false
)

/** «Mis reportes» (spec 025 R4): de 20 en 20 con lectura puntual (sin oyente); «Actualizar» y «Ver más» a mano. */
@HiltViewModel
class MisReportesViewModel @Inject constructor(private val repo: ReportesRepository) : ViewModel() {

    private val _ui = MutableStateFlow(UiMisReportes())
    val ui: StateFlow<UiMisReportes> = _ui.asStateFlow()

    private var ultimo: DocumentSnapshot? = null
    private var ocupado = false

    init { cargar() }

    /** Primera página (también para «Actualizar» y «Reintentar»). */
    fun cargar() {
        if (ocupado) return
        ocupado = true
        _ui.value = UiMisReportes(estado = EstadoLista.CARGANDO)
        viewModelScope.launch {
            when (val r = repo.misReportes(null)) {
                is ResultadoLista.Ok -> {
                    ultimo = r.pagina.ultimo
                    _ui.value = UiMisReportes(
                        estado = if (r.pagina.reportes.isEmpty()) EstadoLista.VACIO else EstadoLista.CON_DATOS,
                        reportes = r.pagina.reportes,
                        hayMas = r.pagina.hayMas
                    )
                }
                ResultadoLista.SinRed -> _ui.value = UiMisReportes(estado = EstadoLista.SIN_RED)
                ResultadoLista.Error -> _ui.value = UiMisReportes(estado = EstadoLista.ERROR)
            }
            ocupado = false
        }
    }

    fun verMas() {
        val actual = _ui.value
        if (ocupado || !actual.hayMas || actual.estado != EstadoLista.CON_DATOS) return
        ocupado = true
        _ui.value = actual.copy(cargandoMas = true)
        viewModelScope.launch {
            when (val r = repo.misReportes(ultimo)) {
                is ResultadoLista.Ok -> {
                    ultimo = r.pagina.ultimo
                    _ui.value = actual.copy(reportes = actual.reportes + r.pagina.reportes, hayMas = r.pagina.hayMas, cargandoMas = false)
                }
                // Sin red o error al pedir más: se conserva lo que ya hay y el botón «Ver más» sigue disponible
                else -> _ui.value = actual.copy(cargandoMas = false)
            }
            ocupado = false
        }
    }
}
