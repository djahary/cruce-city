// Casos de reglas del REGISTRO DE ACCIONES DE LOS ADMINISTRADORES (spec 030, decisión 0025). Los consume functions/test/firestore.rules.test.js.
// Formato: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]. Los grupos empiezan por «Auditoría»: el arnés NO les añade la
// entrada de auditoría automática (la arman a mano); a los casos de admin de las otras specs sí (auditoriaAuto), para que sigan probando lo suyo.
// Contrato: sdd/specs/030-registro-de-acciones-de-admins/plan-seguridad.md
//   auditoria/{adminUid}_{n}   = {adminUid, accion, ruta, uidAfectado, resumen, en}   (la crea el admin; nadie la cambia; se borra a los 2 años)
//   auditoria_contador/{uid}   = {n, ultimoEn}   (n sube de uno en uno; vive en el MISMO lote que la entrada)
const { firestore } = require('firebase/compat/app');

const SV = firestore.FieldValue.serverTimestamp();
const DEL = firestore.FieldValue.delete();
const DIA = 86400000;
const hace = (dias) => new Date(Date.now() - dias * DIA);
const T = (n) => 'x'.repeat(n);
const G = 'Auditoría';

// ---------------------------------------------------------------------------------------------------------------------------------------
// Envoltura automática para los casos de admin anteriores a la 030
// ---------------------------------------------------------------------------------------------------------------------------------------
const PRIV = ['esVendedor', 'esChofer', 'esAdmin', 'suspendido', 'motivoSuspension', 'venceTienda', 'venceTaxi', 'enBaja'];
const aTx = (op, p, data) => (op === 'tx' ? data : [[p, data, { set: undefined, merge: 'merge', update: 'update', delete: 'delete' }[op]]]);
const modoAOp = (modo) => ({ merge: 'merge', update: 'update', delete: 'delete' }[modo] || 'set');

function clasifica(op, p, data, docs) {
  if (!['set', 'merge', 'update', 'delete'].includes(op)) return null;
  const dd = (k, def = '') => (docs[p] && docs[p][k] !== undefined ? docs[p][k] : def);
  const dp = (pp, k, def = '') => (docs[pp] && docs[pp][k] !== undefined ? docs[pp][k] : def);
  let m;
  if ((m = p.match(/^users\/([^/]+)$/))) {
    if (op === 'delete') return { accion: 'baja_completada', afectado: m[1] };
    if (data && typeof data === 'object' && PRIV.some((k) => k in data)) {
      if ('enBaja' in data) return { accion: 'baja_revertida', afectado: m[1] };
      if (data.suspendido === true) return { accion: 'cuenta_suspendida', afectado: m[1] };
      if (data.suspendido === false) return { accion: 'cuenta_reactivada', afectado: m[1] };
      if ('venceTienda' in data || 'venceTaxi' in data) return { accion: 'membresia_ajustada', afectado: m[1] };
      return { accion: 'rol_cambiado', afectado: m[1] };
    }
    return null;
  }
  if ((m = p.match(/^users\/([^/]+)\/privado\/datos$/))) return { accion: op === 'delete' ? 'baja_completada' : 'telefono_corregido', afectado: m[1] };
  if ((m = p.match(/^users\/([^/]+)\/imagenes\//))) return op === 'delete' ? { accion: 'contenido_borrado', afectado: m[1] } : null;
  if ((m = p.match(/^dnis\/(\d+)$/))) return op === 'delete' ? { accion: 'dni_liberado', afectado: dd('uid') } : null;
  if ((m = p.match(/^solicitudes_(chofer|vendedor)\/([^/]+)$/))) {
    if (op === 'delete') return { accion: 'contenido_borrado', afectado: dd('uid', m[2]) };
    if (data && typeof data === 'object' && 'estado' in data) {
      const ap = String(data.estado).toLowerCase().startsWith('aprob');
      return { accion: `solicitud_${m[1]}_${ap ? 'aprobada' : 'rechazada'}`, afectado: dd('uid', m[2]) };
    }
    return null;
  }
  if ((m = p.match(/^solicitudes_(chofer|vendedor)\/([^/]+)\/documentos\//))) {
    return op === 'delete' ? { accion: 'contenido_borrado', afectado: m[1] === 'chofer' ? m[2] : dp(`solicitudes_vendedor/${m[2]}`, 'uid') } : null;
  }
  if ((m = p.match(/^membresia_pagos\/[^/]+$/))) {
    if (op === 'delete') return { accion: 'pago_borrado', afectado: dd('uid') };
    return { accion: data && data.estado === 'Aprobado' ? 'pago_aprobado' : 'pago_rechazado', afectado: dd('uid') };
  }
  if (p === 'appConfig/membresia' || p.startsWith('membresia_cobro/')) return { accion: 'membresia_config_cambiada', afectado: '' };
  if (p === 'appConfig/version') return { accion: 'version_publicada', afectado: '' };
  if (p.match(/^productos\/[^/]+$/)) return op === 'delete' ? { accion: 'contenido_borrado', afectado: dd('uidVendedor') } : null;
  if ((m = p.match(/^productos\/([^/]+)\/imagenes\//))) return op === 'delete' ? { accion: 'contenido_borrado', afectado: dp(`productos/${m[1]}`, 'uidVendedor') } : null;
  if (p.match(/^publicaciones\/[^/]+$/)) return op === 'delete' ? { accion: 'contenido_borrado', afectado: dd('uidAutor') } : null;
  if ((m = p.match(/^publicaciones\/([^/]+)\/imagenes\//))) return op === 'delete' ? { accion: 'contenido_borrado', afectado: dp(`publicaciones/${m[1]}`, 'uidAutor') } : null;
  if (p.match(/^(publicaciones|noticias)\/[^/]+\/comentarios\//)) return op === 'delete' ? { accion: 'contenido_borrado', afectado: dd('uidAutor') } : null;
  if (p.match(/^reportes\/[^/]+$/)) return op === 'delete' ? { accion: 'contenido_borrado', afectado: dd('reportedBy') } : null;
  if (p.match(/^reportes_app\/[^/]+$/)) {
    if (op === 'delete') return { accion: 'contenido_borrado', afectado: dd('uid') };
    return data && data.estado === 'resuelto' ? { accion: 'reporte_resuelto', afectado: dd('uid') } : null;
  }
  if ((m = p.match(/^reportes_app\/([^/]+)\/adjuntos\//))) return op === 'delete' ? { accion: 'reporte_resuelto', afectado: dp(`reportes_app/${m[1]}`, 'uid') } : null;
  if (p.match(/^consentimientos\//)) return op === 'delete' ? { accion: 'consentimiento_borrado', afectado: p.split('/')[1] } : null;
  if (p.match(/^auditoria\/[^/]+$/)) return op === 'delete' ? { accion: 'auditoria_borrada', afectado: '' } : null;
  return null;
}

// Devuelve [operación, datos] — igual que entró, o convertido en una transacción con la entrada de auditoría añadida (solo para admins)
function auditoriaAuto(who, op, p, data, docs, sv) {
  if (process.env.AUDITORIA_AUTO === '0') return [op, data]; // paso A, «sentido viejo»: el admin actúa SIN entrada, como hoy
  if (who !== 'admin' && who !== 'adminGoogle') return [op, data];
  if (!['set', 'merge', 'update', 'delete', 'tx'].includes(op)) return [op, data]; // lecturas: nada que auditar
  const uid = who === 'admin' ? 'admin1' : 'admin2';
  const escrituras = aTx(op, p, data);
  let c = null;
  for (const [ruta, datos, modo] of escrituras) {
    c = clasifica(modoAOp(modo), ruta, datos, docs);
    if (c) { c = { ...c, ruta }; break; }
  }
  if (!c) return [op, data];
  const previo = docs[`auditoria_contador/${uid}`];
  const n = previo ? previo.n + 1 : 1;
  return ['tx', [
    ...escrituras,
    [`auditoria_contador/${uid}`, { n, ultimoEn: sv }, previo ? 'update' : undefined],
    [`auditoria/${uid}_${n}`, { adminUid: uid, accion: c.accion, ruta: c.ruta, uidAfectado: c.afectado, resumen: 'prueba', en: sv }],
  ]];
}

// ---------------------------------------------------------------------------------------------------------------------------------------
// Casos propios de la 030
// ---------------------------------------------------------------------------------------------------------------------------------------
const ENTRADA = (o = {}) => ({ adminUid: 'admin1', accion: 'contenido_borrado', ruta: 'publicaciones/post1', uidAfectado: 'alice', resumen: 'borrada', en: SV, ...o });
const CONTADOR = (n = 1, o = {}) => ({ n, ultimoEn: SV, ...o });
// El par (contador + entrada) de un admin; n = el número de esta entrada
const PAR = (n = 1, e = {}, c = {}, uid = 'admin1') => [
  [`auditoria_contador/${uid}`, CONTADOR(n, c), n > 1 ? 'update' : undefined],
  [`auditoria/${uid}_${n}`, ENTRADA({ adminUid: uid, ...e })],
];
const sinKey = (o, k) => { const c = { ...o }; delete c[k]; return c; };
// Estado previo: el admin ya tenía 1 entrada
const PREVIA = { 'auditoria_contador/admin1': { n: 1, ultimoEn: hace(2) }, 'auditoria/admin1_1': ENTRADA({ en: hace(2) }) };
const solo = (n, e) => [`auditoria/admin1_${n}`, ENTRADA(e)];

const casos = [
  // ===== Crear la entrada =====
  [`${G} · crear`, 'El admin crea su primera entrada (contador n = 1 + entrada admin1_1)', 'admin', 'tx', 'auditoria/admin1_1', PAR(1), 'ok'],
  [`${G} · crear`, 'Un admin que entra con Google también (admin2_1)', 'adminGoogle', 'tx', 'auditoria/admin2_1', PAR(1, {}, {}, 'admin2'), 'ok'],
  [`${G} · crear`, 'La entrada SOLA (sin mover el contador) NO', 'admin', 'set', 'auditoria/admin1_1', ENTRADA(), 'no'],
  [`${G} · crear`, 'El contador SOLO (sin la entrada) NO', 'admin', 'set', 'auditoria_contador/admin1', CONTADOR(1), 'no'],
  [`${G} · crear`, 'El contador empieza en 2 NO (la primera es la 1)', 'admin', 'tx', 'auditoria/admin1_2', [['auditoria_contador/admin1', CONTADOR(2)], solo(2)], 'no'],
  [`${G} · crear`, 'Id de la entrada que no corresponde al contador NO', 'admin', 'tx', 'auditoria/admin1_5', [['auditoria_contador/admin1', CONTADOR(1)], solo(5)], 'no'],
  [`${G} · crear`, 'Entrada a nombre de OTRO admin NO', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria_contador/admin1', CONTADOR(1)], solo(1, { adminUid: 'admin2' })], 'no'],
  [`${G} · crear`, 'El contador de OTRO admin NO se toca', 'admin', 'tx', 'auditoria/admin2_1', PAR(1, {}, {}, 'admin2'), 'no'],
  [`${G} · crear`, 'Acción que no está en la lista NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { accion: 'hice_algo' }), 'no'],
  [`${G} · crear`, 'La hora de la entrada la pone el servidor (la del cliente NO)', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { en: new Date() }), 'no'],
  [`${G} · crear`, 'La hora del contador la pone el servidor (la del cliente NO)', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, {}, { ultimoEn: new Date() }), 'no'],
  [`${G} · crear`, 'Un campo de más en la entrada NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { dni: '12345678' }), 'no'],
  [`${G} · crear`, 'Sin el campo `resumen` NO', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria_contador/admin1', CONTADOR(1)], ['auditoria/admin1_1', sinKey(ENTRADA(), 'resumen')]], 'no'],
  [`${G} · crear`, 'Sin el campo `uidAfectado` NO (va vacío si no hay vecino)', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria_contador/admin1', CONTADOR(1)], ['auditoria/admin1_1', sinKey(ENTRADA(), 'uidAfectado')]], 'no'],
  [`${G} · crear`, 'Un campo de más en el contador NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, {}, { extra: 1 }), 'no'],
  [`${G} · crear`, 'Ruta vacía NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { ruta: '' }), 'no'],
  [`${G} · crear`, 'Ruta de 200 caracteres vale', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { ruta: T(200) }), 'ok'],
  [`${G} · crear`, 'Ruta de 201 caracteres NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { ruta: T(201) }), 'no'],
  [`${G} · crear`, 'uidAfectado vacío vale (acciones sin vecino)', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { uidAfectado: '' }), 'ok'],
  [`${G} · crear`, 'uidAfectado de 128 caracteres vale', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { uidAfectado: T(128) }), 'ok'],
  [`${G} · crear`, 'uidAfectado de 129 caracteres NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { uidAfectado: T(129) }), 'no'],
  [`${G} · crear`, 'uidAfectado que no es texto NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { uidAfectado: 12 }), 'no'],
  [`${G} · crear`, 'Resumen de 200 caracteres vale', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { resumen: T(200) }), 'ok'],
  [`${G} · crear`, 'Resumen de 201 caracteres NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { resumen: T(201) }), 'no'],
  [`${G} · crear`, 'Resumen con un teléfono (9 dígitos) NO: el registro no lleva datos personales', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { resumen: 'llamé al 987654321' }), 'no'],
  [`${G} · crear`, 'Resumen con un correo NO', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { resumen: 'escribió ana@correo.com' }), 'no'],
  [`${G} · crear`, 'Resumen con texto normal vale', 'admin', 'tx', 'auditoria/admin1_1', PAR(1, { resumen: 'rechazada: captura ilegible' }), 'ok'],
  [`${G} · crear`, 'Un vecino NO crea entradas', 'alice', 'tx', 'auditoria/alice_1', PAR(1, { adminUid: 'alice' }, {}, 'alice'), 'no'],
  [`${G} · crear`, 'Sin sesión NO crea entradas', 'anon', 'tx', 'auditoria/admin1_1', PAR(1), 'no'],

  // ===== La siguiente entrada: el contador sube de uno en uno =====
  [`${G} · contador`, 'La segunda entrada (n = 2) con el contador existente vale', 'admin', 'tx', 'auditoria/admin1_2', PAR(2), 'ok', PREVIA],
  [`${G} · contador`, 'El contador salta a 3 NO', 'admin', 'tx', 'auditoria/admin1_3', PAR(3), 'no', PREVIA],
  [`${G} · contador`, 'El contador repite el 1 NO (no se sobrescribe una entrada)', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria_contador/admin1', CONTADOR(1), 'update'], solo(1)], 'no', PREVIA],
  [`${G} · contador`, 'El contador retrocede NO', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria_contador/admin1', CONTADOR(0), 'update'], solo(0)], 'no', PREVIA],
  [`${G} · contador`, 'El contador sube pero la entrada falta NO', 'admin', 'update', 'auditoria_contador/admin1', CONTADOR(2), 'no', PREVIA],
  // Una entrada vencida y purgada (admin1_1) NO se puede volver a escribir sola mientras el contador siga en 1: la entrada necesita el contador de ESTA operación
  [`${G} · contador`, 'Recrear una entrada purgada SIN mover el contador NO', 'admin', 'set', 'auditoria/admin1_1', ENTRADA(), 'no', { 'auditoria_contador/admin1': { n: 1, ultimoEn: hace(800) } }],
  [`${G} · contador`, 'El contador no se borra (ni el admin)', 'admin', 'delete', 'auditoria_contador/admin1', null, 'no', PREVIA],
  [`${G} · contador`, 'El admin lee SU contador', 'admin', 'get', 'auditoria_contador/admin1', null, 'ok', PREVIA],
  [`${G} · contador`, 'Otro admin NO lee el contador ajeno', 'adminGoogle', 'get', 'auditoria_contador/admin1', null, 'no', PREVIA],
  [`${G} · contador`, 'Un vecino NO lee el contador', 'alice', 'get', 'auditoria_contador/admin1', null, 'no', PREVIA],

  // ===== Nadie la cambia; solo se borra a los 2 años =====
  [`${G} · inmutable`, 'La entrada no se actualiza (ni el admin que la escribió)', 'admin', 'update', 'auditoria/admin1_1', { resumen: 'cambiado' }, 'no', PREVIA],
  [`${G} · inmutable`, 'La entrada no se reemplaza', 'admin', 'set', 'auditoria/admin1_1', ENTRADA(), 'no', PREVIA],
  [`${G} · inmutable`, 'Una entrada reciente NO se borra', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria/admin1_1', null, 'delete'], ...PAR(2, { accion: 'auditoria_borrada', uidAfectado: '' })], 'no', PREVIA],
  [`${G} · inmutable`, 'Una entrada de hace 729 días NO se borra', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria/admin1_1', null, 'delete'], ...PAR(2, { accion: 'auditoria_borrada', uidAfectado: '' })], 'no',
    { ...PREVIA, 'auditoria/admin1_1': ENTRADA({ en: hace(729) }) }],
  [`${G} · inmutable`, 'Una entrada de hace 731 días SÍ se borra (con su propia entrada «auditoria_borrada»)', 'admin', 'tx', 'auditoria/admin1_1', [['auditoria/admin1_1', null, 'delete'], ...PAR(2, { accion: 'auditoria_borrada', uidAfectado: '' })], 'ok',
    { ...PREVIA, 'auditoria/admin1_1': ENTRADA({ en: hace(731) }) }],
  [`${G} · inmutable`, 'Una entrada vencida NO se borra sin dejar la entrada del borrado', 'admin', 'delete', 'auditoria/admin1_1', null, 'no',
    { ...PREVIA, 'auditoria/admin1_1': ENTRADA({ en: hace(731) }) }],
  [`${G} · inmutable`, 'Una entrada vencida NO la borra un vecino', 'alice', 'delete', 'auditoria/admin1_1', null, 'no',
    { ...PREVIA, 'auditoria/admin1_1': ENTRADA({ en: hace(731) }) }],

  // ===== Leer =====
  [`${G} · leer`, 'El admin lee una entrada', 'admin', 'get', 'auditoria/admin1_1', null, 'ok', PREVIA],
  [`${G} · leer`, 'El admin lista el historial', 'admin', 'list', 'auditoria', null, 'ok', PREVIA],
  [`${G} · leer`, 'El admin filtra por admin y ordena por fecha (consulta del panel)', 'admin', 'consulta', 'auditoria', { w: [['adminUid', '==', 'admin1']], o: ['en'], n: 20 }, 'ok', PREVIA],
  [`${G} · leer`, 'Otro admin (Google) también lee el historial', 'adminGoogle', 'list', 'auditoria', null, 'ok', PREVIA],
  [`${G} · leer`, 'Un vecino NO lee el historial', 'alice', 'get', 'auditoria/admin1_1', null, 'no', PREVIA],
  [`${G} · leer`, 'Un vecino NO lista el historial', 'alice', 'list', 'auditoria', null, 'no', PREVIA],
  [`${G} · leer`, 'Sin sesión NO lee el historial', 'anon', 'list', 'auditoria', null, 'no', PREVIA],
];

// ---------------------------------------------------------------------------------------------------------------------------------------
// Cada acción sensible: sin entrada NO; con la entrada correcta SÍ; con una acción que no corresponde, otro vecino afectado o una entrada
// VIEJA (de una operación anterior) NO.
// ---------------------------------------------------------------------------------------------------------------------------------------
const DIR = { direccion: 'Jirón Los Pinos 123, Mz B Lt 4', referencia: 'frente al parque' };
const MARCA = { verificadaPor: 'admin1', verificadaEn: SV };
const PAGO = { uid: 'bob', nombre: 'Bob', rol: 'tienda', codigo: 'CC-ABCDE', monto: 10, operacion: '11112222', captura: 'AAAA', estado: 'Pendiente', creadoEn: hace(1) };
const REP = { uid: 'bob', nombre: 'Bob', categoria: 'otra', descripcion: 'Algo falla en la app', appVersionName: '1.0', appVersionCode: 1, androidSdk: 34, modelo: 'X', tieneCaptura: true, estado: 'visto', creadoEn: hace(1) };
const VERSION = { versionCode: 26112601, versionName: '1.2.3', apkUrl: 'https://ejemplo.pe/app.apk', sha256: 'a'.repeat(64), minimaVersionCode: 0, notas: 'x', tamanoBytes: 1000 };
const CFG = { habilitada: true, cobroDesde: hace(5), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 };

// [nombre, acción correcta, vecino afectado, escrituras, siembra extra]
const ACCIONES = [
  ['Aprobar solicitud de chofer', 'solicitud_chofer_aprobada', 'alice',
    [['solicitudes_chofer/alice', { estado: 'Aprobado' }, 'update'], ['solicitudes_chofer/alice/documentos/direccion', MARCA, 'update']], { 'solicitudes_chofer/alice/documentos/direccion': DIR }],
  ['Rechazar solicitud de chofer', 'solicitud_chofer_rechazada', 'alice', [['solicitudes_chofer/alice', { estado: 'Rechazado', resueltoEn: SV }, 'update']], {}],
  ['Aprobar solicitud de vendedor', 'solicitud_vendedor_aprobada', 'alice',
    [['solicitudes_vendedor/sv1', { estado: 'Aprobado' }, 'update'], ['solicitudes_vendedor/sv1/documentos/direccion', MARCA, 'update']], { 'solicitudes_vendedor/sv1/documentos/direccion': DIR }],
  ['Rechazar solicitud de vendedor', 'solicitud_vendedor_rechazada', 'alice', [['solicitudes_vendedor/sv1', { estado: 'Rechazado', resueltoEn: SV }, 'update']], {}],
  ['Suspender una cuenta', 'cuenta_suspendida', 'alice', [['users/alice', { suspendido: true, motivoSuspension: 'x' }, 'update']], {}],
  ['Reactivar una cuenta', 'cuenta_reactivada', 'susp', [['users/susp', { suspendido: false }, 'update']], {}],
  ['Cambiar el rol de un vecino', 'rol_cambiado', 'alice', [['users/alice', { esVendedor: true }, 'update']], {}],
  ['Cambiar el vencimiento de un taxi', 'membresia_ajustada', 'drv', [['users/drv', { venceTaxi: hace(-30) }, 'update']], {}],
  ['Aprobar un pago (con el vencimiento del vecino)', 'pago_aprobado', 'bob',
    [['membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 7, beneficiario: 'Cruce City', aprobadoEn: SV, periodoDesde: hace(0), periodoHasta: hace(-30), aprobadoPor: 'admin1', resueltoEn: SV }, 'update'],
     ['users/bob', { venceTienda: hace(-30) }, 'update']], { 'membresia_pagos/11112222': PAGO, 'appConfig/membresia': CFG }],
  ['Rechazar un pago', 'pago_rechazado', 'bob', [['membresia_pagos/11112222', { estado: 'Rechazado', motivo: 'No llegó', resueltoEn: SV }, 'update']], { 'membresia_pagos/11112222': PAGO, 'appConfig/membresia': CFG }],
  ['Borrar un pago', 'pago_borrado', 'bob', [['membresia_pagos/11112222', null, 'delete']], { 'membresia_pagos/11112222': PAGO }],
  ['Liberar un DNI', 'dni_liberado', 'alice', [['dnis/11111111', null, 'delete']], {}],
  ['Corregir un teléfono', 'telefono_corregido', 'alice', [['users/alice/privado/datos', { telefono: '999888777' }, 'update']], {}],
  ['Borrar una publicación', 'contenido_borrado', 'alice', [['publicaciones/post1', null, 'delete']], {}],
  ['Borrar un comentario de la Comunidad', 'contenido_borrado', 'bob', [['publicaciones/post1/comentarios/c1', null, 'delete']], {}],
  ['Borrar un comentario de una noticia', 'contenido_borrado', 'bob', [['noticias/n1/comentarios/c1', null, 'delete']], {}],
  ['Borrar un producto', 'contenido_borrado', 'seller', [['productos/prod1', null, 'delete']], {}],
  ['Borrar un reporte de chat', 'contenido_borrado', 'bob', [['reportes/rep1', null, 'delete']], {}],
  ['Borrar un reporte de problemas', 'contenido_borrado', 'bob', [['reportes_app/rp1', null, 'delete']], { 'reportes_app/rp1': REP }],
  ['Resolver un reporte de problemas (y borrar su captura)', 'reporte_resuelto', 'bob',
    [['reportes_app/rp1', { estado: 'resuelto', actualizadoEn: SV, actualizadoPor: 'admin1' }, 'update'], ['reportes_app/rp1/adjuntos/captura', null, 'delete']],
    { 'reportes_app/rp1': REP, 'reportes_app/rp1/adjuntos/captura': { captura: 'AAAA' } }],
  ['Cambiar la configuración de la membresía', 'membresia_config_cambiada', '', [['appConfig/membresia', { precioTienda: 12 }, 'update']], { 'appConfig/membresia': CFG }],
  ['Cambiar los datos de cobro', 'membresia_config_cambiada', '', [['membresia_cobro/actual', { qrYape: 'AAAA', beneficiario: 'Cruce City' }, 'merge']], {}],
  ['Publicar una versión de la app', 'version_publicada', '', [['appConfig/version', VERSION, undefined]], {}],
  ['Completar la baja de una cuenta (perfil, datos y DNI, con la constancia que exige el paso B)', 'baja_completada', 'bob',
    [['users/bob', null, 'delete'], ['users/bob/privado/datos', null, 'delete'], ['dnis/22222222', null, 'delete'], ['consentimientos/bob', { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: SV }, undefined]], {}],
  // Adenda 0026, punto 15: rechazar a un vendedor BORRA su solicitud y su dirección con su propia acción (contenido_borrado también vale: es más genérica)
  ['Rechazar a un vendedor borrando su solicitud y su dirección', 'solicitud_vendedor_rechazada', 'alice', [['solicitudes_vendedor/sv1', null, 'delete'], ['solicitudes_vendedor/sv1/documentos/direccion', null, 'delete']], { 'solicitudes_vendedor/sv1/documentos/direccion': DIR }, 'pago_aprobado'],
  // Decisión 0027, punto 4: «Completar baja» escribe la constancia del consentimiento en la MISMA transacción
  ['Completar la baja con su constancia del consentimiento', 'baja_completada', 'bob', [['users/bob', null, 'delete'], ['users/bob/privado/datos', null, 'delete'], ['dnis/22222222', null, 'delete'], ['consentimientos/bob', { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: SV }, undefined]], {}],
  ['Retirar el aviso de versión (borrar appConfig/version)', 'version_publicada', '', [['appConfig/version', null, 'delete']], { 'appConfig/version': VERSION }],
  ['Rechazar un pago (solo ese documento)', 'pago_rechazado', 'bob', [['membresia_pagos/11112222', { estado: 'Rechazado', motivo: 'No llegó', resueltoEn: SV }, 'update']], { 'membresia_pagos/11112222': PAGO, 'appConfig/membresia': CFG }],
  ['Borrar los datos privados de un vecino (solo ese documento)', 'baja_completada', 'bob', [['users/bob/privado/datos', null, 'delete']], {}],
  ['Borrar una solicitud de chofer', 'contenido_borrado', 'alice', [['solicitudes_chofer/alice', null, 'delete']], {}],
  ['Borrar una solicitud de vendedor', 'contenido_borrado', 'alice', [['solicitudes_vendedor/sv1', null, 'delete']], {}],
  ['Borrar los documentos de identidad de un chofer', 'contenido_borrado', 'drv', [['solicitudes_chofer/drv/documentos/identidad', null, 'delete']], {}],
  ['Borrar la dirección de una solicitud de chofer', 'contenido_borrado', 'bob', [['solicitudes_chofer/bob/documentos/direccion', null, 'delete']], { 'solicitudes_chofer/bob/documentos/direccion': DIR }],
  ['Borrar la dirección de una solicitud de vendedor', 'contenido_borrado', 'alice', [['solicitudes_vendedor/sv1/documentos/direccion', null, 'delete']], { 'solicitudes_vendedor/sv1/documentos/direccion': DIR }],
  ['Borrar la captura de un reporte (limpieza)', 'contenido_borrado', 'bob', [['reportes_app/rp1/adjuntos/captura', null, 'delete']], { 'reportes_app/rp1': REP, 'reportes_app/rp1/adjuntos/captura': { captura: 'AAAA' } }],
  ['Borrar una imagen del perfil de un vecino', 'contenido_borrado', 'alice', [['users/alice/imagenes/avatar', null, 'delete']], { 'users/alice/imagenes/avatar': { version: '0123456789abcdef', data: 'AAAA' } }],
  ['Borrar una imagen de un producto', 'contenido_borrado', 'seller', [['productos/prod1/imagenes/mini', null, 'delete']], { 'productos/prod1/imagenes/mini': { version: '0123456789abcdef', data: 'AAAA' } }],
  ['Borrar una imagen de una publicación', 'contenido_borrado', 'alice', [['publicaciones/post1/imagenes/mini', null, 'delete']], { 'publicaciones/post1/imagenes/mini': { version: '0123456789abcdef', data: 'AAAA' } }],
  ['Borrar la constancia de un consentimiento', 'consentimiento_borrado', 'bob', [['consentimientos/bob', null, 'delete']],
    { 'consentimientos/bob': { avisoVersion: 1, avisoEn: hace(2000), bajaEn: hace(1900) } }],
];

for (const [nombre, accion, afectado, escrituras, siembra, malOverride] of ACCIONES) {
  const ruta = escrituras[0][0];
  const e = (over = {}) => PAR(1, { accion, uidAfectado: afectado, ruta, ...over });
  const mal = malOverride || (accion === 'contenido_borrado' ? 'pago_aprobado' : 'contenido_borrado');
  const ruta0 = `auditoria/admin1_1`;
  casos.push(
    [`${G} · acciones`, `${nombre}: con su entrada de auditoría SÍ`, 'admin', 'tx', ruta0, [...escrituras, ...e()], 'ok', siembra],
    [`${G} · acciones`, `${nombre}: SIN la entrada NO`, 'admin', 'tx', ruta0, escrituras, 'no', siembra],
    [`${G} · acciones`, `${nombre}: con una acción que no corresponde NO`, 'admin', 'tx', ruta0, [...escrituras, ...e({ accion: mal })], 'no', siembra],
    [`${G} · acciones`, `${nombre}: con otro vecino afectado NO`, 'admin', 'tx', ruta0, [...escrituras, ...e({ uidAfectado: afectado === 'zeta' ? 'omega' : 'zeta' })], 'no', siembra],
    // La entrada de una operación ANTERIOR (el contador ya está en 1, la entrada es vieja) no sirve para esta
    [`${G} · acciones`, `${nombre}: con una entrada VIEJA (de otra operación) NO`, 'admin', 'tx', ruta0, escrituras, 'no',
      { ...siembra, 'auditoria_contador/admin1': { n: 1, ultimoEn: hace(2) }, 'auditoria/admin1_1': ENTRADA({ accion, uidAfectado: afectado, ruta, en: hace(2) }) }],
    [`${G} · acciones`, `${nombre}: un vecino con la misma operación NO`, 'alice', 'tx', ruta0, [...escrituras, ...PAR(1, { adminUid: 'alice', accion, uidAfectado: afectado, ruta }, {}, 'alice')], 'no', siembra],
  );
}

// ---- Lo que NO exige entrada (no es una acción sensible) ----
casos.push(
  [`${G} · acciones`, 'Liberar un DNI con la ruta «dnis/(liberado)» (el DNI no se guarda en la auditoría)', 'admin', 'tx', 'auditoria/admin1_1', [['dnis/11111111', null, 'delete'], ...PAR(1, { accion: 'dni_liberado', uidAfectado: 'alice', ruta: 'dnis/(liberado)' })], 'ok'],
  [`${G} · sin entrada`, 'El admin edita datos no sensibles de un vecino (bio) sin entrada', 'admin', 'update', 'users/alice', { bio: 'x' }, 'ok'],
  [`${G} · sin entrada`, 'El admin marca un reporte como «visto» sin entrada', 'admin', 'update', 'reportes_app/rp1', { estado: 'visto', actualizadoEn: SV, actualizadoPor: 'admin1' }, 'ok',
    { 'reportes_app/rp1': { ...REP, estado: 'nuevo' } }],
  [`${G} · sin entrada`, 'El admin edita una solicitud sin cambiar su estado, sin entrada', 'admin', 'update', 'solicitudes_chofer/alice', { placa: 'M2-1' }, 'ok'],
  [`${G} · sin entrada`, 'El admin escribe una noticia sin entrada', 'admin', 'set', 'noticias/n2', { titulo: 'Nueva' }, 'ok'],
  [`${G} · sin entrada`, 'El admin escribe un banner sin entrada', 'admin', 'set', 'promociones/pr2', { titulo: 'Banner', activa: true }, 'ok'],
  [`${G} · sin entrada`, 'El admin cambia otra configuración (appConfig/home) sin entrada', 'admin', 'set', 'appConfig/home', { frase: 'y' }, 'ok'],
);

module.exports = { casos, auditoriaAuto, clasifica, ACCIONES, DEL };
