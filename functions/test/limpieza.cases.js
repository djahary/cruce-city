// Casos de reglas de la LIMPIEZA DE DATOS VENCIDOS (spec 031, decisión 0028) y de las exigencias del paso B que la acompañan. Los consume
// functions/test/firestore.rules.test.js. Formato: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra].
// Los grupos empiezan por «Auditoría»: el arnés NO les añade la entrada automática (la arman a mano). Solo valen en el paso B (en el A, pasoB() es false).
// Contrato: sdd/specs/031-limpieza-de-datos-vencidos/plan-seguridad.md. Plazos (se comparan con request.time, no con el reloj del panel):
//   constancia y pagos anonimizados 5 años (1826 días) · captura de Yape 90 días · documentos del chofer y del vendedor 30 días ·
//   pedidos 1 año (365 días) · reportes resueltos 180 días · registro de auditoría 730 días.
const { firestore } = require('firebase/compat/app');

const SV = firestore.FieldValue.serverTimestamp();
const DEL = firestore.FieldValue.delete();
const DIA = 86400000;
const hace = (dias) => new Date(Date.now() - dias * DIA);
const G = 'Auditoría · limpieza';

// La entrada de un lote de limpieza: acción limpieza_vencidos, sin vecino afectado (borra de muchos), con su contador
const ENTRADA = (o = {}) => ({ adminUid: 'admin1', accion: 'limpieza_vencidos', ruta: 'limpieza', uidAfectado: '', resumen: 'limpieza: lote', en: SV, ...o });
const PAR = (o = {}, n = 1) => [
  ['auditoria_contador/admin1', { n, ultimoEn: SV }, n > 1 ? 'update' : undefined],
  [`auditoria/admin1_${n}`, ENTRADA(o)],
];
const borra = (ruta) => [ruta, null, 'delete'];
const lote = (escrituras, o = {}) => [...escrituras, ...PAR(o)];

const CONST = (dias) => ({ 'consentimientos/bob': { avisoVersion: 1, avisoEn: hace(dias + 30), bajaEn: hace(dias) } });
const PAGO = (o = {}) => ({ uid: 'bob', nombre: 'Bob', rol: 'tienda', codigo: 'CC-ABCDE', monto: 10, operacion: '11112222', captura: 'AAAA', estado: 'Aprobado', creadoEn: hace(2000), reciboNumero: 3, aprobadoEn: hace(1000), resueltoEn: hace(1000), ...o });
const ANON = (o = {}) => { const p = PAGO({ nombre: 'Cuenta eliminada', ...o }); delete p.captura; return p; };
const P = 'membresia_pagos/11112222';
const SOL = (estado, resueltoEn, o = {}) => ({ uid: 'bob', estado, ...(resueltoEn === undefined ? {} : { resueltoEn }), ...o });
const DOC = { direccion: 'Jirón Los Pinos 123, Mz B Lt 4', referencia: 'frente al parque' };
const IDENT = { dni: '22222222', fotoDni: 'AAAA', fotoLicencia: 'BBBB' };
const REP = (estado, actualizadoEn) => ({ uid: 'bob', nombre: 'Bob', categoria: 'otra', descripcion: 'Algo falla en la app', appVersionName: '1.0', appVersionCode: 1, androidSdk: 34, modelo: 'X', tieneCaptura: false, estado, creadoEn: hace(400), ...(actualizadoEn ? { actualizadoEn, actualizadoPor: 'admin1' } : {}) });
const PED = (dias) => ({ 'pedidos/p9': { uidComprador: 'alice', uidVendedor: 'seller', estado: 'Entregado', timestamp: Date.now() - dias * DIA } });

const casos = [
  // ===== Constancia del aviso: 5 años desde la baja =====
  [`${G} · constancia`, 'Una constancia de 1827 días se borra con su lote de limpieza', 'admin', 'tx', 'consentimientos/bob', lote([borra('consentimientos/bob')]), 'ok', CONST(1827)],
  [`${G} · constancia`, 'Una constancia de 1825 días (aún vigente) NO se borra', 'admin', 'tx', 'consentimientos/bob', lote([borra('consentimientos/bob')]), 'no', CONST(1825)],
  [`${G} · constancia`, 'Una constancia vencida NO se borra SIN la entrada', 'admin', 'delete', 'consentimientos/bob', null, 'no', CONST(1827)],
  [`${G} · constancia`, 'Con una acción que no es de limpieza NO (pago_borrado)', 'admin', 'tx', 'consentimientos/bob', lote([borra('consentimientos/bob')], { accion: 'pago_borrado' }), 'no', CONST(1827)],
  [`${G} · constancia`, 'Con la entrada de OTRO admin NO', 'admin', 'tx', 'consentimientos/bob', [borra('consentimientos/bob'), ...PAR({ adminUid: 'admin2' })], 'no', CONST(1827)],
  [`${G} · constancia`, 'Un vecino NO borra constancias (ni vencidas)', 'bob', 'delete', 'consentimientos/bob', null, 'no', CONST(1900)],
  [`${G} · constancia`, 'A mano (consentimiento_borrado + el vecino afectado) también vale, pero solo si venció', 'admin', 'tx', 'consentimientos/bob',
    [borra('consentimientos/bob'), ...PAR({ accion: 'consentimiento_borrado', uidAfectado: 'bob' })], 'ok', CONST(1827)],
  [`${G} · constancia`, 'A mano con una constancia vigente NO (paso B: solo se borra vencida)', 'admin', 'tx', 'consentimientos/bob',
    [borra('consentimientos/bob'), ...PAR({ accion: 'consentimiento_borrado', uidAfectado: 'bob' })], 'no', CONST(100)],
  [`${G} · constancia`, 'Un lote con una vencida y una VIGENTE NO pasa (todo o nada)', 'admin', 'tx', 'consentimientos/bob',
    lote([borra('consentimientos/bob'), borra('consentimientos/alice')]), 'no',
    { ...CONST(1900), 'consentimientos/alice': { avisoVersion: 1, avisoEn: hace(100), bajaEn: hace(50) } }],
  [`${G} · constancia`, 'Un lote con dos vencidas vale con UNA sola entrada', 'admin', 'tx', 'consentimientos/bob',
    lote([borra('consentimientos/bob'), borra('consentimientos/alice')]), 'ok',
    { ...CONST(1900), 'consentimientos/alice': { avisoVersion: 1, avisoEn: hace(2000), bajaEn: hace(1900) } }],

  // ===== Pagos resueltos (decisión 0029): TODO pago aprobado o rechazado, anonimizado o no, a los 5 años desde que se resolvió =====
  [`${G} · pago anonimizado`, 'Un pago anonimizado de 1827 días se borra con su lote', 'admin', 'tx', P, lote([borra(P)]), 'ok', { [P]: ANON({ aprobadoEn: hace(1827), resueltoEn: hace(1827) }) }],
  [`${G} · pago anonimizado`, 'Uno de 1800 días NO', 'admin', 'tx', P, lote([borra(P)]), 'no', { [P]: ANON({ aprobadoEn: hace(1800), resueltoEn: hace(1800) }) }],
  [`${G} · pago anonimizado`, 'Sin la entrada NO', 'admin', 'delete', P, null, 'no', { [P]: ANON({ aprobadoEn: hace(1900), resueltoEn: hace(1900) }) }],
  [`${G} · pago anonimizado`, 'Un pago de una cuenta ACTIVA (lleva el nombre) también se borra a los 5 años', 'admin', 'tx', P, lote([borra(P)]), 'ok', { [P]: { ...ANON({ aprobadoEn: hace(1900), resueltoEn: hace(1900) }), nombre: 'Bob' } }],
  [`${G} · pago anonimizado`, 'Aunque todavía tenga la captura, a los 5 años se borra el pago entero', 'admin', 'tx', P, lote([borra(P)]), 'ok', { [P]: PAGO({ nombre: 'Cuenta eliminada', aprobadoEn: hace(1900), resueltoEn: hace(1900) }) }],
  [`${G} · pago anonimizado`, 'Un pago RECHAZADO de 5 años también se borra', 'admin', 'tx', P, lote([borra(P)]), 'ok', { [P]: ANON({ estado: 'Rechazado', aprobadoEn: hace(1900), resueltoEn: hace(1900) }) }],
  [`${G} · pago anonimizado`, 'Un pago aprobado anterior (solo aprobadoEn, sin resueltoEn) también cuenta', 'admin', 'tx', P, lote([borra(P)]), 'ok', { [P]: (() => { const p = ANON({ aprobadoEn: hace(1900) }); delete p.resueltoEn; return p; })() }],
  [`${G} · pago anonimizado`, 'Un pago PENDIENTE (sin resolver) NO se borra, por viejo que sea', 'admin', 'tx', P, lote([borra(P)]), 'no', { [P]: PAGO({ estado: 'Pendiente', aprobadoEn: hace(2500), resueltoEn: hace(2500) }) }],
  [`${G} · pago anonimizado`, 'Un pago rechazado de 1800 días NO', 'admin', 'tx', P, lote([borra(P)]), 'no', { [P]: PAGO({ estado: 'Rechazado', resueltoEn: hace(1800) }) }],
  [`${G} · pago anonimizado`, 'Un vecino NO lo borra', 'bob', 'delete', P, null, 'no', { [P]: ANON({ aprobadoEn: hace(1900), resueltoEn: hace(1900) }) }],

  // ===== Captura de Yape: 90 días desde que se aprobó o rechazó =====
  [`${G} · captura`, 'La captura de un pago aprobado hace 91 días se quita con su lote', 'admin', 'tx', P, lote([[P, { captura: DEL }, 'update']]), 'ok', { [P]: PAGO({ resueltoEn: hace(91) }) }],
  [`${G} · captura`, 'La de uno aprobado hace 89 días NO', 'admin', 'tx', P, lote([[P, { captura: DEL }, 'update']]), 'no', { [P]: PAGO({ resueltoEn: hace(89) }) }],
  [`${G} · captura`, 'La de un pago RECHAZADO hace 100 días también', 'admin', 'tx', P, lote([[P, { captura: DEL }, 'update']]), 'ok', { [P]: PAGO({ estado: 'Rechazado', resueltoEn: hace(100) }) }],
  [`${G} · captura`, 'Un pago PENDIENTE no pierde su captura', 'admin', 'tx', P, lote([[P, { captura: DEL }, 'update']]), 'no', { [P]: PAGO({ estado: 'Pendiente', resueltoEn: hace(500) }) }],
  [`${G} · captura`, 'Un pago anterior (solo aprobadoEn) cuenta desde su aprobación', 'admin', 'tx', P, lote([[P, { captura: DEL }, 'update']]), 'ok', { [P]: (() => { const p = PAGO({ aprobadoEn: hace(100) }); delete p.resueltoEn; return p; })() }],
  [`${G} · captura`, 'SIN la entrada NO', 'admin', 'update', P, { captura: DEL }, 'no', { [P]: PAGO({ resueltoEn: hace(200) }) }],
  [`${G} · captura`, 'No se cambia otro campo a la vez (el monto)', 'admin', 'tx', P, lote([[P, { captura: DEL, monto: 1 }, 'update']]), 'no', { [P]: PAGO({ resueltoEn: hace(200) }) }],
  [`${G} · captura`, 'No se cambia la captura por otra (solo se quita)', 'admin', 'tx', P, lote([[P, { captura: 'BBBB' }, 'update']]), 'no', { [P]: PAGO({ resueltoEn: hace(200) }) }],
  [`${G} · captura`, 'Un vecino NO quita la captura de su pago aprobado', 'bob', 'update', P, { captura: DEL }, 'no', { [P]: PAGO({ resueltoEn: hace(200) }) }],

  // ===== Documentos y dirección del chofer y del vendedor: 30 días tras rechazar o dar de baja =====
  ...[['solicitudes_chofer', 'bob', ['identidad', 'direccion']], ['solicitudes_vendedor', 'bob', ['direccion']]].flatMap(([col, id, docs]) => {
    const ruta = `${col}/${id}`;
    const siembra = (estado, resueltoEn) => ({ [ruta]: SOL(estado, resueltoEn), [`${ruta}/documentos/direccion`]: DOC, ...(col === 'solicitudes_chofer' ? { [`${ruta}/documentos/identidad`]: IDENT } : {}) });
    const todos = docs.map((d) => borra(`${ruta}/documentos/${d}`));
    const g = `${G} · documentos ${col === 'solicitudes_chofer' ? 'del chofer' : 'del vendedor'}`;
    return [
      [g, 'Rechazada hace 31 días: se borran sus documentos con su lote', 'admin', 'tx', ruta, lote(todos), 'ok', siembra('Rechazado', hace(31))],
      [g, 'Rechazada hace 29 días NO', 'admin', 'tx', ruta, lote(todos), 'no', siembra('Rechazado', hace(29))],
      [g, 'Dada de baja («Baja») hace 31 días también', 'admin', 'tx', ruta, lote(todos), 'ok', siembra('Baja', hace(31))],
      [g, 'Aprobada (sigue siendo el rol) NO, aunque sea vieja', 'admin', 'tx', ruta, lote(todos), 'no', siembra('Aprobado', hace(400))],
      [g, 'Pendiente NO', 'admin', 'tx', ruta, lote(todos), 'no', siembra('Pendiente', hace(400))],
      [g, 'Rechazada pero SIN fecha de resolución NO (no se sabe desde cuándo)', 'admin', 'tx', ruta, lote(todos), 'no', siembra('Rechazado', undefined)],
      [g, 'Vencida pero SIN la entrada NO', 'admin', 'tx', ruta, todos, 'no', siembra('Rechazado', hace(60))],
      [g, 'Con la acción equivocada NO', 'admin', 'tx', ruta, lote(todos, { accion: 'pago_borrado' }), 'no', siembra('Rechazado', hace(60))],
      [g, 'Un vecino NO los borra por limpieza', col === 'solicitudes_chofer' ? 'drv' : 'alice', 'delete', `${ruta}/documentos/direccion`, null, 'no', siembra('Rechazado', hace(60))],
      [g, 'El estado se compara sin importar mayúsculas («RECHAZADO»)', 'admin', 'tx', ruta, lote(todos), 'ok', siembra('RECHAZADO', hace(40))],
    ];
  }),

  // ===== Pedidos: 1 año =====
  [`${G} · pedidos`, 'Un pedido de 366 días se borra con su lote', 'admin', 'tx', 'pedidos/p9', lote([borra('pedidos/p9')]), 'ok', PED(366)],
  [`${G} · pedidos`, 'Uno de 364 días NO', 'admin', 'tx', 'pedidos/p9', lote([borra('pedidos/p9')]), 'no', PED(364)],
  [`${G} · pedidos`, 'Vencido pero SIN la entrada NO', 'admin', 'delete', 'pedidos/p9', null, 'no', PED(400)],
  [`${G} · pedidos`, 'Un pedido sin fecha (`timestamp`) NO se borra', 'admin', 'tx', 'pedidos/p1', lote([borra('pedidos/p1')]), 'no'],
  [`${G} · pedidos`, 'El admin ya NO borra un pedido vigente a su gusto (paso B)', 'admin', 'delete', 'pedidos/p1', null, 'no'],
  [`${G} · pedidos`, 'Un vecino (el comprador) NO borra su pedido vencido', 'alice', 'delete', 'pedidos/p9', null, 'no', PED(400)],

  // ===== Reportes resueltos: 180 días =====
  [`${G} · reportes`, 'Un reporte resuelto hace 181 días se borra con su lote', 'admin', 'tx', 'reportes_app/rp1', lote([borra('reportes_app/rp1')]), 'ok', { 'reportes_app/rp1': REP('resuelto', hace(181)) }],
  [`${G} · reportes`, 'Resuelto hace 179 días NO', 'admin', 'tx', 'reportes_app/rp1', lote([borra('reportes_app/rp1')]), 'no', { 'reportes_app/rp1': REP('resuelto', hace(179)) }],
  [`${G} · reportes`, 'Uno solo «visto» (aunque sea viejo) NO', 'admin', 'tx', 'reportes_app/rp1', lote([borra('reportes_app/rp1')]), 'no', { 'reportes_app/rp1': REP('visto', hace(400)) }],
  [`${G} · reportes`, 'Uno «nuevo» NO', 'admin', 'tx', 'reportes_app/rp1', lote([borra('reportes_app/rp1')]), 'no', { 'reportes_app/rp1': REP('nuevo') }],
  [`${G} · reportes`, 'Vencido pero SIN la entrada de limpieza (sin acción alguna) NO', 'admin', 'delete', 'reportes_app/rp1', null, 'no', { 'reportes_app/rp1': REP('resuelto', hace(400)) }],
  [`${G} · reportes`, 'Un vecino NO lo borra por limpieza', 'bob', 'delete', 'reportes_app/rp1', null, 'no', { 'reportes_app/rp1': REP('resuelto', hace(400)) }],

  // ===== Registro de acciones de los admins: 2 años, con la acción limpieza_vencidos =====
  [`${G} · auditoría`, 'Una entrada de 731 días se borra con la acción limpieza_vencidos', 'admin', 'tx', 'auditoria/admin1_1',
    [borra('auditoria/admin1_1'), ...PAR({}, 2)], 'ok',
    { 'auditoria_contador/admin1': { n: 1, ultimoEn: hace(740) }, 'auditoria/admin1_1': ENTRADA({ en: hace(731) }) }],
  [`${G} · auditoría`, 'Una de 729 días NO', 'admin', 'tx', 'auditoria/admin1_1', [borra('auditoria/admin1_1'), ...PAR({}, 2)], 'no',
    { 'auditoria_contador/admin1': { n: 1, ultimoEn: hace(740) }, 'auditoria/admin1_1': ENTRADA({ en: hace(729) }) }],
  [`${G} · auditoría`, 'La acción «auditoria_borrada» de la 030 también sigue valiendo', 'admin', 'tx', 'auditoria/admin1_1',
    [borra('auditoria/admin1_1'), ...PAR({ accion: 'auditoria_borrada' }, 2)], 'ok',
    { 'auditoria_contador/admin1': { n: 1, ultimoEn: hace(740) }, 'auditoria/admin1_1': ENTRADA({ en: hace(731) }) }],
  [`${G} · auditoría`, 'La acción limpieza_vencidos está en la lista cerrada (se puede escribir la entrada)', 'admin', 'tx', 'auditoria/admin1_1', PAR(), 'ok'],

  // ===== La fecha de resolución (paso B) y la baja de un rol =====
  [`${G} · resolución`, 'Aprobar un pago SIN resueltoEn NO (paso B)', 'admin', 'tx', P, [[P, { estado: 'Aprobado', reciboNumero: 1, aprobadoEn: SV, periodoDesde: hace(0), periodoHasta: hace(-30), aprobadoPor: 'admin1', beneficiario: 'Cruce City' }, 'update'], ...PAR({ accion: 'pago_aprobado', uidAfectado: 'bob', ruta: P })], 'no',
    { [P]: (() => { const p = PAGO({ estado: 'Pendiente' }); delete p.aprobadoEn; delete p.resueltoEn; return p; })(), 'appConfig/membresia': { habilitada: true, cobroDesde: hace(5), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 } }],
  [`${G} · resolución`, 'Rechazar un pago con resueltoEn del CLIENTE NO', 'admin', 'tx', P, [[P, { estado: 'Rechazado', motivo: 'x', resueltoEn: new Date() }, 'update'], ...PAR({ accion: 'pago_rechazado', uidAfectado: 'bob', ruta: P })], 'no',
    { [P]: PAGO({ estado: 'Pendiente' }) }],
  [`${G} · resolución`, 'Rechazar un pago con resueltoEn del servidor vale', 'admin', 'tx', P, [[P, { estado: 'Rechazado', motivo: 'x', resueltoEn: SV }, 'update'], ...PAR({ accion: 'pago_rechazado', uidAfectado: 'bob', ruta: P })], 'ok',
    { [P]: PAGO({ estado: 'Pendiente' }) }],
  [`${G} · resolución`, 'Rechazar al chofer SIN resueltoEn NO', 'admin', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { estado: 'Rechazado' }, 'update'], ...PAR({ accion: 'solicitud_chofer_rechazada', uidAfectado: 'bob', ruta: 'solicitudes_chofer/bob' })], 'no', { 'solicitudes_chofer/bob': SOL('Pendiente') }],
  [`${G} · resolución`, 'Rechazar al chofer con resueltoEn del CLIENTE NO', 'admin', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { estado: 'Rechazado', resueltoEn: new Date() }, 'update'], ...PAR({ accion: 'solicitud_chofer_rechazada', uidAfectado: 'bob', ruta: 'solicitudes_chofer/bob' })], 'no', { 'solicitudes_chofer/bob': SOL('Pendiente') }],
  [`${G} · resolución`, 'Rechazar al chofer con resueltoEn del servidor vale', 'admin', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { estado: 'Rechazado', resueltoEn: SV }, 'update'], ...PAR({ accion: 'solicitud_chofer_rechazada', uidAfectado: 'bob', ruta: 'solicitudes_chofer/bob' })], 'ok', { 'solicitudes_chofer/bob': SOL('Pendiente') }],
  [`${G} · resolución`, 'Dar de baja el rol del chofer («Baja») SIN resueltoEn NO', 'admin', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { estado: 'Baja' }, 'update'], ...PAR({ accion: 'rol_cambiado', uidAfectado: 'bob', ruta: 'solicitudes_chofer/bob' })], 'no', { 'solicitudes_chofer/bob': SOL('Aprobado') }],
  [`${G} · resolución`, 'Dar de baja el rol del chofer con resueltoEn y la acción rol_cambiado vale', 'admin', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { estado: 'Baja', resueltoEn: SV }, 'update'], ...PAR({ accion: 'rol_cambiado', uidAfectado: 'bob', ruta: 'solicitudes_chofer/bob' })], 'ok', { 'solicitudes_chofer/bob': SOL('Aprobado') }],
  [`${G} · resolución`, 'Dar de baja al vendedor con resueltoEn vale', 'admin', 'tx', 'solicitudes_vendedor/bob', [['solicitudes_vendedor/bob', { estado: 'Baja', resueltoEn: SV }, 'update'], ...PAR({ accion: 'rol_cambiado', uidAfectado: 'bob', ruta: 'solicitudes_vendedor/bob' })], 'ok', { 'solicitudes_vendedor/bob': SOL('Aprobado') }],
  [`${G} · resolución`, 'El chofer NO escribe resueltoEn en su propia solicitud (paso B)', 'bob', 'update', 'solicitudes_chofer/bob', { resueltoEn: new Date(0) }, 'no', { 'solicitudes_chofer/bob': SOL('Rechazado', hace(1)) }],
  [`${G} · resolución`, 'El vendedor NO escribe resueltoEn en su propia solicitud (paso B)', 'bob', 'update', 'solicitudes_vendedor/bob', { resueltoEn: new Date(0) }, 'no', { 'solicitudes_vendedor/bob': SOL('Rechazado', hace(1)) }],
  [`${G} · resolución`, 'El chofer sí reenvía su solicitud (Pendiente) sin tocar resueltoEn', 'bob', 'update', 'solicitudes_chofer/bob', { estado: 'Pendiente' }, 'ok', { 'solicitudes_chofer/bob': SOL('Rechazado', hace(1)) }],
  [`${G} · resolución`, 'Aprobar al chofer no necesita resueltoEn', 'admin', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { estado: 'Aprobado' }, 'update'], ['solicitudes_chofer/bob/documentos/direccion', { verificadaPor: 'admin1', verificadaEn: SV }, 'update'], ...PAR({ accion: 'solicitud_chofer_aprobada', uidAfectado: 'bob', ruta: 'solicitudes_chofer/bob' })], 'ok',
    { 'solicitudes_chofer/bob': SOL('Pendiente'), 'solicitudes_chofer/bob/documentos/direccion': DOC }],
];

module.exports = { casos };
