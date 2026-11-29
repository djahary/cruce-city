// Spec 025 · acceso a Firestore de la bandeja de reportes. Contrato: sdd/specs/025-reportes-de-problemas/plan-seguridad.md (§1 y §1.5).
// Lo que se lee pasa por los módulos puros de esta carpeta (con pruebas); aquí solo está lo que toca Firebase.
// Solo el administrador lee y cambia `reportes_app`. El listado NUNCA toca `adjuntos` (la captura se lee aparte, al abrir el detalle).
import {
  collection, doc, getCountFromServer, getDoc, getDocs, limit, orderBy, query, serverTimestamp, startAfter, where,
} from 'firebase/firestore';
import { auth, db } from '../firebase/config';
import { ejecutarConAuditoria } from '../auditoria/repositorio';
import { resumenDe } from '../auditoria/entrada';
import { consultaDe } from './filtros';
import { reporteDe } from './lectura';
import { cambioDeEstado, siguientesEstados } from './estados';

export const PAGINA_REPORTES = 20;

/** Error con un código estable y un mensaje listo para mostrar al administrador. */
export class ErrorReporte extends Error {
  constructor(codigo, mensaje) { super(mensaje); this.codigo = codigo; }
}

/** Cualquier error → texto en español, sin códigos técnicos. */
export const mensajeDeError = (e) => {
  if (e instanceof ErrorReporte) return e.message;
  switch (e?.code) {
    case 'permission-denied': return 'Tu cuenta no puede leer o cambiar los reportes, o las reglas del servidor todavía no lo permiten.';
    case 'unavailable':
    case 'deadline-exceeded': return 'No hay conexión con el servidor. Revisa tu internet y vuelve a intentar.';
    case 'failed-precondition': return 'Falta preparar el servidor para este filtro (índice de Firestore). Avisa a quien administra el proyecto.';
    default: return 'No se pudo completar la operación. Vuelve a intentar.';
  }
};

/**
 * Una página de la bandeja (la más reciente primero) con los filtros dados: `{ reportes, siguiente }`
 * (`siguiente` = cursor o `null` si no hay más). Se piden 21 para saber si hay otra página. No toca `adjuntos`.
 */
export const leerReportes = async (filtros, cursor = null) => {
  const consulta = consultaDe(filtros);
  const partes = [collection(db, 'reportes_app'), ...consulta.donde.map(([campo, valor]) => where(campo, '==', valor)), orderBy('creadoEn', 'desc')];
  if (cursor) partes.push(startAfter(cursor));
  partes.push(limit(PAGINA_REPORTES + 1));
  const snap = await getDocs(query(...partes));
  const docs = snap.docs.slice(0, PAGINA_REPORTES);
  return {
    reportes: docs.map((d) => reporteDe(d.id, d.data())),
    siguiente: snap.docs.length > PAGINA_REPORTES ? docs[docs.length - 1] : null,
  };
};

/** Cuántos reportes están en `nuevo` (agregación en el servidor: no baja documentos; 1 lectura por cada 1 000 contados). */
export const contarNuevos = async () => {
  const r = await getCountFromServer(query(collection(db, 'reportes_app'), where('estado', '==', 'nuevo')));
  return r.data().count;
};

/** El reporte tal como está ahora en el servidor (o `null` si no existe). */
export const leerReporte = async (id) => {
  const snap = await getDoc(doc(db, 'reportes_app', id));
  return snap.exists() ? reporteDe(snap.id, snap.data()) : null;
};

/** La captura (`reportes_app/{id}/adjuntos/captura`): el texto base64 o `null` si no existe. 1 lectura (+1 de las reglas). */
export const leerCaptura = async (id) => {
  const snap = await getDoc(doc(db, 'reportes_app', id, 'adjuntos', 'captura'));
  return snap.exists() && typeof snap.data().captura === 'string' ? snap.data().captura : null;
};

/** Teléfono del vecino (`users/{uid}/privado/datos`, solo admin): `{ telefono }` o `null` si no hay datos. Nunca se copia al reporte. */
export const leerContacto = async (uid) => {
  const snap = await getDoc(doc(db, 'users', uid, 'privado', 'datos'));
  if (!snap.exists()) return null;
  const t = snap.data().telefono;
  return { telefono: typeof t === 'string' ? t : '' };
};

/**
 * Cambia el estado en UNA transacción: relee el reporte y rechaza si ya no está en el estado que se vio (otra persona lo cambió o la
 * transición no es válida); escribe exactamente `estado`, `actualizadoEn` (hora del servidor) y `actualizadoPor` (uid del administrador);
 * y, al **resolver**, borra `adjuntos/captura` en la misma transacción (decisión 0018 §3). Todo o nada.
 * `reporte` = el que se vio (`id`, `estado`, `tieneCaptura`). Devuelve el nuevo estado.
 */
export const cambiarEstado = async ({ reporte, nuevoEstado }) => {
  const uid = auth.currentUser?.uid;
  if (!uid) throw new ErrorReporte('sin-sesion', 'No hay una sesión de administrador abierta.');
  if (!siguientesEstados(reporte.estado).includes(nuevoEstado)) throw new ErrorReporte('transicion', 'Ese cambio de estado no es posible.');
  const ref = doc(db, 'reportes_app', reporte.id);
  const refCaptura = doc(db, 'reportes_app', reporte.id, 'adjuntos', 'captura');
  try {
    await ejecutarConAuditoria(async (tx) => { // spec 030: resolver exige su entrada `reporte_resuelto`; el «visto» automático no se audita
      const actual = await tx.get(ref);
      if (!actual.exists()) throw new ErrorReporte('no-existe', 'Este reporte ya no existe. Actualiza la pantalla.');
      if (actual.data().estado !== reporte.estado) {
        throw new ErrorReporte('conflicto', 'Otra persona cambió este reporte mientras lo tenías abierto. Se actualizó la pantalla; no se cambió nada.');
      }
      tx.update(ref, cambioDeEstado(nuevoEstado, uid, serverTimestamp()));
      if (nuevoEstado === 'resuelto' && actual.data().tieneCaptura === true) tx.delete(refCaptura);
      const entrada = nuevoEstado === 'resuelto'
        ? { accion: 'reporte_resuelto', ruta: `reportes_app/${reporte.id}`, uidAfectado: typeof actual.data().uid === 'string' ? actual.data().uid : '', resumen: resumenDe('reporte_resuelto') }
        : null;
      return { valor: true, entrada };
    }, { auditar: nuevoEstado === 'resuelto' });
  } catch (e) {
    throw e instanceof ErrorReporte ? e : new ErrorReporte(e?.code || 'error', `${mensajeDeError(e)} No se cambió nada.`);
  }
  return nuevoEstado;
};
