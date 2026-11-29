// Spec 025 · estados de un reporte: nuevo → visto → resuelto, solo hacia adelante (plan-seguridad.md §1.1). Módulo PURO.
// Una prueba compara `siguientesEstados` con los casos de estado del admin de `functions/test/reportes.cases.js`.

export const ESTADOS = ['nuevo', 'visto', 'resuelto'];

const ETIQUETAS = { nuevo: 'Nuevo', visto: 'Visto', resuelto: 'Resuelto' };
const TONOS = { nuevo: 'accent', visto: 'info', resuelto: 'success' };

export const etiquetaDeEstado = (estado) => ETIQUETAS[estado] ?? 'Desconocido';
export const tonoDeEstado = (estado) => TONOS[estado] ?? 'neutral';

/** Estados a los que se puede pasar desde `estado` (sin volver atrás ni repetir; el salto nuevo → resuelto vale). */
export const siguientesEstados = (estado) => {
  const i = ESTADOS.indexOf(estado);
  return i < 0 ? [] : ESTADOS.slice(i + 1);
};

/**
 * Los campos del `update` del administrador: exactamente `estado`, `actualizadoEn` y `actualizadoPor` (las reglas rechazan cualquier otro).
 * `marcaDeTiempo` es el `serverTimestamp()` que pone el repositorio (aquí se recibe para que este módulo siga siendo puro).
 */
export const cambioDeEstado = (nuevoEstado, uid, marcaDeTiempo) => ({ estado: nuevoEstado, actualizadoEn: marcaDeTiempo, actualizadoPor: uid });
