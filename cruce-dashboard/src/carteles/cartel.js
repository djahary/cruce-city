// Cartel de Inicio (decisión 0034). Módulo PURO: sin React ni Firebase, para probarlo con `npm test`.
// Contrato de datos (Seguridad lo fija en las reglas; esta es la forma que escribe el panel):
//   carteles/{id}                    = EXACTAMENTE { titulo, desde, hasta, activo, imagenVersion }   (desde/hasta = marcas de tiempo)
//   carteles/{id}/imagenes/completa  = { version, data }  (base64 SIN prefijo, ≤ 300 000; sin miniatura)
// `imagenVersion` es la misma `version` del subdocumento (16 hex del SHA-256 de la imagen): sirve de clave de la caché de la 022.
// Los días se cuentan en hora de Lima (UTC−5, sin horario de verano): `desde` = 00:00 del primer día y `hasta` = 23:59:59.999 del último.

export const MAX_ACTIVOS = 3;
export const TITULO_MIN = 2;
export const TITULO_MAX = 80;
export const ZONA = 'America/Lima';
const DESFASE = '-05:00';
const DIA_MS = 24 * 60 * 60 * 1000;

export const ESTADOS = {
  hoy: 'Se muestra hoy',
  programado: 'Programado',
  terminado: 'Terminado',
  apagado: 'Apagado',
};

/** `AAAA-MM-DD` del día de Lima en que cae `ms` (o ahora). */
export const diaDeLima = (ms = Date.now()) => {
  const p = new Intl.DateTimeFormat('en-CA', { timeZone: ZONA, year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(ms));
  return p; // en-CA da AAAA-MM-DD
};

const esDia = (d) => typeof d === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(d) && !Number.isNaN(Date.parse(`${d}T00:00:00${DESFASE}`)) && new Date(`${d}T12:00:00Z`).toISOString().startsWith(d);

/** Milisegundos del comienzo (00:00 de Lima) de un día `AAAA-MM-DD`; `NaN` si el día no existe. */
export const inicioDelDia = (dia) => (esDia(dia) ? Date.parse(`${dia}T00:00:00${DESFASE}`) : Number.NaN);
/** Milisegundos del final (23:59:59.999 de Lima) de un día `AAAA-MM-DD`; `NaN` si el día no existe. */
export const finDelDia = (dia) => (esDia(dia) ? Date.parse(`${dia}T23:59:59.999${DESFASE}`) : Number.NaN);

/** Suma `n` días a un día `AAAA-MM-DD` (calendario, sin horas). */
export const sumarDias = (dia, n) => {
  const t = new Date(`${dia}T12:00:00Z`).getTime() + n * DIA_MS;
  return new Date(t).toISOString().slice(0, 10);
};

/** Atajos del formulario: «Hoy, 1 día» (días = 1), «3 días», «7 días». Cuentan desde hoy (hora de Lima) e incluyen hoy. */
export const ATAJOS = [
  { dias: 1, etiqueta: 'Hoy, 1 día' },
  { dias: 3, etiqueta: '3 días' },
  { dias: 7, etiqueta: '7 días' },
];
export const atajo = (dias, ahora = Date.now()) => {
  const desde = diaDeLima(ahora);
  return { desde, hasta: sumarDias(desde, dias - 1) };
};

/** Un cartel de Firestore (con `desde`/`hasta` como marcas de tiempo o milisegundos) → milisegundos. */
export const aMs = (v) => (v && typeof v.toMillis === 'function' ? v.toMillis() : typeof v === 'number' ? v : Number.NaN);

/** Estado de un cartel «ahora»: `apagado` (activo = false), `programado` (aún no empieza), `terminado` (ya pasó) o `hoy` (se muestra hoy). */
export const estadoDe = (cartel, ahora = Date.now()) => {
  if (cartel?.activo !== true) return 'apagado';
  const desde = aMs(cartel.desde);
  const hasta = aMs(cartel.hasta);
  if (Number.isNaN(desde) || Number.isNaN(hasta)) return 'apagado';
  if (ahora < desde) return 'programado';
  if (ahora > hasta) return 'terminado';
  return 'hoy';
};
export const etiquetaDeEstado = (estado) => ESTADOS[estado] ?? ESTADOS.apagado;

/** ¿Hay más de `MAX_ACTIVOS` carteles activos al mismo tiempo en algún momento? `intervalos` = `[{ desde, hasta }]` en ms. Devuelve el máximo que coincide. */
export const maximoSimultaneo = (intervalos) => {
  const puntos = [];
  for (const { desde, hasta } of intervalos) { puntos.push([desde, 1]); puntos.push([hasta + 1, -1]); }
  puntos.sort((a, b) => a[0] - b[0] || a[1] - b[1]); // a igual hora, primero se cierran los que terminan
  let ahora = 0;
  let max = 0;
  for (const [, delta] of puntos) { ahora += delta; if (ahora > max) max = ahora; }
  return max;
};

/**
 * Valida el formulario. `datos` = `{ titulo, desde, hasta (AAAA-MM-DD), activo }`.
 * `otros` = los demás carteles (sin el que se edita) con `activo`, `desde` y `hasta` (marcas o ms).
 * Devuelve `{ ok, errores: { campo: mensaje }, valores: { titulo, desde (ms), hasta (ms), activo } }` — mensajes en español sencillo.
 */
export const validarCartel = (datos, otros = []) => {
  const errores = {};
  const titulo = String(datos?.titulo ?? '').trim();
  if (titulo === '') errores.titulo = 'Escribe el título del cartel. Lo leerá el lector de pantalla.';
  else if ([...titulo].length < TITULO_MIN) errores.titulo = `El título debe tener al menos ${TITULO_MIN} letras.`;
  else if ([...titulo].length > TITULO_MAX) errores.titulo = `El título puede tener como máximo ${TITULO_MAX} letras.`;
  const desde = inicioDelDia(datos?.desde);
  const hasta = finDelDia(datos?.hasta);
  if (Number.isNaN(desde)) errores.desde = 'Elige el primer día en que se muestra.';
  if (Number.isNaN(hasta)) errores.hasta = 'Elige el último día en que se muestra.';
  if (!errores.desde && !errores.hasta && hasta <= desde) errores.hasta = 'El último día no puede ser antes del primero.';
  const activo = datos?.activo === true;
  if (activo && !errores.desde && !errores.hasta) {
    const activos = otros.filter((o) => o?.activo === true).map((o) => ({ desde: aMs(o.desde), hasta: aMs(o.hasta) })).filter((o) => !Number.isNaN(o.desde) && !Number.isNaN(o.hasta));
    if (maximoSimultaneo([...activos, { desde, hasta }]) > MAX_ACTIVOS) {
      errores.activo = `Solo puede haber ${MAX_ACTIVOS} carteles activos a la vez. En esas fechas ya hay ${MAX_ACTIVOS}: cambia las fechas o apaga otro cartel.`;
    }
  }
  return { ok: Object.keys(errores).length === 0, errores, valores: { titulo, desde, hasta, activo } };
};

/** `{ desde, hasta }` de Firestore → `AAAA-MM-DD` de Lima para los campos de fecha del formulario. */
export const diasDeCartel = (cartel) => ({
  desde: Number.isNaN(aMs(cartel?.desde)) ? '' : diaDeLima(aMs(cartel.desde)),
  hasta: Number.isNaN(aMs(cartel?.hasta)) ? '' : diaDeLima(aMs(cartel.hasta)),
});

/** Fecha corta en español para la lista: «29 nov 2026». */
export const fechaCorta = (ms) => {
  if (Number.isNaN(ms)) return '';
  return new Intl.DateTimeFormat('es-PE', { timeZone: ZONA, day: 'numeric', month: 'short', year: 'numeric' }).format(new Date(ms)).replace('.', '');
};

/** Orden de la lista: primero los que se muestran hoy, luego programados, terminados y apagados; dentro de cada uno por `desde` (el más reciente primero). */
const PESO = { hoy: 0, programado: 1, terminado: 2, apagado: 3 };
export const ordenarCarteles = (lista, ahora = Date.now()) =>
  [...lista].sort((a, b) => PESO[estadoDe(a, ahora)] - PESO[estadoDe(b, ahora)] || aMs(b.desde) - aMs(a.desde));

/** ¿Cuántos carteles se muestran hoy? (para el aviso de «máximo 3»). */
export const activosHoy = (lista, ahora = Date.now()) => lista.filter((c) => estadoDe(c, ahora) === 'hoy').length;
