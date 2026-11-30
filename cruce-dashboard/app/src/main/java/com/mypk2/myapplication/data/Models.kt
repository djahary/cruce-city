package com.mypk2.myapplication.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

// ---------- Usuarios ----------
/**
 * Perfil público `users/{uid}`. Desde la spec 010 NO trae `dni` ni `telefono`: viven en `users/{uid}/privado/datos`
 * (ver [DatosPrivados] y `PrivadoRepo`).
 */
data class Usuario(
    val id: String,
    val nombre: String,
    val esAdmin: Boolean,
    val esVendedor: Boolean,
    val esChofer: Boolean,
    val nombreNegocio: String,
    val suspendido: Boolean,
    val motivoSuspension: String,
    /** Spec 023: vencimiento de la membresía por rol, en milisegundos (0 si no hay). */
    val venceTienda: Long = 0L,
    val venceTaxi: Long = 0L,
    /** Spec 028: hora (ms) en que el vecino pidió eliminar su cuenta (`users/{uid}.enBaja`); 0 si no la pidió. */
    val enBaja: Long = 0L
) {
    companion object {
        fun from(d: DocumentSnapshot) = Usuario(
            id = d.id,
            nombre = d.getString("nombre") ?: "",
            esAdmin = d.getBoolean("esAdmin") ?: false,
            esVendedor = d.getBoolean("esVendedor") ?: false,
            esChofer = d.getBoolean("esChofer") ?: false,
            nombreNegocio = d.getString("nombreNegocio") ?: "",
            suspendido = d.getBoolean("suspendido") ?: false,
            motivoSuspension = d.getString("motivoSuspension") ?: "",
            venceTienda = com.mypk2.myapplication.data.membresia.aMs(d.get("venceTienda")),
            venceTaxi = com.mypk2.myapplication.data.membresia.aMs(d.get("venceTaxi")),
            enBaja = com.mypk2.myapplication.data.membresia.aMs(d.get("enBaja"))
        )
    }
}

// ---------- Noticias ----------
data class Noticia(
    val id: String,
    val titulo: String,
    val contenido: String,
    val ubicacion: String,
    val imagenUrl: String,
    val fechaPublicacion: Timestamp?,
    /** Spec 022: versión de la foto subida (`imagenesVersion`); vacío si el documento no tiene foto subida. La lista pide solo `imagenes/mini`. */
    val imagenesVersion: String = ""
) {
    companion object {
        fun from(d: DocumentSnapshot) = Noticia(
            id = d.id,
            titulo = d.getString("titulo") ?: "",
            contenido = d.getString("contenido") ?: "",
            ubicacion = d.getString("ubicacion") ?: "Cruce el Milagro",
            imagenUrl = d.getString("imagenUrl") ?: "",
            fechaPublicacion = d.getTimestamp("fechaPublicacion"),
            imagenesVersion = com.mypk2.myapplication.data.imagenes.LecturaImagenes.imagenesDelPrincipal(d.data)?.version.orEmpty()
        )
    }
}

// ---------- Obras ----------
data class TimelineItem(val fecha: String, val mensaje: String)

data class Obra(
    val id: String,
    val titulo: String,
    val descripcionCompleta: String,
    val descripcionCorta: String,
    val estado: String,
    val imageUrl: String,
    val progreso: Int,
    val fechaActualizacion: String,
    val timeline: List<TimelineItem>,
    /** Spec 022: versión de la foto subida; vacío si no hay. */
    val imagenesVersion: String = ""
) {
    companion object {
        @Suppress("UNCHECKED_CAST")
        fun from(d: DocumentSnapshot): Obra {
            val tl = (d.get("timeline") as? List<Map<String, Any?>>).orEmpty().map {
                TimelineItem(
                    fecha = it["fecha"]?.toString() ?: "",
                    mensaje = it["mensaje"]?.toString() ?: ""
                )
            }
            return Obra(
                id = d.id,
                titulo = d.getString("titulo") ?: "",
                descripcionCompleta = d.getString("descripcionCompleta") ?: "",
                descripcionCorta = d.getString("descripcionCorta") ?: "",
                estado = d.getString("estado") ?: "En Planificación",
                imageUrl = d.getString("imageUrl") ?: "",
                progreso = (d.getLong("progreso") ?: 0L).toInt(),
                fechaActualizacion = d.getString("fechaActualizacion") ?: "",
                timeline = tl,
                imagenesVersion = com.mypk2.myapplication.data.imagenes.LecturaImagenes.imagenesDelPrincipal(d.data)?.version.orEmpty()
            )
        }
    }
}

// ---------- Comunidad ----------
data class Publicacion(
    val id: String,
    val contenido: String,
    val tipo: String,
    val fecha: Timestamp?,
    val uidAutor: String,
    val esAnonimo: Boolean,
    val destacado: Boolean,
    val reportes: Int,
    val imagenUrl: String,
    /** Spec 022: versión de las fotos subidas; vacío si no hay. */
    val imagenesVersion: String = "",
    val numImagenes: Int = 0
) {
    companion object {
        fun from(d: DocumentSnapshot) = Publicacion(
            id = d.id,
            contenido = d.getString("contenido") ?: "",
            tipo = d.getString("tipo") ?: "Post",
            fecha = d.getTimestamp("fecha"),
            uidAutor = d.getString("uidAutor") ?: "",
            esAnonimo = d.getBoolean("esAnonimo") ?: false,
            destacado = d.getBoolean("destacado") ?: false,
            reportes = (d.getLong("reportes") ?: 0L).toInt(),
            imagenUrl = d.getString("imagenUrl") ?: "",
            imagenesVersion = com.mypk2.myapplication.data.imagenes.LecturaImagenes.imagenesDelPrincipal(d.data)?.version.orEmpty(),
            numImagenes = com.mypk2.myapplication.data.imagenes.LecturaImagenes.imagenesDelPrincipal(d.data)?.numImagenes ?: 0
        )
    }
}

// ---------- Tienda: Productos ----------
data class Producto(
    val id: String,
    val nombre: String,
    val precio: Double,
    val disponible: Boolean,
    val imagenUrl: String,
    val descripcion: String,
    val nombreNegocio: String,
    val categoria: String
) {
    companion object {
        fun from(d: DocumentSnapshot) = Producto(
            id = d.id,
            nombre = d.getString("nombre") ?: "Producto",
            precio = (d.getDouble("precio") ?: 0.0),
            disponible = d.getBoolean("disponible") ?: true,
            imagenUrl = d.getString("imagenUrl") ?: (d.getString("imagen") ?: ""),
            descripcion = d.getString("descripcion") ?: "",
            nombreNegocio = d.getString("nombreNegocio") ?: "",
            categoria = d.getString("categoria") ?: ""
        )
    }
}

// ---------- Tienda: Solicitud de vendedor ----------
data class SolicitudVendedor(
    val id: String,
    val uid: String,
    val nombre: String,
    val nombreNegocio: String,
    val dni: String,
    val telefono: String,
    val tipo: String,
    val estado: String,
    val descripcion: String
) {
    companion object {
        fun from(d: DocumentSnapshot) = SolicitudVendedor(
            id = d.id,
            uid = d.getString("uid") ?: d.id,
            nombre = d.getString("nombre") ?: "",
            nombreNegocio = d.getString("nombreNegocio") ?: (d.getString("negocio") ?: ""),
            dni = d.getString("dni") ?: "",
            telefono = d.getString("telefono") ?: "",
            tipo = d.getString("tipo") ?: "Vendedor",
            estado = d.getString("estado") ?: "Pendiente",
            descripcion = d.getString("descripcion") ?: ""
        )
    }
}

// ---------- Tienda: Promociones ----------
data class Promocion(
    val id: String,
    val tipo: String,
    val imagen: String,
    val prioridad: Int,
    val targetId: String,
    val targetNombre: String,
    val fechaFin: Long?,
    val activa: Boolean,
    /** Spec 022: versión de la foto subida; vacío si no hay. */
    val imagenesVersion: String = ""
) {
    companion object {
        fun from(d: DocumentSnapshot) = Promocion(
            id = d.id,
            tipo = d.getString("tipo") ?: "ninguno",
            imagen = d.getString("imagen") ?: (d.getString("imagenUrl") ?: ""),
            prioridad = (d.getLong("prioridad") ?: 1L).toInt(),
            targetId = d.getString("targetId") ?: "",
            targetNombre = d.getString("targetNombre") ?: "",
            fechaFin = d.getLong("fechaFin"),
            activa = d.getBoolean("activa") ?: true,
            imagenesVersion = com.mypk2.myapplication.data.imagenes.LecturaImagenes.imagenesDelPrincipal(d.data)?.version.orEmpty()
        )
    }
}

// ---------- Tienda: Publicidad publicada ----------
data class Publicidad(
    val id: String,
    val tipo: String,
    val imagen: String,
    val prioridad: Int,
    val activo: Boolean,
    val fechaExpiracion: Long,
    val duracionDias: Int,
    val solicitudId: String,
    val uidVendedor: String,
    val nombreTienda: String,
    val titulo: String,
    val rutaTipo: String,
    val rutaValor: String,
    val timestamp: Long,
    /** Spec 022: versión de la foto subida; vacío si no hay. */
    val imagenesVersion: String = ""
) {
    companion object {
        fun from(d: DocumentSnapshot) = Publicidad(
            id = d.id,
            tipo = d.getString("tipo") ?: "banner",
            imagen = d.getString("imagen") ?: "",
            prioridad = (d.getLong("prioridad") ?: 1L).toInt(),
            activo = d.getBoolean("activo") ?: true,
            fechaExpiracion = d.getLong("fechaExpiracion") ?: 0L,
            duracionDias = (d.getLong("duracionDias") ?: 0L).toInt(),
            solicitudId = d.getString("solicitudId") ?: "",
            uidVendedor = d.getString("uidVendedor") ?: "",
            nombreTienda = d.getString("nombreTienda") ?: "",
            titulo = d.getString("titulo") ?: "",
            rutaTipo = d.getString("rutaTipo") ?: "ninguno",
            rutaValor = d.getString("rutaValor") ?: "",
            timestamp = d.getLong("timestamp") ?: 0L,
            imagenesVersion = com.mypk2.myapplication.data.imagenes.LecturaImagenes.imagenesDelPrincipal(d.data)?.version.orEmpty()
        )
    }
}

// ---------- Tienda: Solicitud de publicidad ----------
data class SolicitudPublicidad(
    val id: String,
    val tipo: String,
    val estado: String,
    val costo: Double,
    val yapeNumero: String,
    val uidVendedor: String,
    val nombreNegocio: String,
    val nombreTienda: String,
    val titulo: String,
    val rutaTipo: String,
    val rutaValor: String,
    val duracionDias: Int,
    val imagen: String,
    val timestamp: Long
) {
    companion object {
        fun from(d: DocumentSnapshot) = SolicitudPublicidad(
            id = d.id,
            tipo = d.getString("tipo") ?: "banner",
            estado = d.getString("estado") ?: "pendiente",
            costo = d.getDouble("costo") ?: 0.0,
            yapeNumero = d.getString("yapeNumero") ?: "",
            uidVendedor = d.getString("uidVendedor") ?: "",
            nombreNegocio = d.getString("nombreNegocio") ?: "",
            nombreTienda = d.getString("nombreTienda") ?: "",
            titulo = d.getString("titulo") ?: "",
            rutaTipo = d.getString("rutaTipo") ?: "ninguno",
            rutaValor = d.getString("rutaValor") ?: "",
            duracionDias = (d.getLong("duracionDias") ?: 0L).toInt(),
            imagen = d.getString("imagen") ?: "",
            timestamp = d.getLong("timestamp") ?: 0L
        )
    }
}

// ---------- iTaxi ----------
data class SolicitudChofer(
    val id: String,
    val nombre: String,
    val placa: String,
    val modelo: String,
    val color: String,
    val estado: String,
    val fotoVehiculo: String
) {
    companion object {
        fun from(d: DocumentSnapshot) = SolicitudChofer(
            id = d.id,
            nombre = d.getString("nombre") ?: "",
            placa = d.getString("placa") ?: "",
            modelo = d.getString("modelo") ?: "",
            color = d.getString("color") ?: "",
            estado = d.getString("estado") ?: "Pendiente",
            fotoVehiculo = d.getString("fotoVehiculo") ?: ""
        )
    }
}

data class ChoferActivo(
    val uid: String,
    val online: Boolean,
    val nombre: String,
    val placa: String,
    val latitude: Double?,
    val longitude: Double?
) {
    companion object {
        fun from(d: DocumentSnapshot) = ChoferActivo(
            uid = d.getString("uid") ?: d.id,
            online = d.getBoolean("online") ?: false,
            nombre = d.getString("nombre") ?: "Chofer",
            placa = d.getString("placa") ?: "",
            latitude = d.getDouble("latitude"),
            longitude = d.getDouble("longitude")
        )
    }
}

data class Viaje(
    val id: String,
    val estado: String,
    val pasajeroNombre: String,
    val choferNombre: String,
    val origenNombre: String,
    val destinoNombre: String,
    val precioFinal: Double,
    val precioPropuestoPasajero: Double
) {
    companion object {
        fun from(d: DocumentSnapshot) = Viaje(
            id = d.id,
            estado = d.getString("estado") ?: "",
            pasajeroNombre = d.getString("pasajeroNombre") ?: "Pasajero",
            choferNombre = d.getString("choferNombre") ?: "",
            origenNombre = d.getString("origenNombre") ?: "Origen",
            destinoNombre = d.getString("destinoNombre") ?: "Destino",
            precioFinal = d.getDouble("precioFinal") ?: 0.0,
            precioPropuestoPasajero = d.getDouble("precioPropuestoPasajero") ?: 0.0
        )
    }
}

// ---------- Directorio (spec 018; contrato en plan-admin-movil.md §2) ----------
/** `autoridades/{id}`: `cargo`, `nombreApellido` y `celular` OPCIONAL (decisión 0033; "" = sin número), los mismos nombres que lee la app de vecinos. */
data class Autoridad(val id: String, val cargo: String, val nombreApellido: String, val celular: String = "") {
    companion object {
        fun from(d: DocumentSnapshot) = Autoridad(
            id = d.id,
            cargo = d.getString("cargo") ?: "",
            nombreApellido = d.getString("nombreApellido") ?: "",
            celular = d.getString("celular") ?: ""
        )
    }
}

/** `lideres/{id}`: `calle` es la clave con la que la app de vecinos agrupa. */
data class LiderCalle(val id: String, val calle: String, val nombreApellido: String, val celular: String) {
    companion object {
        fun from(d: DocumentSnapshot) = LiderCalle(
            id = d.id,
            calle = d.getString("calle") ?: "",
            nombreApellido = d.getString("nombreApellido") ?: "",
            celular = d.getString("celular") ?: ""
        )
    }
}

// ---------- Datos personales (spec 010; contrato en sdd/specs/010-privacidad-datos/spec.md) ----------
/** `users/{uid}/privado/datos` (id fijo `datos`): solo `dni` y `telefono`. Lo lee el dueño y el admin. */
data class DatosPrivados(val dni: String, val telefono: String) {
    companion object {
        fun from(d: DocumentSnapshot) = DatosPrivados(
            dni = d.getString("dni") ?: "",
            telefono = d.getString("telefono") ?: ""
        )
    }
}

/** `solicitudes_chofer/{uid}/documentos/identidad` (id fijo): `dni`, `fotoDni` y `fotoLicencia` (base64). Dueño y admin. */
data class DocumentosChofer(val dni: String, val fotoDni: String, val fotoLicencia: String) {
    companion object {
        fun from(d: DocumentSnapshot) = DocumentosChofer(
            dni = d.getString("dni") ?: "",
            fotoDni = d.getString("fotoDni") ?: "",
            fotoLicencia = d.getString("fotoLicencia") ?: ""
        )
    }
}
