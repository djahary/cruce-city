package com.cruceelmilagro.app.data.imagenes

/**
 * Lo que se escribe al subir o quitar imágenes (spec 022), **sin Android**. Un cambio de imágenes es **un lote**: el principal con su versión
 * (y `numImagenes`) **más** los subdocumentos `imagenes/…` con `{version, data}`. Si algo no entra en el tope, **no se escribe nada**
 * (nunca un documento a medias).
 *
 * **Regla de la decisión 0027, punto 6:** el [principal] que sale de aquí contiene **solo** los campos de imagen; quien lo escribe usa `update`
 * (o `set` con `merge`), **nunca** `set` del documento entero (borraría `imagenesVersion` y `numImagenes`, y el documento perdería sus fotos).
 */
object PlanImagenes {

    /** Campos que un plan puede tocar en el documento principal. Una prueba comprueba que no hay ninguno más. */
    val CAMPOS_PRINCIPAL = setOf("fotoVersion", "imagenesVersion", "numImagenes", "portadaVersion", "choferVersion")

    sealed class Resultado {
        /**
         * @property principal solo campos de imagen (para `update`/`merge`).
         * @property subdocumentos id (`avatar`, `mini`, `1`…) → `{version, data}`.
         * @property borrar ids de subdocumentos que hay que borrar en el mismo lote (al quitar una imagen).
         * @property version la versión nueva (o `null` si se quitó la imagen).
         */
        data class Ok(
            val principal: Map<String, Any?>,
            val subdocumentos: Map<String, Map<String, String>>,
            val borrar: List<String>,
            val version: String?
        ) : Resultado()

        /** Una imagen no cabe en su tope: no se sube nada. */
        data class ExcedeTope(val que: String) : Resultado()
        object SinImagen : Resultado()
    }

    private fun sub(version: String, data: String) = mapOf("version" to version, "data" to data)

    /** Avatar del vecino: `avatar` (miniatura ≤ 15 000, obligatoria) y `perfil` (completa ≤ 300 000, opcional). Versión = `avatar|perfil`. */
    fun usuario(avatar: String, perfil: String?): Resultado {
        if (avatar.isEmpty()) return Resultado.SinImagen
        if (avatar.length > Imagenes.MINIATURA_MAX_CHARS) return Resultado.ExcedeTope("avatar")
        if (perfil != null && perfil.length > Imagenes.COMPLETA_MAX_CHARS) return Resultado.ExcedeTope("perfil")
        val v = if (perfil == null) VersionImagen.de(avatar) else VersionImagen.de(avatar, perfil)
        val subs = linkedMapOf("avatar" to sub(v, avatar))
        if (perfil != null) subs["perfil"] = sub(v, perfil)
        return Resultado.Ok(mapOf("fotoVersion" to v), subs, if (perfil == null) listOf("perfil") else emptyList(), v)
    }

    /** `portada` o `chofer`: una sola imagen completa con su propia versión (solo sobre su `data`). [campoVersion] = `portadaVersion` o `choferVersion`. */
    fun unica(id: String, campoVersion: String, data: String): Resultado {
        require(campoVersion in CAMPOS_PRINCIPAL)
        if (data.isEmpty()) return Resultado.SinImagen
        if (data.length > Imagenes.COMPLETA_MAX_CHARS) return Resultado.ExcedeTope(id)
        val v = VersionImagen.de(data)
        return Resultado.Ok(mapOf(campoVersion to v), mapOf(id to sub(v, data)), emptyList(), v)
    }

    /**
     * Productos, publicaciones, noticias, obras, promociones y anuncios: `mini` (≤ 15 000) y de 1 a [maximo] completas (≤ 300 000 cada una).
     * Versión = `mini|1|…|n`. `numImagenes` = cuántas completas hay. [anteriores] = cuántas había antes: las que sobren se borran en el mismo lote.
     */
    fun documento(mini: String, completas: List<String>, maximo: Int, anteriores: Int = 0): Resultado {
        if (mini.isEmpty() && completas.isEmpty()) return Resultado.SinImagen
        if (mini.isEmpty()) return Resultado.ExcedeTope("mini")
        if (mini.length > Imagenes.MINIATURA_MAX_CHARS) return Resultado.ExcedeTope("mini")
        if (completas.size > maximo) return Resultado.ExcedeTope("máximo de $maximo imágenes")
        completas.forEachIndexed { i, c -> if (c.length > Imagenes.COMPLETA_MAX_CHARS) return Resultado.ExcedeTope("imagen ${i + 1}") }
        val v = VersionImagen.de(listOf(mini) + completas)
        val subs = linkedMapOf("mini" to sub(v, mini))
        completas.forEachIndexed { i, c -> subs[(i + 1).toString()] = sub(v, c) }
        val sobran = ((completas.size + 1)..anteriores.coerceAtMost(maximo)).map { it.toString() }
        return Resultado.Ok(mapOf("imagenesVersion" to v, "numImagenes" to completas.size), subs, sobran, v)
    }

    /** Quitar todas las imágenes del documento: se quita la versión y se borran los subdocumentos, en el mismo lote. */
    fun quitar(ids: List<String>, campoVersion: String = "imagenesVersion"): Resultado.Ok {
        require(campoVersion in CAMPOS_PRINCIPAL)
        val principal = linkedMapOf<String, Any?>(campoVersion to null)
        if (campoVersion == "imagenesVersion") principal["numImagenes"] = 0
        return Resultado.Ok(principal, emptyMap(), ids, null)
    }
}
