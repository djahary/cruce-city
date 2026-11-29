package com.mypk2.myapplication.ui.screens.reportes

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.firestore.DocumentSnapshot
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.reportes.EstadoReporte
import com.mypk2.myapplication.data.reportes.FiltrosReportes
import com.mypk2.myapplication.data.reportes.ReporteApp
import com.mypk2.myapplication.data.reportes.ReportesRepo
import com.mypk2.myapplication.data.reportes.ResultadoReportes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Lo que la bandeja tiene cargado: la página actual de reportes (de 20 en 20), el cursor, los filtros y el contador de nuevos
 * (que vive en [DataCache.reportesNuevos] para que el Dashboard y Más lo reutilicen sin leer nada). **Sin tiempo real**: se lee al
 * abrir, al cambiar un filtro y con **Actualizar**.
 */
@Stable
class ReportesEstado(private val scope: CoroutineScope) {
    var filtros by mutableStateOf(FiltrosReportes())
        private set
    var lista by mutableStateOf<List<ReporteApp>>(emptyList())
        private set
    var estado by mutableStateOf(EstadoCarga.Cargando)
        private set
    var mensajeError by mutableStateOf<String?>(null)
        private set
    var hayMas by mutableStateOf(false)
        private set
    var cargandoMas by mutableStateOf(false)
        private set
    var errorMas by mutableStateOf<String?>(null)
        private set

    private var cursor: DocumentSnapshot? = null

    /** Cada petición lleva un número: si cambian los filtros mientras otra viaja, la respuesta vieja se descarta. */
    private var peticion = 0

    /** Lee la primera página con los filtros actuales y vuelve a contar los nuevos. */
    fun cargar() {
        val mia = ++peticion
        estado = EstadoCarga.Cargando
        mensajeError = null
        errorMas = null
        scope.launch {
            val r = ReportesRepo.leerReportes(filtros, null)
            if (mia != peticion) return@launch
            when (r) {
                is ResultadoReportes.Hecho -> {
                    lista = r.valor.reportes; cursor = r.valor.cursor; hayMas = r.valor.hayMas
                    estado = EstadoCarga.Listo
                }
                is ResultadoReportes.Fallo -> { lista = emptyList(); hayMas = false; mensajeError = r.mensaje; estado = EstadoCarga.Error }
            }
        }
        contar()
    }

    /** Cambiar un filtro **reinicia** la lista (vuelve a la primera página). */
    fun cambiarFiltros(nuevos: FiltrosReportes) {
        if (nuevos == filtros) return
        filtros = nuevos
        cargar()
    }

    /** Los 20 siguientes (cursor `startAfter`), sin repetir los que ya están. */
    fun masResultados() {
        if (cargandoMas || !hayMas || estado != EstadoCarga.Listo) return
        val mia = peticion
        cargandoMas = true
        errorMas = null
        scope.launch {
            val r = ReportesRepo.leerReportes(filtros, cursor)
            if (mia != peticion) return@launch
            when (r) {
                is ResultadoReportes.Hecho -> {
                    val ya = lista.map { it.id }.toSet()
                    lista = lista + r.valor.reportes.filter { it.id !in ya }
                    cursor = r.valor.cursor ?: cursor; hayMas = r.valor.hayMas
                }
                is ResultadoReportes.Fallo -> errorMas = r.mensaje
            }
            cargandoMas = false
        }
    }

    /** `count()` de los nuevos. Si falla, el contador queda en -1 (la fila del Dashboard dice «No se pudo contar»). */
    fun contar() {
        scope.launch { DataCache.reportesNuevos = (ReportesRepo.contarNuevos() as? ResultadoReportes.Hecho)?.valor ?: -1 }
    }

    /**
     * Un reporte cambió de estado (lo hizo este teléfono): se actualiza la lista sin recargar. Si el filtro de estado ya no lo
     * incluye, sale de la lista; el contador de nuevos baja o sube en pantalla sin releer.
     */
    fun aplicarCambio(id: String, antes: String, nuevo: EstadoReporte) {
        val visible = filtros.estado == null || filtros.estado == nuevo
        lista = if (visible) lista.map { if (it.id == id) it.copy(estado = nuevo.codigo) else it } else lista.filterNot { it.id == id }
        if (antes == EstadoReporte.NUEVO.codigo && nuevo != EstadoReporte.NUEVO && DataCache.reportesNuevos > 0) DataCache.reportesNuevos -= 1
    }

    /** Un reporte cambió de estado en el servidor sin que este teléfono lo supiera (conflicto): se corrige con lo que se leyó. */
    fun sincronizar(leido: ReporteApp) {
        val deEstado = filtros.estado
        val visible = deEstado == null || deEstado.codigo == leido.estado
        lista = if (visible) lista.map { if (it.id == leido.id) leido else it } else lista.filterNot { it.id == leido.id }
        contar()
    }
}
