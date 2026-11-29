package com.mypk2.myapplication.data.membresia

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.mypk2.myapplication.data.auditoria.AccionAuditoria
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.EntradaAuditoria
import com.mypk2.myapplication.data.auditoria.FalloAccion
import com.mypk2.myapplication.data.auditoria.Pedido
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Escrituras de la membresía (spec 023, «Quién hace qué al aprobar» del contrato §10). Las lecturas de la pantalla están en
 * [MembresiaRepo]; aquí viven aprobar, rechazar, copiar el vencimiento y reaplicar.
 *
 * Aprobar, rechazar y ajustar son operaciones de varios pasos y una transacción: **no se encolan sin conexión**. Antes de escribir
 * se lee del SERVIDOR (`Source.SERVER`), que falla sin red; así nunca queda una escritura a medias en cola. Cada operación devuelve
 * un [Resultado] con un mensaje en español sencillo; el éxito solo se dice tras la confirmación del servidor.
 *
 * Las fechas del contrato se escriben SIEMPRE como `Timestamp` ([ts]); `aprobadoEn` y `fecha` con la hora del servidor.
 */
object MembresiaOperaciones {
    private const val TAG = "MembresiaOperaciones"
    private const val COL_ADMIN = "membresia_admin"
    private const val ESPERA_MS = 20_000L
    private const val TROZO = 400 // un lote de Firestore admite 500 escrituras (solo para copiar `vendedorVenceEl`)

    /** `Timestamp` de Firestore desde milisegundos. */
    fun ts(ms: Long): Timestamp = Timestamp(Math.floorDiv(ms, 1000L), (Math.floorMod(ms, 1000L) * 1_000_000L).toInt())

    private fun usuarioRef(uid: String) = db.collection("users").document(uid)

    private fun adminUid(): String? = FirebaseAuth.getInstance().currentUser?.uid

    /** Hecho (con el valor) o Fallo con un mensaje listo para mostrar. */
    sealed interface Resultado<out T> {
        data class Hecho<T>(val valor: T) : Resultado<T>
        data class Fallo(val mensaje: String, val codigo: String = "error") : Resultado<Nothing>
    }

    /** Un fallo previsto (pago ya resuelto, sin configuración…): se muestra tal cual, sin tocar nada. */
    private class FalloMembresia(val codigo: String, mensaje: String) : Exception(mensaje)

    /** Cualquier error → texto en español sencillo para el administrador (sin jerga ni texto técnico de Firebase). */
    fun mensajeDeError(e: Throwable): String {
        val codigo = (e as? FirebaseFirestoreException)?.code
        return when {
            e is FalloMembresia -> e.message.orEmpty()
            e is FalloAccion -> e.message.orEmpty()
            e is TimeoutCancellationException ->
                "No se pudo confirmar a tiempo. Revisa tu internet, pulsa Actualizar y comprueba si el cambio quedó antes de repetirlo."
            codigo == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Las reglas de Firestore no permitieron la operación. Cierra sesión y vuelve a entrar como administrador."
            codigo == FirebaseFirestoreException.Code.UNAVAILABLE || codigo == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                "Sin conexión: no se pudo guardar. Revisa tu internet y vuelve a intentar."
            codigo == FirebaseFirestoreException.Code.NOT_FOUND -> "Falta un documento que la operación necesita."
            codigo == FirebaseFirestoreException.Code.ALREADY_EXISTS -> "Ese registro ya existe."
            else -> "No se pudo completar la operación. Vuelve a intentar."
        }
    }

    private suspend fun <T> paso(bloque: suspend () -> T): Resultado<T> = try {
        Resultado.Hecho(bloque())
    } catch (e: TimeoutCancellationException) {
        Resultado.Fallo(mensajeDeError(e), "tiempo")
    } catch (e: CancellationException) {
        throw e // la pantalla se cerró: no es un fallo del servidor
    } catch (e: Exception) {
        Log.w(TAG, "Operación rechazada: ${(e as? FirebaseFirestoreException)?.code ?: e.javaClass.simpleName}")
        Resultado.Fallo(mensajeDeError(e), (e as? FalloMembresia)?.codigo ?: (e as? FalloAccion)?.codigo ?: "error")
    }

    private suspend fun <T> confirmar(tarea: Task<T>): T = withTimeout(ESPERA_MS) { tarea.await() }

    private suspend fun leerDoc(ref: DocumentReference): DocumentSnapshot = withTimeout(ESPERA_MS) { ref.get(Source.SERVER).await() }

    private suspend fun leerConsulta(q: Query) = withTimeout(ESPERA_MS) { q.get(Source.SERVER).await() }

    // ---------- Hora del servidor ----------
    /**
     * Hora de referencia **del servidor** (plan §5.2, respuesta 4 del estratega): se escribe `membresia_admin/reloj` con
     * `serverTimestamp()` y se lee de vuelta; la marca es la hora real. Falla sin conexión.
     */
    private suspend fun horaDelServidor(): Long {
        val ref = db.collection(COL_ADMIN).document("reloj")
        confirmar(ref.set(mapOf("t" to FieldValue.serverTimestamp())))
        val marca = aMs(leerDoc(ref).get("t"))
        if (marca <= 0L) throw FalloMembresia("reloj", "No se pudo leer la hora del servidor. Vuelve a intentar.")
        return marca
    }

    /** Hora del servidor ya comprobada contra la del teléfono: si difieren más de 10 minutos, no se sigue. */
    internal suspend fun horaSegura(): Long {
        val servidor = horaDelServidor()
        if (Vigencia.relojDesfasado(System.currentTimeMillis(), servidor)) {
            throw FalloMembresia("reloj", "La hora de tu teléfono no coincide con la del servidor. Corrígela en Ajustes y vuelve a intentar.")
        }
        return servidor
    }

    /** Aviso en la bandeja del vecino (`tipo: 'membresia'`, id libre: solo el administrador puede crearlo). */
    internal suspend fun avisarVecino(uid: String, titulo: String, descripcion: String) {
        confirmar(
            usuarioRef(uid).collection("notificaciones").add(
                mapOf("titulo" to titulo, "descripcion" to descripcion, "timestamp" to System.currentTimeMillis(), "tipo" to "membresia", "leida" to false)
            )
        )
    }

    /** Entrada `membresia_ajustada` de un cambio de vencimiento (el resumen es un texto fijo: nunca lleva datos del vecino). */
    private fun entradaAjuste(uid: String, resumen: String) =
        EntradaAuditoria.Datos(AccionAuditoria.MEMBRESIA_AJUSTADA.codigo, "users/$uid", uid, resumen)

    /** Pone `venceX` en el perfil en UNA transacción con su entrada `membresia_ajustada`. */
    private suspend fun escribirVencimiento(uid: String, rol: RolMembresia, venceMs: Long, resumen: String) {
        AuditoriaRepo.ejecutarConAuditoria { tx ->
            tx.update(usuarioRef(uid), rol.campoVence, ts(venceMs))
            Pedido.Escribir(entradaAjuste(uid, resumen), Unit)
        }
    }

    // ---------- Copiar el vencimiento ----------
    /** Lo que se copió al propagar un vencimiento. */
    data class Copias(
        val productos: Int = 0,
        val anuncios: Int = 0,
        val banners: Int = 0,
        /** El chofer estaba activo y ya no es vigente: se borró su documento de `choferes_activos` (el perfil no se toca). */
        val choferQuitado: Boolean = false,
        /** El chofer sigue vigente pero su `venceEl` difiere: el admin no puede actualizarlo (reglas); su app lo corrige sola. */
        val choferPendiente: Boolean = false,
    )

    /** Actualiza `vendedorVenceEl` en lotes de ≤ 400. */
    private suspend fun escribirVendedorVenceEl(refs: List<DocumentReference>, venceMs: Long) {
        for (trozo in refs.chunked(TROZO)) {
            val lote = db.batch()
            for (r in trozo) lote.update(r, "vendedorVenceEl", ts(venceMs))
            confirmar(lote.commit())
        }
    }

    /**
     * Copia `venceMs` (valor ABSOLUTO; quien llama decide cuál) a todo lo que depende de la cuenta. **Tienda:** productos y anuncios
     * del vendedor y los banners que apuntan a su tienda o a alguno de sus productos (`whereIn` en trozos de 30), solo los que
     * difieren. **Taxi:** si el chofer sigue activo y la cuenta YA NO es vigente con la configuración de ahora (ajuste negativo o pago
     * anulado, cobro activo), se **borra** su documento de `choferes_activos` (el admin solo puede borrar; decisión 0015 §8): deja de
     * aparecer y de recibir solicitudes al instante. Con el cobro apagado no se quita a nadie. Sumar días a quien ya no está activo no falla.
     */
    suspend fun propagarVencimiento(uid: String, rol: RolMembresia, venceMs: Long, ahora: Long = System.currentTimeMillis()): Copias {
        if (rol == RolMembresia.TAXI) {
            val ref = db.collection("choferes_activos").document(uid)
            val doc = leerDoc(ref)
            if (!doc.exists()) return Copias()
            val cfg = MembresiaConfig.desde(leerDoc(db.collection("appConfig").document("membresia")).data)
            if (Vigencia.estaVencida(venceMs, cfg, ahora)) {
                confirmar(ref.delete())
                return Copias(choferQuitado = true)
            }
            return Copias(choferPendiente = aMs(doc.get("venceEl")) != venceMs)
        }
        val productos = leerConsulta(db.collection("productos").whereEqualTo("uidVendedor", uid))
        val anuncios = leerConsulta(db.collection("publicidad").whereEqualTo("uidVendedor", uid))
        val bannersTienda = leerConsulta(db.collection("promociones").whereEqualTo("targetId", uid))
        val bannersProducto = productos.documents.map { it.id }.chunked(30)
            .flatMap { trozo -> leerConsulta(db.collection("promociones").whereIn("targetId", trozo)).documents }
        val banners = (bannersTienda.documents + bannersProducto).distinctBy { it.id }
        fun difieren(docs: List<DocumentSnapshot>) = docs.filter { aMs(it.get("vendedorVenceEl")) != venceMs }.map { it.reference }
        val p = difieren(productos.documents)
        val a = difieren(anuncios.documents)
        val b = difieren(banners)
        escribirVendedorVenceEl(p + a + b, venceMs)
        return Copias(productos = p.size, anuncios = a.size, banners = b.size)
    }

    /** Resultado de aplicar un vencimiento a la cuenta. */
    data class Aplicacion(val venceMs: Long, val copias: Copias, val avisado: Boolean)

    /**
     * Aprobar, paso 2 (repetible): copia el vencimiento a lo que depende de la cuenta y, AL FINAL, lo pone en el perfil con `max`
     * (el perfil es la marca de «terminado»; por eso **Reaplicar** puede repetirlo). Después avisa al vecino.
     */
    internal suspend fun aplicarPago(uid: String, rol: RolMembresia, periodoHasta: Long, numero: Long?): Aplicacion {
        val perfil = leerDoc(usuarioRef(uid))
        if (!perfil.exists()) throw FalloMembresia("sin-cuenta", "La cuenta de este vecino ya no existe.")
        val llevaba = aMs(perfil.get(rol.campoVence))
        val venceMs = maxOf(llevaba, periodoHasta)
        val copias = propagarVencimiento(uid, rol, venceMs)
        // Spec 030: cambiar el vencimiento del perfil exige su entrada `membresia_ajustada` (transacción propia, como el web).
        escribirVencimiento(uid, rol, venceMs, "vencimiento aplicado al aprobar un pago")
        var avisado = true
        if (llevaba < periodoHasta) {
            val recibo = if (numero != null) " (recibo ${Vigencia.reciboTexto(numero)})" else ""
            avisado = runCatching {
                avisarVecino(uid, "Tu membresía está activa ✅", "Recibimos tu pago$recibo. Tu membresía está vigente hasta el ${Vigencia.fechaLima(venceMs)}.")
            }.onFailure { Log.w(TAG, "No se pudo avisar al vecino", it) }.isSuccess
        }
        return Aplicacion(venceMs, copias, avisado)
    }

    // ---------- Aprobar ----------
    /** Resultado de la transacción del paso 1 de aprobar. */
    data class Aprobacion(val pagoId: String, val uid: String, val rol: RolMembresia, val numero: Long, val desde: Long, val hasta: Long)

    /**
     * Resultado completo de aprobar: el paso 1 (pago y recibo) siempre quedó hecho; `aplicacion` es nulo si el paso 2 falló, y
     * entonces `errorAplicar` dice qué falta (**Reaplicar** lo completa desde el Historial).
     */
    data class Aprobado(val aprobacion: Aprobacion, val aplicacion: Aplicacion?, val errorAplicar: String?)

    private sealed interface IntentoAprobar {
        data class Hecho(val aprobacion: Aprobacion) : IntentoAprobar
        data class No(val codigo: String, val mensaje: String) : IntentoAprobar
    }

    /**
     * Aprobar un pago. Paso 0: hora del servidor (guarda de reloj de ±10 min). Paso 1: UNA transacción relee el pago (debe seguir
     * `Pendiente`), el perfil, la configuración y el contador, y escribe `membresia_admin/recibos.ultimo + 1` y el pago `Aprobado`
     * con `reciboNumero` entero, el periodo, `aprobadoEn` del servidor, `aprobadoPor` (uid del admin) y `beneficiario`: dos
     * administradores se serializan. Paso 2: [aplicarPago].
     */
    suspend fun aprobarPago(pagoId: String): Resultado<Aprobado> = paso {
        val adminUid = adminUid() ?: throw FalloMembresia("sin-sesion", "No hay una sesión de administrador abierta.")
        val ahora = horaSegura()
        val pagoRef = db.collection(MembresiaRepo.COL_PAGOS).document(pagoId)
        val recibosRef = db.collection(COL_ADMIN).document("recibos")
        val intento = AuditoriaRepo.ejecutarConAuditoria<IntentoAprobar> { tx ->
            // Todas las lecturas antes de escribir (el contador de la auditoría ya se leyó).
            val pago = tx.get(pagoRef)
            if (!pago.exists() || pago.getString("estado") != EstadoPago.PENDIENTE) {
                return@ejecutarConAuditoria Pedido.Escribir(null, IntentoAprobar.No("ya-resuelto", "Este pago ya fue resuelto. Pulsa Actualizar antes de seguir."))
            }
            val uid = pago.getString("uid").orEmpty()
            val rol = RolMembresia.deClave(pago.getString("rol"))
                ?: return@ejecutarConAuditoria Pedido.Escribir(null, IntentoAprobar.No("rol", "El pago no indica si es de tienda o de taxi."))
            val perfil = tx.get(usuarioRef(uid))
            if (!perfil.exists()) return@ejecutarConAuditoria Pedido.Escribir(null, IntentoAprobar.No("sin-cuenta", "La cuenta de este vecino ya no existe."))
            val cfg = MembresiaConfig.desde(tx.get(db.collection("appConfig").document("membresia")).data)
                ?: return@ejecutarConAuditoria Pedido.Escribir(null, IntentoAprobar.No("sin-config", "Configura la membresía (pestaña Configuración) antes de aprobar pagos."))
            val cobro = tx.get(db.collection("membresia_cobro").document("actual"))
            val ultimo = (tx.get(recibosRef).get("ultimo") as? Number)?.toLong() ?: 0L
            val numero = ultimo + 1
            val periodo = Vigencia.periodoDePago(aMs(perfil.get(rol.campoVence)), cfg, ahora)
            tx.set(recibosRef, mapOf("ultimo" to numero))
            tx.update(
                pagoRef,
                mapOf(
                    "estado" to EstadoPago.APROBADO,
                    "reciboNumero" to numero,
                    "periodoDesde" to ts(periodo.desde),
                    "periodoHasta" to ts(periodo.hasta),
                    "aprobadoEn" to FieldValue.serverTimestamp(),
                    "aprobadoPor" to adminUid,
                    "beneficiario" to (cobro.getString("beneficiario") ?: ""),
                    // Spec 031 (0029, punto 3): la fecha de resolución, de la que cuentan los plazos de limpieza.
                    "resueltoEn" to FieldValue.serverTimestamp(),
                )
            )
            val a = AccionAuditoria.PAGO_APROBADO
            Pedido.Escribir(
                EntradaAuditoria.Datos(a.codigo, "${MembresiaRepo.COL_PAGOS}/$pagoId", uid, EntradaAuditoria.resumenDe(a.codigo)),
                IntentoAprobar.Hecho(Aprobacion(pagoId, uid, rol, numero, periodo.desde, periodo.hasta))
            )
        }
        when (intento) {
            is IntentoAprobar.No -> throw FalloMembresia(intento.codigo, intento.mensaje)
            is IntentoAprobar.Hecho -> {
                val a = intento.aprobacion
                try {
                    Aprobado(a, aplicarPago(a.uid, a.rol, a.hasta, a.numero), null)
                } catch (e: CancellationException) {
                    if (e is TimeoutCancellationException) aprobadoSinPaso2(a, e) else throw e
                } catch (e: Exception) {
                    aprobadoSinPaso2(a, e)
                }
            }
        }
    }

    private fun aprobadoSinPaso2(a: Aprobacion, e: Throwable): Aprobado {
        Log.w(TAG, "El pago ${a.pagoId} quedó aprobado pero faltó el paso 2", e)
        return Aprobado(
            a, null,
            "El pago quedó aprobado (recibo ${Vigencia.reciboTexto(a.numero)}), pero faltó copiar el vencimiento a la cuenta, sus productos o su chofer. " +
                "${mensajeDeError(e)} Abre el Historial y usa Reaplicar en ese recibo."
        )
    }

    // ---------- Rechazar ----------
    /** Rechazar: una transacción comprueba que siga `Pendiente` y guarda el motivo; después avisa al vecino. Devuelve si se pudo avisar. */
    suspend fun rechazarPago(pagoId: String, motivo: String): Resultado<Boolean> = paso {
        val pagoRef = db.collection(MembresiaRepo.COL_PAGOS).document(pagoId)
        val uid = AuditoriaRepo.ejecutarConAuditoria<String?> { tx ->
            val pago = tx.get(pagoRef)
            if (!pago.exists() || pago.getString("estado") != EstadoPago.PENDIENTE) return@ejecutarConAuditoria Pedido.Escribir(null, null)
            val dueno = pago.getString("uid").orEmpty()
            // Spec 031: `resueltoEn` también al rechazar. La entrada NO lleva el motivo libre.
            tx.update(pagoRef, mapOf("estado" to EstadoPago.RECHAZADO, "motivo" to motivo, "resueltoEn" to FieldValue.serverTimestamp()))
            val a = AccionAuditoria.PAGO_RECHAZADO
            Pedido.Escribir(EntradaAuditoria.Datos(a.codigo, "${MembresiaRepo.COL_PAGOS}/$pagoId", dueno, EntradaAuditoria.resumenDe(a.codigo)), dueno)
        } ?: throw FalloMembresia("ya-resuelto", "Este pago ya fue resuelto. Pulsa Actualizar antes de seguir.")
        runCatching {
            avisarVecino(uid, "Tu pago de membresía no fue aprobado", "Motivo: $motivo. Puedes enviar otra captura desde la tarjeta de Membresía.")
        }.onFailure { Log.w(TAG, "No se pudo avisar al vecino", it) }.isSuccess
    }

    // ---------- Regalo de bienvenida ----------
    /** Qué pasó con el regalo de bienvenida al aprobar una solicitud. */
    sealed interface Regalo {
        /** Se concedió; `copiasFallaron` si no se pudo copiar el vencimiento a los productos o al chofer. */
        data class Concedido(val dias: Int, val venceNuevo: Long, val copiasFallaron: Boolean) : Regalo
        object YaConcedido : Regalo
        object SinCobro : Regalo
        object SinDias : Regalo
    }

    /** Frase para decirle al administrador lo que pasó con el regalo. */
    fun textoRegalo(r: Regalo): String = when (r) {
        is Regalo.Concedido ->
            "Recibió ${r.dias} día(s) gratis de bienvenida (hasta el ${Vigencia.fechaLima(r.venceNuevo)})." +
                if (r.copiasFallaron) " Usa «Sincronizar membresías» en el panel web para copiar el vencimiento." else ""
        Regalo.YaConcedido -> "Ya había recibido su regalo de bienvenida antes: no se repite."
        Regalo.SinDias -> "Sin regalo de bienvenida: los días gratis de cuentas nuevas están en 0."
        Regalo.SinCobro -> "Sin regalo de bienvenida: el cobro de la membresía todavía no corre."
    }

    /**
     * Regalo de bienvenida al aprobar una solicitud de vendedor ([RolMembresia.TIENDA]) o de chofer ([RolMembresia.TAXI]): solo con el
     * cobro activo y **una vez por cuenta y rol** (id fijo `regalo_{uid}_{rol}`). Consulta primero el ajuste fijo («ya concedido» no
     * es un error); si no existe, un lote escribe el ajuste `regalo` y `venceX = max(venceX, ahora) + diasGratisNuevas`, y luego copia
     * el vencimiento. Si falla, el rol YA quedó aprobado: no se revierte nada y quien llama lo dice.
     */
    suspend fun darRegaloDeBienvenida(uid: String, rol: RolMembresia): Resultado<Regalo> = paso {
        val adminUid = adminUid() ?: throw FalloMembresia("sin-sesion", "No hay una sesión de administrador abierta.")
        val cfg = MembresiaConfig.desde(leerDoc(db.collection("appConfig").document("membresia")).data)
        // Se mira el cobro con la hora del servidor: así un teléfono con la hora cambiada no concede ni niega el regalo.
        val ahora = horaSegura()
        if (Vigencia.libre(cfg, ahora)) return@paso Regalo.SinCobro
        if (cfg == null || cfg.diasGratisNuevas <= 0) return@paso Regalo.SinDias
        val regaloRef = db.collection(MembresiaRepo.COL_AJUSTES).document("regalo_${uid}_${rol.clave}")
        if (leerDoc(regaloRef).exists()) return@paso Regalo.YaConcedido
        val perfilRef = usuarioRef(uid)
        val perfil = leerDoc(perfilRef)
        if (!perfil.exists()) throw FalloMembresia("sin-cuenta", "La cuenta de este vecino ya no existe.")
        val r = Vigencia.regaloDeBienvenida(aMs(perfil.get(rol.campoVence)), cfg, ahora)
        try {
            // Spec 030: el regalo, el vencimiento y la entrada `membresia_ajustada` van en UNA transacción (antes, un lote).
            AuditoriaRepo.ejecutarConAuditoria { tx ->
                tx.set(
                    regaloRef,
                    mapOf(
                        "uid" to uid, "rol" to rol.clave, "tipo" to "regalo", "dias" to r.dias, "motivo" to "Regalo de bienvenida",
                        "venceAnterior" to ts(r.venceAnterior), "venceNuevo" to ts(r.venceNuevo), "adminUid" to adminUid, "fecha" to FieldValue.serverTimestamp(),
                    )
                )
                tx.update(perfilRef, rol.campoVence, ts(r.venceNuevo))
                Pedido.Escribir(entradaAjuste(uid, "regalo de bienvenida"), Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Otro administrador se adelantó: el lote falló entero y el regalo no se repite.
            if (runCatching { leerDoc(regaloRef).exists() }.getOrDefault(false)) return@paso Regalo.YaConcedido
            throw e
        }
        val copiasFallaron = try {
            propagarVencimiento(uid, rol, r.venceNuevo, ahora); false
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) true else throw e
        } catch (e: Exception) {
            Log.w(TAG, "El regalo se guardó pero no se pudo copiar el vencimiento", e); true
        }
        Regalo.Concedido(r.dias, r.venceNuevo, copiasFallaron)
    }

    // ---------- vendedorVenceEl de banners y anuncios ----------
    private suspend fun venceTiendaDe(uid: String): Long = aMs(leerDoc(usuarioRef(uid)).get("venceTienda"))

    /**
     * `vendedorVenceEl` (Timestamp) para un banner o anuncio que se va a escribir, leyendo los perfiles AHORA (no la lista cargada):
     * **anuncio** → `venceTienda` de su `uidVendedor` (sin vendedor: 9999-12-31); **banner de tienda** → la tienda de destino;
     * **banner de producto** → el dueño del producto (producto inexistente: 0, oculto); cualquier otro banner → 9999-12-31.
     * Las reglas solo exigen que escriba el admin: el valor correcto es responsabilidad del cliente (contrato §11).
     */
    suspend fun vencimientoCopiadoDe(tipo: String, targetId: String, uidVendedor: String): Timestamp {
        val ms = when {
            tipo == "anuncio" -> Vigencia.vencimientoDeBanner(if (uidVendedor.isNotBlank()) venceTiendaDe(uidVendedor) else null)
            tipo == "tienda" && targetId.isNotBlank() -> venceTiendaDe(targetId)
            tipo == "producto" && targetId.isNotBlank() -> {
                val dueno = leerDoc(db.collection("productos").document(targetId)).getString("uidVendedor").orEmpty()
                if (dueno.isNotBlank()) venceTiendaDe(dueno) else 0L
            }
            else -> Vigencia.SENTINELA_MS
        }
        return ts(ms)
    }

    // ---------- Configuración ----------
    /**
     * Guarda la configuración en UN lote: `appConfig/membresia` (interruptor, `cobroDesde` como Timestamp —medianoche de Lima—,
     * precios, duración, gracia y días gratis de cuentas nuevas) y `membresia_cobro/actual` (QR **sin prefijo**, beneficiario e
     * instrucciones; sin teléfonos). Antes lee del servidor, así que sin conexión falla sin dejar nada en cola.
     */
    suspend fun guardarConfiguracion(c: ValidacionMembresia.ConfigValida): Resultado<Unit> = paso {
        leerDoc(db.collection("appConfig").document("membresia"))
        val cfg = c.config
        val cobroDesde = ts(cfg.cobroDesde ?: throw FalloMembresia("fecha", "Elige una fecha de inicio del cobro."))
        // Spec 030: las dos escrituras y la entrada `membresia_config_cambiada` en UNA transacción (antes, un lote).
        AuditoriaRepo.ejecutarConAuditoria { tx ->
            tx.set(
                db.collection("appConfig").document("membresia"),
                mapOf(
                    "habilitada" to cfg.habilitada,
                    "cobroDesde" to cobroDesde,
                    "precioTienda" to cfg.precioTienda,
                    "precioTaxi" to cfg.precioTaxi,
                    "duracionDias" to cfg.duracionDias,
                    "graciaDias" to cfg.graciaDias,
                    "diasGratisNuevas" to cfg.diasGratisNuevas,
                )
            )
            tx.set(
                db.collection("membresia_cobro").document("actual"),
                mapOf("qrYape" to c.cobro.qrYape, "beneficiario" to c.cobro.beneficiario, "instrucciones" to c.cobro.instrucciones)
            )
            val a = AccionAuditoria.MEMBRESIA_CONFIG_CAMBIADA
            Pedido.Escribir(EntradaAuditoria.Datos(a.codigo, "appConfig/membresia", "", EntradaAuditoria.resumenDe(a.codigo)), Unit)
        }
    }

    // ---------- Ajustar días ----------
    /**
     * Resultado de un ajuste manual: el ajuste y `venceX` ya quedaron guardados; `copias` es lo que se copió a lo que depende de la
     * cuenta, y `errorCopias` (si no es nulo) dice que esa copia falló y qué hacer.
     */
    data class AjusteHecho(val venceAnterior: Long, val venceNuevo: Long, val copias: Copias?, val errorCopias: String?)

    /**
     * Ajuste manual de días (decisión 0015 §6): suma `max(cobroDesde, venceX, ahora) + días`; resta `venceX + días` con mínimo 0.
     * Misma guarda de reloj que aprobar. Relee la cuenta y la configuración y escribe en UN lote el ajuste (`tipo: 'manual'`, motivo,
     * `fecha` del servidor, vencimiento anterior y nuevo) y el nuevo `venceX`; después copia el vencimiento (y, si dejó de ser vigente
     * y era chofer activo, lo quita de `choferes_activos`).
     */
    suspend fun ajustarDias(uid: String, rol: RolMembresia, dias: Int, motivo: String): Resultado<AjusteHecho> = paso {
        val adminUid = adminUid() ?: throw FalloMembresia("sin-sesion", "No hay una sesión de administrador abierta.")
        val ahora = horaSegura()
        val perfilRef = usuarioRef(uid)
        val perfil = leerDoc(perfilRef)
        if (!perfil.exists()) throw FalloMembresia("sin-cuenta", "La cuenta de este vecino ya no existe.")
        val cfg = MembresiaConfig.desde(leerDoc(db.collection("appConfig").document("membresia")).data)
        val a = Vigencia.ajusteManual(aMs(perfil.get(rol.campoVence)), dias, cfg, ahora)
        // Spec 030: el ajuste, el vencimiento y la entrada `membresia_ajustada` (con los días, sin el motivo libre) en UNA transacción.
        AuditoriaRepo.ejecutarConAuditoria { tx ->
            tx.set(
                db.collection(MembresiaRepo.COL_AJUSTES).document(),
                mapOf(
                    "uid" to uid, "rol" to rol.clave, "tipo" to "manual", "dias" to dias, "motivo" to motivo,
                    "venceAnterior" to ts(a.venceAnterior), "venceNuevo" to ts(a.venceNuevo), "adminUid" to adminUid, "fecha" to FieldValue.serverTimestamp(),
                )
            )
            tx.update(perfilRef, rol.campoVence, ts(a.venceNuevo))
            val acc = AccionAuditoria.MEMBRESIA_AJUSTADA
            Pedido.Escribir(
                EntradaAuditoria.Datos(acc.codigo, "users/$uid", uid, EntradaAuditoria.resumenDe(acc.codigo, EntradaAuditoria.DatosResumen(dias = dias))),
                Unit
            )
        }
        try {
            AjusteHecho(a.venceAnterior, a.venceNuevo, propagarVencimiento(uid, rol, a.venceNuevo, ahora), null)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) ajusteSinCopias(a, e) else throw e
        } catch (e: Exception) {
            ajusteSinCopias(a, e)
        }
    }

    private fun ajusteSinCopias(a: Vigencia.Ajuste, e: Throwable): AjusteHecho {
        Log.w(TAG, "El ajuste quedó guardado pero no se pudo copiar el vencimiento", e)
        return AjusteHecho(
            a.venceAnterior, a.venceNuevo, null,
            "El ajuste quedó guardado, pero no se pudo copiar el vencimiento a sus productos, anuncios, banners o chofer. ${mensajeDeError(e)} " +
                "Usa «Sincronizar membresías» en el panel web."
        )
    }

    // ---------- Reaplicar ----------
    /** Por qué (no) se puede reaplicar un recibo. */
    data class RevisionReaplicar(val puede: Boolean, val motivo: String)

    /** Pagos aprobados de una cuenta y rol (pocos por cuenta): sirve para saber cuál es el último. */
    suspend fun leerPagosAprobadosDe(uid: String, rol: RolMembresia): List<PagoMembresia> =
        leerConsulta(db.collection(MembresiaRepo.COL_PAGOS).whereEqualTo("uid", uid).whereEqualTo("estado", EstadoPago.APROBADO))
            .documents.map(PagoMembresia::from).filter { it.rol == rol.clave }

    /** Ajustes (manuales y regalos) de una cuenta: sirve para decidir si **Reaplicar** deshace algo. */
    suspend fun leerAjustesDe(uid: String): List<AjusteMembresia> =
        leerConsulta(db.collection(MembresiaRepo.COL_AJUSTES).whereEqualTo("uid", uid)).documents.map(AjusteMembresia::from)

    /**
     * ¿Se ofrece **Reaplicar** sobre este recibo? Solo el último pago aprobado de la cuenta y rol (el de mayor número de recibo),
     * con el perfil por debajo de `periodoHasta` y sin ajustes manuales posteriores a la aprobación ([Vigencia.debeReaplicar]).
     */
    suspend fun revisarReaplicar(pago: PagoMembresia): Resultado<RevisionReaplicar> = paso {
        val rol = pago.rolMembresia ?: throw FalloMembresia("rol", "El pago no indica si es de tienda o de taxi.")
        val aprobados = leerPagosAprobadosDe(pago.uid, rol)
        val ultimo = aprobados.maxByOrNull { it.reciboNumero ?: 0L } ?: pago
        val posteriores = leerAjustesDe(pago.uid).any { it.rol == pago.rol && it.fecha > pago.aprobadoEn }
        val venceX = aMs(leerDoc(usuarioRef(pago.uid)).get(rol.campoVence))
        val puede = Vigencia.debeReaplicar(pago, ultimo.id == pago.id, venceX, posteriores)
        val motivo = when {
            puede -> ""
            ultimo.id != pago.id -> "Hay un pago aprobado más reciente de esta cuenta."
            posteriores -> "Hay un ajuste manual posterior: reaplicar lo deshacería."
            else -> "La cuenta ya llegó al fin de este periodo."
        }
        RevisionReaplicar(puede, motivo)
    }

    /** Repite el paso 2 de una aprobación (copiar el vencimiento) sin sumar días y sin avisar de nuevo si el perfil ya lo tenía. */
    suspend fun reaplicar(pago: PagoMembresia): Resultado<Aplicacion> = paso {
        val rol = pago.rolMembresia ?: throw FalloMembresia("rol", "El pago no indica si es de tienda o de taxi.")
        aplicarPago(pago.uid, rol, pago.periodoHasta, pago.reciboNumero)
    }
}
