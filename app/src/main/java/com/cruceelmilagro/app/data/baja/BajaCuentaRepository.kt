package com.cruceelmilagro.app.data.baja

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Orquestador de «Eliminar mi cuenta» (spec 028). **El orden es el contrato**: el de `ejecutarBaja()` de `functions/test/baja.test.js`
 * (probado con las reglas reales; 11 pruebas, incluida una interrupción tras cada fase). Cada fase busca lo que queda y lo borra, así que
 * es **idempotente**: reanudar es volver a empezar (la marca `enBaja` prueba que la persona lo pidió). Todo borrado ajeno al perfil exige la
 * marca; el perfil es lo último (lote final atómico de 4 escrituras).
 *
 * **No verificado:** contra Firestore real (solo contra el emulador con las reglas del paso A) ni con una cuenta de Google real.
 */
class BajaCuentaRepository(private val db: FirebaseFirestore, private val auth: FirebaseAuth) {

    private sealed class Op {
        abstract val ref: DocumentReference
        class Borrar(override val ref: DocumentReference) : Op()
        class Actualizar(override val ref: DocumentReference, val campos: Map<String, Any>) : Op()
    }

    /** ¿La cuenta tiene ya la marca `enBaja`? (`null` = no se pudo leer / el perfil ya no existe). */
    suspend fun tieneMarca(uid: String): Boolean? {
        val d = withTimeout(TIEMPO_LECTURA_MS) { db.collection("users").document(uid).get(Source.SERVER).await() }
        return if (d.exists()) d.contains("enBaja") && d.get("enBaja") != null else null
    }

    suspend fun estaSuspendida(uid: String): Boolean {
        val d = withTimeout(TIEMPO_LECTURA_MS) { db.collection("users").document(uid).get(Source.SERVER).await() }
        return d.getBoolean("suspendido") == true
    }

    /** `auth_time` del token (segundos desde 1970) → ms. Las reglas lo piden de ≤ 10 min para poner la marca. */
    suspend fun authTimeMs(forzar: Boolean = false): Long? {
        val u = auth.currentUser ?: return null
        val t = withTimeout(TIEMPO_LECTURA_MS) { u.getIdToken(forzar).await() }
        return (t.claims["auth_time"] as? Number)?.toLong()?.times(1000)
    }

    /**
     * Ejecuta todas las fases pendientes y termina con el perfil y la cuenta de Auth. [alProgreso] recibe el estado de cada paso.
     * Si falla, lanza la excepción tras avisar `Fallida`; la llamada se puede repetir sin riesgo.
     */
    suspend fun ejecutar(uid: String, alProgreso: (EstadoBaja) -> Unit) {
        var fase: Fase? = null
        try {
            val marca = tieneMarca(uid)
            var hechas = PlanDeBaja.faseInicial(marca == true)
            while (true) {
                val actual = PlanDeBaja.siguiente(hechas) ?: break
                fase = actual
                alProgreso(EstadoBaja.EnCurso(actual, 0, 0))
                ejecutarFase(uid, actual, alProgreso)
                hechas = hechas + actual
            }
            fase = null
            eliminarCuentaAuth()
            alProgreso(EstadoBaja.Terminada)
        } catch (e: TimeoutCancellationException) {
            // D4.2: `withTimeout` lanza una CancellationException; sin esta rama se relanzaba como cancelación y la pantalla se quedaba
            // en el progreso para siempre al cortarse la red a mitad (la lectura o el lote no terminan). Es un fallo de red, no una cancelación.
            alProgreso(EstadoBaja.Fallida(causa(e), fase))
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            alProgreso(EstadoBaja.Fallida(causa(e), fase))
            throw e
        }
    }

    /** Solo `user.delete()`: cuando el perfil ya se borró pero la cuenta de Auth quedó (sin red, o sesión antigua). */
    suspend fun eliminarCuentaAuth() {
        val u = auth.currentUser ?: return
        withTimeout(TIEMPO_ESCRITURA_MS) { u.delete().await() }
    }

    fun causa(e: Exception): ErrorBaja = when (e) {
        is FirebaseAuthRecentLoginRequiredException -> ErrorBaja.SESION_ANTIGUA
        is FirebaseFirestoreException -> ErrorBaja.desdeCodigo(e.code.name)
        is kotlinx.coroutines.TimeoutCancellationException -> ErrorBaja.SIN_RED
        is com.google.firebase.FirebaseNetworkException -> ErrorBaja.SIN_RED
        is com.google.firebase.auth.FirebaseAuthException -> ErrorBaja.desdeCodigo(e.errorCode)
        else -> ErrorBaja.OTRO
    }

    // ───────────────────────────── fases ─────────────────────────────

    private fun ref(ruta: String) = db.document(ruta)

    private suspend fun consulta(col: String, campo: String, uid: String): List<DocumentReference> =
        db.collection(col).whereEqualTo(campo, uid).get().await().documents.map { it.reference }

    private suspend fun hijos(ruta: String): List<DocumentReference> =
        db.collection(ruta).get().await().documents.map { it.reference }

    private suspend fun ejecutarFase(uid: String, fase: Fase, alProgreso: (EstadoBaja) -> Unit) {
        val u = "users/$uid"
        val ops = mutableListOf<Op>()
        fun borrar(r: DocumentReference) { ops += Op.Borrar(r) }
        suspend fun borrarConHijos(col: String, id: String, vararg subs: String) {
            for (s in subs) hijos("$col/$id/$s").forEach(::borrar)   // los hijos primero
            borrar(ref("$col/$id"))
        }
        when (fase) {
            Fase.MARCA -> {
                // El reingreso reciente lo comprueba el ViewModel antes (pide Google si hace falta); aquí solo se pone la marca, una vez.
                withTimeout(TIEMPO_ESCRITURA_MS) { db.document(u).update("enBaja", FieldValue.serverTimestamp()).await() }
                return
            }
            Fase.TIENDA -> {
                borrar(ref("choferes_activos/$uid"))
                for ((col, campo) in listOf("productos" to "uidVendedor", "promociones" to "targetId", "publicidad" to "uidVendedor")) {
                    for (d in consulta(col, campo, uid)) borrarConHijos(col, d.id, "imagenes")
                }
            }
            Fase.CONTENIDO -> {
                for (d in consulta("publicaciones", "uidAutor", uid)) borrarConHijos("publicaciones", d.id, "comentarios", "imagenes")
                // comentarios propios en publicaciones ajenas y en noticias: consulta de grupo (índice `comentarios.uidAutor`)
                db.collectionGroup("comentarios").whereEqualTo("uidAutor", uid).get().await().documents.forEach { borrar(it.reference) }
                for (col in listOf("resenas_tiendas", "resenas_productos", "compartidos")) consulta(col, "uidUsuario", uid).forEach(::borrar)
                consulta("ratings", "uidPasajero", uid).forEach(::borrar)
                consulta("ratings", "uidChofer", uid).forEach(::borrar)
            }
            Fase.RELACIONES -> {
                for (sub in listOf("amigos", "solicitudes")) {
                    for (d in hijos("$u/$sub")) { borrar(ref("users/${d.id}/$sub/$uid")); borrar(d) }   // el espejo en la otra persona y el propio
                }
                for (sub in listOf("guardados", "notificaciones", "callInvites")) hijos("$u/$sub").forEach(::borrar)
                val chats = db.collection("chats").whereArrayContains("participants", uid).get().await().documents
                for (chat in chats) {
                    db.collection("chats/${chat.id}/messages").whereEqualTo("senderId", uid).get().await().documents.forEach { borrar(it.reference) }
                    if (chat.getString("lastMessageSenderId") == uid) ops += Op.Actualizar(chat.reference, mapOf("lastMessage" to ""))
                }
            }
            Fase.CON_OTROS -> {
                for (d in consulta("pedidos", "uidComprador", uid)) ops += Op.Actualizar(d, mapOf("telefonoComprador" to "", "nombreComprador" to ANONIMO_VECINO))
                for (d in consulta("pedidos", "uidVendedor", uid)) ops += Op.Actualizar(d, mapOf("telefonoVendedor" to "", "nombreVendedor" to ANONIMO_VECINO))
                for (d in consulta("viajes", "uidChofer", uid)) ops += Op.Actualizar(d, mapOf("telefonoChofer" to "", "nombreChofer" to ANONIMO_VECINO))
                borrar(ref("viajes/$uid"))
            }
            Fase.DINERO -> {
                val pagos = db.collection("membresia_pagos").whereEqualTo("uid", uid).get().await().documents
                for (p in pagos) {
                    if (p.getString("estado") == "Aprobado") ops += Op.Actualizar(p.reference, mapOf("nombre" to ANONIMO_CUENTA, "captura" to FieldValue.delete()))
                    else borrar(p.reference)
                }
                consulta("solicitudes_publicidad", "uidVendedor", uid).forEach(::borrar)
            }
            Fase.REPORTES -> {
                for (d in consulta("reportes_app", "uid", uid)) borrarConHijos("reportes_app", d.id, "adjuntos")   // la captura antes que el reporte
                borrar(ref("reportes_app_limite/$uid"))
                consulta("reportes", "reportedBy", uid).forEach(::borrar)
            }
            Fase.SOLICITUDES -> {
                // `documentos` NO se puede listar (cada documento tiene su regla): se borran por id conocido
                for (id in listOf("identidad", "direccion")) borrar(ref("solicitudes_chofer/$uid/documentos/$id"))
                borrar(ref("solicitudes_chofer/$uid"))
                borrar(ref("solicitudes_vendedor/$uid/documentos/direccion"))
                borrar(ref("solicitudes_vendedor/$uid"))
            }
            Fase.DISPOSITIVO -> {
                borrar(ref("$u/dispositivo/fcm"))
                hijos("$u/imagenes").forEach(::borrar)
            }
            Fase.LOTE_FINAL -> {
                loteFinal(uid)
                return
            }
        }
        aplicar(fase, ops.distinctBy { it.ref.path }, alProgreso)
    }

    /** Aplica [ops] en lotes de ≤ 400 **conservando el orden** (hijos antes que el padre), con una pausa corta entre lotes. */
    private suspend fun aplicar(fase: Fase, ops: List<Op>, alProgreso: (EstadoBaja) -> Unit) {
        val lotes = PlanDeBaja.troceado(ops)
        var hechos = 0
        alProgreso(EstadoBaja.EnCurso(fase, 0, ops.size))
        for ((i, lote) in lotes.withIndex()) {
            val b = db.batch()
            for (op in lote) when (op) {
                is Op.Borrar -> b.delete(op.ref)
                is Op.Actualizar -> b.update(op.ref, op.campos)
            }
            withTimeout(TIEMPO_ESCRITURA_MS) { b.commit().await() }
            hechos += lote.size
            alProgreso(EstadoBaja.EnCurso(fase, hechos, ops.size))
            if (i < lotes.lastIndex) delay(PlanDeBaja.PAUSA_ENTRE_LOTES_MS)
        }
    }

    /**
     * Lote final **atómico de 4 escrituras** (`plan-seguridad.md` §11–13): borra `users/{uid}`, `privado/datos` y `dnis/{dni}` y crea
     * `consentimientos/{uid}` = `{avisoVersion, avisoEn}` (copia fiel de `privado/datos`) + `bajaEn`. Sin la constancia las reglas no dejan borrar el perfil.
     */
    private suspend fun loteFinal(uid: String) {
        val perfil = db.document("users/$uid")
        val datosRef = db.document("users/$uid/privado/datos")
        val datos = withTimeout(TIEMPO_LECTURA_MS) { datosRef.get(Source.SERVER).await() }
        val dni = datos.getString("dni") ?: throw IllegalStateException("Sin datos privados: la baja la completa un administrador")
        val avisoVersion = datos.get("avisoVersion") ?: throw IllegalStateException("Sin constancia del aviso: la baja la completa un administrador")
        val avisoEn = datos.get("avisoEn") ?: throw IllegalStateException("Sin constancia del aviso: la baja la completa un administrador")
        withTimeout(TIEMPO_ESCRITURA_MS) {
            db.runTransaction { t ->
                t.delete(perfil)
                t.delete(datosRef)
                t.delete(db.document("dnis/$dni"))
                t.set(db.document("consentimientos/$uid"), mapOf("avisoVersion" to avisoVersion, "avisoEn" to avisoEn, "bajaEn" to FieldValue.serverTimestamp()))
                null
            }.await()
        }
    }

    private companion object {
        const val TIEMPO_LECTURA_MS = 15_000L
        const val TIEMPO_ESCRITURA_MS = 30_000L
        const val ANONIMO_VECINO = "Vecino eliminado"
        const val ANONIMO_CUENTA = "Cuenta eliminada"
    }

    @Suppress("unused") private val ordenDeConsulta: Query.Direction = Query.Direction.ASCENDING
}
