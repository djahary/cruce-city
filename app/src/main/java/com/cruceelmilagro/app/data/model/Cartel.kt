package com.cruceelmilagro.app.data.model

import com.cruceelmilagro.app.data.imagenes.ImagenRemota
import com.cruceelmilagro.app.data.imagenes.Imagenes
import com.google.firebase.firestore.DocumentSnapshot

/**
 * Cartel de Inicio (decisión 0034): `carteles/{id}` = { titulo, desde, hasta, activo, imagenVersion, destino } y su imagen `carteles/{id}/imagenes/completa`
 * (sin miniatura). `desde` y `hasta` van en milisegundos. Se lee con [fromDocument] (no con `toObject`): el modelo nunca se escribe desde la app.
 */
data class Cartel(
    val id: String = "",
    val titulo: String = "",
    val desde: Long = 0L,
    val hasta: Long = 0L,
    val activo: Boolean = false,
    val imagenVersion: String = "",
    val destino: CartelDestino = CartelDestino.NINGUNO
) {
    /** La imagen del cartel con caché por versión (022); `null` si no tiene versión válida (entonces no se muestra). */
    fun imagen(): ImagenRemota? = Imagenes.cartel(id, imagenVersion)

    /** Vigente en [ahoraMs]: activo y con la fecha dentro de `desde`–`hasta` (ambos extremos incluidos). */
    fun vigente(ahoraMs: Long): Boolean = activo && ahoraMs >= desde && ahoraMs <= hasta

    companion object {
        fun fromDocument(doc: DocumentSnapshot): Cartel? {
            if (!doc.exists()) return null
            val desde = doc.getTimestamp("desde")?.toDate()?.time ?: return null
            val hasta = doc.getTimestamp("hasta")?.toDate()?.time ?: return null
            return Cartel(
                id = doc.id,
                titulo = doc.getString("titulo").orEmpty(),
                desde = desde,
                hasta = hasta,
                activo = doc.getBoolean("activo") ?: false,
                imagenVersion = doc.getString("imagenVersion").orEmpty(),
                destino = CartelDestino.deValor(doc.getString("destino"))
            )
        }
    }
}

/**
 * A dónde lleva el cartel al tocarlo (adenda de la 0034): lista cerrada. Un valor que esta versión no conoce (llegó en una versión más nueva del panel)
 * es [NINGUNO]: el cartel solo se cierra.
 */
enum class CartelDestino(val valor: String, val textoBoton: String?) {
    NINGUNO("ninguno", null),
    TIENDA("tienda", "Ir a la Tienda"),
    MURO("muro", "Ir al Muro Comunitario"),
    ITAXI("itaxi", "Pedir mototaxi"),
    NOTICIAS("noticias", "Ver noticias"),
    OBRAS("obras", "Ver obras"),
    DIRECTORIO("directorio", "Ver el Directorio"),
    RECLAMOS("reclamos", "Hacer un reclamo");

    val llevaAAlgunLado: Boolean get() = this != NINGUNO

    companion object {
        /** Valor guardado → destino; vacío, ausente o desconocido = [NINGUNO]. */
        fun deValor(valor: String?): CartelDestino = values().firstOrNull { it.valor == valor?.trim() } ?: NINGUNO
    }
}
