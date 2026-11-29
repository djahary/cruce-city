package com.cruceelmilagro.app.data.solicitudes

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Las dos colecciones de solicitud; la dirección vive en `{coleccion}/{uid}/documentos/direccion` (igual para las dos, spec 027). */
enum class TipoSolicitud(val coleccion: String) {
    CHOFER("solicitudes_chofer"),
    VENDEDOR("solicitudes_vendedor")
}

/** Lo leído de su propio `documentos/direccion`. */
data class DireccionLeida(val existe: Boolean, val direccion: String, val referencia: String, val verificadaPor: String?) {
    val estado: DireccionLogica.EstadoDireccion
        get() = DireccionLogica.estadoDeLaDireccion(existe, direccion, verificadaPor)
}

/**
 * Lectura y escritura de la dirección **propia** (solo dueño y admin la leen). Una lectura puntual (`get`), no un oyente: se hace al abrir
 * Perfil o la pantalla de solicitud, y solo con una solicitud pendiente.
 */
class DireccionRepository(private val db: FirebaseFirestore) {

    fun ref(tipo: TipoSolicitud, uid: String): DocumentReference =
        db.collection(tipo.coleccion).document(uid).collection("documentos").document("direccion")

    suspend fun leer(tipo: TipoSolicitud, uid: String): DireccionLeida {
        val d = withTimeout(TIEMPO_MS) { ref(tipo, uid).get().await() }
        return DireccionLeida(
            existe = d.exists(),
            direccion = d.getString("direccion").orEmpty(),
            referencia = d.getString("referencia").orEmpty(),
            verificadaPor = d.getString("verificadaPor")
        )
    }

    /**
     * Completar una solicitud **antigua**: si el documento no existe se **crea** con exactamente `direccion` y `referencia`; si existe y aún
     * no está verificada se **actualiza** solo eso. Una dirección verificada no la cambia el vecino (las reglas lo rechazan): no se llama.
     */
    suspend fun guardar(tipo: TipoSolicitud, uid: String, direccion: String, referencia: String, existe: Boolean) {
        val datos = DireccionLogica.documento(direccion, referencia)
        val r = ref(tipo, uid)
        withTimeout(TIEMPO_MS) { if (existe) r.update(datos).await() else r.set(datos).await() }
    }

    private companion object {
        const val TIEMPO_MS = 15_000L
    }
}
