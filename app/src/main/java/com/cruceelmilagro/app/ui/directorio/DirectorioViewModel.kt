package com.cruceelmilagro.app.ui.directorio

import com.cruceelmilagro.app.data.model.Autoridad
import com.cruceelmilagro.app.data.model.LiderCalle
import com.cruceelmilagro.app.ui.base.BaseViewModel
import com.cruceelmilagro.app.ui.base.UiState
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * Directorio real (spec 018, decisión 0012): lee `autoridades` y `lideres` en vivo; **nunca inventa datos**.
 * Contrato de campos: `autoridades{cargo, nombreApellido}` y `lideres{calle, nombreApellido, celular}`
 * (`sdd/specs/018-directorio-real/plan-admin-movil.md` §2). El orden es solo de pantalla:
 * autoridades por `cargo`; líderes por `calle` y `nombreApellido`.
 *
 * Sin datos → lista vacía (la pantalla muestra un estado vacío amable). Si la lectura falla → [UiState.Error].
 */
@HiltViewModel
class DirectorioViewModel @Inject constructor(
    private val firestore: FirebaseFirestore
) : BaseViewModel() {

    private val _autoridadesState = MutableStateFlow<UiState<List<Autoridad>>>(UiState.Loading)
    val autoridadesState: StateFlow<UiState<List<Autoridad>>> = _autoridadesState

    private val _lideresState = MutableStateFlow<UiState<List<LiderCalle>>>(UiState.Loading)
    val lideresState: StateFlow<UiState<List<LiderCalle>>> = _lideresState

    private var autoridadesReg: ListenerRegistration? = null
    private var lideresReg: ListenerRegistration? = null

    // Lista completa de líderes (sin filtrar) y búsqueda vigente
    private var allLideres = listOf<LiderCalle>()
    var lideresQuery: String = ""
        private set

    init {
        escuchar()
    }

    /** (Re)abre las dos lecturas en vivo. También sirve para «Reintentar». */
    fun escuchar() {
        autoridadesReg?.remove()
        lideresReg?.remove()
        _autoridadesState.value = UiState.Loading
        _lideresState.value = UiState.Loading

        autoridadesReg = firestore.collection("autoridades").addSnapshotListener { snap, error ->
            if (error != null || snap == null) {
                _autoridadesState.value = UiState.Error("No se pudo cargar")
                return@addSnapshotListener
            }
            val lista = snap.toObjects(Autoridad::class.java)
                .sortedWith(compareBy<Autoridad>({ it.cargo.lowercase() }, { it.nombreApellido.lowercase() }))
            _autoridadesState.value = UiState.Success(lista)
        }

        lideresReg = firestore.collection("lideres").addSnapshotListener { snap, error ->
            if (error != null || snap == null) {
                _lideresState.value = UiState.Error("No se pudo cargar")
                return@addSnapshotListener
            }
            allLideres = snap.toObjects(LiderCalle::class.java)
                .sortedWith(compareBy<LiderCalle>({ it.calle.lowercase() }, { it.nombreApellido.lowercase() }))
            emitirLideres()
        }
    }

    fun filterLideres(query: String) {
        lideresQuery = query.trim()
        if (_lideresState.value is UiState.Success) emitirLideres()
    }

    private fun emitirLideres() {
        val filtrados = if (lideresQuery.isEmpty()) {
            allLideres
        } else {
            allLideres.filter {
                it.nombreApellido.contains(lideresQuery, ignoreCase = true) ||
                    it.calle.contains(lideresQuery, ignoreCase = true)
            }
        }
        _lideresState.value = UiState.Success(filtrados)
    }

    override fun onCleared() {
        autoridadesReg?.remove()
        lideresReg?.remove()
        super.onCleared()
    }
}
