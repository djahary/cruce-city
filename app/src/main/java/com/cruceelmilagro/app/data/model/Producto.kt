package com.cruceelmilagro.app.data.model

import com.google.firebase.firestore.DocumentSnapshot

data class Producto(
    val idProducto: String = "",
    val uidVendedor: String = "",
    val nombre: String = "",
    val precio: Double = 0.0,
    val descripcion: String = "",
    val categoria: String = "",
    // Spec 022: las fotos YA NO viven en el documento (antes `imagenes`, una lista de base64). La versión y cuántas completas hay se leen a mano
    // en `fromDocument` y van con `@Exclude`: **el modelo nunca las escribe**, así ningún `set` del producto puede borrar `imagenesVersion` ni
    // `numImagenes` (decisión 0027, punto 6). Se cambian solo con `ImagenesUploader` (`update` en un lote con los subdocumentos).
    @field:com.google.firebase.firestore.Exclude
    @get:com.google.firebase.firestore.Exclude
    val imagenesVersion: String = "",
    @field:com.google.firebase.firestore.Exclude
    @get:com.google.firebase.firestore.Exclude
    val numImagenes: Int = 0,
    val disponible: Boolean = true,
    val vendedorNombre: String = "",
    // Precio de oferta (0.0 = sin descuento). Se muestra el precio original
    // tachado y este como precio rebajado.
    val precioOferta: Double = 0.0,
    // Spec 023: copia del vencimiento de membresía de la tienda (`users/{uid}.venceTienda`); las reglas ocultan el producto a los
    // vecinos cuando está vencido. Todo set() completo de un producto debe incluirlo.
    val vendedorVenceEl: com.google.firebase.Timestamp? = null,
    // NOTE: vistas and likes are excluded from automatic Firestore deserialization
    // because users may have stored them as Strings. We parse them manually via fromDocument().
    @field:com.google.firebase.firestore.Exclude
    @get:com.google.firebase.firestore.Exclude
    val vistas: Long = 0L,
    @field:com.google.firebase.firestore.Exclude
    @get:com.google.firebase.firestore.Exclude
    val likes: Long = 0L
) {
    /** Precio que realmente se cobra: la oferta si existe, si no el normal. */
    fun precioEfectivo(): Double =
        if (precioOferta > 0.0 && precioOferta < precio) precioOferta else precio

    /** Miniatura (`productos/{id}/imagenes/mini`) para listas y carrito; `null` si el producto no tiene fotos. Clave de caché: ruta + versión. */
    fun imagenMini(): com.cruceelmilagro.app.data.imagenes.ImagenRemota? =
        com.cruceelmilagro.app.data.imagenes.Imagenes.mini("productos", idProducto, imagenesVersion)

    /** Las fotos completas `1..numImagenes` para el detalle (nunca pide ids que no existen). */
    fun imagenesCompletas(): List<com.cruceelmilagro.app.data.imagenes.ImagenRemota> =
        com.cruceelmilagro.app.data.imagenes.Imagenes.completas("productos", idProducto, imagenesVersion, numImagenes, com.cruceelmilagro.app.data.imagenes.Imagenes.MAX_PRODUCTO)

    /** true si el producto tiene una oferta activa. */
    fun tieneOferta(): Boolean = precioOferta > 0.0 && precioOferta < precio

    companion object {
        /**
         * Safe factory that handles vistas/likes stored as String, Long, Int, or null.
         * Prevents "Failed to convert" crash when Firestore has type mismatches.
         */
        fun fromDocument(doc: DocumentSnapshot): Producto? {
            return try {
                val base = doc.toObject(Producto::class.java) ?: return null
                val vistas = safeToLong(doc.get("vistas"))
                val likes = safeToLong(doc.get("likes"))
                base.copy(
                    idProducto = doc.id.ifBlank { base.idProducto },
                    vistas = vistas, likes = likes, precioOferta = safeToDouble(doc.get("precioOferta")),
                    imagenesVersion = doc.getString("imagenesVersion").orEmpty(),
                    numImagenes = safeToLong(doc.get("numImagenes")).toInt()
                )
            } catch (e: Exception) {
                // Manual fallback if even base toObject fails
                try {
                    Producto(
                        idProducto  = doc.id,
                        uidVendedor = doc.getString("uidVendedor") ?: "",
                        nombre      = doc.getString("nombre") ?: "",
                        precio      = doc.getDouble("precio") ?: 0.0,
                        descripcion = doc.getString("descripcion") ?: "",
                        categoria   = doc.getString("categoria") ?: "",
                        imagenesVersion = doc.getString("imagenesVersion").orEmpty(),
                        numImagenes = safeToLong(doc.get("numImagenes")).toInt(),
                        disponible  = doc.getBoolean("disponible") ?: true,
                        vendedorNombre = doc.getString("vendedorNombre") ?: "",
                        vistas      = safeToLong(doc.get("vistas")),
                        likes       = safeToLong(doc.get("likes")),
                        precioOferta = safeToDouble(doc.get("precioOferta"))
                    )
                } catch (e2: Exception) { null }
            }
        }

        private fun safeToLong(value: Any?): Long = when (value) {
            is Long   -> value
            is Int    -> value.toLong()
            is Double -> value.toLong()
            is String -> value.trim().toLongOrNull() ?: 0L
            else      -> 0L
        }

        private fun safeToDouble(value: Any?): Double = when (value) {
            is Double -> value
            is Long   -> value.toDouble()
            is Int    -> value.toDouble()
            is String -> value.trim().toDoubleOrNull() ?: 0.0
            else      -> 0.0
        }
    }
}
