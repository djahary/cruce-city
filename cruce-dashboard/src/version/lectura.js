// Spec 024 · lo que se lee de Firestore, ya interpretado. Módulo PURO (sin Firebase): el repositorio le pasa los datos crudos.
import { CAMPOS, validarVersion } from './validacion.js';
import { aMs } from '../membresia/vigencia.js';

const soloContrato = (d) => Object.fromEntries(CAMPOS.map((c) => [c, d[c]]));

/**
 * `appConfig/version` (datos crudos o `null`) → `{ estado: 'vacio' }` | `{ estado: 'ok', datos }` | `{ estado: 'malformado', errores, datos }`.
 * Un documento mal formado no rompe la pantalla: se avisa y se puede sobrescribir publicando uno nuevo.
 */
export const clasificarVersion = (data) => {
  if (data === null || data === undefined) return { estado: 'vacio' };
  const v = validarVersion(data);
  return v.ok ? { estado: 'ok', datos: soloContrato(data) } : { estado: 'malformado', errores: v.errores, datos: data };
};

/** Entrada de `versiones_publicadas` → objeto plano con la fecha en milisegundos. Tolerante: lo que falte queda en su valor neutro. */
export const entradaDe = (id, data = {}) => ({
  id,
  versionCode: Number.isInteger(data.versionCode) ? data.versionCode : 0,
  versionName: typeof data.versionName === 'string' ? data.versionName : '',
  apkUrl: typeof data.apkUrl === 'string' ? data.apkUrl : '',
  sha256: typeof data.sha256 === 'string' ? data.sha256 : '',
  minimaVersionCode: Number.isInteger(data.minimaVersionCode) ? data.minimaVersionCode : 0,
  notas: typeof data.notas === 'string' ? data.notas : '',
  tamanoBytes: Number.isInteger(data.tamanoBytes) ? data.tamanoBytes : 0,
  accion: typeof data.accion === 'string' ? data.accion : '',
  publicadaEn: aMs(data.publicadaEn),
  adminUid: typeof data.adminUid === 'string' ? data.adminUid : '',
});

/** ¿Lo publicado cambió desde que se abrió el formulario? (compara los 7 campos; `null` = no había nada). */
export const cambioDesde = (antes, ahora) => {
  if (!antes || !ahora) return Boolean(antes) !== Boolean(ahora);
  return CAMPOS.some((c) => antes[c] !== ahora[c]);
};
