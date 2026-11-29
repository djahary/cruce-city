package com.mypk2.myapplication.ui.screens.auditoria

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.firestore.DocumentSnapshot
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.EntradaLeida
import com.mypk2.myapplication.data.auditoria.FiltrosAuditoria
import com.mypk2.myapplication.data.auditoria.LecturaAuditoria
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Spec 030 · lo que el «Historial de acciones» tiene cargado: la página actual (de 20 en 20), el cursor, los filtros y los nombres de los
 * administradores (1 lectura de `users/{uid}` por administrador, guardada en memoria). **Sin tiempo real**: se lee al abrir, al cambiar un
 * filtro y con **Actualizar**. Solo lectura: la pantalla no ofrece editar ni borrar (las reglas tampoco lo permiten).
 */
@Stable
class AuditoriaEstado(private val scope: CoroutineScope) {
    var filtros by mutableStateOf(FiltrosAuditoria())
        private set
    var lista by mutableStateOf<List<EntradaLeida>>(emptyList())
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

    /** `uid → nombre` de los administradores que ya se leyeron (vacío si el perfil no existe: se muestra el uid corto). */
    val nombres = mutableStateMapOf<String, String>()

    /** Administradores vistos en lo cargado, para el menú «Administrador» (se acumulan: filtrar por uno no hace desaparecer a los demás). */
    var administradores by mutableStateOf<List<String>>(emptyList())
        private set

    private var cursor: DocumentSnapshot? = null

    /** Cada petición lleva un número: si cambian los filtros mientras otra viaja, la respuesta vieja se descarta. */
    private var peticion = 0

    /** Lee la primera página con los filtros actuales. */
    fun cargar() {
        val mia = ++peticion
        estado = EstadoCarga.Cargando
        mensajeError = null
        errorMas = null
        scope.launch {
            val r = AuditoriaRepo.leerHistorial(filtros, null)
            if (mia != peticion) return@launch
            when (r) {
                is ResultadoAccion.Hecho -> {
                    lista = r.valor.entradas; cursor = r.valor.cursor; hayMas = r.valor.hayMas
                    estado = EstadoCarga.Listo
                    alLlegar(r.valor.entradas)
                }
                is ResultadoAccion.Fallo -> { lista = emptyList(); hayMas = false; mensajeError = r.mensaje; estado = EstadoCarga.Error }
            }
        }
    }

    /** Cambiar un filtro **reinicia** la lista (vuelve a la primera página). */
    fun cambiarFiltros(nuevos: FiltrosAuditoria) {
        if (nuevos == filtros) return
        filtros = nuevos
        cargar()
    }

    /** Las 20 siguientes (cursor `startAfter`), sin repetir las que ya están. */
    fun masResultados() {
        if (cargandoMas || !hayMas || estado != EstadoCarga.Listo) return
        val mia = peticion
        cargandoMas = true
        errorMas = null
        scope.launch {
            val r = AuditoriaRepo.leerHistorial(filtros, cursor)
            if (mia != peticion) return@launch
            when (r) {
                is ResultadoAccion.Hecho -> {
                    val ya = lista.map { it.id }.toSet()
                    lista = lista + r.valor.entradas.filter { it.id !in ya }
                    cursor = r.valor.cursor ?: cursor; hayMas = r.valor.hayMas
                    alLlegar(r.valor.entradas)
                }
                is ResultadoAccion.Fallo -> errorMas = r.mensaje
            }
            cargandoMas = false
        }
    }

    /** Acumula los administradores nuevos y lee el nombre de los que aún no se conocen (una lectura por administrador). */
    private fun alLlegar(entradas: List<EntradaLeida>) {
        val nuevos = LecturaAuditoria.administradoresDe(entradas)
        administradores = (administradores + nuevos).distinct()
        for (uid in nuevos.filter { it !in nombres }) {
            nombres[uid] = "" // se marca ya, para no pedirlo dos veces; vacío = sin perfil (se muestra el uid corto)
            scope.launch {
                try {
                    val nombre = AuditoriaRepo.leerNombreDeAdmin(uid)
                    if (nombre.isNotBlank()) nombres[uid] = nombre
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Sin el nombre se muestra el uid corto: no es un error para el administrador.
                }
            }
        }
    }

    /** Nombre del administrador para mostrar: el perfil si se pudo leer; si no, los 8 primeros caracteres del uid. */
    fun nombreDe(uid: String): String = LecturaAuditoria.nombreDeAdmin(uid, nombres)
}
