// Spec 030 · la entrada de auditoría y su contador. Módulo PURO (sin Firebase).
// Contrato (sdd/specs/030-registro-de-acciones-de-admins/plan-seguridad.md §2 y §4):
//   auditoria/{adminUid}_{n} = EXACTAMENTE { adminUid, accion, ruta, uidAfectado, resumen, en }
//   auditoria_contador/{adminUid} = EXACTAMENTE { n, ultimoEn }  (n sube de uno en uno; el lote deja contador y entrada con la misma hora)
import { CODIGOS_ACCION } from './acciones.js';

export const LIMITES = { ruta: { min: 1, max: 200 }, uidAfectado: { max: 128 }, resumen: { max: 200 } };

/** Id de la entrada: `{adminUid}_{n}`. */
export const idDeEntrada = (adminUid, n) => `${adminUid}_${n}`;

/** El `n` de la próxima entrada de un administrador: el del contador + 1 (1 si todavía no tiene contador). */
export const siguienteN = (contador) => (Number.isInteger(contador?.n) && contador.n >= 0 ? contador.n : 0) + 1;

/** Los campos del contador: SOLO `n` y `ultimoEn`. */
export const contadorDe = (n, marcaDeTiempo) => ({ n, ultimoEn: marcaDeTiempo });

const largo = (s) => [...s].length;

/** Texto libre sin datos personales: sin 9 o más dígitos seguidos (teléfonos, ignorando espacios y guiones) ni arrobas (correos). */
export const sinDatosPersonales = (texto) => !/\d{9,}/.test(String(texto ?? '').replace(/[\s-]/g, '')) && !String(texto ?? '').includes('@');

/** Valida los datos de una entrada (sin la hora ni el administrador). → `{ ok, error }` con el mensaje en español. */
export const validarEntrada = ({ accion, ruta, uidAfectado, resumen }) => {
  if (!CODIGOS_ACCION.includes(accion)) return { ok: false, error: `La acción «${accion}» no está en la lista del registro.` };
  if (typeof ruta !== 'string' || largo(ruta) < LIMITES.ruta.min || largo(ruta) > LIMITES.ruta.max) return { ok: false, error: 'La ruta del documento debe tener de 1 a 200 caracteres.' };
  if (typeof uidAfectado !== 'string' || largo(uidAfectado) > LIMITES.uidAfectado.max) return { ok: false, error: 'El vecino afectado no es válido.' };
  if (typeof resumen !== 'string' || largo(resumen) > LIMITES.resumen.max) return { ok: false, error: 'El resumen debe tener hasta 200 caracteres.' };
  if (!sinDatosPersonales(resumen)) return { ok: false, error: 'El resumen no puede llevar teléfonos ni correos.' };
  return { ok: true };
};

/**
 * La entrada que se escribe en `auditoria/{adminUid}_{n}`: exactamente los 6 campos del contrato.
 * `marcaDeTiempo` es el `serverTimestamp()` (se recibe para que este módulo siga siendo puro). Lanza un error si los datos no valen.
 */
export const entradaDe = (datos, adminUid, marcaDeTiempo) => {
  const v = validarEntrada(datos);
  if (!v.ok) throw new Error(v.error);
  if (typeof adminUid !== 'string' || adminUid === '') throw new Error('Falta el administrador que hace la acción.');
  return { adminUid, accion: datos.accion, ruta: datos.ruta, uidAfectado: datos.uidAfectado, resumen: datos.resumen, en: marcaDeTiempo };
};

/** Recorta un texto a `max` caracteres y le quita lo que parecería un teléfono o un correo (red de seguridad; los resúmenes ya salen limpios). */
export const sanearResumen = (texto, max = LIMITES.resumen.max) => {
  const limpio = String(texto ?? '').replace(/@/g, ' ').replace(/\d[\d\s-]{7,}\d/g, '…').replace(/\s+/g, ' ').trim();
  return [...limpio].slice(0, max).join('');
};

/**
 * Resumen corto de cada acción, SIN datos personales: nunca el teléfono, el DNI, el texto de una dirección, el motivo libre ni nombres.
 * `datos` solo trae lo mínimo (p. ej. `{ dias: 30 }`, `{ rol: 'esVendedor', valor: true }`).
 */
export const resumenDe = (accion, datos = {}) => {
  switch (accion) {
    case 'solicitud_chofer_aprobada': case 'solicitud_vendedor_aprobada': return 'aprobada con la dirección verificada en persona';
    case 'solicitud_chofer_rechazada': case 'solicitud_vendedor_rechazada': return 'rechazada';
    case 'pago_aprobado': return 'aprobado';
    case 'pago_rechazado': return 'rechazado';
    case 'pago_borrado': return 'borrado';
    case 'cuenta_suspendida': return 'suspendida';
    case 'cuenta_reactivada': return 'reactivada';
    case 'rol_cambiado': return `${datos.rol === 'esChofer' ? 'chofer' : 'vendedor'}: ${datos.valor ? 'activado' : 'quitado'}`;
    case 'telefono_corregido': return 'teléfono corregido';
    case 'dni_liberado': return 'DNI liberado';
    case 'baja_revertida': return 'baja revertida';
    case 'baja_completada': return 'baja completada por el administrador';
    case 'membresia_ajustada': return Number.isInteger(datos.dias) ? `${datos.dias > 0 ? '+' : ''}${datos.dias} día(s)` : 'ajustada';
    case 'membresia_config_cambiada': return 'configuración cambiada';
    case 'contenido_borrado': return datos.que ? `borrado: ${sanearResumen(datos.que, 60)}` : 'borrado';
    case 'reporte_resuelto': return 'resuelto';
    case 'version_publicada': return Number.isInteger(datos.versionCode) ? `versión ${datos.versionCode}` : 'versión publicada';
    case 'auditoria_borrada': return 'entradas de más de 2 años';
    case 'consentimiento_borrado': return 'constancia vencida';
    case 'limpieza_vencidos': return Number.isInteger(datos.borrados) && datos.tipo ? `${sanearResumen(datos.tipo, 60)}: ${datos.borrados} borrados` : 'datos vencidos borrados';
    default: return '';
  }
};
