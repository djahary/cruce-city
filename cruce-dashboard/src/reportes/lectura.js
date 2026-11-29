// Spec 025 · lo que se lee de Firestore, ya interpretado. Módulo PURO (sin Firebase): el repositorio le pasa los datos crudos.
import { aMs } from '../membresia/vigencia.js';

const texto = (v) => (typeof v === 'string' ? v : '');
const entero = (v) => (Number.isInteger(v) ? v : 0);

/** `reportes_app/{id}` → objeto plano con las fechas en milisegundos. Tolerante: lo que falte o tenga otro tipo queda en su valor neutro. */
export const reporteDe = (id, datos) => reporteDeDatos(id, datos ?? {});
const reporteDeDatos = (id, data) => ({
  id,
  uid: texto(data.uid),
  nombre: texto(data.nombre),
  categoria: texto(data.categoria),
  descripcion: texto(data.descripcion),
  appVersionName: texto(data.appVersionName),
  appVersionCode: entero(data.appVersionCode),
  androidSdk: entero(data.androidSdk),
  modelo: texto(data.modelo),
  tieneCaptura: data.tieneCaptura === true,
  estado: texto(data.estado),
  creadoEn: aMs(data.creadoEn),
  actualizadoEn: aMs(data.actualizadoEn),
  actualizadoPor: texto(data.actualizadoPor),
});

/** Primeros `max` caracteres de la descripción en una sola línea, con «…» si se cortó. */
export const resumenDe = (descripcion, max = 80) => {
  const t = texto(descripcion).replace(/\s+/g, ' ').trim();
  return [...t].length <= max ? t : `${[...t].slice(0, max).join('').trimEnd()}…`;
};

const BASE64 = /^[A-Za-z0-9+/_-]+={0,2}$/;

/**
 * `captura` de Firestore (base64 con o sin el prefijo `data:image/…;base64,`) → dirección lista para `<img src>`, o `null` si no es una imagen válida.
 * Solo se aceptan imágenes PNG, JPEG o WebP; sin prefijo se deduce el tipo de los primeros bytes (la app guarda JPEG).
 */
export const capturaComoImagen = (valor) => {
  const v = texto(valor).trim();
  if (!v) return null;
  const m = /^data:image\/(png|jpeg|webp);base64,(.+)$/s.exec(v);
  if (m) return BASE64.test(m[2]) ? v : null;
  if (!BASE64.test(v)) return null;
  const tipo = v.startsWith('/9j/') ? 'jpeg' : v.startsWith('iVBOR') ? 'png' : v.startsWith('UklGR') ? 'webp' : null;
  return tipo ? `data:image/${tipo};base64,${v}` : null;
};

/** Nombre corto para el botón «Abrir»: «Abrir el reporte de Ana». */
export const nombreParaAbrir = (r) => `Abrir el reporte de ${r.nombre || 'un vecino'}`;
