package com.mypk2.myapplication.ui.screens.membresia

import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.membresia.AjusteMembresia
import com.mypk2.myapplication.data.membresia.CuentaMembresia
import com.mypk2.myapplication.data.membresia.MembresiaCobro
import com.mypk2.myapplication.data.membresia.MembresiaConfig
import com.mypk2.myapplication.data.membresia.MembresiaRepo
import com.mypk2.myapplication.data.membresia.PagoMembresia
import com.mypk2.myapplication.data.membresia.cuentasConRol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Una lista paginada del historial: lo cargado, el cursor de la siguiente página y su estado. */
data class PaginaEstado<T>(
    val estado: EstadoCarga = EstadoCarga.Cargando,
    val lista: List<T> = emptyList(),
    val cursor: DocumentSnapshot? = null,
    val hayMas: Boolean = false,
    val cargandoMas: Boolean = false,
    /** Falló «Cargar más» (se conserva lo ya cargado). */
    val errorMas: Boolean = false,
)

/**
 * Lo que la pantalla de Membresías tiene cargado: configuración, pagos pendientes (en vivo) y cuentas con rol.
 * Cada parte tiene su propio estado de carga para poder mostrar «Cargando», error con **Reintentar** o los datos por separado.
 */
@Stable
class MembresiasEstado(private val scope: CoroutineScope) {
    /** Hora de referencia de las pantallas (se renueva con **Actualizar**). */
    var ahora by mutableLongStateOf(System.currentTimeMillis())
        private set

    var config by mutableStateOf<MembresiaConfig?>(null)
        private set
    var cobro by mutableStateOf<MembresiaCobro?>(null)
        private set
    var configEstado by mutableStateOf(EstadoCarga.Cargando)
        private set

    var pendientes by mutableStateOf<List<PagoMembresia>>(emptyList())
        private set
    var pendientesEstado by mutableStateOf(EstadoCarga.Cargando)
        private set

    var cuentas by mutableStateOf<List<CuentaMembresia>>(emptyList())
        private set
    var cuentasEstado by mutableStateOf(EstadoCarga.Cargando)
        private set

    /** Cuántas veces se pidió «Actualizar»: las pestañas con listas propias (historial) recargan al cambiar. */
    var version by mutableStateOf(0)
        private set

    /** Historial de pagos y de ajustes: de 10 en 10 con «Cargar más». Solo se pide al abrir la pestaña Historial. */
    var historialPagos by mutableStateOf(PaginaEstado<PagoMembresia>())
        private set
    var historialAjustes by mutableStateOf(PaginaEstado<AjusteMembresia>())
        private set

    fun cargarHistorial() {
        historialPagos = PaginaEstado()
        historialAjustes = PaginaEstado()
        scope.launch { historialPagos = leerPagina(historialPagos, null) { MembresiaRepo.leerHistorialPagos(it) } }
        scope.launch { historialAjustes = leerPagina(historialAjustes, null) { MembresiaRepo.leerHistorialAjustes(it) } }
    }

    fun masPagos() {
        val a = historialPagos
        if (a.cargandoMas || !a.hayMas) return
        historialPagos = a.copy(cargandoMas = true)
        scope.launch { historialPagos = leerPagina(historialPagos, a.cursor) { MembresiaRepo.leerHistorialPagos(it) } }
    }

    fun masAjustes() {
        val a = historialAjustes
        if (a.cargandoMas || !a.hayMas) return
        historialAjustes = a.copy(cargandoMas = true)
        scope.launch { historialAjustes = leerPagina(historialAjustes, a.cursor) { MembresiaRepo.leerHistorialAjustes(it) } }
    }

    /** Pide una página y la suma a lo que había (si hay cursor) o la reemplaza; un fallo deja lo que había y marca el error. */
    private suspend fun <T> leerPagina(
        actual: PaginaEstado<T>,
        cursor: DocumentSnapshot?,
        leer: suspend (DocumentSnapshot?) -> MembresiaRepo.Pagina<T>,
    ): PaginaEstado<T> = try {
        val r = leer(cursor)
        PaginaEstado(EstadoCarga.Listo, (if (cursor != null) actual.lista else emptyList()) + r.items, r.cursor ?: cursor, r.hayMas, false)
    } catch (e: Exception) {
        Log.w("MembresiasEstado", "No se pudo leer el historial", e)
        actual.copy(estado = if (cursor != null) actual.estado else EstadoCarga.Error, cargandoMas = false, errorMas = cursor != null)
    }

    /** Engancha los pagos pendientes en vivo. Quien la llama debe hacer `remove()` al salir de la pantalla. */
    fun escuchar(): ListenerRegistration {
        pendientesEstado = EstadoCarga.Cargando
        return MembresiaRepo.escucharPendientes(
            alDatos = { lista, desdeServidor ->
                pendientes = lista
                pendientesEstado = if (desdeServidor) EstadoCarga.Listo else EstadoCarga.Cargando
            },
            alError = { pendientesEstado = EstadoCarga.Error },
        )
    }

    /** Lee la configuración y las cuentas con rol. */
    fun cargar() {
        ahora = System.currentTimeMillis()
        // Si ya había datos, se recargan sin volver a «Cargando» (así no se pierde lo que se estaba escribiendo).
        if (configEstado != EstadoCarga.Listo) configEstado = EstadoCarga.Cargando
        if (cuentasEstado != EstadoCarga.Listo) cuentasEstado = EstadoCarga.Cargando
        scope.launch {
            try {
                val c = MembresiaRepo.leerConfig()
                config = c.config; cobro = c.cobro
                configEstado = EstadoCarga.Listo
            } catch (e: Exception) {
                Log.w("MembresiasEstado", "No se pudo leer la configuración", e)
                configEstado = EstadoCarga.Error
            }
        }
        scope.launch {
            try {
                cuentas = cuentasConRol(MembresiaRepo.leerCuentasConRol())
                cuentasEstado = EstadoCarga.Listo
            } catch (e: Exception) {
                Log.w("MembresiasEstado", "No se pudieron leer las cuentas", e)
                cuentasEstado = EstadoCarga.Error
            }
        }
    }

    /** **Actualizar**: vuelve a leer todo (los pendientes ya vienen en vivo). */
    fun actualizar() {
        version++
        cargar()
    }
}
