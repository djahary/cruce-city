package com.mypk2.myapplication.data.auditoria

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.imagenes.LecturaImagenes
import com.mypk2.myapplication.data.imagenes.PlanImagenes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** Resultado de una acción del panel: el valor, o un fallo con un mensaje listo para mostrar (y un código estable). */
sealed interface ResultadoAccion<out T> {
    data class Hecho<T>(val valor: T) : ResultadoAccion<T>
    data class Fallo(val mensaje: String, val codigo: String = "error") : ResultadoAccion<Nothing>
}

/**
 * Lo que decide una acción dentro de su transacción (spec 030).
 *  - [Escribir]: la acción ya hizo sus escrituras; `entrada` es lo que se registra (o `null` si no hizo nada que registrar) y `valor` lo que se devuelve.
 *  - [Nada]: la acción NO escribió (el documento ya no existe, ya estaba resuelto…): se informa con `mensaje` y no se deja ninguna entrada.
 * Se devuelve (no se lanza) porque Firestore envuelve las excepciones que salen de una transacción.
 */
sealed interface Pedido<out T> {
    data class Escribir<T>(val entrada: EntradaAuditoria.Datos?, val valor: T) : Pedido<T>
    data class Nada(val codigo: String, val mensaje: String) : Pedido<Nothing>
}

/** Un fallo previsto de una acción (ya resuelta, sin sesión, sin configuración…): se muestra tal cual y no se cambia nada. */
class FalloAccion(val codigo: String, mensaje: String) : Exception(mensaje)

/**
 * Spec 030 · la receta de Seguridad (`plan-seguridad.md` §4), copia de `ejecutarConAuditoria` del panel web: cada acción sensible es
 * UNA transacción que, además de la acción, lee `auditoria_contador/{miUid}`, lo sube a `n + 1` y escribe `auditoria/{miUid}_{n}`.
 * Las reglas EXIGEN esa entrada en la misma operación: sin ella la acción se rechaza entera. **Siempre se escribe** (decisión 0027,
 * punto 3: no hay interruptor). Costo: +2 escrituras y +1 lectura por acción.
 *
 * Una transacción necesita el servidor: **no se encola sin conexión** (sin red falla con «Sin conexión» y no queda nada pendiente).
 */
object AuditoriaRepo {
    private const val TAG = "AuditoriaRepo"
    const val COL = "auditoria"
    const val COL_CONTADOR = "auditoria_contador"
    private const val ESPERA_MS = 20_000L

    /** Resultado interno de la transacción (para no depender de excepciones que Firestore envuelve). */
    private sealed interface Salida<out T> {
        data class Listo<T>(val valor: T) : Salida<T>
        data class Rechazo(val codigo: String, val mensaje: String) : Salida<Nothing>
    }

    fun uidAdmin(): String? = FirebaseAuth.getInstance().currentUser?.uid

    /** Cualquier error → texto en español sencillo, sin códigos técnicos. Las escrituras terminan siempre en «No se cambió nada». */
    fun mensajeDeError(e: Throwable): String {
        val codigo = (e as? FirebaseFirestoreException)?.code
        return when {
            e is FalloAccion -> e.message.orEmpty()
            e is TimeoutCancellationException ->
                "No se pudo confirmar a tiempo. Revisa tu internet, pulsa Actualizar y comprueba si el cambio quedó antes de repetirlo."
            codigo == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Tu cuenta no puede hacer este cambio, o las reglas del servidor todavía no lo permiten. No se cambió nada."
            codigo == FirebaseFirestoreException.Code.UNAVAILABLE || codigo == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Sin conexión: revisa tu internet y vuelve a intentar. No se cambió nada."
            codigo == FirebaseFirestoreException.Code.NOT_FOUND -> "Falta un documento que la operación necesita. No se cambió nada."
            codigo == FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
                "Falta preparar el servidor para este filtro (índice de Firestore). Avisa a quien administra el proyecto."
            else -> "No se pudo completar la operación. Vuelve a intentar. No se cambió nada."
        }
    }

    /** Envuelve una operación en un [ResultadoAccion]: el valor o un fallo con mensaje en español. Nunca traga una cancelación. */
    suspend fun <T> paso(bloque: suspend () -> T): ResultadoAccion<T> = try {
        ResultadoAccion.Hecho(bloque())
    } catch (e: TimeoutCancellationException) {
        ResultadoAccion.Fallo(mensajeDeError(e), "tiempo")
    } catch (e: CancellationException) {
        throw e // la pantalla se cerró: no es un fallo del servidor
    } catch (e: Exception) {
        Log.w(TAG, "Operación rechazada: ${(e as? FirebaseFirestoreException)?.code ?: e.javaClass.simpleName}")
        ResultadoAccion.Fallo(mensajeDeError(e), (e as? FalloAccion)?.codigo ?: (e as? FirebaseFirestoreException)?.code?.name?.lowercase() ?: "error")
    }

    /**
     * Ejecuta `accion(tx)` en UNA transacción junto con su entrada. `accion` hace TODAS sus lecturas (`tx.get`) antes de cualquier
     * escritura y devuelve un [Pedido]. Con [Pedido.Nada] no se escribe nada y se lanza un [FalloAccion]. Si algo falla —también la entrada—
     * no se escribe nada. Devuelve el `valor`. `auditar = false` (p. ej. el «visto» automático de un reporte, que no se registra) ni lee el
     * contador ni escribe entrada.
     */
    suspend fun <T> ejecutarConAuditoria(auditar: Boolean = true, accion: (Transaction) -> Pedido<T>): T {
        val uid = uidAdmin() ?: throw FalloAccion("sin-sesion", "No hay una sesión de administrador abierta.")
        val refContador = db.collection(COL_CONTADOR).document(uid)

        suspend fun intentar(): Salida<T> = withTimeout(ESPERA_MS) {
            db.runTransaction<Salida<T>> { tx ->
                // Las lecturas van antes de cualquier escritura: primero el contador, luego las de la acción.
                val contador = if (auditar) tx.get(refContador) else null
                val n = EntradaAuditoria.siguienteN(if (contador != null && contador.exists()) contador.get("n") else null)
                when (val pedido = accion(tx)) {
                    is Pedido.Nada -> Salida.Rechazo(pedido.codigo, pedido.mensaje)
                    is Pedido.Escribir -> {
                        val datos = pedido.entrada
                        if (auditar && datos != null) {
                            // Un resumen mal formado es un error de programación: se lanza DENTRO de la transacción, que se descarta entera
                            // (las escrituras de la acción no se confirman).
                            val v = EntradaAuditoria.validar(datos)
                            if (!v.ok) throw FalloAccion("entrada", v.error)
                            tx.set(refContador, EntradaAuditoria.contadorDe(n, FieldValue.serverTimestamp()))
                            tx.set(
                                db.collection(COL).document(EntradaAuditoria.idDeEntrada(uid, n)),
                                EntradaAuditoria.entradaDe(datos, uid, FieldValue.serverTimestamp())
                            )
                        }
                        Salida.Listo(pedido.valor)
                    }
                }
            }.await()
        }

        // Con dos acciones del MISMO administrador a la vez (web y móvil) el contador compite: la perdedora se rechaza sin escribir nada; un
        // único reintento lee el contador nuevo. Si las reglas la rechazan de verdad, el reintento falla igual.
        val salida = try {
            intentar()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && auditar) intentar() else throw e
        }
        return when (salida) {
            is Salida.Listo -> salida.valor
            is Salida.Rechazo -> throw FalloAccion(salida.codigo, salida.mensaje)
        }
    }

    /** [ejecutarConAuditoria] con el resultado ya envuelto (la forma que usan las pantallas). */
    suspend fun <T> accionAuditada(accion: (Transaction) -> Pedido<T>): ResultadoAccion<T> = paso { ejecutarConAuditoria(true, accion) }

    // ---------- Borrar un documento (y sus imágenes) con su entrada ----------
    /**
     * Borra `coleccion/id` con su entrada `contenido_borrado`. El vecino afectado sale del propio documento (`campoUid`): las reglas lo
     * comparan con él, así que se lee dentro de la transacción. `tipoImagenes` = tipo de la spec 022 (`productos`, `publicaciones`…) para
     * borrar TAMBIÉN `imagenes/mini` y `imagenes/1…n` en la misma transacción (sin subdocumentos huérfanos). `subdocumentos` = otros documentos
     * de subcolecciones, como pares (subcolección, id), p. ej. `"documentos" to "direccion"`. `registrar = false` borra igual (y sus
     * imágenes) pero sin entrada: para lo que NO se audita (noticias, obras, banners, anuncios; decisión 0026 §11). Devuelve `true` si borró y `false` si ya no existía.
     */
    suspend fun borrarDocumentoAuditado(
        coleccion: String,
        id: String,
        campoUid: String? = null,
        que: String = "",
        tipoImagenes: String = "",
        subdocumentos: List<Pair<String, String>> = emptyList(),
        registrar: Boolean = true,
    ): ResultadoAccion<Boolean> = paso { ejecutarConAuditoria(registrar) { tx ->
        val ref = db.collection(coleccion).document(id)
        val snap = tx.get(ref)
        if (!snap.exists()) return@ejecutarConAuditoria Pedido.Escribir(null, false)
        val datos = snap.data.orEmpty()
        val uid = if (campoUid != null) (datos[campoUid] as? String).orEmpty() else ""
        for ((subcoleccion, subId) in subdocumentos) tx.delete(ref.collection(subcoleccion).document(subId))
        // Spec 022: si el documento tiene imágenes subidas, se borran en la MISMA transacción.
        if (tipoImagenes.isNotEmpty()) {
            val img = LecturaImagenes.imagenesDelPrincipal(datos)
            if (img != null) for (sub in PlanImagenes.idsABorrar(tipoImagenes, img.numImagenes)) tx.delete(ref.collection("imagenes").document(sub))
        }
        tx.delete(ref)
        Pedido.Escribir(
            EntradaAuditoria.Datos(
                AccionAuditoria.CONTENIDO_BORRADO.codigo, "$coleccion/$id", uid,
                EntradaAuditoria.resumenDe(AccionAuditoria.CONTENIDO_BORRADO.codigo, EntradaAuditoria.DatosResumen(que = que))
            ),
            true
        )
    } }

    // ---------- Historial de acciones (lectura) ----------
    /** Una página del historial: las entradas, el cursor para pedir la siguiente y si hay más. */
    data class Pagina(val entradas: List<EntradaLeida>, val cursor: DocumentSnapshot?, val hayMas: Boolean)

    /**
     * Una página del historial (la más reciente primero) con los filtros dados. Se piden 21 para saber si hay otra página. Todo del
     * SERVIDOR: un registro de auditoría no debe mostrarse desde una copia vieja. Los filtros usan los índices de `firestore.indexes.json`.
     */
    suspend fun leerHistorial(filtros: FiltrosAuditoria, cursor: DocumentSnapshot?): ResultadoAccion<Pagina> = paso {
        var q: Query = db.collection(COL)
        for ((campo, valor) in filtros.consulta().donde) q = q.whereEqualTo(campo, valor)
        q = q.orderBy("en", Query.Direction.DESCENDING)
        if (cursor != null) q = q.startAfter(cursor)
        val snap = withTimeout(ESPERA_MS) { q.limit(LecturaAuditoria.PAGINA + 1L).get(Source.SERVER).await() }
        val docs = snap.documents.take(LecturaAuditoria.PAGINA)
        Pagina(docs.map { EntradaLeida.desde(it.id, it.data) }, docs.lastOrNull(), snap.size() > LecturaAuditoria.PAGINA)
    }

    /** Nombre del administrador desde `users/{uid}` (1 lectura por administrador; quien llama lo guarda en memoria) o vacío si no tiene perfil. */
    suspend fun leerNombreDeAdmin(uid: String): String {
        val s = withTimeout(ESPERA_MS) { db.collection("users").document(uid).get().await() }
        return if (s.exists()) s.getString("nombre").orEmpty() else ""
    }
}
