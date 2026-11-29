// Spec 031 · Limpieza de datos vencidos. Módulo PURO (sin Firebase ni DOM): los tipos, sus plazos, los cortes de fecha, el troceo en lotes y los mensajes.
// Contrato: sdd/specs/031-limpieza-de-datos-vencidos/plan-seguridad.md §1 y §3 (plazos aprobados por el dueño, decisión 0028 y 0029).
// OJO: el corte que calcula el panel es SOLO PARA CONTAR Y MOSTRAR. Al borrar decide el servidor (las reglas comparan con `request.time`).
// Por eso el panel deja un día de margen (`MARGEN_DIAS`): así un reloj adelantado no mete en un lote algo que el servidor aún no considera vencido
// (un solo documento de más haría que las reglas rechacen TODO el lote).

export const DIA = 24 * 60 * 60 * 1000;
export const MARGEN_DIAS = 1;
/** Máximo de documentos por lote del contrato (400 + la entrada de auditoría y su contador caben en las 500 escrituras de una operación). */
export const MAX_POR_LOTE = 400;
/** Techo de lotes seguidos en una sola pulsación del botón (evita un bucle sin fin si algo no se borra). */
export const MAX_LOTES = 100;

/**
 * Los tipos de datos con plazo. `dias` = plazo en días enteros de 24 h (5 años = 1826 días para cubrir el bisiesto), igual que las reglas.
 * `resumen` = nombre corto para la entrada de auditoría («pedidos: 12 borrados»; sin datos personales).
 * `maxPorLote` = elementos por operación. Choferes y vendedores: las reglas leen la solicitud padre de cada documento y una operación admite pocas
 * lecturas (medido en el emulador: 20 solicitudes pasan y 25 las rechaza), así que van de a 15, con margen.
 */
export const TIPOS = [
  { id: 'constancias', titulo: 'Constancias del aviso de privacidad', plazo: '5 años después de la baja de la cuenta', dias: 1826, ruta: 'consentimientos', resumen: 'constancias del aviso', unidad: 'constancias' },
  { id: 'pagos', titulo: 'Pagos de membresía ya resueltos', plazo: '5 años después de aprobarse o rechazarse', dias: 1826, ruta: 'membresia_pagos', resumen: 'pagos de membresía', unidad: 'pagos' },
  { id: 'capturas', titulo: 'Capturas de Yape de los pagos', plazo: '90 días después de aprobar o rechazar el pago (se borra solo la captura)', dias: 90, ruta: 'membresia_pagos', resumen: 'capturas de Yape', unidad: 'capturas', pesada: true },
  { id: 'choferes', titulo: 'Documentos y dirección de choferes', plazo: '30 días después de rechazar la solicitud o dar de baja el rol', dias: 30, ruta: 'solicitudes_chofer', resumen: 'documentos de choferes', unidad: 'solicitudes con documentos', maxPorLote: 15 },
  { id: 'vendedores', titulo: 'Dirección de vendedores dados de baja', plazo: '30 días después de dar de baja el rol', dias: 30, ruta: 'solicitudes_vendedor', resumen: 'direcciones de vendedores', unidad: 'solicitudes con dirección', maxPorLote: 15 },
  { id: 'pedidos', titulo: 'Pedidos de la tienda', plazo: '1 año desde que se hicieron', dias: 365, ruta: 'pedidos', resumen: 'pedidos', unidad: 'pedidos' },
  { id: 'reportes', titulo: 'Reportes de problemas resueltos', plazo: '6 meses después de resolverse', dias: 180, ruta: 'reportes_app', resumen: 'reportes resueltos', unidad: 'reportes' },
  { id: 'auditoria', titulo: 'Historial de acciones de los administradores', plazo: '2 años', dias: 730, ruta: 'auditoria', resumen: 'entradas del historial', unidad: 'entradas' },
];

export const tipoDe = (id) => TIPOS.find((t) => t.id === id) ?? null;

/** Documentos por lote de un tipo: el del tipo, nunca más de 400. */
export const maxPorLoteDe = (tipo) => Math.min(MAX_POR_LOTE, tipo?.maxPorLote ?? MAX_POR_LOTE);

/** Corte (milisegundos): lo anterior a este instante se considera vencido. Incluye el día de margen. */
export const corteMs = (tipo, ahoraMs, margenDias = MARGEN_DIAS) => ahoraMs - (tipo.dias + margenDias) * DIA;

/** Parte una lista en trozos de `n` (el último puede ser más corto). `n` no entero o menor que 1 → trozos de 1. */
export const trocear = (lista, n) => {
  const tam = Number.isInteger(n) && n >= 1 ? n : 1;
  const trozos = [];
  for (let i = 0; i < lista.length; i += tam) trozos.push(lista.slice(i, i + tam));
  return trozos;
};

/** Cuántos lotes hacen falta para `cantidad` documentos con el máximo del tipo. */
export const lotesNecesarios = (tipo, cantidad) => (cantidad > 0 ? Math.ceil(cantidad / maxPorLoteDe(tipo)) : 0);

/** Fecha efectiva de un pago para los plazos: `resueltoEn`, y en los aprobados anteriores `aprobadoEn` (como las reglas). Milisegundos o null. */
export const fechaDePago = (pago) => {
  const a = pago?.resueltoEn ?? pago?.aprobadoEn;
  return typeof a === 'number' ? a : null;
};

/** ¿Este pago tiene una captura de Yape que ya pasó los 90 días? (los datos llevan fechas en milisegundos). */
export const capturaVencida = (pago, ahoraMs) => {
  const f = fechaDePago(pago);
  const resuelto = pago?.estado === 'Aprobado' || pago?.estado === 'Rechazado';
  return resuelto && !!pago?.captura && f !== null && f < corteMs(tipoDe('capturas'), ahoraMs);
};

/** Resumen de auditoría de un lote: «tipo: N borrados». */
export const resumenDeLote = (tipo, borrados) => `${tipo.resumen}: ${borrados} borrados`;

/** Número con separador de miles (es-PE), p. ej. 1 250. */
export const formatoCantidad = (n) => new Intl.NumberFormat('es-PE').format(Number.isFinite(n) ? n : 0);

/** Texto de la confirmación antes de borrar (con la cantidad). */
export const textoDeConfirmacion = (tipo, cantidad) => {
  const lotes = lotesNecesarios(tipo, cantidad);
  const accion = tipo.id === 'capturas' ? 'Se quitarán las capturas de' : 'Se borrarán';
  return `${accion} ${formatoCantidad(cantidad)} ${tipo.unidad} que ya pasaron su plazo (${tipo.plazo.toLowerCase()}). `
    + `Se hace en ${lotes === 1 ? '1 lote' : `${lotes} lotes`} y cada lote queda anotado en el Historial de acciones. No se puede deshacer.`;
};

/** ¿Hay algo vencido? `conteos` = [{ id, cantidad }] (la cantidad puede ser null si no se pudo contar). */
export const hayVencidos = (conteos) => conteos.some((c) => Number.isFinite(c.cantidad) && c.cantidad > 0);

/** Suma de lo vencido (ignora lo que no se pudo contar). */
export const totalVencido = (conteos) => conteos.reduce((s, c) => s + (Number.isFinite(c.cantidad) ? c.cantidad : 0), 0);

/** Mensaje en español de un error al CONTAR (sin códigos técnicos). */
export const mensajeDeConteo = (e) => {
  switch (e?.code) {
    case 'permission-denied': return 'Tu cuenta no puede leer esto, o las reglas del servidor todavía no lo permiten.';
    case 'failed-precondition': return 'Falta preparar el servidor para esta cuenta (un índice de la base de datos). Avisa a quien administra el proyecto.';
    case 'unavailable':
    case 'deadline-exceeded': return 'No hay conexión con el servidor. Revisa tu internet y vuelve a intentar.';
    default: return 'No se pudo contar. Vuelve a intentar.';
  }
};

/**
 * Mensaje en español cuando un lote falla. `hechos` = cuántos se borraron en los lotes anteriores de esta pulsación.
 * Dice claro que el lote que falló NO borró nada (todo o nada) y que no se siguió con los demás.
 */
export const mensajeDeLoteRechazado = (e, hechos = 0) => {
  const antes = hechos > 0 ? ` Antes de este lote ya se habían borrado ${formatoCantidad(hechos)}.` : '';
  switch (e?.code) {
    case 'permission-denied':
      return `Las reglas del servidor rechazaron este lote: algo de lo que iba dentro todavía no está vencido para el servidor, o falta alguna anotación. No se borró nada de este lote y no se siguió con los demás.${antes} Actualiza y vuelve a intentar.`;
    case 'unavailable':
    case 'deadline-exceeded':
      return `Se perdió la conexión con el servidor. Este lote no se borró y no se siguió con los demás.${antes} Revisa tu internet y vuelve a intentar.`;
    default:
      return `No se pudo borrar este lote y no se siguió con los demás.${antes} Vuelve a intentar.`;
  }
};
