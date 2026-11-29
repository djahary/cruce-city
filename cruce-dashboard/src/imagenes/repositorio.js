// Spec 022 · acceso a Firestore de las imágenes del panel. El contrato, los topes y la versión están en los módulos puros de esta carpeta.
// Todo se escribe en UN lote (todo o nada): el principal con `imagenesVersion` y `numImagenes` junto con sus subdocumentos `imagenes/*`.
import { deleteField, doc, getDoc, writeBatch } from 'firebase/firestore';
import { db } from '../firebase/config';
import { TIPOS } from './contrato';
import { camposViejos, idsABorrar, planDeEscritura } from './plan';
import { claveDeCache, imagenDe, imagenesDelPrincipal, rutaDeImagen } from './lectura';
import { cacheDeSesion } from './cache';

/** Un error de escritura de imágenes con un mensaje listo para mostrar. */
export class ErrorImagenes extends Error {}

/**
 * Guarda un documento (REEMPLAZANDO su contenido, como hacían las pantallas con `setDoc`) junto con sus imágenes:
 *  · `modo: 'escribir'` con `fotos: { mini, completas }` → principal con la versión nueva + `imagenes/mini` y `imagenes/1…n` (y borra las que sobren);
 *  · `modo: 'conservar'` → el principal sigue con su versión y su `numImagenes`; los subdocumentos no se tocan;
 *  · `modo: 'quitar'` → el principal sin imagen y se borran los subdocumentos que había.
 * `datos` = campos del documento sin los de imagen; `existente` = `{ version, numImagenes }` (o null). Quita también los campos viejos con base64.
 */
export const guardarDocumentoConImagenes = async ({ coleccion, tipo, id, datos, modo, fotos = null, existente = null }) => {
  if (!TIPOS[tipo]) throw new ErrorImagenes('Este tipo de documento no admite imágenes.');
  const ref = doc(db, coleccion, id);
  const lote = writeBatch(db);
  const limpios = { ...datos };
  for (const campo of camposViejos(tipo, limpios)) delete limpios[campo];
  if (modo === 'escribir') {
    const plan = await planDeEscritura(tipo, fotos);
    if (!plan.ok) throw new ErrorImagenes(plan.errores[0]);
    lote.set(ref, { ...limpios, ...plan.principal });
    for (const s of plan.subdocumentos) lote.set(doc(ref, 'imagenes', s.id), s.data);
    const antes = idsABorrar(tipo, existente?.numImagenes ?? 0);
    for (const sobra of antes) if (!plan.subdocumentos.some((s) => s.id === sobra) && existente) lote.delete(doc(ref, 'imagenes', sobra));
  } else if (modo === 'conservar' && existente) {
    lote.set(ref, { ...limpios, imagenesVersion: existente.version, numImagenes: existente.numImagenes });
  } else {
    lote.set(ref, limpios);
    if (existente) for (const sobra of idsABorrar(tipo, existente.numImagenes)) lote.delete(doc(ref, 'imagenes', sobra));
  }
  await lote.commit();
};

/**
 * Cambia la imagen de un documento que YA existe SIN reemplazarlo (como `updateDoc`): `cambios` = campos a actualizar, `actual` = datos que tiene hoy.
 * Escribe el principal (`imagenesVersion`, `numImagenes`) y los subdocumentos en UN lote, y quita el campo viejo con base64 o con la URL anterior.
 */
export const actualizarDocumentoConImagenes = async ({ coleccion, tipo, id, cambios = {}, fotos, actual = {}, existente = null }) => {
  const t = TIPOS[tipo];
  if (!t) throw new ErrorImagenes('Este tipo de documento no admite imágenes.');
  const plan = await planDeEscritura(tipo, fotos);
  if (!plan.ok) throw new ErrorImagenes(plan.errores[0]);
  const ref = doc(db, coleccion, id);
  const lote = writeBatch(db);
  const campos = { ...cambios, ...plan.principal };
  for (const campo of camposViejos(tipo, actual)) campos[campo] = deleteField();
  if (t.campoUrl && t.campoUrl in actual) campos[t.campoUrl] = deleteField(); // la foto subida reemplaza a la URL
  lote.update(ref, campos);
  for (const s of plan.subdocumentos) lote.set(doc(ref, 'imagenes', s.id), s.data);
  if (existente) for (const sobra of idsABorrar(tipo, existente.numImagenes)) if (!plan.subdocumentos.some((s) => s.id === sobra)) lote.delete(doc(ref, 'imagenes', sobra));
  await lote.commit();
};

/** Crea un documento NUEVO con sus imágenes en un lote (`datos` sin campos de imagen). */
export const crearDocumentoConImagenes = ({ coleccion, tipo, id, datos, fotos }) =>
  guardarDocumentoConImagenes({ coleccion, tipo, id, datos, modo: 'escribir', fotos, existente: null });

/** Borra un documento (sin auditoría) y sus imágenes en UN lote. Lee el principal para saber cuántas completas tenía. */
export const borrarDocumentoConImagenes = async ({ coleccion, tipo, id }) => {
  const ref = doc(db, coleccion, id);
  const snap = await getDoc(ref);
  const lote = writeBatch(db);
  const img = snap.exists() ? imagenesDelPrincipal(snap.data()) : null;
  if (img) for (const sub of idsABorrar(tipo, img.numImagenes)) lote.delete(doc(ref, 'imagenes', sub));
  lote.delete(ref);
  await lote.commit();
};

/** Lee una imagen (`mini` o `1…3`) con la caché de SESIÓN (clave ruta#versión: si la versión cambia, vuelve a leer). Devuelve `{ version, data }` o `null`. */
export const leerImagen = async (coleccion, id, imagenId, version) => {
  const ruta = rutaDeImagen(coleccion, id, imagenId);
  const clave = claveDeCache(ruta, version);
  const guardada = cacheDeSesion.get(clave);
  if (guardada) return guardada;
  const snap = await getDoc(doc(db, coleccion, id, 'imagenes', imagenId));
  const imagen = snap.exists() ? imagenDe(snap.data()) : null;
  if (imagen && imagen.version === version) cacheDeSesion.set(clave, imagen);
  return imagen;
};
