package com.mypk2.myapplication.data.privado

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.mypk2.myapplication.data.auditoria.AccionAuditoria
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.EntradaAuditoria
import com.mypk2.myapplication.data.auditoria.Pedido
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import kotlinx.coroutines.withTimeout

/**
 * Escrituras del administrador sobre datos personales y solicitudes, cada una en UNA transacción con su entrada de auditoría (spec 030).
 * Copia fiel de `cruce-dashboard/src/privado/repositorio.js`: las mismas transacciones deben pasar o fallar igual que las del panel web.
 *
 *  - **027:** [aprobarSolicitud] (la verificación en persona se sella en la MISMA operación), [rechazarSolicitudChofer], [rechazarSolicitudVendedor].
 *  - **026:** [corregirTelefono] y [liberarDni] (su entrada NO lleva el DNI: ruta `dnis/(liberado)`).
 *
 * Privacidad: la dirección y el teléfono NUNCA van a `Log`, a `DataCache` ni a una captura; se descartan al cerrar la pantalla.
 */
object PrivadoOperaciones {
    private const val ESPERA_MS = 20_000L

    private fun col(tipo: String) = Direccion.coleccionDeSolicitud(tipo)

    private fun dirRef(tipo: String, id: String) = db.collection(col(tipo)).document(id).collection("documentos").document("direccion")

    /**
     * La dirección privada de UNA solicitud (1 `get`, solo al abrir la revisión): `Hecho(null)` = el documento no existe («Falta la
     * dirección»; las solicitudes antiguas). Del SERVIDOR: una dirección vieja de la copia local no vale para aprobar.
     */
    suspend fun direccionDe(tipo: String, solicitudId: String): ResultadoAccion<Direccion.DireccionSolicitud?> = AuditoriaRepo.paso {
        val s = withTimeout(ESPERA_MS) { dirRef(tipo, solicitudId).get(Source.SERVER).await() }
        if (s.exists()) Direccion.leer(s.data) else null
    }

    /**
     * Aprueba una solicitud en UNA transacción (todo o nada), con la verificación en persona sellada en la MISMA operación (spec 027):
     *  - relee la solicitud (debe seguir `Pendiente`) y la dirección (debe existir y tener un texto útil);
     *  - `users/{usuarioUid}` ← `camposUsuario` (el rol);
     *  - `…/documentos/direccion` ← EXACTAMENTE `{verificadaPor: <mi uid>, verificadaEn: serverTimestamp()}`;
     *  - la solicitud ← `estado: "Aprobado"` (se conserva: las reglas y la entrada piden un cambio de estado, no un borrado);
     *  - la entrada `solicitud_<tipo>_aprobada`.
     * El regalo de bienvenida (023) va DESPUÉS, como paso aparte con su propia entrada.
     */
    suspend fun aprobarSolicitud(tipo: String, solicitudId: String, usuarioUid: String, camposUsuario: Map<String, Any>): ResultadoAccion<Unit> {
        val admin = AuditoriaRepo.uidAdmin() ?: return ResultadoAccion.Fallo("No hay una sesión de administrador abierta.", "sin-sesion")
        val accion = if (tipo == "vendedor") AccionAuditoria.SOLICITUD_VENDEDOR_APROBADA else AccionAuditoria.SOLICITUD_CHOFER_APROBADA
        return AuditoriaRepo.accionAuditada { tx ->
            val raiz = db.collection(col(tipo)).document(solicitudId)
            val dirDoc = dirRef(tipo, solicitudId)
            val solicitud = tx.get(raiz)
            val direccion = tx.get(dirDoc)
            if (!solicitud.exists() || solicitud.getString("estado").orEmpty().lowercase() != "pendiente") {
                return@accionAuditada Pedido.Nada("ya-resuelta", "Esta solicitud ya fue resuelta. Se actualizó la lista; no se cambió nada.")
            }
            val d = if (direccion.exists()) Direccion.leer(direccion.data) else null
            if (d == null || !d.util()) {
                return@accionAuditada Pedido.Nada("sin-direccion", "Falta la dirección del solicitante: no se puede aprobar (sí puedes rechazarla). No se cambió nada.")
            }
            tx.update(db.collection("users").document(usuarioUid), camposUsuario)
            tx.update(dirDoc, Direccion.marcaDeVerificacion(admin, FieldValue.serverTimestamp()))
            tx.update(raiz, mapOf("estado" to "Aprobado"))
            Pedido.Escribir(
                EntradaAuditoria.Datos(accion.codigo, "${col(tipo)}/$solicitudId", usuarioUid, EntradaAuditoria.resumenDe(accion.codigo)),
                Unit
            )
        }
    }

    /**
     * Rechaza una solicitud de chofer en UNA transacción: el perfil (`esChofer: false`, `choferStatus: "Rechazado"`), la solicitud «Rechazado»
     * con `resueltoEn` del servidor (spec 031, 0029 punto 3: sus documentos vencen a los 30 días) y la entrada `solicitud_chofer_rechazada`.
     */
    suspend fun rechazarSolicitudChofer(solicitudId: String): ResultadoAccion<Unit> = AuditoriaRepo.accionAuditada { tx ->
        val raiz = db.collection("solicitudes_chofer").document(solicitudId)
        val solicitud = tx.get(raiz)
        if (!solicitud.exists() || solicitud.getString("estado").orEmpty().lowercase() != "pendiente") {
            return@accionAuditada Pedido.Nada("ya-resuelta", "Esta solicitud ya fue resuelta. Se actualizó la lista; no se cambió nada.")
        }
        val uid = solicitud.getString("uid").orEmpty().ifEmpty { solicitudId }
        tx.update(db.collection("users").document(uid), mapOf("esChofer" to false, "choferStatus" to "Rechazado"))
        tx.update(raiz, mapOf("estado" to "Rechazado", "resueltoEn" to FieldValue.serverTimestamp()))
        val a = AccionAuditoria.SOLICITUD_CHOFER_RECHAZADA
        Pedido.Escribir(EntradaAuditoria.Datos(a.codigo, "solicitudes_chofer/$solicitudId", uid, EntradaAuditoria.resumenDe(a.codigo)), Unit)
    }

    /**
     * Rechaza una solicitud de vendedor: BORRA la solicitud y su dirección privada (no queda un dato personal huérfano) en UNA transacción,
     * con la acción `solicitud_vendedor_rechazada` (adenda de la 0026, punto 15). El uid afectado sale de la propia solicitud.
     */
    suspend fun rechazarSolicitudVendedor(solicitudId: String): ResultadoAccion<Unit> = AuditoriaRepo.accionAuditada { tx ->
        val raiz = db.collection("solicitudes_vendedor").document(solicitudId)
        val solicitud = tx.get(raiz)
        if (!solicitud.exists()) return@accionAuditada Pedido.Nada("ya-resuelta", "Esta solicitud ya no existe. Se actualizó la lista; no se cambió nada.")
        val uid = solicitud.getString("uid").orEmpty().ifEmpty { solicitudId }
        tx.delete(dirRef("vendedor", solicitudId))
        tx.delete(raiz)
        val a = AccionAuditoria.SOLICITUD_VENDEDOR_RECHAZADA
        Pedido.Escribir(EntradaAuditoria.Datos(a.codigo, "solicitudes_vendedor/$solicitudId", uid, EntradaAuditoria.resumenDe(a.codigo)), Unit)
    }

    // ---------- Spec 026 ----------
    /**
     * «Corregir teléfono»: `update` de `users/{uid}/privado/datos` con SOLO `telefono`, en UNA transacción con su entrada `telefono_corregido`
     * (sin el número). `telefono` ya viene validado y normalizado ([Cuenta.validarTelefonoDeclarado]). Si el vecino no tiene `privado/datos`
     * no se inventa un documento: «Este vecino no tiene datos personales guardados».
     */
    suspend fun corregirTelefono(uid: String, telefono: String): ResultadoAccion<Unit> = AuditoriaRepo.accionAuditada { tx ->
        val ref = db.collection("users").document(uid).collection("privado").document("datos")
        if (!tx.get(ref).exists()) return@accionAuditada Pedido.Nada("sin-datos", "Este vecino no tiene datos personales guardados. No se cambió nada.")
        tx.update(ref, Cuenta.cambioDeTelefono(telefono))
        val a = AccionAuditoria.TELEFONO_CORREGIDO
        Pedido.Escribir(EntradaAuditoria.Datos(a.codigo, "users/$uid/privado/datos", uid, EntradaAuditoria.resumenDe(a.codigo)), Unit)
    }

    /** ¿Está reservado el DNI (`dnis/{dni}`, solo lo lee el administrador)? → el uid de la cuenta dueña de la reserva, o `null` si está libre. */
    suspend fun reservaDeDni(dni: String): ResultadoAccion<String?> = AuditoriaRepo.paso {
        val s = withTimeout(ESPERA_MS) { db.collection("dnis").document(dni).get(Source.SERVER).await() }
        if (s.exists()) s.getString("uid").orEmpty() else null
    }

    /**
     * «Liberar DNI»: borra `dnis/{dni}` en UNA transacción con su entrada `dni_liberado` (el perfil y los datos del vecino no se tocan: él vuelve
     * a escribir su DNI desde la app). `uidReserva` = la cuenta dueña de la reserva (las reglas lo comparan). La entrada NO lleva el DNI.
     */
    suspend fun liberarDni(dni: String, uidReserva: String): ResultadoAccion<Unit> = AuditoriaRepo.accionAuditada { tx ->
        val ref = db.collection("dnis").document(dni)
        if (!tx.get(ref).exists()) return@accionAuditada Pedido.Nada("ya-libre", "Este DNI ya está libre. No se cambió nada.")
        tx.delete(ref)
        val a = AccionAuditoria.DNI_LIBERADO
        Pedido.Escribir(EntradaAuditoria.Datos(a.codigo, Cuenta.rutaDeLiberacion(), uidReserva, EntradaAuditoria.resumenDe(a.codigo)), Unit)
    }
}
