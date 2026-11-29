// Spec 022 · qué se escribe y qué se borra al subir, cambiar, quitar o borrar un documento con imágenes. Módulo PURO.
// El repositorio traduce este plan a UN lote de Firestore (todo o nada): el principal y sus subdocumentos juntos.
import { CAMPOS_PRINCIPAL, TIPOS, TOPE_COMPLETA, TOPE_MINIATURA, esBase64, esUrlRemota, idsDe } from './contrato.js';
import { versionDeDocumento } from './version.js';

const errorDe = (e) => ({ ok: false, errores: [e] });

/**
 * Plan de escritura de imágenes de un documento de `tipo`: `mini` (base64 sin prefijo, ≤ 15 000) y `completas` (0 a max, ≤ 300 000 cada una).
 * Devuelve `{ ok, errores, principal: { imagenesVersion, numImagenes }, subdocumentos: [{ id, data: { version, data } }] }`.
 * Los textos de error son para la persona que administra (español, sin códigos).
 */
export const planDeEscritura = async (tipo, { mini, completas = [] }) => {
  const t = TIPOS[tipo];
  if (!t) return errorDe('Este tipo de documento no admite imágenes.');
  if (!esBase64(mini)) return errorDe('No se pudo preparar la miniatura de la foto.');
  if (mini.length > TOPE_MINIATURA) return errorDe(`La miniatura pesa demasiado (${mini.length} caracteres; el máximo es ${TOPE_MINIATURA}). Prueba con otra foto.`);
  if (completas.length > t.max) return errorDe(`Se pueden subir como máximo ${t.max} foto(s) en ${t.etiqueta}.`);
  for (const c of completas) {
    if (!esBase64(c)) return errorDe('Una de las fotos no se pudo preparar.');
    if (c.length > TOPE_COMPLETA) return errorDe(`Una foto pesa demasiado (${c.length} caracteres; el máximo es ${TOPE_COMPLETA}). Prueba con otra.`);
  }
  const version = await versionDeDocumento(mini, completas);
  return {
    ok: true,
    errores: [],
    principal: { imagenesVersion: version, numImagenes: completas.length },
    subdocumentos: [mini, ...completas].map((data, i) => ({ id: i === 0 ? 'mini' : String(i), data: { version, data } })),
  };
};

/** Ids de subdocumentos que hay que borrar al quitar la imagen (o al borrar el documento) cuando tenía `numImagenes` completas. */
export const idsABorrar = (tipo, numImagenes = 0) => {
  const n = Number.isInteger(numImagenes) && numImagenes > 0 ? numImagenes : 0;
  return idsDe(tipo).filter((id) => id === 'mini' || Number(id) <= n);
};

/**
 * Qué campos del principal hay que quitar (`deleteField`) para dejar el documento sin imagen:
 * los dos campos nuevos más, si había, los viejos con base64 que las reglas prohíben (`imagenes` en productos y un campo de URL con `data:`).
 */
export const camposAQuitar = (tipo, principal = {}) => {
  const lista = [...CAMPOS_PRINCIPAL];
  lista.push(...camposViejos(tipo, principal));
  return lista;
};

/** Campos viejos con la imagen en base64 que hay que quitar al GUARDAR un documento (las reglas los prohíben): `imagenes`, o el campo de URL que no es una URL `https://`. */
export const camposViejos = (tipo, principal = {}) => {
  const t = TIPOS[tipo];
  if (!t) return [];
  const quitar = [];
  if (tipo === 'productos' && 'imagenes' in principal) quitar.push('imagenes');
  const url = t.campoUrl ? principal[t.campoUrl] : undefined;
  if (t.campoUrl && typeof url === 'string' && url !== '' && !esUrlRemota(url)) quitar.push(t.campoUrl);
  return quitar;
};

/**
 * Qué hacer con las imágenes al GUARDAR un documento en el formulario:
 *  · `fotos` (miniatura + completas ya preparadas) → `'escribir'` (y el campo de URL queda vacío);
 *  · sin fotos nuevas, el documento ya tenía imagen y la persona no tocó nada → `'conservar'`;
 *  · si no, `'quitar'` (las imágenes del documento se borran) y se guarda la URL, que debe ser `https://` o estar vacía.
 * `existente` = `{ version, numImagenes }` del documento (o null), `tocado` = la persona cambió la foto o el enlace, `url` = el texto del enlace.
 * Devuelve `{ modo, url, error }` (`error` en español si el enlace no vale).
 */
export const decidirImagenes = ({ existente = null, fotos = null, url = '', tocado = false } = {}) => {
  if (fotos) return { modo: 'escribir', url: '', error: '' };
  const enlace = String(url ?? '').trim();
  if (existente && !tocado) return { modo: 'conservar', url: '', error: '' };
  if (enlace !== '' && !esUrlRemota(enlace)) return { modo: 'quitar', url: '', error: 'El enlace de la foto debe empezar con https:// (los enlaces con http:// o archivos locales no sirven).' };
  return { modo: 'quitar', url: enlace, error: '' };
};
