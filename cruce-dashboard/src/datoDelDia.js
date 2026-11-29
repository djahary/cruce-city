// Dato del día: fórmula común a la app de vecinos, el panel web y el admin móvil (decisión 0010 §1).
//   índice = (díaDelAño − 1) mod tamañoDeLaLista
//   díaDelAño: 1–366 en la zona horaria America/Lima; lista = appConfig/home.datosEducativos (en su orden guardado).
// No se guarda nada en Firestore: es solo cálculo.

/** Día del año (1–366) de una fecha, según el calendario de Lima. */
export const diaDelAnioLima = (fecha = new Date()) => {
  const [anio, mes, dia] = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Lima', year: 'numeric', month: '2-digit', day: '2-digit',
  }).format(fecha).split('-').map(Number);
  return Math.round((Date.UTC(anio, mes - 1, dia) - Date.UTC(anio, 0, 0)) / 86400000);
};

/** Índice (0-based) del dato que se muestra hoy, o -1 si la lista está vacía. */
export const indiceDatoDeHoy = (tamano, fecha = new Date()) =>
  tamano > 0 ? (diaDelAnioLima(fecha) - 1) % tamano : -1;
