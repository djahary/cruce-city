package com.cruceelmilagro.app.ui.tienda

import com.cruceelmilagro.app.data.membresia.leerVigentes

import com.cruceelmilagro.app.data.membresia.MembresiaRepository

import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.data.model.Promocion
import com.cruceelmilagro.app.ui.base.BaseViewModel
import com.cruceelmilagro.app.ui.base.UiState
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

data class TiendaData(
    val selectedCategory: String,
    val banners: List<Promocion>,
    val products: List<Producto>,
    /** Hay más productos por traer (paginación). */
    val hayMas: Boolean = false,
    /** La primera página no se pudo traer (sin productos que mostrar). */
    val error: Boolean = false,
    /** Se está trayendo la siguiente página. */
    val cargandoMas: Boolean = false
)

/**
 * Tienda con **paginación** (spec 021, ahorro de cuota de Spark): se leen [PAGINA] productos por vez, nunca la colección completa.
 * Cada lectura de Firestore cobra por documento, y cada producto trae sus imágenes en base64.
 * - Categoría: filtro en el servidor (`categoria ==`), ordenado por id de documento para poder paginar.
 * - Promociones: filtro en el servidor (`precioOferta > 0`).
 * - Búsqueda: busca entre lo ya cargado y, si hay más, trae páginas hasta [MAX_BUSQUEDA] productos (solo mientras se busca).
 */
@HiltViewModel
class TiendaViewModel @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val membresia: MembresiaRepository
) : BaseViewModel() {

    private val _tiendaState = MutableStateFlow<UiState<TiendaData>>(UiState.Loading)
    val tiendaState: StateFlow<UiState<TiendaData>> = _tiendaState

    private var currentCategory = "Todos"
    private var query = ""
    private var banners = listOf<Promocion>()

    private val cargados = mutableListOf<Producto>()
    private var ultimo: DocumentSnapshot? = null
    private var hayMas = false
    private var cargandoMas = false
    private var error = false
    // Evita que una respuesta tardía de otra categoría pise la actual
    private var generacion = 0

    init {
        cargarTodo()
    }

    fun refreshData() = cargarTodo()

    private fun cargarTodo() {
        _tiendaState.value = UiState.Loading
        viewModelScope.launch {
            try {
                // Promociones activas (pocas) para el carrusel de arriba
                // Spec 023: solo promociones de tiendas vigentes (filtro de vencimiento con margen de reloj y reintento)
                val promosSnap = membresia.leerVigentes(firestore) { limite ->
                    val q = firestore.collection("promociones").whereEqualTo("activa", true)
                    if (limite != null) q.whereGreaterThan("vendedorVenceEl", limite) else q
                }
                val now = System.currentTimeMillis()
                banners = promosSnap.toObjects(Promocion::class.java)
                    .filter { it.fechaFin == null || it.fechaFin >= now }
                    .sortedBy { it.prioridad }
            } catch (e: Exception) {
                // Sin promociones reales queda el banner «Publica tus productos»
                banners = emptyList()
            }
            reiniciarProductos()
        }
    }

    /** Vuelve a la primera página de la categoría vigente. */
    private fun reiniciarProductos() {
        generacion++
        cargados.clear()
        ultimo = null
        hayMas = false
        cargandoMas = false
        error = false
        traerPagina(generacion, esPrimera = true)
    }

    /**
     * `limite == null` = cobro inactivo: consulta de siempre. Con el cobro activo (spec 023) las reglas exigen el filtro
     * `vendedorVenceEl > limite`, que obliga a ordenar primero por ese campo; y como Firestore no admite dos filtros de
     * desigualdad, «Promociones» trae los productos vigentes y se queda con los de oferta en el cliente.
     */
    private fun consulta(limite: com.google.firebase.Timestamp?): Query {
        val col = firestore.collection("productos")
        if (limite == null) {
            return when (currentCategory) {
                "Todos" -> col.orderBy(FieldPath.documentId())
                "Promociones" -> col.whereGreaterThan("precioOferta", 0.0)
                else -> col.whereEqualTo("categoria", currentCategory).orderBy(FieldPath.documentId())
            }
        }
        val base = if (currentCategory == "Todos" || currentCategory == "Promociones") col else col.whereEqualTo("categoria", currentCategory)
        return base.whereGreaterThan("vendedorVenceEl", limite).orderBy("vendedorVenceEl").orderBy(FieldPath.documentId())
    }

    private fun traerPagina(gen: Int, esPrimera: Boolean) {
        if (cargandoMas && !esPrimera) return
        cargandoMas = true
        if (!esPrimera) emitir()
        viewModelScope.launch {
            try {
                val cursor = ultimo
                val snap = membresia.leerVigentes(firestore) { limite ->
                    var q = consulta(limite).limit(PAGINA.toLong())
                    cursor?.let { q = q.startAfter(it) }
                    q
                }
                if (gen != generacion) return@launch
                ultimo = snap.documents.lastOrNull() ?: ultimo
                hayMas = snap.size() >= PAGINA
                val pagina = snap.documents.mapNotNull { Producto.fromDocument(it) }.filter { it.disponible }
                cargados.addAll(
                    if (currentCategory == "Promociones") pagina.filter { it.tieneOferta() } else pagina
                )
                cargandoMas = false
                emitir()
                // Mientras se busca, sigue trayendo páginas hasta el tope
                if (query.isNotBlank() && hayMas && cargados.size < MAX_BUSQUEDA && coincidencias().isEmpty()) {
                    traerPagina(gen, esPrimera = false)
                }
            } catch (e: Exception) {
                if (gen != generacion) return@launch
                cargandoMas = false
                // Sin productos de ejemplo: si no hay nada que mostrar se avisa del error (con «Reintentar»)
                if (cargados.isEmpty()) {
                    hayMas = false
                    error = true
                }
                emitir()
            }
        }
    }

    /** Trae la siguiente página (lo llama el scroll al acercarse al final). */
    fun cargarMas() {
        if (hayMas && !cargandoMas && _tiendaState.value is UiState.Success) {
            traerPagina(generacion, esPrimera = false)
        }
    }

    fun setCategory(category: String) {
        if (category == currentCategory) return
        currentCategory = category
        query = ""
        reiniciarProductos()
    }

    fun searchProducts(texto: String) {
        query = texto.trim()
        emitir()
        // Si lo cargado no alcanza, busca en más páginas (hasta el tope)
        if (query.isNotBlank() && hayMas && cargados.size < MAX_BUSQUEDA && coincidencias().isEmpty()) cargarMas()
    }

    private fun coincidencias(): List<Producto> =
        if (query.isBlank()) cargados else cargados.filter {
            it.nombre.contains(query, ignoreCase = true) || it.vendedorNombre.contains(query, ignoreCase = true)
        }

    private fun emitir() {
        _tiendaState.value = UiState.Success(
            TiendaData(currentCategory, banners, coincidencias().toList(), hayMas && cargados.size < MAX_TOTAL, error, cargandoMas)
        )
    }

    companion object {
        const val PAGINA = 20
        /** Tope de productos que se traen mientras se busca por texto. */
        const val MAX_BUSQUEDA = 100
        /** Tope de seguridad de productos cargados en una sola visita. */
        const val MAX_TOTAL = 200
    }
}
