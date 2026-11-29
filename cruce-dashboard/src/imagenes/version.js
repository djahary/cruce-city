// Spec 022 · versión de las imágenes de un documento (decisión 0026, punto 8). Módulo PURO.
// version = los 16 primeros caracteres hex (minúsculas) del SHA-256 de las cadenas base64 UNIDAS CON «|», sobre los bytes UTF-8.
//   · users: `avatar|perfil` (sin perfil, solo `avatar`)      · los demás: `mini|1|2|3`, solo hasta `numImagenes`.
// Vectores de prueba compartidos con Android y el panel móvil: sdd/specs/022-miniaturas-y-salida-de-datos/vectores-version.json
import { PATRON_VERSION } from './contrato.js';

/** La cadena que se hashea: las `cadenas` unidas con «|». */
export const cadenaDeVersion = (cadenas) => cadenas.join('|');

/** Versión (16 hex) de una lista de cadenas base64 en el orden del contrato. Usa Web Crypto (navegador y Node ≥ 20). */
export const versionDe = async (cadenas) => {
  const bytes = new TextEncoder().encode(cadenaDeVersion(cadenas));
  const digest = await globalThis.crypto.subtle.digest('SHA-256', bytes);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('').slice(0, 16);
};

/** Versión de un documento con miniatura y `completas` (0 a max), en el orden `mini|1|…|n`. */
export const versionDeDocumento = (mini, completas = []) => versionDe([mini, ...completas]);

/** Versión del perfil: `avatar|perfil` (o solo `avatar` si no hay foto grande). */
export const versionDePerfil = (avatar, perfil = '') => versionDe(perfil ? [avatar, perfil] : [avatar]);

export const esVersionValida = (v) => typeof v === 'string' && PATRON_VERSION.test(v);
