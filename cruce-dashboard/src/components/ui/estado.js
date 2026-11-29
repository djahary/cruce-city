/** Traduce los estados de texto que guarda la app (en cualquier mayúscula) a un tono de insignia. */
export const tonoDeEstado = (estado = '') => {
  const e = String(estado).trim().toLowerCase();
  if (['aprobado', 'aprobada', 'activo', 'activa', 'finalizado', 'finalizada', 'completado', 'pagado', 'disponible', 'en línea', 'online'].includes(e)) return 'success';
  if (['rechazado', 'rechazada', 'cancelado', 'cancelada', 'suspendido', 'suspendida', 'inactivo', 'vencido', 'urgente'].includes(e)) return 'error';
  if (['pendiente', 'en revisión', 'en proyecto', 'por aprobar'].includes(e)) return 'accent';
  if (['en ejecución', 'en curso', 'en progreso', 'en camino'].includes(e)) return 'info';
  if (['advertencia', 'observado'].includes(e)) return 'warning';
  return 'neutral';
};
