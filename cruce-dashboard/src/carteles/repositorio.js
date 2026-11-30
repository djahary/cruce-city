// Cartel de Inicio (decisión 0034) · acceso a Firestore. Contrato y reglas de forma: ver `cartel.js`.
//   carteles/{id}                    = EXACTAMENTE { titulo, desde, hasta, activo, imagenVersion }
//   carteles/{id}/imagenes/completa  = { version, data }
// Crear, cambiar la imagen y eliminar son UN lote (el principal y su imagen juntos: todo o nada). Las reglas de Seguridad NO piden entrada de auditoría
// para los carteles (son avisos de la directiva, como noticias, obras y banners), así que eliminar es un lote simple que borra el cartel y su imagen.
import { collection, doc, getDoc, onSnapshot, Timestamp, updateDoc, writeBatch } from 'firebase/firestore';
import { db } from '../firebase/config';
import { esBase64, TOPE_COMPLETA } from '../imagenes/contrato';
import { versionDe } from '../imagenes/version';

const COLECCION = 'carteles';

/** Mensaje en español sencillo (sin jerga ni el texto técnico de Firebase). */
export const mensajeDeError = (error) => {
  switch (error?.code) {
    case 'permission-denied':
      return 'No tienes permiso para hacer este cambio. Entra con una cuenta de administrador.';
    case 'not-found':
      return 'Este cartel ya no existe: alguien lo eliminó. Cierra esta ventana y revisa la lista.';
    case 'unavailable':
    case 'deadline-exceeded':
      return 'No hay conexión con el servidor. Revisa tu internet e inténtalo otra vez.';
    default:
      return error instanceof ErrorCartel ? error.message : 'No se pudo completar la acción. Inténtalo otra vez.';
  }
};

export class ErrorCartel extends Error {}
const conMensaje = (error) => Object.assign(new Error(mensajeDeError(error)), { causa: error });

// Solo se leen los campos del contrato (más el id); cualquier otro campo se ignora.
const leer = (d) => {
  const x = d.data();
  return { id: d.id, titulo: typeof x.titulo === 'string' ? x.titulo : '', desde: x.desde, hasta: x.hasta, activo: x.activo === true, imagenVersion: typeof x.imagenVersion === 'string' ? x.imagenVersion : '' };
};

/** Escucha los carteles en vivo (un cambio hecho desde el móvil aparece sin recargar). Devuelve la función para dejar de escuchar. */
export const escuchar = (alDatos, alError) =>
  onSnapshot(collection(db, COLECCION), (snap) => alDatos(snap.docs.map(leer)), alError);

const campos = (v) => ({ titulo: v.titulo, desde: Timestamp.fromMillis(v.desde), hasta: Timestamp.fromMillis(v.hasta), activo: v.activo });

const imagenDe = async (completa) => {
  if (!esBase64(completa)) throw new ErrorCartel('No se pudo preparar la imagen del cartel. Elige otra.');
  if (completa.length > TOPE_COMPLETA) throw new ErrorCartel(`La imagen pesa demasiado (${completa.length} caracteres; el máximo es ${TOPE_COMPLETA}). Elige otra.`);
  const version = await versionDe([completa]);
  return { version, data: { version, data: completa } };
};

/** Crea un cartel con su imagen en un lote. `valores` = `{ titulo, desde (ms), hasta (ms), activo }` ya validados; `completa` = base64 sin prefijo. Devuelve el id. */
export const crear = async (valores, completa) => {
  try {
    const img = await imagenDe(completa);
    const ref = doc(collection(db, COLECCION));
    const lote = writeBatch(db);
    lote.set(ref, { ...campos(valores), imagenVersion: img.version });
    lote.set(doc(ref, 'imagenes', 'completa'), img.data);
    await lote.commit();
    return ref.id;
  } catch (e) {
    throw conMensaje(e);
  }
};

/**
 * Cambia un cartel que ya existe. Sin imagen nueva (`completa` vacío) solo se actualizan los 4 campos (la imagen y su versión no se tocan);
 * con imagen nueva, el principal (con la `imagenVersion` nueva) y la imagen van en un lote.
 */
export const actualizar = async (id, valores, completa = '') => {
  try {
    const ref = doc(db, COLECCION, id);
    if (!completa) { await updateDoc(ref, campos(valores)); return; }
    const img = await imagenDe(completa);
    const lote = writeBatch(db);
    lote.update(ref, { ...campos(valores), imagenVersion: img.version });
    lote.set(doc(ref, 'imagenes', 'completa'), img.data);
    await lote.commit();
  } catch (e) {
    throw conMensaje(e);
  }
};

/** Elimina el cartel Y su imagen en un lote. Devuelve `true` si borró, `false` si ya no existía. */
export const eliminar = async (id) => {
  try {
    const ref = doc(db, COLECCION, id);
    if (!(await getDoc(ref)).exists()) return false;
    const lote = writeBatch(db);
    lote.delete(doc(ref, 'imagenes', 'completa'));
    lote.delete(ref);
    await lote.commit();
    return true;
  } catch (e) {
    throw conMensaje(e);
  }
};
