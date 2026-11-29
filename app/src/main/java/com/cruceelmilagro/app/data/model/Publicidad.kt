package com.cruceelmilagro.app.data.model

/**
 * Solicitud de publicidad enviada por un vendedor (revisada en el panel web).
 * tipo: "banner" | "interstitial" | "feed"
 * rutaTipo: "tienda" | "producto" | "url" | "ninguno"
 * estado: "pendiente" | "aprobado" | "rechazado" | "pagado" | "publicado"
 */
data class SolicitudPublicidad(
    val id: String = "",
    val uidVendedor: String = "",
    val nombreTienda: String = "",
    val tipo: String = "banner",
    val imagen: String = "",
    val rutaTipo: String = "ninguno",
    val rutaValor: String = "",
    val titulo: String = "",
    val estado: String = "pendiente",
    val costo: Double = 0.0,
    val yapeNumero: String = "",
    val comprobante: String = "",
    val timestamp: Long = 0L
)

/** Anuncio ya publicado que la app muestra en la tienda. */
data class Anuncio(
    val id: String = "",
    val tipo: String = "banner",
    val imagen: String = "",   // solo una URL `https://` (spec 022)
    val imagenesVersion: String = "",
    val numImagenes: Int = 0,
    val rutaTipo: String = "ninguno",
    val rutaValor: String = "",
    val titulo: String = "",
    val activo: Boolean = true,
    val prioridad: Long = 0L,
    val fechaExpiracion: Long = 0L,
    val uidVendedor: String = "",
    val nombreTienda: String = ""
) {
    fun imagenMini() = com.cruceelmilagro.app.data.imagenes.Imagenes.mini("publicidad", id, imagenesVersion)
    fun imagenCompleta() = com.cruceelmilagro.app.data.imagenes.Imagenes.completas("publicidad", id, imagenesVersion, 1, 1).firstOrNull()
    fun tieneImagen() = imagenesVersion.isNotEmpty() || imagen.startsWith("http")
}
