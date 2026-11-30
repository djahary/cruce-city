package com.cruceelmilagro.app.ui.obras

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TimelineItem(
    val fecha: String = "",
    val mensaje: String = ""
)

@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class Obra(
    val id: String = "",
    val titulo: String = "",
    val descripcionCorta: String = "",
    val descripcionCompleta: String = "",
    val estado: String = "",
    /** Solo una URL `https://` (spec 022). */
    val imageUrl: String = "",
    val imagenesVersion: String = "",
    val numImagenes: Int = 0,
    val fechaActualizacion: String = "",
    val progreso0: Int? = null,
    val progreso: Int? = null,
    val timeline: List<TimelineItem> = emptyList()
)

/** Estado de la pantalla de obras (spec 006): esqueleto, lista (posiblemente vacía) o error con «Reintentar». Nunca datos inventados. */
sealed class ObrasUi {
    object Cargando : ObrasUi()
    data class Lista(val obras: List<Obra>, val hayObras: Boolean) : ObrasUi()
    object Error : ObrasUi()
}

@HiltViewModel
class ObrasViewModel @Inject constructor(
    private val firestore: FirebaseFirestore
) : ViewModel() {

    private var allObras = listOf<Obra>()
    private val _obrasState = MutableStateFlow<ObrasUi>(ObrasUi.Cargando)
    val obrasState: StateFlow<ObrasUi> = _obrasState
    private var activeFilter = "Todas"
    private var registro: com.google.firebase.firestore.ListenerRegistration? = null

    init {
        loadObras()
    }

    /** (Re)abre la lectura en vivo; también sirve para «Reintentar». */
    fun loadObras() {
        registro?.remove()
        _obrasState.value = ObrasUi.Cargando
        registro = firestore.collection("obras")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    _obrasState.value = ObrasUi.Error
                    return@addSnapshotListener
                }
                allObras = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(Obra::class.java)?.copy(id = doc.id)
                }
                applyFilter()
            }
    }

    fun setFiltro(filtro: String) {
        if (activeFilter != filtro) {
            activeFilter = filtro
            if (_obrasState.value is ObrasUi.Lista) applyFilter()
        }
    }

    private fun applyFilter() {
        val visibles = if (activeFilter == "Todas") allObras else allObras.filter { it.estado == activeFilter }
        _obrasState.value = ObrasUi.Lista(visibles, allObras.isNotEmpty())
    }

    override fun onCleared() {
        registro?.remove()
        super.onCleared()
    }
}
