package com.mypk2.myapplication.data.imagenes

import com.mypk2.myapplication.data.imagenes.ContratoImagenes.CAMPOS_PRINCIPAL
import com.mypk2.myapplication.data.imagenes.ContratoImagenes.TIPOS
import com.mypk2.myapplication.data.imagenes.ContratoImagenes.TOPE_COMPLETA
import com.mypk2.myapplication.data.imagenes.ContratoImagenes.TOPE_MINIATURA
import com.mypk2.myapplication.data.imagenes.ContratoImagenes.esBase64
import com.mypk2.myapplication.data.imagenes.ContratoImagenes.esUrlRemota
import com.mypk2.myapplication.data.imagenes.ContratoImagenes.idsDe

/**
 * Spec 022 · qué se escribe y qué se borra al escribir, quitar o borrar un documento con imágenes. Módulo PURO, copia de
 * `cruce-dashboard/src/imagenes/plan.js`. El repositorio traduce este plan a UNA transacción (todo o nada).
 * En el móvil se usa para PUBLICAR un anuncio (copiar la imagen de la solicitud) y para BORRAR sin dejar subdocumentos huérfanos.
 */
object PlanImagenes {
    /** Un subdocumento `imagenes/{id}` con exactamente `{version, data}`. */
    data class Subdocumento(val id: String, val version: String, val data: String) {
        fun campos(): Map<String, Any> = mapOf("version" to version, "data" to data)
    }

    /** Resultado del plan: o `errores` en español (sin escribir nada) o el principal y los subdocumentos. */
    data class Plan(
        val ok: Boolean,
        val errores: List<String> = emptyList(),
        val imagenesVersion: String = "",
        val numImagenes: Int = 0,
        val subdocumentos: List<Subdocumento> = emptyList(),
    ) {
        /** Los campos del principal que llevan la versión: exactamente `imagenesVersion` y `numImagenes`. */
        fun principal(): Map<String, Any> = mapOf("imagenesVersion" to imagenesVersion, "numImagenes" to numImagenes)
    }

    private fun error(e: String) = Plan(false, listOf(e))

    /** Plan de escritura de un documento de `tipo`: `mini` (base64 sin prefijo, ≤ 15 000) y `completas` (0 a max, ≤ 300 000 cada una). */
    fun planDeEscritura(tipo: String, mini: String?, completas: List<String> = emptyList()): Plan {
        val t = TIPOS[tipo] ?: return error("Este tipo de documento no admite imágenes.")
        if (!esBase64(mini)) return error("No se pudo preparar la miniatura de la foto.")
        if (mini!!.length > TOPE_MINIATURA) return error("La miniatura pesa demasiado (${mini.length} caracteres; el máximo es $TOPE_MINIATURA). Prueba con otra foto.")
        if (completas.size > t.max) return error("Se pueden subir como máximo ${t.max} foto(s) en ${t.etiqueta}.")
        for (c in completas) {
            if (!esBase64(c)) return error("Una de las fotos no se pudo preparar.")
            if (c.length > TOPE_COMPLETA) return error("Una foto pesa demasiado (${c.length} caracteres; el máximo es $TOPE_COMPLETA). Prueba con otra.")
        }
        val version = VersionImagen.deDocumento(mini, completas)
        val subs = (listOf(mini) + completas).mapIndexed { i, data -> Subdocumento(if (i == 0) "mini" else i.toString(), version, data) }
        return Plan(true, emptyList(), version, completas.size, subs)
    }

    /** Ids de subdocumentos que hay que borrar al quitar la imagen (o al borrar el documento) cuando tenía `numImagenes` completas. */
    fun idsABorrar(tipo: String, numImagenes: Int = 0): List<String> {
        val n = if (numImagenes > 0) numImagenes else 0
        return idsDe(tipo).filter { it == "mini" || it.toInt() <= n }
    }

    /** Campos viejos con la imagen en base64 que las reglas prohíben al GUARDAR: `imagenes` (productos) o el campo de URL que no sea `https://`. */
    fun camposViejos(tipo: String, principal: Map<String, Any?>): List<String> {
        val t = TIPOS[tipo] ?: return emptyList()
        val quitar = mutableListOf<String>()
        if (tipo == "productos" && principal.containsKey("imagenes")) quitar += "imagenes"
        val url = t.campoUrl?.let { principal[it] }
        if (t.campoUrl != null && url is String && url != "" && !esUrlRemota(url)) quitar += t.campoUrl
        return quitar
    }

    /** Campos del principal que se quitan (`FieldValue.delete()`) para dejar el documento sin imagen: los dos nuevos y los viejos. */
    fun camposAQuitar(tipo: String, principal: Map<String, Any?>): List<String> = CAMPOS_PRINCIPAL + camposViejos(tipo, principal)
}
