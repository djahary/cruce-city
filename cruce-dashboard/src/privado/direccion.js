// Spec 027 · dirección privada de las solicitudes de chofer y de vendedor, y verificación en persona. Módulo PURO (sin Firebase).
// Contrato (fuente única): sdd/specs/027-direccion-en-solicitudes/spec.md «Contrato de campos»:
//   solicitudes_chofer/{uid}/documentos/direccion y solicitudes_vendedor/{uid}/documentos/direccion
//   → { direccion (10–150), referencia (0–100), verificadaPor (uid del admin), verificadaEn (hora del servidor) }
// Aprobar = lote con la solicitud (estado «Aprobado») y esta marca escritos JUNTOS (guarda de proceso: una verificación de antes no vale).
import { aMs } from '../membresia/vigencia.js';

/** Localidad que se añade a la búsqueda de «Abrir en el mapa» (decisión del dueño). ÚNICO lugar donde está escrita. */
export const SUFIJO_MAPA = 'Pacasmayo, La Libertad, Perú';

export const LIMITES_DIRECCION = { direccion: { min: 10, max: 150 }, referencia: { max: 100 } };

const texto = (v) => (typeof v === 'string' ? v : '');

/** `documentos/direccion` (datos crudos o `null`) → `{ direccion, referencia, verificadaPor, verificadaEn (ms) }` o `null` si no existe. */
export const leerDireccion = (data) => {
  if (data === null || data === undefined || typeof data !== 'object') return null;
  return {
    direccion: texto(data.direccion),
    referencia: texto(data.referencia),
    verificadaPor: texto(data.verificadaPor),
    verificadaEn: aMs(data.verificadaEn),
  };
};

/** ¿La dirección tiene un texto utilizable (al menos el largo mínimo del contrato)? */
export const direccionUtil = (d) => Boolean(d) && [...d.direccion.trim()].length >= LIMITES_DIRECCION.direccion.min;

/** ¿Ya tiene una marca de verificación (de antes)? */
export const yaVerificada = (d) => Boolean(d) && d.verificadaPor !== '' && d.verificadaEn > 0;

/**
 * Enlace de «Abrir en el mapa»: búsqueda por TEXTO (la dirección más la localidad), sin coordenadas. La referencia no va en la búsqueda
 * (suele ser «frente al parque» y confunde al buscador). Se abre en una pestaña nueva con `rel="noopener noreferrer"`.
 */
export const urlDeMapa = (direccion) => `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(`${String(direccion ?? '').replace(/\s+/g, ' ').trim()}, ${SUFIJO_MAPA}`)}`;

/**
 * Por qué todavía no se puede aprobar (texto para el administrador), o `''` si ya se puede.
 * `fase` = estado de la lectura de la dirección: 'cargando' | 'listo' | 'faltante' | 'error'; `verificada` = la casilla marcada.
 */
export const motivoSinAprobar = ({ fase, direccion = null, verificada = false }) => {
  if (fase === 'cargando') return 'Cargando la dirección…';
  if (fase === 'error') return 'No se pudo leer la dirección. Cierra y vuelve a abrir la solicitud.';
  if (fase === 'faltante') return 'Falta la dirección: no se puede aprobar hasta que el vecino la complete (sí puedes rechazarla).';
  if (fase === 'listo' && !direccionUtil(direccion)) return 'La dirección no tiene un texto válido: no se puede aprobar.';
  if (fase === 'listo' && !verificada) return 'Marca «Dirección verificada en persona» para poder aprobar.';
  return fase === 'listo' ? '' : 'No se puede aprobar todavía.';
};

/** Los campos del `update` que sella la verificación: exactamente `verificadaPor` y `verificadaEn` (las reglas rechazan cualquier otro). */
export const marcaDeVerificacion = (uid, marcaDeTiempo) => ({ verificadaPor: uid, verificadaEn: marcaDeTiempo });

/** Ruta de la solicitud y de su dirección según el tipo (`'chofer'` | `'vendedor'`). El id de la solicitud es el uid del solicitante. */
export const coleccionDeSolicitud = (tipo) => (tipo === 'vendedor' ? 'solicitudes_vendedor' : 'solicitudes_chofer');
