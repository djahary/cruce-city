package com.cruceelmilagro.app.ui.home

import com.cruceelmilagro.app.data.membresia.leerVigentes

import com.cruceelmilagro.app.data.membresia.MembresiaRepository

import androidx.lifecycle.viewModelScope
import com.cruceelmilagro.app.data.model.Noticia
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.ui.base.BaseViewModel
import com.cruceelmilagro.app.ui.base.UiState
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

import com.cruceelmilagro.app.ui.obras.Obra

data class HomeData(
    /** Primer nombre del vecino (null si aún no cargó o no tiene). */
    val nombre: String?,
    /** `fotoVersion` del perfil (spec 022; vacía = se muestra la inicial). La foto sale de `users/{uid}/imagenes/avatar` con caché por versión. */
    val fotoPerfil: String,
    val dailyFact: String,
    val selectedLocation: String,
    /** Noticia más reciente de la localidad elegida: la del tile destacado (con foto si alguna la tiene). */
    val noticiaDestacada: Noticia?,
    /** Resto de noticias para el feed lineal (sin la destacada). */
    val normalNews: List<Noticia>,
    /** Productos con oferta activa (hasta 5) para el tile «Ofertas de la tienda». */
    val ofertas: List<Producto>,
    /** Obras «En Ejecución» según los datos reales; null si no hay obras reales (no se inventa el número). */
    val obrasEnEjecucion: Int?,
    val selectedObraFilter: String,
    val filteredObras: List<Obra>
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val membresia: MembresiaRepository
) : BaseViewModel() {

    private val _homeState = MutableStateFlow<UiState<HomeData>>(UiState.Loading)
    val homeState: StateFlow<UiState<HomeData>> = _homeState

    private var nombre: String? = null
    private var fotoPerfil = ""
    private var ofertas: List<Producto> = emptyList()
    private var obrasReales = false
    private var dailyFact = DatoDelDia.TEXTO_POR_DEFECTO
    private var selectedLocation = "Cruce el Milagro"
    
    private var selectedObraFilter = "Todas"
    
    private var lastDocument: DocumentSnapshot? = null
    private var isLastPage = false
    private val currentNews = mutableListOf<Noticia>()
    private val currentObras = mutableListOf<Obra>()
    private var isLoading = false
    // El esqueleto de carga se mantiene hasta que llegó la primera página de noticias (o falló)
    private var newsLoaded = false
    private var newsError = false

    init {
        loadHomeConfig()
        loadUser()
        loadOfertas()
        loadNews(true)
        loadObras()
    }

    fun setLocationFilter(location: String) {
        if (selectedLocation != location) {
            selectedLocation = location
            loadNews(true)
        }
    }

    fun refreshAllData() {
        loadHomeConfig()
        loadUser()
        loadOfertas()
        loadNews(true)
        loadObras()
    }

    fun loadMoreNews() {
        if (!isLastPage && _homeState.value is UiState.Success) {
            loadNews(false)
        }
    }

    private fun loadHomeConfig() {
        viewModelScope.launch {
            try {
                val snapshot = firestore.collection("appConfig").document("home").get().await()
                // La frase de la cabecera se retiró (decisión 0009 §9): `frasePueblo` ya no se lee.
                // Dato del día común (decisión 0010 §1): (díaDelAño − 1) mod n en America/Lima, igual que web y admin móvil.
                val datos = (snapshot.get("datosEducativos") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                dailyFact = DatoDelDia.de(datos) ?: DatoDelDia.TEXTO_POR_DEFECTO
                emitCurrentState()
            } catch (e: Exception) {
                emitCurrentState()
            }
        }
    }

    /** Nombre y foto del vecino para el saludo y el avatar del encabezado. */
    private fun loadUser() {
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch {
            try {
                val doc = firestore.collection("users").document(uid).get().await()
                nombre = doc.getString("nombre")?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }
                fotoPerfil = doc.getString("fotoVersion") ?: ""
            } catch (e: Exception) {
                // Sin conexión: el saludo queda en «Hola, vecino»
            }
            emitCurrentState()
        }
    }

    /** Hasta 5 productos con oferta activa, de los datos reales de la tienda (lee a lo sumo 10 documentos). */
    private fun loadOfertas() {
        viewModelScope.launch {
            try {
                // Spec 021: solo los productos que traen precio de oferta y como máximo 10 documentos
                // (antes se leía TODA la colección, con las imágenes de cada producto, en cada apertura del Inicio)
                // Spec 023: con el cobro activo las reglas exigen el filtro de vigencia del vendedor y no se pueden combinar dos
                // desigualdades, así que se traen los 20 vigentes más recientes y se eligen las ofertas en el cliente
                val snap = membresia.leerVigentes(firestore) { limite ->
                    val col = firestore.collection("productos")
                    if (limite == null) col.whereGreaterThan("precioOferta", 0.0).limit(10)
                    else col.whereGreaterThan("vendedorVenceEl", limite).orderBy("vendedorVenceEl").limit(20)
                }
                ofertas = snap.documents
                    .mapNotNull { Producto.fromDocument(it) }
                    .filter { it.disponible && it.tieneOferta() }
                    .take(5)
            } catch (e: Exception) {
                ofertas = emptyList() // sin ofertas el tile se oculta
            }
            emitCurrentState()
        }
    }

    private fun loadNews(isFirstPage: Boolean) {
        if (isLoading) return
        isLoading = true

        viewModelScope.launch {
            if (isFirstPage) {
                lastDocument = null
                isLastPage = false
                currentNews.clear()
            }
            
            try {
                // Obtenemos noticias sin filtrar por ubicación para tener noticias de todo el Perú
                var query = firestore.collection("noticias")
                    .orderBy("fechaPublicacion", Query.Direction.DESCENDING)
                    .limit(20)

                if (lastDocument != null) {
                    query = query.startAfter(lastDocument!!)
                }

                val snapshot = query.get().await()
                if (!snapshot.isEmpty) {
                    lastDocument = snapshot.documents.last()
                } else {
                    isLastPage = true
                }

                val newNews = snapshot.toObjects(Noticia::class.java)
                val uniqueNewNews = newNews.filter { newItem ->
                    currentNews.none { existingItem -> existingItem.idNoticia == newItem.idNoticia }
                }
                currentNews.addAll(uniqueNewNews)
                
                newsError = false
                newsLoaded = true
                emitCurrentState()
            } catch (e: Exception) {
                // Spec 006: nada de noticias de ejemplo; si no hay ninguna cargada se muestra el error con «volver a intentar»
                newsError = true
                newsLoaded = true
                emitCurrentState()
            } finally {
                isLoading = false
            }
        }
    }
    
    fun setObraFilter(filter: String) {
        if (selectedObraFilter != filter) {
            selectedObraFilter = filter
            emitCurrentState()
        }
    }

    private fun loadObras() {
        firestore.collection("obras")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || snapshot.isEmpty) {
                    // Sin obras de ejemplo: lista vacía (la pantalla muestra su estado vacío)
                    obrasReales = false
                    currentObras.clear()
                    emitCurrentState()
                    return@addSnapshotListener
                }

                val list = mutableListOf<Obra>()
                for (doc in snapshot.documents) {
                    val obra = doc.toObject(Obra::class.java)
                    if (obra != null) {
                        list.add(obra.copy(id = doc.id))
                    }
                }
                obrasReales = list.isNotEmpty()
                currentObras.clear()
                currentObras.addAll(list)
                emitCurrentState()
            }
    }

    private fun emitCurrentState() {
        if (!newsLoaded) return
        val filteredNews = currentNews.filter { it.ubicacion.equals(selectedLocation, ignoreCase = true) }

        // Tile destacado: la más reciente con foto; si ninguna tiene foto, la más reciente a secas
        val destacada = filteredNews.firstOrNull { it.tieneImagen() } ?: filteredNews.firstOrNull()
        val normal = filteredNews.filter { it !== destacada }

        val obrasSource: List<Obra> = currentObras
        val filteredObras = if (selectedObraFilter == "Todas") {
            obrasSource
        } else {
            obrasSource.filter { it.estado == selectedObraFilter }
        }
        val enEjecucion = if (obrasReales) currentObras.count { it.estado == "En Ejecución" } else null

        if (newsError && currentNews.isEmpty()) {
            _homeState.value = UiState.Error("No se pudieron cargar las noticias")
            return
        }
        _homeState.value = UiState.Success(
            HomeData(
                nombre, fotoPerfil, dailyFact, selectedLocation, destacada, normal,
                ofertas, enEjecucion, selectedObraFilter, filteredObras
            )
        )
    }
}
