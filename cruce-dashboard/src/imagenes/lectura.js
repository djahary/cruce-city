// Spec 022 · lectura de las imágenes en el panel. Módulo PURO.
import { capturaComoImagen } from '../reportes/lectura.js';
import { esVersionValida } from './version.js';

/** `…/imagenes/{id}` (datos crudos o `null`) → `{ version, data }` o `null` si no tiene la forma del contrato. */
export const imagenDe = (data) => {
  if (!data || typeof data !== 'object') return null;
  if (typeof data.data !== 'string' || data.data === '' || !esVersionValida(data.version)) return null;
  return { version: data.version, data: data.data };
};

/** Valor para `<img src>` (solo PNG, JPEG o WebP en base64, con o sin prefijo; nunca HTML), o `null` si no es una imagen válida. */
export const srcDeImagen = (imagen) => (imagen ? capturaComoImagen(imagen.data) : null);

/** Clave de la caché de sesión: la ruta del subdocumento más la versión del principal (si la versión cambia, la clave cambia). */
export const claveDeCache = (ruta, version) => `${ruta}#${version}`;

/** Ruta de un subdocumento de imagen: `noticias/n1/imagenes/mini`. */
export const rutaDeImagen = (coleccion, id, imagenId) => `${coleccion}/${id}/imagenes/${imagenId}`;

/** `imagenesVersion` y `numImagenes` de un principal (datos crudos) → `{ version, numImagenes }` o `null` si no tiene imagen. */
export const imagenesDelPrincipal = (principal) => {
  if (!principal || !esVersionValida(principal.imagenesVersion)) return null;
  const n = Number.isInteger(principal.numImagenes) && principal.numImagenes >= 0 ? principal.numImagenes : 0;
  return { version: principal.imagenesVersion, numImagenes: n };
};
