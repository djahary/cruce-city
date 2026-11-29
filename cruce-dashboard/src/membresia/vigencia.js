// Spec 023 · fórmulas de la membresía. Módulo PURO (sin Firebase) para poder probarlo con `node --test`.
// Es el único lugar del panel web donde viven las fórmulas del contrato (sdd/specs/023-membresia/spec.md, «Contrato de campos»);
// el admin móvil copia esta lógica. Todo en milisegundos (número); el repositorio convierte desde/hacia `Timestamp`.
//
//   libre            = !habilitada || ahora < cobroDesde                 → nadie suspendido
//   vigente          = libre || venceX > ahora − gracia                  (sin venceX = 0, es decir 1970)
//   vencimiento efectivo = max(cobroDesde, venceX)                      (en el mes gratis: «Gratis hasta…»)
//   pago aprobado    : desde = max(venceX, cobroDesde, ahora); hasta = desde + duracionDias
//   regalo           : venceX = max(venceX, ahora) + diasGratisNuevas    (solo con el cobro activo, una vez por cuenta y rol)
//   ajuste manual    : suma  → max(cobroDesde, venceX, ahora) + días     (decisión 0015 §6, respuesta 4)
//                      resta → max(venceX + días, 0)

export const DIA_MS = 86400000;
/** `9999-12-31`: vencimiento de lo que no está ligado a una tienda (banners generales). */
export const SENTINELA_MS = Date.UTC(9999, 11, 31);
export const ZONA = 'America/Lima';
export const DIAS_VENCE_PRONTO = 7;

/** Timestamp de Firestore, Date, número o nada → milisegundos (0 si no hay). */
export const aMs = (v) => {
  if (v === null || v === undefined) return 0;
  if (typeof v === 'number') return Number.isFinite(v) ? v : 0;
  if (typeof v.toMillis === 'function') return v.toMillis();
  if (v instanceof Date) return v.getTime();
  return 0;
};

const entero = (v, porDefecto) => (Number.isInteger(v) ? v : porDefecto);

/** `appConfig/membresia` (datos crudos de Firestore o null si no existe) → configuración normalizada. */
export const configDe = (datos) => {
  if (!datos) return null;
  return {
    habilitada: datos.habilitada === true,
    cobroDesde: datos.cobroDesde === undefined || datos.cobroDesde === null ? null : aMs(datos.cobroDesde),
    precioTienda: Number.isFinite(datos.precioTienda) ? datos.precioTienda : 0,
    precioTaxi: Number.isFinite(datos.precioTaxi) ? datos.precioTaxi : 0,
    duracionDias: entero(datos.duracionDias, 30),
    graciaDias: entero(datos.graciaDias, 0),
    diasGratisNuevas: entero(datos.diasGratisNuevas, 7),
  };
};

const cobroDesdeOr = (cfg, porDefecto) => (cfg && cfg.cobroDesde !== null && cfg.cobroDesde !== undefined ? cfg.cobroDesde : porDefecto);

/** Sin configuración, con el interruptor apagado o antes de `cobroDesde`: nadie queda suspendido. */
export const libre = (cfg, ahora) =>
  !cfg || cfg.habilitada !== true || ahora < cobroDesdeOr(cfg, SENTINELA_MS);

export const cobroActivo = (cfg, ahora) => !libre(cfg, ahora);

export const graciaMs = (cfg) => (cfg ? cfg.graciaDias * DIA_MS : 0);

/** max(cobroDesde, venceX): lo que se muestra y lo que usan los avisos. */
export const vencimientoEfectivo = (venceX, cfg) => Math.max(cobroDesdeOr(cfg, 0), venceX || 0);

/** ¿Está vigente? Igual que las reglas: libre || venceX > ahora − gracia. */
export const estaVigente = (venceX, cfg, ahora) => libre(cfg, ahora) || (venceX || 0) > ahora - graciaMs(cfg);

/** Vencida de verdad: el cobro corre y su vigencia terminó. Con el cobro apagado nadie está vencido. */
export const estaVencida = (venceX, cfg, ahora) => !estaVigente(venceX, cfg, ahora);

const diaLima = (ms) => new Intl.DateTimeFormat('en-CA', { timeZone: ZONA, year: 'numeric', month: '2-digit', day: '2-digit' }).format(ms);

/** «24 de diciembre de 2026» en hora de Lima. El sentinela se muestra como «sin fecha». */
export const fechaLima = (ms) => {
  if (!ms || ms >= SENTINELA_MS) return 'sin fecha';
  return new Intl.DateTimeFormat('es-PE', { timeZone: ZONA, day: 'numeric', month: 'long', year: 'numeric' }).format(ms);
};

/** «24 nov 2026, 3:05 p. m.» en hora de Lima, para fechas con hora (envío de un pago). */
export const fechaHoraLima = (ms) => {
  if (!ms) return '—';
  return new Intl.DateTimeFormat('es-PE', { timeZone: ZONA, day: 'numeric', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit' }).format(ms);
};

/** 'AAAA-MM-DD' (campo de fecha) → medianoche de Lima en milisegundos (Lima es UTC−5 todo el año). */
export const medianocheLima = (aaaammdd) => {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(aaaammdd || ''));
  if (!m) return null;
  const [y, mes, d] = [Number(m[1]), Number(m[2]), Number(m[3])];
  const ms = Date.UTC(y, mes - 1, d, 5);
  const control = new Date(ms);
  // Rechaza fechas que no existen (31 de febrero).
  if (control.getUTCFullYear() !== y || control.getUTCMonth() !== mes - 1 || control.getUTCDate() !== d) return null;
  return ms;
};

/** Milisegundos → 'AAAA-MM-DD' en hora de Lima (para mostrar en el campo de fecha). */
export const aFechaInputLima = (ms) => (ms && ms < SENTINELA_MS ? diaLima(ms) : '');

export const mismoDiaLima = (a, b) => diaLima(a) === diaLima(b);

/** Días enteros que faltan (redondeado hacia arriba); negativo o 0 si ya pasó. */
export const diasRestantes = (ms, ahora) => Math.ceil((ms - ahora) / DIA_MS);

/**
 * Estado de una cuenta para mostrar. Devuelve { clave, texto, tono, hasta }.
 * Claves: libre · gratis · vigente · vence-hoy · gracia · vencida · sin-membresia.
 */
export const estadoDeCuenta = (venceX, cfg, ahora) => {
  const v = venceX || 0;
  const ef = vencimientoEfectivo(v, cfg);
  const gracia = graciaMs(cfg);
  if (libre(cfg, ahora)) {
    const enMesGratis = !!cfg && cfg.habilitada === true && ahora < cobroDesdeOr(cfg, SENTINELA_MS);
    if (enMesGratis) {
      return v > cobroDesdeOr(cfg, 0)
        ? { clave: 'vigente', texto: `Vigente hasta el ${fechaLima(v)}`, tono: 'success', hasta: v }
        : { clave: 'gratis', texto: `Gratis hasta el ${fechaLima(ef)}`, tono: 'info', hasta: ef };
    }
    return v > ahora
      ? { clave: 'vigente', texto: `Vigente hasta el ${fechaLima(v)}`, tono: 'success', hasta: v }
      : { clave: 'libre', texto: 'Cobro apagado: sin suspensión', tono: 'neutral', hasta: v || null };
  }
  if (v > ahora) {
    return mismoDiaLima(v, ahora)
      ? { clave: 'vence-hoy', texto: 'Vence hoy', tono: 'warning', hasta: v }
      : { clave: 'vigente', texto: `Vigente hasta el ${fechaLima(v)}`, tono: 'success', hasta: v };
  }
  if (v > ahora - gracia) return { clave: 'gracia', texto: `En gracia: venció el ${fechaLima(v)}`, tono: 'warning', hasta: v };
  if (v === 0) return { clave: 'sin-membresia', texto: 'Sin membresía', tono: 'error', hasta: null };
  return { clave: 'vencida', texto: `Vencida el ${fechaLima(v)}`, tono: 'error', hasta: v };
};

/** ¿Su vencimiento efectivo cae dentro de los próximos `dias` días? (incluye a quienes están en el mes gratis) */
export const vencePronto = (venceX, cfg, ahora, dias = DIAS_VENCE_PRONTO) => {
  const ef = vencimientoEfectivo(venceX, cfg);
  return ef > ahora && ef <= ahora + dias * DIA_MS;
};

/** Periodo que cubre un pago aprobado. Renovar antes de vencer suma al final; durante el mes gratis cuenta desde `cobroDesde`. */
export const periodoDePago = ({ venceX, cfg, ahora }) => {
  const desde = Math.max(venceX || 0, cobroDesdeOr(cfg, 0), ahora);
  return { desde, hasta: desde + cfg.duracionDias * DIA_MS };
};

/** Regalo de bienvenida. `aplica` solo si el cobro está activo; si no, no se concede. */
export const regaloDeBienvenida = ({ venceX, cfg, ahora }) => {
  if (!cobroActivo(cfg, ahora) || !(cfg.diasGratisNuevas > 0)) return { aplica: false, dias: 0, venceAnterior: venceX || 0, venceNuevo: venceX || 0 };
  return {
    aplica: true,
    dias: cfg.diasGratisNuevas,
    venceAnterior: venceX || 0,
    venceNuevo: Math.max(venceX || 0, ahora) + cfg.diasGratisNuevas * DIA_MS,
  };
};

/** Ajuste manual de días (decisión 0015 §6): suma desde el vencimiento efectivo y hoy; resta del vencimiento actual, mínimo 0. */
export const ajusteManual = ({ venceX, dias, cfg, ahora }) => {
  const v = venceX || 0;
  const venceNuevo = dias > 0
    ? Math.max(cobroDesdeOr(cfg, 0), v, ahora) + dias * DIA_MS
    : Math.max(v + dias * DIA_MS, 0);
  return { venceAnterior: v, venceNuevo };
};

/** 123 → «R-000123». Pasado el millón crece sin romperse. Vacío si no es un entero ≥ 1. */
export const reciboTexto = (n) => (Number.isInteger(n) && n >= 1 ? `R-${String(n).padStart(6, '0')}` : '');

/**
 * Qué se está buscando: recibo («R-000123», «r-123» o hasta 7 dígitos), operación (8 dígitos, siempre como TEXTO),
 * código («CC-7K3M9») o nombre. Devuelve { tipo, valor }.
 */
export const leerBusqueda = (texto) => {
  const t = String(texto ?? '').trim();
  if (t === '') return { tipo: 'vacio', valor: '' };
  let m = /^r-?(\d{1,9})$/i.exec(t);
  if (m && Number(m[1]) >= 1) return { tipo: 'recibo', valor: Number(m[1]) };
  if (/^\d{8}$/.test(t)) return { tipo: 'operacion', valor: t };
  if (/^\d{1,7}$/.test(t) && Number(t) >= 1) return { tipo: 'recibo', valor: Number(t) };
  m = /^cc-?([A-Z0-9]{5})$/i.exec(t);
  if (m) return { tipo: 'codigo', valor: `CC-${m[1].toUpperCase()}` };
  return { tipo: 'nombre', valor: t };
};

/**
 * ¿Se ofrece «Reaplicar» sobre este pago? Solo si es el último aprobado de la cuenta y rol, el perfil no llegó al fin del periodo
 * y NO hay ajustes manuales posteriores (reaplicar con `max` no debe deshacer un ajuste negativo).
 */
export const debeReaplicar = ({ pago, esUltimoAprobado, venceX, hayAjustesPosteriores }) =>
  !!pago && pago.estado === 'Aprobado' && !!esUltimoAprobado && !hayAjustesPosteriores
  && Number.isFinite(pago.periodoHasta) && (venceX || 0) < pago.periodoHasta;

/** vendedorVenceEl de un banner o anuncio: ligado a una tienda → su vencimiento; no ligado → 9999-12-31. */
export const vencimientoDeBanner = (venceTiendaDestino) =>
  Number.isFinite(venceTiendaDestino) && venceTiendaDestino !== null ? venceTiendaDestino : SENTINELA_MS;

/** Una fila por (cuenta, rol): quien tiene los dos roles aparece dos veces. */
export const cuentasConRol = (usuarios) => {
  const filas = [];
  for (const u of usuarios || []) {
    const base = { uid: u.id, nombre: u.nombre || 'Vecino sin nombre', negocio: u.nombreNegocio || '' };
    if (u.esVendedor === true) filas.push({ ...base, rol: 'tienda', venceX: aMs(u.venceTienda) });
    if (u.esChofer === true) filas.push({ ...base, rol: 'taxi', venceX: aMs(u.venceTaxi) });
  }
  return filas;
};

export const ROLES = { tienda: 'Tienda', taxi: 'Taxi' };

/** Reparte las cuentas en «vencen pronto» (más cercano primero) y «vencidas» (la que venció más reciente primero). */
export const clasificarCuentas = (filas, cfg, ahora) => {
  const conEstado = (filas || []).map((f) => ({ ...f, estado: estadoDeCuenta(f.venceX, cfg, ahora), efectivo: vencimientoEfectivo(f.venceX, cfg) }));
  const pronto = conEstado.filter((f) => vencePronto(f.venceX, cfg, ahora)).sort((a, b) => a.efectivo - b.efectivo);
  const vencidas = conEstado.filter((f) => estaVencida(f.venceX, cfg, ahora)).sort((a, b) => b.venceX - a.venceX);
  return { pronto, vencidas };
};

/** Resumen del interruptor general para el encabezado: { clave, valor, texto }. */
export const resumenCobro = (cfg, ahora) => {
  if (!cfg) return { clave: 'sin-configurar', valor: 'Sin configurar', texto: 'Nadie queda suspendido' };
  if (cfg.habilitada !== true) return { clave: 'apagado', valor: 'Apagado', texto: 'Nadie queda suspendido' };
  const desde = cobroDesdeOr(cfg, SENTINELA_MS);
  if (ahora < desde) return { clave: 'pronto', valor: 'Por empezar', texto: `El cobro empieza el ${fechaLima(desde)}` };
  return { clave: 'activo', valor: 'Activo', texto: `Cobrando desde el ${fechaLima(desde)}` };
};
