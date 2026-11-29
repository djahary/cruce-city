// Spec 030 · acciones de cuenta del administrador sobre un vecino, cada una en UNA transacción con su entrada de auditoría:
// suspender, reactivar y cambiar un rol a mano (`cuenta_suspendida`, `cuenta_reactivada`, `rol_cambiado`).
import { collection, doc, getDocs, limit, orderBy, query, serverTimestamp } from 'firebase/firestore';
import { db } from '../firebase/config';
import { ejecutarConAuditoria } from '../auditoria/repositorio';
import { resumenDe } from '../auditoria/entrada';
import { COLECCION_DE_SOLICITUD_POR_ROL, planDeBajaDeRol } from '../auditoria/resolucion';
import { bajaDe, constanciaDeBaja } from './baja';

const avisoDeCuenta = (uid, titulo, descripcion) => ({
  ref: doc(collection(db, 'users', uid, 'notificaciones')),
  datos: { titulo, descripcion, tipo: 'cuenta', leida: false, timestamp: Date.now() },
});

/** Suspende la cuenta (con motivo, que ve el vecino), le deja el aviso en su bandeja y anota `cuenta_suspendida` (sin el motivo libre). */
export const suspenderCuenta = async (uid, motivo) => {
  await ejecutarConAuditoria(async (tx) => {
    tx.update(doc(db, 'users', uid), { suspendido: true, motivoSuspension: motivo, fechaSuspension: Date.now() });
    const aviso = avisoDeCuenta(uid, 'Cuenta suspendida', `Tu cuenta fue suspendida. Motivo: ${motivo}`);
    tx.set(aviso.ref, aviso.datos);
    return { valor: true, entrada: { accion: 'cuenta_suspendida', ruta: `users/${uid}`, uidAfectado: uid, resumen: resumenDe('cuenta_suspendida') } };
  });
};

/** Reactiva la cuenta, le deja el aviso y anota `cuenta_reactivada`. */
export const reactivarCuenta = async (uid) => {
  await ejecutarConAuditoria(async (tx) => {
    tx.update(doc(db, 'users', uid), { suspendido: false, motivoSuspension: '' });
    const aviso = avisoDeCuenta(uid, 'Cuenta reactivada ✅', 'Tu cuenta fue reactivada. Ya puedes usar la app con normalidad.');
    tx.set(aviso.ref, aviso.datos);
    return { valor: true, entrada: { accion: 'cuenta_reactivada', ruta: `users/${uid}`, uidAfectado: uid, resumen: resumenDe('cuenta_reactivada') } };
  });
};

/**
 * Da o quita un rol a mano (`esVendedor` o `esChofer`) y anota `rol_cambiado`.
 * Quitarlo es DAR DE BAJA el rol (spec 031): además de `{ [rol]: false }` en el perfil, su solicitud (`solicitudes_chofer/{uid}` o
 * `solicitudes_vendedor/{uid}`, si existe y no estaba ya rechazada o en baja) pasa a `estado: 'Baja'` con `resueltoEn` del servidor, en la MISMA
 * transacción: de esa fecha cuentan los 30 días para borrar sus documentos y su dirección.
 */
export const cambiarRol = async (uid, campo, valor) => {
  await ejecutarConAuditoria(async (tx) => {
    const perfil = doc(db, 'users', uid);
    if (valor === false) {
      const coleccion = COLECCION_DE_SOLICITUD_POR_ROL[campo];
      const solicitudRef = coleccion ? doc(db, coleccion, uid) : null;
      const solicitud = solicitudRef ? await tx.get(solicitudRef) : null; // todas las lecturas antes de escribir
      const plan = planDeBajaDeRol(campo, solicitud && solicitud.exists() ? solicitud.data() : null, serverTimestamp());
      tx.update(perfil, plan.perfil);
      if (plan.solicitud) tx.update(solicitudRef, plan.solicitud);
    } else {
      tx.update(perfil, { [campo]: valor });
    }
    return { valor: true, entrada: { accion: 'rol_cambiado', ruta: `users/${uid}`, uidAfectado: uid, resumen: resumenDe('rol_cambiado', { rol: campo, valor }) } };
  });
};

/** «Desactivar tienda» (Tienda › Tiendas activas): da de baja el rol de vendedor, con su entrada `rol_cambiado` (antes era una escritura suelta sin entrada). */
export const darDeBajaVendedor = (uid) => cambiarRol(uid, 'esVendedor', false);

// ───────────── Spec 028: cuentas con la baja a medias ─────────────

/** Cuentas con la marca `enBaja` (las más recientes primero; hasta 50). Una consulta de un solo campo: no pide índice. */
export const leerCuentasEnBaja = async () => {
  const snap = await getDocs(query(collection(db, 'users'), orderBy('enBaja', 'desc'), limit(50)));
  return snap.docs.map((d) => ({ id: d.id, nombre: typeof d.data().nombre === 'string' ? d.data().nombre : '', ...bajaDe(d.data()) })).filter((u) => u.enBaja);
};

/**
 * «Completar baja»: UNA transacción que escribe la constancia `consentimientos/{uid}` (0027), borra los datos privados, la reserva del DNI (si existe y es de esa cuenta) y el perfil, y deja UNA entrada
 * `baja_completada` (spec 030). El perfil va al final. La cuenta de acceso (Google) NO se toca: solo el vecino o la consola de Firebase la borran.
 */
export const completarBaja = async (uid) => {
  await ejecutarConAuditoria(async (tx) => {
    const datosRef = doc(db, 'users', uid, 'privado', 'datos');
    const datos = await tx.get(datosRef);
    const dni = datos.exists() && typeof datos.data().dni === 'string' ? datos.data().dni : '';
    const dniRef = /^[0-9]{8}$/.test(dni) ? doc(db, 'dnis', dni) : null;
    const reserva = dniRef ? await tx.get(dniRef) : null;
    if (datos.exists()) {
      // Decisión 0027 (punto 4): la constancia del aviso sobrevive a la baja, SIN DNI, teléfono, correo ni nombre: solo la versión y la fecha del aviso
      // (copia fiel de `privado/datos`) y la fecha de la baja (hora del servidor).
      const constancia = constanciaDeBaja(datos.data());
      if (constancia) tx.set(doc(db, 'consentimientos', uid), { ...constancia, bajaEn: serverTimestamp() });
      tx.delete(datosRef);
    }
    if (reserva && reserva.exists() && reserva.data().uid === uid) tx.delete(dniRef);
    tx.delete(doc(db, 'users', uid));
    return { valor: true, entrada: { accion: 'baja_completada', ruta: `users/${uid}`, uidAfectado: uid, resumen: resumenDe('baja_completada') } };
  });
};
