// Lectura de datos personales (spec 010). Solo el admin puede leerlos: las reglas lo imponen.
import { camposDeSolicitud } from '../auditoria/resolucion';
import { collectionGroup, doc, getDoc, getDocs, serverTimestamp } from 'firebase/firestore';
import { auth, db } from '../firebase/config';
import { indexarPrivados, leerIdentidad } from './indice';
import { coleccionDeSolicitud, leerDireccion, marcaDeVerificacion } from './direccion';
import { ejecutarConAuditoria } from '../auditoria/repositorio';
import { resumenDe } from '../auditoria/entrada';

/**
 * UNA consulta de grupo `privado` (no un get por vecino): devuelve { [uid]: { dni, telefono } }.
 * Sin `where`, así que no necesita el índice de grupo; el índice de firestore.indexes.json solo hace falta
 * para filtrar por dni o telefono en el servidor (no lo hacemos: se busca en pantalla).
 */
export const leerDatosPrivados = async () => {
  const snap = await getDocs(collectionGroup(db, 'privado'));
  const entradas = [];
  snap.forEach((d) => entradas.push({ uid: d.ref.parent.parent?.id, id: d.id, data: d.data() }));
  return indexarPrivados(entradas);
};

/** solicitudes_chofer/{uid}/documentos/identidad → { dni, fotoDni, fotoLicencia } o null si no existe. */
export const leerIdentidadChofer = async (uid) => {
  const snap = await getDoc(doc(db, 'solicitudes_chofer', uid, 'documentos', 'identidad'));
  return snap.exists() ? leerIdentidad(snap.data()) : null;
};

// ───────────── Spec 027: dirección privada y verificación en persona ─────────────
/** `solicitudes_<tipo>/{uid}/documentos/direccion` → `{ direccion, referencia, verificadaPor, verificadaEn }` o `null` si no existe («Falta la dirección»). */
export const leerDireccionDeSolicitud = async (tipo, solicitudId) => {
  const snap = await getDoc(doc(db, coleccionDeSolicitud(tipo), solicitudId, 'documentos', 'direccion'));
  return snap.exists() ? leerDireccion(snap.data()) : null;
};

/** Mensaje en español de un error de escritura del panel (sin códigos técnicos). */
export const mensajeDeEscritura = (e) => {
  switch (e?.code) {
    case 'permission-denied': return 'Tu cuenta no puede hacer este cambio, o las reglas del servidor todavía no lo permiten. No se cambió nada.';
    case 'unavailable':
    case 'deadline-exceeded': return 'No hay conexión con el servidor. Revisa tu internet y vuelve a intentar. No se cambió nada.';
    case 'not-found': return 'Falta un documento que la operación necesita (¿la solicitud ya no existe?). No se cambió nada.';
    default: return 'No se pudo completar la operación. Vuelve a intentar. No se cambió nada.';
  }
};

/**
 * Aprueba una solicitud en UNA transacción (todo o nada), con la verificación en persona sellada en la MISMA operación (spec 027) y su
 * entrada de auditoría (spec 030, `solicitud_<tipo>_aprobada`):
 *  · `users/{usuarioUid}` ← `camposUsuario` (el rol);
 *  · `solicitudes_<tipo>/{solicitudId}/documentos/direccion` ← EXACTAMENTE `{ verificadaPor: <mi uid>, verificadaEn: serverTimestamp() }`;
 *  · la solicitud: `update` a `estado: 'Aprobado'` (se conserva: la entrada de auditoría y las reglas piden un cambio de estado, no un borrado).
 */
export const aprobarSolicitudVerificada = async ({ tipo, solicitudId, usuarioUid, camposUsuario }) => {
  const uid = auth.currentUser?.uid;
  if (!uid) throw new Error('No hay una sesión de administrador abierta.');
  const raiz = doc(db, coleccionDeSolicitud(tipo), solicitudId);
  await ejecutarConAuditoria(async (tx) => {
    tx.update(doc(db, 'users', usuarioUid), camposUsuario);
    tx.update(doc(raiz, 'documentos', 'direccion'), marcaDeVerificacion(uid, serverTimestamp()));
    tx.update(raiz, { estado: 'Aprobado' });
    const accion = `solicitud_${tipo}_aprobada`;
    return { valor: true, entrada: { accion, ruta: `${coleccionDeSolicitud(tipo)}/${solicitudId}`, uidAfectado: usuarioUid, resumen: resumenDe(accion) } };
  });
};

/** Rechaza una solicitud de chofer en UNA transacción: el perfil, la solicitud «Rechazado» y la entrada `solicitud_chofer_rechazada`. */
export const rechazarSolicitudChofer = async (solicitudId, usuarioUid) => {
  await ejecutarConAuditoria(async (tx) => {
    tx.update(doc(db, 'users', usuarioUid), { esChofer: false, choferStatus: 'Rechazado' });
    tx.update(doc(db, 'solicitudes_chofer', solicitudId), camposDeSolicitud('Rechazado', serverTimestamp())); // spec 031: `resueltoEn` del servidor (30 días para borrar los documentos)
    return { valor: true, entrada: { accion: 'solicitud_chofer_rechazada', ruta: `solicitudes_chofer/${solicitudId}`, uidAfectado: usuarioUid, resumen: resumenDe('solicitud_chofer_rechazada') } };
  });
};

/**
 * Rechaza una solicitud de vendedor: borra la solicitud y su dirección privada (no queda un dato personal huérfano) en UNA transacción.
 * Se anota como `solicitud_vendedor_rechazada` (adenda de la 0026, punto 15; `contenido_borrado` también lo aceptan las reglas); `usuarioUid` es el solicitante.
 */
export const rechazarSolicitudVendedor = async (solicitudId, usuarioUid) => {
  const raiz = doc(db, 'solicitudes_vendedor', solicitudId);
  await ejecutarConAuditoria(async (tx) => {
    tx.delete(doc(raiz, 'documentos', 'direccion'));
    tx.delete(raiz);
    return { valor: true, entrada: { accion: 'solicitud_vendedor_rechazada', ruta: `solicitudes_vendedor/${solicitudId}`, uidAfectado: usuarioUid, resumen: resumenDe('solicitud_vendedor_rechazada') } };
  });
};

// ───────────── Spec 026: corregir el teléfono y liberar el DNI ─────────────
/** «Corregir teléfono»: `update` de `users/{uid}/privado/datos` con SOLO `telefono`, en UNA transacción con su entrada `telefono_corregido` (sin el número). */
export const corregirTelefonoDeVecino = async (uid, telefono) => {
  await ejecutarConAuditoria(async (tx) => {
    tx.update(doc(db, 'users', uid, 'privado', 'datos'), { telefono });
    return { valor: true, entrada: { accion: 'telefono_corregido', ruta: `users/${uid}/privado/datos`, uidAfectado: uid, resumen: resumenDe('telefono_corregido') } };
  });
};

/** ¿Está reservado el DNI (`dnis/{dni}`, lo lee solo el admin)? → `{ reservado, uid }`. */
export const leerReservaDeDni = async (dni) => {
  const snap = await getDoc(doc(db, 'dnis', dni));
  return { reservado: snap.exists(), uid: snap.exists() && typeof snap.data().uid === 'string' ? snap.data().uid : '' };
};

/**
 * «Liberar DNI»: borra `dnis/{dni}` en UNA transacción con su entrada `dni_liberado` (el perfil y los datos del vecino no se tocan; él vuelve a poner
 * su DNI desde la app). `uidReserva` = la cuenta dueña de la reserva (las reglas lo comparan). La entrada NO lleva el DNI: solo el uid.
 */
export const liberarDniReservado = async (dni, uidReserva) => {
  await ejecutarConAuditoria(async (tx) => {
    tx.delete(doc(db, 'dnis', dni));
    return { valor: true, entrada: { accion: 'dni_liberado', ruta: 'dnis/(liberado)', uidAfectado: uidReserva, resumen: resumenDe('dni_liberado') } };
  });
};
