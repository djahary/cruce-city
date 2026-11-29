// Spec 024 · acceso a Firestore de la pantalla Versiones. Contrato: sdd/specs/024-actualizacion-propia/spec.md («Contrato de campos» e
// «Historial `versiones_publicadas`»). Solo el administrador escribe; `appConfig/version` la puede leer cualquiera.
// Lo que se lee pasa por `lectura.js` (puro, con pruebas); aquí solo está lo que toca Firebase.
import { collection, doc, getDoc, getDocs, limit, orderBy, query, serverTimestamp, startAfter } from 'firebase/firestore';
import { auth, db } from '../firebase/config';
import { ejecutarConAuditoria } from '../auditoria/repositorio';
import { resumenDe } from '../auditoria/entrada';
import { CAMPOS } from './validacion';
import { cambioDesde, clasificarVersion, entradaDe } from './lectura';

export const PAGINA_HISTORIAL = 20;

/** Error con un código estable y un mensaje listo para mostrar al administrador. */
export class ErrorVersion extends Error {
  constructor(codigo, mensaje) { super(mensaje); this.codigo = codigo; }
}

/** Cualquier error → texto en español, sin códigos técnicos. */
export const mensajeDeError = (e) => {
  if (e instanceof ErrorVersion) return e.message;
  switch (e?.code) {
    case 'permission-denied':
      return 'Tu cuenta no puede publicar versiones, o las reglas del servidor todavía no permiten esta forma de los datos o el historial (versiones_publicadas). No se guardó nada.';
    case 'unavailable':
    case 'deadline-exceeded':
      return 'No hay conexión con el servidor. Revisa tu internet y vuelve a intentar. No se guardó nada.';
    case 'aborted':
    case 'failed-precondition':
      return 'Otra persona cambió esta información mientras publicabas. Actualiza la pantalla, revisa y vuelve a intentar. No se guardó nada.';
    default:
      return 'No se pudo completar la operación. Vuelve a intentar. No se guardó nada.';
  }
};

/** `appConfig/version` interpretada: `{ estado: 'vacio' | 'ok' | 'malformado', … }` (ver `clasificarVersion`). */
export const leerVersion = async () => {
  const snap = await getDoc(doc(db, 'appConfig', 'version'));
  return clasificarVersion(snap.exists() ? snap.data() : null);
};

/** Una página del historial, la más reciente primero: `{ entradas, siguiente }` (`siguiente` = cursor o `null` si no hay más). */
export const leerHistorial = async (cursor = null) => {
  const base = [collection(db, 'versiones_publicadas'), orderBy('publicadaEn', 'desc')];
  const q = cursor ? query(...base, startAfter(cursor), limit(PAGINA_HISTORIAL + 1)) : query(...base, limit(PAGINA_HISTORIAL + 1));
  const snap = await getDocs(q);
  const docs = snap.docs.slice(0, PAGINA_HISTORIAL);
  return {
    entradas: docs.map((d) => entradaDe(d.id, d.data())),
    siguiente: snap.docs.length > PAGINA_HISTORIAL ? docs[docs.length - 1] : null,
  };
};

/**
 * Publica en UNA transacción: relee `appConfig/version`, rechaza si cambió desde que se abrió el formulario (`publicadoAntes`:
 * los 7 campos que había, o `null` si no había nada), escribe el documento (exactamente los 7 campos) y añade la entrada del historial
 * (`accion`, `adminUid`, `publicadaEn` del servidor). Todo o nada: si falla la regla de una, ninguna se guarda.
 */
export const publicarVersion = async ({ datos, accion, publicadoAntes }) => {
  const uid = auth.currentUser?.uid;
  if (!uid) throw new ErrorVersion('sin-sesion', 'No hay una sesión de administrador abierta.');
  const siete = Object.fromEntries(CAMPOS.map((c) => [c, datos[c]]));
  const refVersion = doc(db, 'appConfig', 'version');
  const refEntrada = doc(collection(db, 'versiones_publicadas'));
  try {
    await ejecutarConAuditoria(async (tx) => { // spec 030: la entrada `version_publicada` va en esta misma transacción
      const actual = await tx.get(refVersion);
      if (cambioDesde(publicadoAntes, actual.exists() ? actual.data() : null)) {
        throw new ErrorVersion('conflicto', 'Otra persona cambió esta información mientras la tenías abierta. Actualiza la pantalla, revisa y vuelve a intentar. No se guardó nada.');
      }
      tx.set(refVersion, siete);
      tx.set(refEntrada, { ...siete, accion, publicadaEn: serverTimestamp(), adminUid: uid });
      return { valor: true, entrada: { accion: 'version_publicada', ruta: 'appConfig/version', uidAfectado: '', resumen: resumenDe('version_publicada', { versionCode: siete.versionCode }) } };
    });
  } catch (e) {
    throw e instanceof ErrorVersion ? e : new ErrorVersion(e?.code || 'error', mensajeDeError(e));
  }
};
