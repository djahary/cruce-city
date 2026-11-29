package com.cruceelmilagro.app.data.model

data class Promocion(
    var idPromocion: String = "",
    val imagen: String = "",       // Solo una URL `https://` (spec 022: el base64 está en imagenes/1)
    val imagenesVersion: String = "",
    val numImagenes: Int = 0,
    /** De qué colección sale (`promociones`, o `publicidad` cuando es un anuncio tipo banner). */
    val coleccion: String = "promociones",
    val tipo: String = "ninguno",  // "tienda", "producto", "ninguno"
    val targetId: String = "",     // uidVendedor or idProducto to open when clicked
    val targetNombre: String = "", // Display name of the store or product
    val activa: Boolean = true,
    val prioridad: Int = 1,
    val fechaFin: Long? = null
) {
    /** La imagen completa del banner (`imagenes/1`) o `null` si solo hay una URL. */
    fun imagenRemota() = com.cruceelmilagro.app.data.imagenes.Imagenes.completas(coleccion, idPromocion, imagenesVersion, 1, 1).firstOrNull()
}
