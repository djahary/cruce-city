// Casos de reglas del VIAJE DIRIGIDO y de la foto del chofer (spec 029, decisiones 0024 y 0025). Los consume functions/test/firestore.rules.test.js.
// Formato: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato: sdd/specs/029-fotos-en-el-mapa/plan-seguridad.md
//   viajes/{uid del pasajero}.choferPreferido = '' (abierto) | uid de un chofer ACTIVO ahora (choferes_activos/{uid}), distinto del pasajero.
//   Solo ese chofer lee y acepta el viaje; solo el pasajero cambia el campo. La consulta de los choferes lleva whereIn("choferPreferido", ["", miUid]).
//   choferes_activos no lleva campos de foto.
// Identidades: alice y carl (pasajeros), drv (chofer ACTIVO: choferes_activos/drv existe), drv2 (chofer que NO está activo), bob (viaje aceptado por drv).
const { firestore } = require('firebase/compat/app');

const DEL = firestore.FieldValue.delete();
const SV = firestore.FieldValue.serverTimestamp();
const G = 'Viaje dirigido';

const VIAJE = (id, o = {}) => ({ idViaje: id, uidPasajero: id, uidChofer: '', estado: 'Solicitado', ...o });
// El viaje de alice dirigido al chofer drv (partida de varios casos)
const A_DRV = { 'viajes/alice': VIAJE('alice', { choferPreferido: 'drv' }) };
const A_ABIERTO = { 'viajes/alice': VIAJE('alice', { choferPreferido: '' }) };
// Chofer vencido: con el cobro encendido y el taxi de drv vencido
const VENCIDO = {
  'appConfig/membresia': { habilitada: true, cobroDesde: new Date(Date.now() - 5 * 86400000), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 },
  'users/drv': { uid: 'drv', nombre: 'Chofer', esChofer: true, venceTaxi: new Date(Date.now() - 86400000) },
  'choferes_activos/drv': { uid: 'drv', venceEl: new Date(Date.now() - 86400000) },
};
const consulta = (uid) => ({ w: [['choferPreferido', 'in', ['', uid]]] });

const casos = [
  // ===== Crear el viaje =====
  [`${G} · crear`, 'Viaje abierto (choferPreferido vacío)', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: '' }), 'ok'],
  [`${G} · crear`, 'Viaje viejo, sin el campo, se trata como abierto', 'carl', 'set', 'viajes/carl', VIAJE('carl'), 'ok'],
  [`${G} · crear`, 'Dirigido a un chofer activo', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: 'drv' }), 'ok'],
  [`${G} · crear`, 'Dirigido a un chofer que NO está activo ahora NO', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: 'drv2' }), 'no'],
  [`${G} · crear`, 'Dirigido a un uid inventado NO', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: 'zzz' }), 'no'],
  [`${G} · crear`, 'Dirigido a un vecino que no es chofer NO', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: 'alice' }), 'no'],
  [`${G} · crear`, 'Un chofer no se dirige el viaje a sí mismo', 'drv', 'set', 'viajes/drv', VIAJE('drv', { choferPreferido: 'drv' }), 'no'],
  [`${G} · crear`, 'choferPreferido que no es texto NO (número)', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: 5 }), 'no'],
  [`${G} · crear`, 'choferPreferido nulo NO', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: null }), 'no'],
  [`${G} · crear`, 'Un viaje dirigido nace SIN chofer asignado (uidChofer vacío)', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: 'drv', uidChofer: 'drv' }), 'no'],
  [`${G} · crear`, 'Un viaje dirigido nace en estado «Solicitado»', 'carl', 'set', 'viajes/carl', VIAJE('carl', { choferPreferido: 'drv', estado: 'Aceptado' }), 'no'],
  [`${G} · crear`, 'Sin sesión de Google (cuenta de correo) NO crea un viaje dirigido', 'pwd', 'set', 'viajes/pwd', VIAJE('pwd', { choferPreferido: 'drv' }), 'no'],

  // ===== Leer =====
  [`${G} · leer`, 'El chofer preferido lee el viaje dirigido a él', 'drv', 'get', 'viajes/alice', null, 'ok', A_DRV],
  [`${G} · leer`, 'Otro chofer NO lee un viaje dirigido a otro', 'drv2', 'get', 'viajes/alice', null, 'no', A_DRV],
  [`${G} · leer`, 'Cualquier chofer lee un viaje abierto', 'drv2', 'get', 'viajes/alice', null, 'ok', A_ABIERTO],
  // Un viaje que NO trae el campo (lo escribió una app vieja) no lo ve ningún chofer: la 029 sale con versión mínima obligatoria
  [`${G} · leer`, 'Un viaje SIN el campo choferPreferido (app vieja) NO lo ve ningún chofer', 'drv2', 'get', 'viajes/alice', null, 'no', { 'viajes/alice': { idViaje: 'alice', uidPasajero: 'alice', uidChofer: '', estado: 'Solicitado' } }],
  [`${G} · leer`, 'El pasajero lee su viaje dirigido', 'alice', 'get', 'viajes/alice', null, 'ok', A_DRV],
  [`${G} · leer`, 'El admin lee un viaje dirigido', 'admin', 'get', 'viajes/alice', null, 'ok', A_DRV],
  [`${G} · leer`, 'Un vecino que no es chofer NO lee un viaje dirigido', 'carl', 'get', 'viajes/alice', null, 'no', A_DRV],
  [`${G} · leer`, 'El chofer ya asignado lee su viaje aunque fuera dirigido a otro', 'drv', 'get', 'viajes/alice', null, 'ok',
    { 'viajes/alice': VIAJE('alice', { choferPreferido: 'drv2', uidChofer: 'drv', estado: 'Aceptado' }) }],
  [`${G} · leer`, 'El preferido con la membresía VENCIDA NO lo lee', 'drv', 'get', 'viajes/alice', null, 'no', { ...A_DRV, ...VENCIDO }],
  // Consultas de la lista de los choferes: las reglas no son filtros, la consulta lleva el whereIn
  [`${G} · consulta`, 'Consulta del chofer con whereIn(["", miUid]) vale', 'drv', 'consulta', 'viajes', consulta('drv'), 'ok', A_DRV],
  [`${G} · consulta`, 'Consulta de otro chofer con whereIn(["", suUid]) vale (no ve el dirigido a drv)', 'drv2', 'consulta', 'viajes', consulta('drv2'), 'ok', A_DRV],
  [`${G} · consulta`, 'Consulta con el uid de OTRO chofer en el whereIn NO', 'drv2', 'consulta', 'viajes', consulta('drv'), 'no', A_DRV],
  [`${G} · consulta`, 'Consulta SIN filtro (como la de hoy) NO: hay un viaje dirigido a otro chofer', 'drv', 'list', 'viajes', null, 'no', { 'viajes/alice': VIAJE('alice', { choferPreferido: 'drv2' }) }],
  [`${G} · consulta`, 'Consulta SIN filtro NO aunque todos los viajes sean legibles para él (las reglas no son filtros)', 'drv', 'list', 'viajes', null, 'no', A_DRV],
  [`${G} · consulta`, 'Consulta solo con choferPreferido == "" vale (solo abiertos)', 'drv2', 'query', 'viajes', ['choferPreferido', ''], 'ok', A_DRV],
  [`${G} · consulta`, 'Consulta del admin sin filtro vale', 'admin', 'list', 'viajes', null, 'ok', A_DRV],
  [`${G} · consulta`, 'Consulta del chofer vencido NO', 'drv', 'consulta', 'viajes', consulta('drv'), 'no', { ...A_DRV, ...VENCIDO }],

  // ===== Lectura POR ID (hallazgo de Android: con el paso A, otro chofer lee por id un viaje dirigido a Diego; el paso B lo niega) =====
  [`${G} · lectura por id`, 'Chema (otro chofer activo) NO lee POR ID el viaje dirigido a Diego', 'drv2', 'get', 'viajes/alice', null, 'no', A_DRV],
  [`${G} · lectura por id`, 'Diego (el chofer elegido) SÍ lo lee por id', 'drv', 'get', 'viajes/alice', null, 'ok', A_DRV],
  [`${G} · lectura por id`, 'La pasajera SÍ lo lee por id', 'alice', 'get', 'viajes/alice', null, 'ok', A_DRV],
  [`${G} · lectura por id`, 'El admin SÍ lo lee por id', 'admin', 'get', 'viajes/alice', null, 'ok', A_DRV],
  [`${G} · lectura por id`, 'Chema SÍ lee por id el mismo viaje cuando es ABIERTO (choferPreferido vacío)', 'drv2', 'get', 'viajes/alice', null, 'ok', A_ABIERTO],
  [`${G} · lectura por id`, 'Chema NO lee por id el viaje dirigido a Diego ni siquiera tras mirar la lista con su whereIn', 'drv2', 'get', 'viajes/alice', null, 'no', A_DRV],
  [`${G} · lectura por id`, 'Un vecino que no es chofer NO lo lee por id', 'carl', 'get', 'viajes/alice', null, 'no', A_DRV],
  [`${G} · lectura por id`, 'Sin sesión NO lo lee por id', 'anon', 'get', 'viajes/alice', null, 'no', A_DRV],

  // ===== Aceptar =====
  [`${G} · aceptar`, 'El preferido acepta el viaje dirigido a él', 'drv', 'set', 'viajes/alice', VIAJE('alice', { choferPreferido: 'drv', uidChofer: 'drv', estado: 'Aceptado' }), 'ok', A_DRV],
  [`${G} · aceptar`, 'El preferido contraoferta', 'drv', 'set', 'viajes/alice', VIAJE('alice', { choferPreferido: 'drv', uidChofer: 'drv', estado: 'ContraofertaChofer', precioPropuestoChofer: 5 }), 'ok', A_DRV],
  [`${G} · aceptar`, 'Otro chofer NO acepta un viaje dirigido a otro (aunque conozca el id)', 'drv2', 'set', 'viajes/alice', VIAJE('alice', { choferPreferido: 'drv', uidChofer: 'drv2', estado: 'Aceptado' }), 'no', A_DRV],
  [`${G} · aceptar`, 'Otro chofer NO acepta tampoco con update', 'drv2', 'update', 'viajes/alice', { uidChofer: 'drv2', estado: 'Aceptado' }, 'no', A_DRV],
  [`${G} · aceptar`, 'Otro chofer NO contraoferta un viaje dirigido a otro', 'drv2', 'update', 'viajes/alice', { uidChofer: 'drv2', estado: 'ContraofertaChofer' }, 'no', A_DRV],
  [`${G} · aceptar`, 'Cualquier chofer acepta un viaje abierto', 'drv2', 'set', 'viajes/alice', VIAJE('alice', { choferPreferido: '', uidChofer: 'drv2', estado: 'Aceptado' }), 'ok', A_ABIERTO],
  [`${G} · aceptar`, 'Un chofer NO se pone a sí mismo como preferido al aceptar', 'drv2', 'set', 'viajes/alice', VIAJE('alice', { choferPreferido: 'drv2', uidChofer: 'drv2', estado: 'Aceptado' }), 'no', A_ABIERTO],
  [`${G} · aceptar`, 'Un chofer NO borra choferPreferido al aceptar un viaje dirigido a otro', 'drv2', 'set', 'viajes/alice', VIAJE('alice', { choferPreferido: '', uidChofer: 'drv2', estado: 'Aceptado' }), 'no', A_DRV],
  [`${G} · aceptar`, 'El preferido con la membresía VENCIDA NO acepta', 'drv', 'update', 'viajes/alice', { uidChofer: 'drv', estado: 'Aceptado' }, 'no', { ...A_DRV, ...VENCIDO }],
  [`${G} · aceptar`, 'El chofer asignado finaliza el viaje (el campo queda como historial)', 'drv', 'update', 'viajes/alice', { estado: 'Finalizado' }, 'ok',
    { 'viajes/alice': VIAJE('alice', { choferPreferido: 'drv', uidChofer: 'drv', estado: 'Aceptado' }) }],

  // ===== Cambiar choferPreferido =====
  [`${G} · cambiar`, 'El pasajero envía el viaje a todos (choferPreferido → "")', 'alice', 'update', 'viajes/alice', { choferPreferido: '' }, 'ok', A_DRV],
  [`${G} · cambiar`, 'Tras enviarlo a todos, cualquier chofer lo ve', 'drv2', 'get', 'viajes/alice', null, 'ok', A_ABIERTO],
  [`${G} · cambiar`, 'El pasajero lo dirige a otro chofer activo', 'alice', 'update', 'viajes/alice', { choferPreferido: 'drv' }, 'ok', A_ABIERTO],
  [`${G} · cambiar`, 'El pasajero NO lo dirige a un chofer inactivo', 'alice', 'update', 'viajes/alice', { choferPreferido: 'drv2' }, 'no', A_ABIERTO],
  [`${G} · cambiar`, 'El pasajero NO lo dirige a un uid inventado', 'alice', 'update', 'viajes/alice', { choferPreferido: 'zzz' }, 'no', A_ABIERTO],
  [`${G} · cambiar`, 'El pasajero reutiliza su viaje terminado para pedir uno nuevo dirigido', 'bob', 'set', 'viajes/bob', VIAJE('bob', { choferPreferido: 'drv', telefonoChofer: '' }), 'ok'],
  [`${G} · cambiar`, 'El chofer preferido NO cambia choferPreferido (a "")', 'drv', 'update', 'viajes/alice', { choferPreferido: '' }, 'no', A_DRV],
  [`${G} · cambiar`, 'El chofer preferido NO lo cambia a otro chofer', 'drv', 'update', 'viajes/alice', { choferPreferido: 'drv2' }, 'no', A_DRV],
  [`${G} · cambiar`, 'El chofer asignado NO cambia choferPreferido', 'drv', 'update', 'viajes/bob', { choferPreferido: 'drv2' }, 'no'],
  [`${G} · cambiar`, 'El chofer NO borra choferPreferido (FieldValue.delete)', 'drv', 'update', 'viajes/alice', { choferPreferido: DEL }, 'no', A_DRV],
  [`${G} · cambiar`, 'Otro vecino NO cambia choferPreferido de un viaje ajeno', 'carl', 'update', 'viajes/alice', { choferPreferido: '' }, 'no', A_DRV],
  [`${G} · cambiar`, 'Una vez aceptado, el pasajero NO dirige el viaje a otro chofer (uidChofer sigue asignado)', 'bob', 'update', 'viajes/bob', { choferPreferido: 'drv' }, 'no'],
  [`${G} · cambiar`, 'El pasajero actualiza OTRO campo del viaje dirigido sin tocar choferPreferido', 'alice', 'update', 'viajes/alice', { estado: 'Cancelado' }, 'ok', A_DRV],
  [`${G} · cambiar`, 'El admin puede cambiar choferPreferido', 'admin', 'update', 'viajes/alice', { choferPreferido: '' }, 'ok', A_DRV],

  // ===== choferes_activos: la foto no viaja ahí =====
  [`${G} · foto`, 'La posición con los 8 campos de hoy vale', 'drv', 'update', 'choferes_activos/drv', { uid: 'drv', nombre: 'Chofer', placa: 'M2-1', latitude: -7.1, longitude: -79.5, online: true, updatedAt: SV }, 'ok'],
  ...['fotoPerfil', 'foto', 'avatar', 'imagen', 'miniatura', 'fotoVersion'].map((k) => (
    [`${G} · foto`, `La posición con el campo «${k}» NO`, 'drv', 'update', 'choferes_activos/drv', { latitude: -7.1, [k]: 'AAAA' }, 'no'])),
  [`${G} · foto`, 'Activarse con un campo de foto NO', 'drv2', 'set', 'choferes_activos/drv2', { uid: 'drv2', venceEl: new Date(0), online: true, fotoPerfil: 'AAAA' }, 'no'],
  [`${G} · foto`, 'Activarse sin foto vale', 'drv2', 'set', 'choferes_activos/drv2', { uid: 'drv2', venceEl: new Date(0), online: true }, 'ok'],
];

module.exports = { casos };
