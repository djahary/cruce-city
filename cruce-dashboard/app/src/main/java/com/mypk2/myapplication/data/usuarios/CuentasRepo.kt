package com.mypk2.myapplication.data.usuarios

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.mypk2.myapplication.data.auditoria.AccionAuditoria
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.EntradaAuditoria
import com.mypk2.myapplication.data.auditoria.Pedido
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.membresia.aMs

/**
 * Spec 030 · acciones de cuenta del administrador sobre un vecino, cada una en UNA transacción con su entrada de auditoría
 * (`cuenta_suspendida`, `cuenta_reactivada`, `rol_cambiado`) y, de la spec 028, «Completar baja» (`baja_completada`). Copia fiel de
 * `cruce-dashboard/src/usuarios/repositorio.js`: las mismas transacciones deben pasar o fallar igual que las del panel web.
 *
 * El aviso al vecino (su bandeja `users/{uid}/notificaciones`) va **en la misma transacción**, como en el web: o queda todo o no queda nada.
 * Spec 031 (0029, punto 3): al **dar de baja un rol** la solicitud aprobada pasa a `estado: "Baja"` con `resueltoEn` del servidor, en la misma
 * transacción (así sus documentos vencen a los 30 días).
 */
object CuentasRepo {
    private fun usuarioRef(uid: String) = db.collection("users").document(uid)

    private fun aviso(uid: String, titulo: String, descripcion: String): Pair<DocumentReference, Map<String, Any>> =
        usuarioRef(uid).collection("notificaciones").document() to mapOf(
            "titulo" to titulo, "descripcion" to descripcion, "tipo" to "cuenta", "leida" to false, "timestamp" to System.currentTimeMillis(),
        )

    private fun entrada(accion: AccionAuditoria, uid: String, datos: EntradaAuditoria.DatosResumen = EntradaAuditoria.DatosResumen()) =
        EntradaAuditoria.Datos(accion.codigo, "users/$uid", uid, EntradaAuditoria.resumenDe(accion.codigo, datos))

    /** Suspende la cuenta (con motivo, que ve el vecino), le deja el aviso en su bandeja y anota `cuenta_suspendida` (sin el motivo libre). */
    suspend fun suspender(uid: String, motivo: String): ResultadoAccion<Unit> = AuditoriaRepo.accionAuditada { tx ->
        val m = motivo.trim()
        tx.update(usuarioRef(uid), mapOf("suspendido" to true, "motivoSuspension" to m, "fechaSuspension" to System.currentTimeMillis()))
        val (ref, datos) = aviso(uid, "Cuenta suspendida", "Tu cuenta fue suspendida. Motivo: $m")
        tx.set(ref, datos)
        Pedido.Escribir(entrada(AccionAuditoria.CUENTA_SUSPENDIDA, uid), Unit)
    }

    /** Reactiva la cuenta, le deja el aviso y anota `cuenta_reactivada`. */
    suspend fun reactivar(uid: String): ResultadoAccion<Unit> = AuditoriaRepo.accionAuditada { tx ->
        tx.update(usuarioRef(uid), mapOf("suspendido" to false, "motivoSuspension" to ""))
        val (ref, datos) = aviso(uid, "Cuenta reactivada ✅", "Tu cuenta fue reactivada. Ya puedes usar la app con normalidad.")
        tx.set(ref, datos)
        Pedido.Escribir(entrada(AccionAuditoria.CUENTA_REACTIVADA, uid), Unit)
    }

    /**
     * Da o quita un rol a mano (`esVendedor` o `esChofer`) y anota `rol_cambiado` (resumen «vendedor: quitado», sin nombre). Al **quitar** un
     * rol cuya solicitud sigue `Aprobado`, la deja en `Baja` con `resueltoEn` (spec 031); sin solicitud (rol dado a mano) solo cambia el perfil.
     * `campo` = `esVendedor` | `esChofer`.
     */
    suspend fun cambiarRol(uid: String, campo: String, valor: Boolean): ResultadoAccion<Unit> = AuditoriaRepo.accionAuditada { tx ->
        val solicitud = if (!valor) db.collection(if (campo == "esVendedor") "solicitudes_vendedor" else "solicitudes_chofer").document(uid) else null
        // Todas las lecturas antes de escribir.
        val actual = solicitud?.let { tx.get(it) }
        tx.update(usuarioRef(uid), mapOf(campo to valor))
        if (solicitud != null && actual != null && actual.exists() && actual.getString("estado").orEmpty().lowercase() == "aprobado") {
            tx.update(solicitud, mapOf("estado" to "Baja", "resueltoEn" to FieldValue.serverTimestamp()))
        }
        Pedido.Escribir(entrada(AccionAuditoria.ROL_CAMBIADO, uid, EntradaAuditoria.DatosResumen(rol = campo, valor = valor)), Unit)
    }

    // ---------- Spec 028: cuentas con la baja a medias ----------
    /** Resultado de completar una baja: qué documentos se borraron (para decírselo al administrador). */
    data class BajaCompletada(val constancia: Boolean, val dniLiberado: Boolean)

    /**
     * «Completar baja»: UNA transacción que escribe la constancia `consentimientos/{uid}` (0027, punto 4), borra los datos privados, la
     * reserva del DNI (si existe y es de esa cuenta) y el perfil, y deja UNA entrada `baja_completada`. El perfil va al final. La cuenta
     * de acceso (Google) NO se toca. `enBajaVisto` = la marca que vio el administrador al abrir la lista: si cambió o ya no está, no se
     * borra nada.
     */
    suspend fun completarBaja(uid: String, enBajaVisto: Long): ResultadoAccion<BajaCompletada> = AuditoriaRepo.accionAuditada { tx ->
        val perfilRef = usuarioRef(uid)
        val datosRef = perfilRef.collection("privado").document("datos")
        val perfil = tx.get(perfilRef)
        if (!perfil.exists()) return@accionAuditada Pedido.Nada("ya-completada", "Esta baja ya se completó. Se actualizó la lista.")
        val marca = aMs(perfil.get("enBaja"))
        if (marca <= 0L) return@accionAuditada Pedido.Nada("sin-baja", "Esta cuenta ya no tiene una baja pendiente. Se actualizó la lista.")
        if (marca != enBajaVisto) return@accionAuditada Pedido.Nada("cambio", "La baja cambió mientras la tenías abierta. Se actualizó la lista; no se borró nada.")
        val datos = tx.get(datosRef)
        val dni = if (datos.exists()) datos.getString("dni").orEmpty() else ""
        val dniRef = if (Regex("^[0-9]{8}$").matches(dni)) db.collection("dnis").document(dni) else null
        val reserva = dniRef?.let { tx.get(it) }
        var hayConstancia = false
        if (datos.exists()) {
            // Decisión 0027 (punto 4): la constancia sobrevive a la baja SIN DNI, teléfono, correo ni nombre: solo la versión y la fecha del
            // aviso (copia fiel de `privado/datos`) y la fecha de la baja (hora del servidor).
            val constancia = Baja.constanciaDeBaja(datos.data)?.filterValues { it != null }
            if (!constancia.isNullOrEmpty()) {
                tx.set(db.collection("consentimientos").document(uid), constancia + ("bajaEn" to FieldValue.serverTimestamp()))
                hayConstancia = true
            }
            tx.delete(datosRef)
        }
        var libero = false
        if (dniRef != null && reserva != null && reserva.exists() && reserva.getString("uid") == uid) {
            tx.delete(dniRef); libero = true
        }
        tx.delete(perfilRef)
        Pedido.Escribir(entrada(AccionAuditoria.BAJA_COMPLETADA, uid), BajaCompletada(hayConstancia, libero))
    }
}
