// Spec 028 · cuentas con la baja a medias («atascadas») y «Completar baja» del administrador. Módulo PURO (sin Firebase).
// Contrato (028 plan-seguridad §1 y §4): `users/{uid}.enBaja` = hora del servidor, puesta por el dueño; si la baja no avanza, el administrador
// la completa con UNA transacción que borra `users/{uid}`, `users/{uid}/privado/datos` y `dnis/{dni}` y deja UNA entrada `baja_completada` (spec 030).
import { aMs } from '../membresia/vigencia.js';

/** Una baja con más de 1 hora sin terminar se considera atascada (la app la reanuda sola al abrir; la hora le da margen). */
export const UMBRAL_ATASCADA_MS = 60 * 60 * 1000;

/** `users/{uid}` (datos crudos) → `{ enBaja (ms) }` o `null` si la cuenta no tiene la marca. */
export const bajaDe = (data) => {
  const ms = aMs(data?.enBaja);
  return ms > 0 ? { enBaja: ms } : null;
};

/** `'atascada'` (más de 1 hora desde la marca), `'en-proceso'` (menos) o `'ninguna'`. */
export const estadoDeBaja = (usuario, ahoraMs) => {
  const ms = aMs(usuario?.enBaja);
  if (!(ms > 0)) return 'ninguna';
  return ahoraMs - ms > UMBRAL_ATASCADA_MS ? 'atascada' : 'en-proceso';
};

/** «hace 5 min», «hace 3 h», «hace 2 días». */
export const antiguedadDe = (desdeMs, ahoraMs) => {
  const d = Math.max(0, ahoraMs - desdeMs);
  const min = Math.floor(d / 60000);
  if (min < 1) return 'hace menos de 1 min';
  if (min < 60) return `hace ${min} min`;
  const h = Math.floor(min / 60);
  if (h < 24) return `hace ${h} h`;
  const dias = Math.floor(h / 24);
  return dias === 1 ? 'hace 1 día' : `hace ${dias} días`;
};

/** ¿Se ofrece «Completar baja»? Solo a las atascadas (así no se pisa a un vecino cuya app todavía está borrando sus datos). */
export const puedeCompletarBaja = (usuario, ahoraMs) => estadoDeBaja(usuario, ahoraMs) === 'atascada';

/** Qué documentos borra «Completar baja»: el perfil, los datos privados y la reserva del DNI (solo si hay un DNI de 8 dígitos). */
export const documentosDeLaBaja = (uid, dni) => [
  `users/${uid}/privado/datos`,
  ...(/^[0-9]{8}$/.test(String(dni ?? '')) ? [`dnis/${dni}`] : []),
  `users/${uid}`,
];

/**
 * Constancia del consentimiento que sobrevive a la baja (decisión 0027, punto 4): SOLO `avisoVersion` y `avisoEn`, copia fiel de `privado/datos`
 * (el resto —DNI, teléfono, correo, nombre— nunca se copia). `null` si los datos no traen ninguno de los dos (no hay nada que conservar).
 */
export const constanciaDeBaja = (datos) => {
  const d = datos && typeof datos === 'object' ? datos : {};
  if (d.avisoVersion === undefined && d.avisoEn === undefined) return null;
  return { avisoVersion: d.avisoVersion ?? null, avisoEn: d.avisoEn ?? null };
};
