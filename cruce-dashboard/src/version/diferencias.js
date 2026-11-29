// Spec 024 · textos de la confirmación (qué cambia, consecuencias de una obligatoria). Módulo PURO.
import { formatoTamano } from './codigo.js';

/** Etiquetas del historial (`accion` en `versiones_publicadas`: códigos de Seguridad, sin mayúsculas ni tildes). */
export const ETIQUETAS_ACCION = {
  publicada: 'Publicada',
  obligatoria: 'Hecha obligatoria',
  obligacion_quitada: 'Obligación quitada',
  corregida: 'Corregida',
};
export const etiquetaDeAccion = (accion) => ETIQUETAS_ACCION[accion] ?? 'Desconocida';

/**
 * Qué `accion` se anota en el historial (códigos de `versiones_publicadas`) según lo publicado y lo nuevo:
 *  · versión de código mayor (o primera) → `publicada`;
 *  · mismo código y la mínima pasa de 0 a algo → `obligatoria`; de algo a 0 → `obligacion_quitada`; cualquier otro cambio → `corregida`.
 */
export const accionDe = (publicado, nuevo) => {
  const previo = Number.isInteger(publicado?.versionCode) ? publicado.versionCode : 0;
  if (!publicado || nuevo.versionCode > previo) return 'publicada';
  const antes = Number.isInteger(publicado.minimaVersionCode) ? publicado.minimaVersionCode : 0;
  if (antes === 0 && nuevo.minimaVersionCode > 0) return 'obligatoria';
  if (antes > 0 && nuevo.minimaVersionCode === 0) return 'obligacion_quitada';
  return 'corregida';
};

/** ¿Esta publicación bloquea a más teléfonos que la actual? (la mínima sube: pide la confirmación fuerte). */
export const subeLaObligacion = (publicado, nuevo) => {
  const antes = Number.isInteger(publicado?.minimaVersionCode) ? publicado.minimaVersionCode : 0;
  return nuevo.minimaVersionCode > antes;
};

/** `'obligatoria'` si algún teléfono con una versión anterior quedaría bloqueado (`minimaVersionCode > 0`), si no `'opcional'`. */
export const tipoDe = (doc) => (Number.isInteger(doc?.minimaVersionCode) && doc.minimaVersionCode > 0 ? 'obligatoria' : 'opcional');

/** «Obligatoria para versiones anteriores a 26112501» / «Opcional». */
export const describirTipo = (doc) => (tipoDe(doc) === 'obligatoria' ? `Obligatoria para versiones anteriores a ${doc.minimaVersionCode}` : 'Opcional');

const corto = (s) => (typeof s === 'string' && s.length > 12 ? `${s.slice(0, 12)}…` : String(s ?? ''));
const resumenNotas = (s) => {
  const t = String(s ?? '').trim();
  return t === '' ? '(sin notas)' : t.length > 60 ? `${t.slice(0, 60)}…` : t;
};

/**
 * Qué cambia respecto de lo publicado, para la tabla de la confirmación.
 * Devuelve `[{ campo, etiqueta, antes, despues, cambia }]` en un orden fijo; `antes` es `'—'` si no hay nada publicado.
 */
export const resumenDeCambios = (publicado, nuevo) => {
  const hay = publicado !== null && typeof publicado === 'object';
  const fila = (campo, etiqueta, a, d) => ({ campo, etiqueta, antes: hay ? a : '—', despues: d, cambia: !hay || a !== d });
  return [
    fila('versionCode', 'Código de versión', String(publicado?.versionCode ?? ''), String(nuevo.versionCode)),
    fila('versionName', 'Nombre', String(publicado?.versionName ?? ''), String(nuevo.versionName)),
    fila('tamanoBytes', 'Peso', Number.isInteger(publicado?.tamanoBytes) ? formatoTamano(publicado.tamanoBytes) : '', formatoTamano(nuevo.tamanoBytes)),
    fila('apkUrl', 'Enlace de descarga', String(publicado?.apkUrl ?? ''), String(nuevo.apkUrl)),
    fila('sha256', 'Huella SHA-256', corto(publicado?.sha256), corto(nuevo.sha256)),
    fila('minimaVersionCode', 'Tipo', hay ? describirTipo(publicado) : '', describirTipo(nuevo)),
    fila('notas', 'Notas', resumenNotas(publicado?.notas), resumenNotas(nuevo.notas)),
  ];
};

/** Aviso fuerte al corregir la versión actual si cambian el enlace o la huella (los teléfonos que ya la bajaron la rechazarán o la repetirán). */
export const avisoDeCorreccion = (publicado, nuevo) => {
  if (!publicado || publicado.versionCode !== nuevo.versionCode) return '';
  if (publicado.apkUrl === nuevo.apkUrl && publicado.sha256 === nuevo.sha256) return '';
  return 'Cambias el enlace o la huella de una versión que ya está publicada: los teléfonos que ya la descargaron la rechazarán o la repetirán.';
};

/**
 * Las consecuencias de hacer obligatoria una versión (plan §2.5, con la respuesta de la decisión 0017 §5 sobre cómo se deshace).
 * `nuevoCodigo` = la versión mínima que quedará publicada.
 */
export const consecuenciasObligatoria = (nuevoCodigo) => [
  `Todos los teléfonos con una versión anterior a ${nuevoCodigo} mostrarán una pantalla que impide usar la app hasta actualizar. No hay botón «Más tarde».`,
  'Seguirán bloqueados aunque no tengan internet: la app recuerda la última respuesta. Solo podrán actualizar o cerrar sesión.',
  'Si el enlace falla o el archivo no coincide con la huella, no podrán actualizar y seguirán bloqueados hasta que publiques una versión que funcione.',
  'No sabemos cuántos vecinos tienen cada versión (la app no envía ese dato): no puedes medir a cuántos afecta.',
  'Para deshacerlo usa «Quitar la obligación». Los teléfonos que ya la recibieron dejan de bloquear cuando abran la app con internet (la app vuelve a consultar en cada apertura mientras tenga una obligatoria guardada); sin internet siguen bloqueados.',
  'Úsala solo si la versión anterior tiene un fallo grave.',
];

/** Frase fija de la confirmación de cualquier publicación. */
export const FRASE_DE_ALCANCE = 'Los teléfonos la verán al abrir la app (hasta 24 horas después).';
