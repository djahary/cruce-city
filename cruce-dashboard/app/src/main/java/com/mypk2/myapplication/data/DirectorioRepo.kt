package com.mypk2.myapplication.data

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Resultado de una escritura. "Guardado" solo se informa DESPUÉS de que el servidor confirmó. */
sealed interface ResultadoEscritura {
    /** El servidor confirmó el cambio. */
    object Guardado : ResultadoEscritura

    /**
     * No hubo confirmación a tiempo (casi siempre sin internet). Firestore deja el cambio en cola y lo enviará solo
     * al volver la conexión; por eso NO se pide reintentar (se duplicaría un contacto nuevo).
     */
    object EnCola : ResultadoEscritura

    /** El servidor rechazó el cambio o no se pudo hacer; `mensaje` está en español sencillo. */
    data class Fallo(val mensaje: String) : ResultadoEscritura
}

/**
 * Directorio (spec 018): lectura en vivo y escritura de `autoridades` y `lideres`.
 * Nombres de campo literales, iguales al contrato (`plan-admin-movil.md` §2) y a lo que lee la app de vecinos.
 *
 * Escrituras: `add` con SOLO esos campos, `update` de campos concretos (nunca `set`, para no borrar lo que otro
 * cliente agregue) y `delete`. Sin campo `orden`: ordena [DirectorioOrden].
 */
object DirectorioRepo {
    private const val TAG = "DirectorioRepo"
    private const val COL_AUTORIDADES = "autoridades"
    private const val COL_LIDERES = "lideres"

    /** Milisegundos que se espera la confirmación del servidor antes de dar el cambio por "en cola". */
    private const val ESPERA_MS = 10_000L

    // ---------- Lectura en vivo ----------
    /** Escucha `autoridades` y llena [DataCache.autoridades]. Quien la llama debe hacer `remove()` al salir. */
    fun escucharAutoridades(): ListenerRegistration {
        DataCache.autoridadesEstado = EstadoCarga.Cargando
        return escuchar(
            COL_AUTORIDADES,
            onDocs = { docs ->
                DataCache.autoridades.clear()
                DataCache.autoridades.addAll(docs.map(Autoridad::from))
            },
            onEstado = { DataCache.autoridadesEstado = it }
        )
    }

    /** Escucha `lideres` y llena [DataCache.lideres]. */
    fun escucharLideres(): ListenerRegistration {
        DataCache.lideresEstado = EstadoCarga.Cargando
        return escuchar(
            COL_LIDERES,
            onDocs = { docs ->
                DataCache.lideres.clear()
                DataCache.lideres.addAll(docs.map(LiderCalle::from))
            },
            onEstado = { DataCache.lideresEstado = it }
        )
    }

    private fun escuchar(
        coleccion: String,
        onDocs: (List<DocumentSnapshot>) -> Unit,
        onEstado: (EstadoCarga) -> Unit
    ): ListenerRegistration =
        db.collection(coleccion).addSnapshotListener(MetadataChanges.INCLUDE) { snap, e ->
            if (e != null || snap == null) {
                Log.w(TAG, "No se pudo leer $coleccion: ${e?.code}")
                onEstado(EstadoCarga.Error)
                return@addSnapshotListener
            }
            onDocs(snap.documents)
            // Una lista vacía que viene solo de la caché del teléfono no prueba que no haya contactos:
            // se sigue en "cargando" hasta que el servidor responda (por eso MetadataChanges.INCLUDE).
            if (snap.isEmpty && snap.metadata.isFromCache) onEstado(EstadoCarga.Cargando) else onEstado(EstadoCarga.Listo)
        }

    // ---------- Autoridades ----------
    /** Crea una autoridad; `celular` es opcional (decisión 0033): vacío = el documento no lleva el campo. */
    suspend fun crearAutoridad(cargo: String, nombreApellido: String, celular: String = ""): ResultadoEscritura =
        escribir { db.collection(COL_AUTORIDADES).add(DirectorioValidacion.datosAutoridad(cargo, nombreApellido, celular)) }

    /** Actualiza una autoridad; con `celular` vacío QUITA el campo (`FieldValue.delete()`), nunca guarda "". */
    suspend fun actualizarAutoridad(id: String, cargo: String, nombreApellido: String, celular: String = ""): ResultadoEscritura =
        escribir {
            val datos: MutableMap<String, Any> = DirectorioValidacion.datosAutoridad(cargo, nombreApellido, celular).toMutableMap()
            if ("celular" !in datos) datos["celular"] = FieldValue.delete()
            db.collection(COL_AUTORIDADES).document(id).update(datos)
        }

    suspend fun eliminarAutoridad(id: String): ResultadoEscritura =
        escribir { db.collection(COL_AUTORIDADES).document(id).delete() }

    // ---------- Líderes de calle ----------
    suspend fun crearLider(calle: String, nombreApellido: String, celular: String): ResultadoEscritura =
        escribir {
            db.collection(COL_LIDERES).add(
                mapOf(
                    "calle" to DirectorioValidacion.normalizarTexto(calle),
                    "nombreApellido" to DirectorioValidacion.normalizarTexto(nombreApellido),
                    "celular" to DirectorioValidacion.normalizarTelefono(celular)
                )
            )
        }

    suspend fun actualizarLider(id: String, calle: String, nombreApellido: String, celular: String): ResultadoEscritura =
        escribir {
            db.collection(COL_LIDERES).document(id).update(
                mapOf(
                    "calle" to DirectorioValidacion.normalizarTexto(calle),
                    "nombreApellido" to DirectorioValidacion.normalizarTexto(nombreApellido),
                    "celular" to DirectorioValidacion.normalizarTelefono(celular)
                )
            )
        }

    suspend fun eliminarLider(id: String): ResultadoEscritura =
        escribir { db.collection(COL_LIDERES).document(id).delete() }

    // ---------- Común ----------
    /** Ejecuta la escritura y espera la confirmación del servidor; nunca informa éxito antes del `await()`. */
    private suspend fun escribir(operacion: () -> com.google.android.gms.tasks.Task<*>): ResultadoEscritura =
        try {
            val confirmada = withTimeoutOrNull(ESPERA_MS) { operacion().await(); true }
            if (confirmada == true) ResultadoEscritura.Guardado else ResultadoEscritura.EnCola
        } catch (e: CancellationException) {
            throw e // la pantalla se cerró: no es un fallo del servidor
        } catch (e: Exception) {
            Log.w(TAG, "Escritura rechazada: ${(e as? FirebaseFirestoreException)?.code ?: e.javaClass.simpleName}")
            ResultadoEscritura.Fallo(mensajeDeError(e))
        }

    /** Mensaje en español sencillo: sin jerga y sin el texto técnico de Firebase. */
    internal fun mensajeDeError(e: Throwable): String =
        when ((e as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "No tienes permiso para hacer este cambio. Cierra sesión y vuelve a entrar."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "No hay conexión con el servidor. Revisa tu internet e inténtalo de nuevo."
            FirebaseFirestoreException.Code.NOT_FOUND ->
                "Este contacto ya no existe. Cierra esta ventana y revisa la lista."
            else -> "No se pudo guardar. Inténtalo de nuevo."
        }
}
