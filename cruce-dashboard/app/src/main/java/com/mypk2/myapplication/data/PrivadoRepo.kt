package com.mypk2.myapplication.data

/**
 * Lectura de los datos personales que desde la spec 010 viven fuera del perfil público (solo los lee el admin):
 *  - `users/{uid}/privado/datos` → [DatosPrivados] (`dni`, `telefono`).
 *  - `solicitudes_chofer/{uid}/documentos/identidad` → [DocumentosChofer] (`dni`, `fotoDni`, `fotoLicencia`).
 * El admin móvil solo LEE: nunca escribe datos privados de otros (las reglas lo prohíben).
 */
object PrivadoRepo {
    private const val DOC_DATOS = "datos"
    private const val DOC_IDENTIDAD = "identidad"

    /**
     * UNA consulta de grupo `collectionGroup("privado")` para todos los vecinos (no un `get` por usuario).
     * Devuelve `uid → datos`. Sin filtros, así que no necesita índice (el panel web sí lo necesita para su `where`).
     */
    suspend fun cargarPrivados(): Map<String, DatosPrivados> {
        val snap = db.collectionGroup("privado").get().await()
        return snap.documents
            .filter { it.id == DOC_DATOS }
            .mapNotNull { doc ->
                val uid = doc.reference.parent.parent?.id ?: return@mapNotNull null
                uid to DatosPrivados.from(doc)
            }
            .toMap()
    }

    /**
     * Teléfono de UN vecino (`users/{uid}/privado/datos`), leído solo cuando el administrador lo pide (spec 025). Devuelve nulo si no hay
     * datos o el teléfono está vacío. **Nunca** se escribe en el reporte, ni en `DataCache`, ni en el registro de Android.
     */
    suspend fun telefonoDe(uid: String): String? {
        val d = db.collection("users").document(uid).collection("privado").document(DOC_DATOS).get().await()
        return if (d.exists()) d.getString("telefono")?.takeIf { it.isNotBlank() } else null
    }

    /** Documento personal de una solicitud de chofer, o `null` si no existe (solicitud antigua o sin documentos). */
    suspend fun documentosChofer(uid: String): DocumentosChofer? {
        val d = db.collection("solicitudes_chofer").document(uid).collection("documentos").document(DOC_IDENTIDAD).get().await()
        return if (d.exists()) DocumentosChofer.from(d) else null
    }
}
