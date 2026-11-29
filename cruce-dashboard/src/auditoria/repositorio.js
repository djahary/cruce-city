// Spec 030 · acceso a Firestore del registro de acciones de los administradores.
// Receta de Seguridad (sdd/specs/030-registro-de-acciones-de-admins/plan-seguridad.md §4): cada acción sensible es UNA transacción que,
// además de la acción, (1) lee `auditoria_contador/{miUid}`, (2) lo sube a `n + 1` con `ultimoEn` = hora del servidor y (3) escribe
// `auditoria/{miUid}_{n}`. Las reglas EXIGEN esa entrada en la misma operación: sin ella la acción se rechaza entera.
import { idsABorrar } from '../imagenes/plan';
import { imagenesDelPrincipal } from '../imagenes/lectura';
import { collection, doc, getDoc, getDocs, limit, orderBy, query, runTransaction, serverTimestamp, startAfter, where } from 'firebase/firestore';
import { auth, db } from '../firebase/config';
import { contadorDe, entradaDe, idDeEntrada, siguienteN, resumenDe } from './entrada';
import { PAGINA_AUDITORIA, entradaDeAuditoria, filtrosDe } from './lectura';

/**
 * Ejecuta `accion(tx)` en una transacción junto con su entrada de auditoría.
 * `accion` hace sus propias lecturas (`tx.get`) y escrituras y DEVUELVE `{ entrada: { accion, ruta, uidAfectado, resumen }, valor }`
 * `{ auditar: false }` evita la lectura del contador cuando la acción no se registra. (La entrada puede depender de lo que leyó; `entrada: null` si no hizo nada). Si algo falla —también la entrada— no se escribe nada. Devuelve `valor`.
 */
export const ejecutarConAuditoria = async (accion, { auditar = true } = {}) => {
  const uid = auth.currentUser?.uid;
  if (!uid) throw new Error('No hay una sesión de administrador abierta.');
  const refContador = doc(db, 'auditoria_contador', uid);
  const intentar = () => runTransaction(db, async (tx) => {
    // todas las lecturas van antes de cualquier escritura; con `auditar: false` (p. ej. el «visto» automático) no se lee el contador
    const contador = auditar ? await tx.get(refContador) : null;
    const n = siguienteN(contador && contador.exists() ? contador.data() : null);
    const { entrada, valor } = await accion(tx);
    if (entrada) { // `entrada: null` = la acción no hizo nada (no hay nada que registrar)
      tx.set(refContador, contadorDe(n, serverTimestamp()));
      tx.set(doc(db, 'auditoria', idDeEntrada(uid, n)), entradaDe(entrada, uid, serverTimestamp()));
    }
    return valor;
  });
  // Con dos acciones del MISMO administrador a la vez (dos pestañas) el contador compite: en el emulador la perdedora se rechaza con «permission-denied»
  // sin escribir nada (verificado en el e2e); un único reintento lee el contador nuevo. Si las reglas la rechazan de verdad, el reintento falla igual.
  try { return await intentar(); } catch (e) { if (e?.code === 'permission-denied' && auditar) return intentar(); throw e; }
};

/**
 * Borra un documento (y sus subdocumentos conocidos) con su entrada `contenido_borrado`. El vecino afectado sale del propio documento
 * (`campoUid`): las reglas comparan `uidAfectado` con ese campo, así que se lee dentro de la transacción.
 * `tipoImagenes` = tipo de la spec 022 (`productos`, `publicaciones`…) para borrar también `imagenes/*`. `subdocumentos` = lista de rutas relativas, p. ej. `[['imagenes', 'mini']]`. Devuelve `true` si borró, `false` si ya no existía.
 */
export const borrarDocumentoAuditado = ({ coleccion, id, campoUid, subdocumentos = [], que = '', tipoImagenes = '' }) => ejecutarConAuditoria(async (tx) => {
  const ref = doc(db, coleccion, id);
  const snap = await tx.get(ref);
  if (!snap.exists()) return { valor: false, entrada: null };
  const uid = campoUid && typeof snap.data()[campoUid] === 'string' ? snap.data()[campoUid] : '';
  for (const sub of subdocumentos) tx.delete(doc(ref, ...sub));
  // Spec 022: si el documento tiene imágenes (`imagenes/mini`, `imagenes/1…n`), se borran en la MISMA transacción.
  const img = tipoImagenes ? imagenesDelPrincipal(snap.data()) : null;
  if (img) for (const sub of idsABorrar(tipoImagenes, img.numImagenes)) tx.delete(doc(ref, 'imagenes', sub));
  tx.delete(ref);
  return { valor: true, entrada: { accion: 'contenido_borrado', ruta: `${coleccion}/${id}`, uidAfectado: uid, resumen: resumenDe('contenido_borrado', { que }) } };
});

// ───────────── Historial de acciones (lectura) ─────────────
/** Mensaje en español de un error de lectura del historial. */
export const mensajeDeLectura = (e) => {
  switch (e?.code) {
    case 'permission-denied': return 'Tu cuenta no puede leer el historial, o las reglas del servidor todavía no lo permiten.';
    case 'unavailable':
    case 'deadline-exceeded': return 'No hay conexión con el servidor. Revisa tu internet y vuelve a intentar.';
    case 'failed-precondition': return 'Falta preparar el servidor para este filtro (índice de Firestore). Avisa a quien administra el proyecto.';
    default: return 'No se pudo leer el historial. Vuelve a intentar.';
  }
};

/** Una página del historial (la más reciente primero): `{ entradas, siguiente }` (`siguiente` = cursor o `null`). Se piden 21 para saber si hay más. */
export const leerAuditoria = async (filtros, cursor = null) => {
  const f = filtrosDe(filtros);
  const partes = [collection(db, 'auditoria'), ...f.donde.map(([campo, valor]) => where(campo, '==', valor)), orderBy('en', 'desc')];
  if (cursor) partes.push(startAfter(cursor));
  partes.push(limit(PAGINA_AUDITORIA + 1));
  const snap = await getDocs(query(...partes));
  const docs = snap.docs.slice(0, PAGINA_AUDITORIA);
  return { entradas: docs.map((d) => entradaDeAuditoria(d.id, d.data())), siguiente: snap.docs.length > PAGINA_AUDITORIA ? docs[docs.length - 1] : null };
};

/** Nombre del administrador desde `users/{uid}` (una lectura por administrador; el que llama lo guarda en memoria) o `''` si no tiene perfil. */
export const leerNombreDeAdmin = async (uid) => {
  const snap = await getDoc(doc(db, 'users', uid));
  return snap.exists() && typeof snap.data().nombre === 'string' ? snap.data().nombre : '';
};
