package com.mypk2.myapplication.data.imagenes

/**
 * Spec 022 · lectura de las imágenes en el panel móvil. Módulo PURO, copia de `cruce-dashboard/src/imagenes/lectura.js`.
 * El listado lee SOLO `imagenes/mini` (de las filas visibles); nunca `imagenes/1…3`.
 */
object LecturaImagenes {
    /** `…/imagenes/{id}` ya interpretado. */
    data class ImagenLeida(val version: String, val data: String)

    /** `…/imagenes/{id}` (datos crudos) → [ImagenLeida], o `null` si no tiene la forma del contrato. */
    fun imagenDe(data: Map<String, Any?>?): ImagenLeida? {
        val d = data ?: return null
        val contenido = d["data"] as? String
        val version = d["version"] as? String
        if (contenido.isNullOrEmpty() || !VersionImagen.esVersionValida(version)) return null
        return ImagenLeida(version!!, contenido)
    }

    /** Clave de la caché en memoria: la ruta del subdocumento más la versión del principal (si la versión cambia, la clave cambia). */
    fun claveDeCache(ruta: String, version: String): String = "$ruta#$version"

    /** Ruta de un subdocumento de imagen: `noticias/n1/imagenes/mini`. */
    fun rutaDeImagen(coleccion: String, id: String, imagenId: String): String = "$coleccion/$id/imagenes/$imagenId"

    /** `imagenesVersion` y `numImagenes` de un principal. */
    data class ImagenesDelPrincipal(val version: String, val numImagenes: Int)

    /** Datos crudos del principal → versión y número de completas, o `null` si el documento no tiene imagen subida. */
    fun imagenesDelPrincipal(principal: Map<String, Any?>?): ImagenesDelPrincipal? {
        val p = principal ?: return null
        val version = p["imagenesVersion"] as? String
        if (!VersionImagen.esVersionValida(version)) return null
        val n = when (val v = p["numImagenes"]) {
            is Long -> v.toInt()
            is Int -> v
            is Double -> if (v == Math.floor(v)) v.toInt() else 0
            else -> 0
        }
        return ImagenesDelPrincipal(version!!, if (n >= 0) n else 0)
    }

    /** Qué pintar en una fila: la miniatura subida, la URL de respaldo o nada (la subida manda sobre la URL; decisión del plan 022). */
    enum class Fuente { MINIATURA, URL, NADA }

    fun fuenteDe(principal: Map<String, Any?>?, campoUrl: String?): Fuente {
        if (imagenesDelPrincipal(principal) != null) return Fuente.MINIATURA
        val url = campoUrl?.let { principal?.get(it) } as? String
        return if (ContratoImagenes.esUrlRemota(url)) Fuente.URL else Fuente.NADA
    }
}
