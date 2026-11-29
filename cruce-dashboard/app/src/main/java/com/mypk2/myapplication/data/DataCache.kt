package com.mypk2.myapplication.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Caché en memoria a nivel de proceso. Permite que al volver a un módulo los datos
 * aparezcan al instante (sin spinner de carga) mientras se refrescan en segundo plano.
 * Las listas son observables por Compose, así que la UI se actualiza sola al refrescar.
 */
object DataCache {
    // Dashboard
    var usersCount by mutableIntStateOf(0)
    var requestsCount by mutableIntStateOf(0)
    var productsCount by mutableIntStateOf(0)
    var vendedoresCount by mutableIntStateOf(0)
    var choferesCount by mutableIntStateOf(0)
    var noticiasCount by mutableIntStateOf(0)
    var obrasCount by mutableIntStateOf(0)
    var obrasProgreso by mutableIntStateOf(0)
    var obrasEjecucion by mutableIntStateOf(0)
    var obrasFinalizadas by mutableIntStateOf(0)
    var choferesOnline by mutableIntStateOf(0)
    var choferRequestsPending by mutableIntStateOf(0)
    var adRequestsPending by mutableIntStateOf(0)
    /** Spec 023: pagos de membresía en estado `Pendiente` (se cuentan en el servidor, sin bajar las capturas). */
    var pagosMembresiaPending by mutableIntStateOf(0)
    /** Spec 025: reportes de la app en estado `nuevo` (`count()` del servidor). -1 = aún no se sabe o no se pudo contar. */
    var reportesNuevos by mutableIntStateOf(-1)
    var viajesActivos by mutableIntStateOf(0)
    var postsTotal by mutableIntStateOf(0)
    var quejas by mutableIntStateOf(0)
    var sugerencias by mutableIntStateOf(0)
    var reclamos by mutableIntStateOf(0)
    var ultimaNoticia by mutableStateOf("")
    var dashLoaded by mutableStateOf(false)

    // Usuarios
    val usuarios = mutableStateListOf<Usuario>()
    var usuariosLoaded by mutableStateOf(false)
    /** `uid → dni y teléfono` desde `collectionGroup("privado")` (spec 010). Solo los lee el admin. */
    val privados = mutableStateMapOf<String, DatosPrivados>()

    // Noticias + inicio
    val noticias = mutableStateListOf<Noticia>()
    var noticiasLoaded by mutableStateOf(false)
    var homePhrase by mutableStateOf("La fuerza de nuestra comunidad")
    val datosEducativos = mutableStateListOf<String>()
    var homeLoaded by mutableStateOf(false)

    // Obras
    val obras = mutableStateListOf<Obra>()
    var obrasLoaded by mutableStateOf(false)

    // Tienda
    val solicitudes = mutableStateListOf<SolicitudVendedor>()
    val productos = mutableStateListOf<Producto>()
    val tiendas = mutableStateListOf<Usuario>()
    val promociones = mutableStateListOf<Promocion>()
    val publicidad = mutableStateListOf<Publicidad>()
    val adRequests = mutableStateListOf<SolicitudPublicidad>()
    var tiendaLoaded by mutableStateOf(false)

    // Directorio (spec 018): listas en vivo y el estado de cada lectura
    val autoridades = mutableStateListOf<Autoridad>()
    var autoridadesEstado by mutableStateOf(EstadoCarga.Cargando)
    val lideres = mutableStateListOf<LiderCalle>()
    var lideresEstado by mutableStateOf(EstadoCarga.Cargando)
}

/** Estado de una lectura en vivo: aún no llegó el primer dato, ya llegó, o falló. */
enum class EstadoCarga { Cargando, Listo, Error }
