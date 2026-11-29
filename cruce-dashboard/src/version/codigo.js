// Spec 024 · código de versión AAMMDDNN, tamaño legible y mínima según el tipo. Módulo PURO (sin Firebase ni DOM).
// `formatoTamano` da el MISMO resultado que `VersionLogica.formatoTamano` de Android (app/…/data/actualizacion/VersionLogica.kt).

export const ZONA = 'America/Lima';
export const TOPE_NN = 99;

const diasEnMes = (anio, mes) => new Date(Date.UTC(anio, mes, 0)).getUTCDate();

/** ¿`n` tiene la forma AAMMDDNN (decisión 0015 §7)? 8 cifras: año (20–99), mes 01–12, día válido de ese mes y NN de 01 a 99. */
export const esAAMMDDNN = (n) => {
  if (typeof n !== 'number' || !Number.isInteger(n) || n < 20010101 || n > 99123199) return false;
  const aa = Math.floor(n / 1000000);
  const mm = Math.floor(n / 10000) % 100;
  const dd = Math.floor(n / 100) % 100;
  const nn = n % 100;
  return mm >= 1 && mm <= 12 && dd >= 1 && dd <= diasEnMes(2000 + aa, mm) && nn >= 1;
};

/** Fecha y hora de pared en Lima (UTC−5 todo el año) de un instante. */
export const partesLima = (ahora = Date.now()) => {
  const f = new Intl.DateTimeFormat('en-GB', { timeZone: ZONA, year: 'numeric', month: '2-digit', day: '2-digit' });
  const p = Object.fromEntries(f.formatToParts(new Date(ahora)).map((x) => [x.type, x.value]));
  return { anio: Number(p.year), mes: Number(p.month), dia: Number(p.day) };
};

/** AAMMDD de hoy en hora de Lima, como número (261125 para el 25-11-2026). */
export const aammddHoy = (ahora = Date.now()) => {
  const { anio, mes, dia } = partesLima(ahora);
  return (anio % 100) * 10000 + mes * 100 + dia;
};

/**
 * Propone el código de la próxima versión: AAMMDD de hoy (Lima) + NN. NN = 01 si hoy no hay ninguna; si el último publicado es de hoy,
 * el siguiente. Si el último tiene forma AAMMDDNN pero fecha futura (reloj atrasado), sigue a ese. Tope 99 por día.
 * `ultimo` = el `versionCode` publicado (o `null`/cualquier número que no sea AAMMDDNN, p. ej. un APK de debug con código 1).
 * Devuelve `{ ok: true, codigo }` o `{ ok: false, error }`.
 */
export const proponerCodigo = (ultimo, ahora = Date.now()) => {
  const base = aammddHoy(ahora) * 100;
  let candidato = base + 1;
  if (esAAMMDDNN(ultimo) && ultimo >= candidato) candidato = ultimo + 1;
  if (candidato % 100 === 0 || candidato % 100 > TOPE_NN) {
    return { ok: false, error: `Ya hay ${TOPE_NN} versiones con la fecha ${Math.floor(ultimo / 100)}. Espera a mañana o usa un código mayor a mano.` };
  }
  return { ok: true, codigo: candidato };
};

/** Redondeo a 1 decimal «mitad hacia arriba» sobre la forma decimal corta del número (como `String.format("%.1f")` de Java). */
const unDecimal = (x) => {
  const [entera, frac = ''] = String(x).split('.');
  let decimas = Number(entera) * 10 + Number((frac + '0')[0]);
  if (Number((frac + '00')[1]) >= 5) decimas += 1;
  return `${Math.floor(decimas / 10)},${decimas % 10}`;
};

/** Igual que `VersionLogica.formatoTamano` de Android: coma decimal, «.0» se quita, GB desde 1 GiB, KB sin decimales. */
export const formatoTamano = (bytes) => {
  const b = Math.trunc(Number(bytes));
  const sinCero = (t) => t.replace(/,0$/, '');
  if (b >= 1073741824) return `${sinCero(unDecimal(b / 1073741824))} GB`;
  if (b >= 1048576) return `${sinCero(unDecimal(b / 1048576))} MB`;
  if (b >= 1024) return `${Math.floor(b / 1024)} KB`;
  return `${b} B`;
};

/** Fecha y hora de pared en Lima, para el historial: «25 nov 2026, 14:30». */
export const fechaHoraLima = (ms) => {
  if (!Number.isFinite(ms) || ms <= 0) return '—';
  return new Intl.DateTimeFormat('es-PE', { timeZone: ZONA, day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(ms));
};

/**
 * `minimaVersionCode` según el tipo elegido:
 *  · `'opcional'` conserva la mínima ya publicada (la que sea), pero nunca más que el nuevo código (las reglas lo exigen);
 *  · `'obligatoria'` la sube al nuevo código (todo teléfono con una versión anterior debe actualizar);
 *  · `'ninguna'` la baja a 0 («Quitar la obligación»).
 */
export const minimaParaTipo = (tipo, publicado, nuevoCodigo) => {
  if (tipo === 'obligatoria') return nuevoCodigo;
  if (tipo === 'ninguna') return 0;
  const previa = Number.isInteger(publicado?.minimaVersionCode) ? publicado.minimaVersionCode : 0;
  return Math.max(0, Math.min(previa, nuevoCodigo));
};
