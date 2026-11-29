// Casos de reglas de la DIRECCIÓN PRIVADA de las solicitudes de chofer y de vendedor (spec 027, decisión 0021). Los consume
// functions/test/firestore.rules.test.js. Formato: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato: sdd/specs/027-direccion-en-solicitudes/plan-seguridad.md (ajustado a la 0021: dirección 10–150, referencia 0–100, la marca de
// verificación la escribe el admin EN LA MISMA OPERACIÓN que aprueba). Identidades: alice, bob, drv (vecinos con perfil), admin (correo y
// contraseña), adminGoogle, anon. El id de las dos solicitudes es el uid del solicitante.
const { firestore } = require('firebase/compat/app');

const SV = firestore.FieldValue.serverTimestamp();
const hace = (ms) => new Date(Date.now() - ms);
const T = (n) => 'x'.repeat(n);
const G = 'Dirección de solicitudes';

const DIR = (o = {}) => ({ direccion: 'Jirón Los Pinos 123, Mz B Lt 4', referencia: 'frente al parque', ...o });
const MARCA = (o = {}) => ({ verificadaPor: 'admin1', verificadaEn: SV, ...o });
const sinKey = (o, k) => { const c = { ...o }; delete c[k]; return c; };

// Rutas
const CH = 'solicitudes_chofer/bob';
const CHD = 'solicitudes_chofer/bob/documentos/direccion';
const VE = 'solicitudes_vendedor/bob';
const VED = 'solicitudes_vendedor/bob/documentos/direccion';
const pedido = (ruta, d, extra = {}) => [[ruta, { uid: 'bob', estado: 'Pendiente', ...extra }], [`${ruta}/documentos/direccion`, d]];

// Estados previos
const CH_PEND = { [CH]: { uid: 'bob', estado: 'Pendiente' } };
const VE_PEND = { [VE]: { uid: 'bob', estado: 'PENDIENTE' } };
const CH_CON_DIR = { ...CH_PEND, [CHD]: DIR() };
const VE_CON_DIR = { ...VE_PEND, [VED]: DIR() };
const CH_VERIFICADA = { ...CH_PEND, [CHD]: { ...DIR(), verificadaPor: 'admin1', verificadaEn: hace(3600000) } };
const VE_VERIFICADA = { ...VE_PEND, [VED]: { ...DIR(), verificadaPor: 'admin1', verificadaEn: hace(3600000) } };

// Aprobar = el cambio de estado + la marca de verificación en la MISMA transacción
const aprobar = (ruta, estado = 'Aprobado') => [[ruta, { estado }, 'update'], [`${ruta}/documentos/direccion`, MARCA(), 'update']];

const casos = [
  // ===== Enviar la solicitud: la dirección va en el mismo lote =====
  [`${G} · enviar`, 'Chofer: solicitud + dirección en un lote', 'bob', 'tx', CH, pedido(CH, DIR(), { placa: 'M2-1' }), 'ok'],
  [`${G} · enviar`, 'Chofer: la solicitud SIN la dirección NO se crea', 'bob', 'set', CH, { uid: 'bob', estado: 'Pendiente' }, 'no'],
  [`${G} · enviar`, 'Vendedor: solicitud + dirección en un lote', 'bob', 'tx', VE, pedido(VE, DIR(), { negocio: 'Bodega' }), 'ok'],
  [`${G} · enviar`, 'Vendedor: la solicitud SIN la dirección NO se crea', 'bob', 'set', VE, { uid: 'bob', negocio: 'x' }, 'no'],
  [`${G} · enviar`, 'Chofer: si la dirección ya existía, la solicitud se crea (reenviar)', 'bob', 'set', CH, { uid: 'bob', estado: 'Pendiente' }, 'ok', { [CHD]: DIR() }],
  [`${G} · enviar`, 'La dirección puede escribirse sola antes de la solicitud (chofer)', 'bob', 'set', CHD, DIR(), 'ok'],
  [`${G} · enviar`, 'La dirección puede escribirse sola antes de la solicitud (vendedor)', 'bob', 'set', VED, DIR(), 'ok'],
  [`${G} · enviar`, 'Una cuenta de correo y contraseña NO envía solicitud', 'pwd', 'tx', 'solicitudes_chofer/pwd', [['solicitudes_chofer/pwd', { uid: 'pwd', estado: 'Pendiente' }], ['solicitudes_chofer/pwd/documentos/direccion', DIR()]], 'no'],
  [`${G} · enviar`, 'Sin sesión NO envía solicitud', 'anon', 'tx', CH, pedido(CH, DIR()), 'no'],
  [`${G} · enviar`, 'Nadie escribe la dirección de OTRA persona (chofer)', 'alice', 'set', CHD, DIR(), 'no'],
  [`${G} · enviar`, 'Nadie escribe la dirección de OTRA persona (vendedor)', 'alice', 'set', VED, DIR(), 'no'],

  // ===== Forma =====
  [`${G} · forma`, 'Dirección de 10 caracteres vale', 'bob', 'set', CHD, DIR({ direccion: T(10) }), 'ok'],
  [`${G} · forma`, 'Dirección de 150 caracteres vale', 'bob', 'set', CHD, DIR({ direccion: T(150) }), 'ok'],
  [`${G} · forma`, 'Dirección de 9 caracteres NO', 'bob', 'set', CHD, DIR({ direccion: T(9) }), 'no'],
  [`${G} · forma`, 'Dirección de 151 caracteres NO', 'bob', 'set', CHD, DIR({ direccion: T(151) }), 'no'],
  [`${G} · forma`, 'Dirección vacía NO', 'bob', 'set', CHD, DIR({ direccion: '' }), 'no'],
  [`${G} · forma`, 'Dirección que no es texto NO', 'bob', 'set', CHD, DIR({ direccion: 1234567890 }), 'no'],
  [`${G} · forma`, 'Referencia de 100 caracteres vale', 'bob', 'set', CHD, DIR({ referencia: T(100) }), 'ok'],
  [`${G} · forma`, 'Referencia vacía vale', 'bob', 'set', CHD, DIR({ referencia: '' }), 'ok'],
  [`${G} · forma`, 'Referencia de 101 caracteres NO', 'bob', 'set', CHD, DIR({ referencia: T(101) }), 'no'],
  [`${G} · forma`, 'Sin el campo `direccion` NO', 'bob', 'set', CHD, sinKey(DIR(), 'direccion'), 'no'],
  [`${G} · forma`, 'Sin el campo `referencia` NO (puede ir vacío, pero el campo va)', 'bob', 'set', CHD, sinKey(DIR(), 'referencia'), 'no'],
  [`${G} · forma`, 'Un campo de más NO (coordenadas, p. ej.)', 'bob', 'set', CHD, { ...DIR(), lat: -7.4, lng: -79.5 }, 'no'],
  [`${G} · forma`, 'El dueño NO escribe la marca de verificación al crear (chofer)', 'bob', 'set', CHD, { ...DIR(), ...MARCA({ verificadaPor: 'bob' }) }, 'no'],
  [`${G} · forma`, 'El dueño NO escribe la marca de verificación al crear (vendedor)', 'bob', 'set', VED, { ...DIR(), ...MARCA({ verificadaPor: 'bob' }) }, 'no'],
  [`${G} · forma`, 'El dueño NO se verifica a sí mismo después (update)', 'bob', 'update', CHD, MARCA({ verificadaPor: 'bob' }), 'no', CH_CON_DIR],

  // ===== Privacidad: solo el dueño y el admin leen =====
  [`${G} · privacidad`, 'El dueño lee su dirección (chofer)', 'bob', 'get', CHD, null, 'ok', CH_CON_DIR],
  [`${G} · privacidad`, 'El dueño lee su dirección (vendedor)', 'bob', 'get', VED, null, 'ok', VE_CON_DIR],
  [`${G} · privacidad`, 'El admin lee la dirección (chofer)', 'admin', 'get', CHD, null, 'ok', CH_CON_DIR],
  [`${G} · privacidad`, 'El admin con Google lee la dirección (vendedor)', 'adminGoogle', 'get', VED, null, 'ok', VE_CON_DIR],
  [`${G} · privacidad`, 'OTRO VECINO NO lee la dirección de un chofer', 'alice', 'get', CHD, null, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'OTRO VECINO NO lee la dirección de un vendedor', 'alice', 'get', VED, null, 'no', VE_CON_DIR],
  [`${G} · privacidad`, 'Sin sesión NO lee la dirección', 'anon', 'get', CHD, null, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'Una cuenta de Google sin perfil NO lee la dirección', 'sinperfil', 'get', CHD, null, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'El propio chofer (otro, ya aprobado) NO lee la de un colega', 'drv', 'get', CHD, null, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'Nadie lista el subdirectorio `documentos` de una solicitud (vecino)', 'alice', 'list', 'solicitudes_chofer/bob/documentos', null, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'Consulta de grupo `documentos`: un vecino NO', 'alice', 'cgroup', 'documentos', null, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'El documento PÚBLICO del chofer sigue leyéndose por los vecinos (sin dirección)', 'alice', 'get', CH, null, 'ok', CH_CON_DIR],
  [`${G} · privacidad`, 'La solicitud de chofer NO admite `direccion` en el documento público (crear)', 'bob', 'tx', CH, [[CH, { uid: 'bob', estado: 'Pendiente', direccion: 'Jirón Los Pinos 123' }], [CHD, DIR()]], 'no'],
  [`${G} · privacidad`, 'La solicitud de chofer NO admite `referencia` en el documento público (crear)', 'bob', 'tx', CH, [[CH, { uid: 'bob', estado: 'Pendiente', referencia: 'parque' }], [CHD, DIR()]], 'no'],
  [`${G} · privacidad`, 'El dueño NO añade `direccion` al documento público (editar)', 'bob', 'update', CH, { direccion: 'Jirón Los Pinos 123' }, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'El admin NO añade `direccion` al documento público (editar)', 'admin', 'update', CH, { direccion: 'Jirón Los Pinos 123' }, 'no', CH_CON_DIR],
  [`${G} · privacidad`, 'La solicitud de vendedor NO admite `direccion` en el documento principal', 'bob', 'tx', VE, [[VE, { uid: 'bob', negocio: 'x', direccion: 'Av. Principal 456' }], [VED, DIR()]], 'no'],

  // ===== Editar la dirección y verificarla =====
  [`${G} · verificar`, 'El dueño corrige su dirección mientras NO esté verificada', 'bob', 'set', CHD, DIR({ direccion: 'Av. Nueva 999, Lote 7' }), 'ok', CH_CON_DIR],
  [`${G} · verificar`, 'El dueño NO edita su dirección una vez verificada', 'bob', 'set', CHD, DIR({ direccion: 'Av. Nueva 999, Lote 7' }), 'no', CH_VERIFICADA],
  [`${G} · verificar`, 'El dueño NO edita su dirección verificada (vendedor)', 'bob', 'set', VED, DIR({ direccion: 'Av. Nueva 999, Lote 7' }), 'no', VE_VERIFICADA],
  [`${G} · verificar`, 'El admin deja la marca (uid propio y hora del servidor) sin tocar el texto', 'admin', 'update', CHD, MARCA(), 'ok', CH_CON_DIR],
  [`${G} · verificar`, 'El admin con Google también deja la marca', 'adminGoogle', 'update', VED, MARCA({ verificadaPor: 'admin2' }), 'ok', VE_CON_DIR],
  [`${G} · verificar`, 'La marca con el uid de OTRA persona NO', 'admin', 'update', CHD, MARCA({ verificadaPor: 'otro-admin' }), 'no', CH_CON_DIR],
  [`${G} · verificar`, 'La marca con la hora del reloj del cliente NO', 'admin', 'update', CHD, MARCA({ verificadaEn: new Date() }), 'no', CH_CON_DIR],
  [`${G} · verificar`, 'La marca sin `verificadaEn` NO', 'admin', 'update', CHD, { verificadaPor: 'admin1' }, 'no', CH_CON_DIR],
  [`${G} · verificar`, 'La marca sin `verificadaPor` NO', 'admin', 'update', CHD, { verificadaEn: SV }, 'no', CH_CON_DIR],
  [`${G} · verificar`, 'La marca junto con un cambio del texto NO (hay que marcar sin tocar)', 'admin', 'update', CHD, { ...MARCA(), direccion: 'Otra dirección cualquiera 1' }, 'no', CH_CON_DIR],
  [`${G} · verificar`, 'El admin corrige el texto SIN marca (reemplaza el documento): la verificación se anula', 'admin', 'set', CHD, DIR({ direccion: 'Av. Corregida 100, Lote 1' }), 'ok', CH_VERIFICADA],
  [`${G} · verificar`, 'El admin NO deja la marca dentro de una corrección de texto (set con marca)', 'admin', 'set', CHD, { ...DIR({ direccion: 'Av. Corregida 100, Lote 1' }), ...MARCA() }, 'no', CH_CON_DIR],
  [`${G} · verificar`, 'El admin borra una dirección', 'admin', 'delete', CHD, null, 'ok', CH_CON_DIR],
  [`${G} · verificar`, 'El dueño NO borra su dirección', 'bob', 'delete', CHD, null, 'no', CH_CON_DIR],
  [`${G} · verificar`, 'Otro vecino NO borra una dirección ajena', 'alice', 'delete', CHD, null, 'no', CH_CON_DIR],

  // ===== Aprobar: exige la marca de verificación EN LA MISMA OPERACIÓN =====
  [`${G} · aprobar`, 'Chofer: aprobar + marca en la misma transacción', 'admin', 'tx', CH, aprobar(CH), 'ok', CH_CON_DIR],
  [`${G} · aprobar`, 'Chofer: aprobar escrito en minúscula («aprobado») + marca', 'admin', 'tx', CH, aprobar(CH, 'aprobado'), 'ok', CH_CON_DIR],
  [`${G} · aprobar`, 'Vendedor: aprobar + marca en la misma transacción', 'admin', 'tx', VE, aprobar(VE, 'aprobado'), 'ok', VE_CON_DIR],
  [`${G} · aprobar`, 'El admin con Google también aprueba con la marca', 'adminGoogle', 'tx', CH, [[CH, { estado: 'Aprobado' }, 'update'], [CHD, MARCA({ verificadaPor: 'admin2' }), 'update']], 'ok', CH_CON_DIR],
  [`${G} · aprobar`, 'Chofer: aprobar SIN tocar la dirección NO', 'admin', 'update', CH, { estado: 'Aprobado' }, 'no', CH_CON_DIR],
  [`${G} · aprobar`, 'Vendedor: aprobar SIN tocar la dirección NO', 'admin', 'update', VE, { estado: 'aprobado' }, 'no', VE_CON_DIR],
  [`${G} · aprobar`, 'Aprobar una solicitud ANTIGUA sin documento de dirección NO («Falta la dirección»)', 'admin', 'update', CH, { estado: 'Aprobado' }, 'no', CH_PEND],
  [`${G} · aprobar`, 'Aprobar una solicitud antigua de vendedor sin dirección NO', 'admin', 'update', VE, { estado: 'aprobado' }, 'no', VE_PEND],
  [`${G} · aprobar`, 'Aprobar con una verificación de HACE UNA HORA (sin volver a marcar) NO', 'admin', 'update', CH, { estado: 'Aprobado' }, 'no', CH_VERIFICADA],
  [`${G} · aprobar`, 'Aprobar con la marca de otro admin (uid ajeno) NO', 'admin', 'tx', CH, [[CH, { estado: 'Aprobado' }, 'update'], [CHD, MARCA({ verificadaPor: 'otro-admin' }), 'update']], 'no', CH_CON_DIR],
  [`${G} · aprobar`, 'Aprobar con la marca de la hora del cliente NO', 'admin', 'tx', CH, [[CH, { estado: 'Aprobado' }, 'update'], [CHD, MARCA({ verificadaEn: new Date() }), 'update']], 'no', CH_CON_DIR],
  [`${G} · aprobar`, 'El dueño NO se aprueba a sí mismo (aunque marque)', 'bob', 'tx', CH, [[CH, { estado: 'Aprobado' }, 'update'], [CHD, MARCA({ verificadaPor: 'bob' }), 'update']], 'no', CH_CON_DIR],
  [`${G} · aprobar`, 'Rechazar una solicitud antigua SIN dirección sí', 'admin', 'update', CH, { estado: 'Rechazado', resueltoEn: SV }, 'ok', CH_PEND],
  [`${G} · aprobar`, 'Rechazar una solicitud de vendedor sin dirección sí', 'admin', 'update', VE, { estado: 'Rechazado', resueltoEn: SV }, 'ok', VE_PEND],
  [`${G} · aprobar`, 'Volver una solicitud a Pendiente sí (admin)', 'admin', 'update', CH, { estado: 'Pendiente' }, 'ok', { [CH]: { uid: 'bob', estado: 'Rechazado' } }],
  [`${G} · aprobar`, 'Editar otro campo de una solicitud YA aprobada (sin cambiar de estado) sí', 'admin', 'update', CH, { placa: 'ZZ-9' }, 'ok', { [CH]: { uid: 'bob', estado: 'Aprobado' } }],
  [`${G} · aprobar`, 'Aprobar de nuevo una ya aprobada (mismo estado) no exige marca', 'admin', 'update', CH, { estado: 'Aprobado' }, 'ok', { [CH]: { uid: 'bob', estado: 'Aprobado' } }],
  [`${G} · aprobar`, 'El dueño vuelve a Pendiente su solicitud rechazada sí (como hoy)', 'bob', 'update', CH, { estado: 'Pendiente' }, 'ok', { [CH]: { uid: 'bob', estado: 'Rechazado' }, [CHD]: DIR() }],
  [`${G} · aprobar`, 'Otro vecino NO aprueba', 'alice', 'tx', CH, aprobar(CH), 'no', CH_CON_DIR],
];

module.exports = { casos };
