// Casos de reglas del REGISTRO CON GOOGLE (spec 026, decisiones 0020 y 0021). Los consume functions/test/firestore.rules.test.js.
// Formato de cada caso: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato: sdd/specs/026-registro-con-google/plan-seguridad.md. El registro es UN LOTE de 3 escrituras (operación `tx`):
//   dnis/{dni}  +  users/{uid}  +  users/{uid}/privado/datos
// Identidades (ver dbFor): alice y bob = vecinos con perfil, datos privados y DNI reservado (11111111 y 22222222); nuevo1, nuevo2 = cuentas
// de Google SIN perfil; sinperfil = idem; noverif = Google con el correo SIN verificar; pwd = perfil con sesión de CORREO Y CONTRASEÑA;
// pwdnuevo = correo y contraseña sin perfil; admin = administrador con correo y contraseña; adminGoogle = administrador con Google.
const { firestore } = require('firebase/compat/app');

const SV = firestore.FieldValue.serverTimestamp();
const hace = (ms) => new Date(Date.now() - ms);
const T = (n) => 'x'.repeat(n);
const G = 'Registro con Google';

const datos = (who, o = {}) => ({ dni: '12345678', telefono: '987654321', correo: `${who}@example.com`, avisoVersion: 1, avisoEn: SV, ...o });
const perfil = (who, o = {}) => ({ uid: who, nombre: 'Nueva Vecina', fechaRegistro: SV, ...o });
const reserva = (who, o = {}) => ({ uid: who, creadoEn: SV, ...o });
// Lote de registro de `who`; cada pieza se puede reemplazar (p, d, n) y el DNI cambiar.
const registro = (who = 'nuevo1', { p, d, n, dni = '12345678' } = {}) => [
  [`dnis/${dni}`, n || reserva(who)],
  [`users/${who}`, p || perfil(who)],
  [`users/${who}/privado/datos`, d || datos(who, { dni })],
];
const sin = (lote, i) => lote.filter((_, k) => k !== i);
const RUTA = 'users/nuevo1';
const TOKEN = (o = {}) => ({ fcmToken: T(163), actualizadoEn: SV, ...o });
const sinKey = (o, k) => { const c = { ...o }; delete c[k]; return c; };

const casos = [
  // ===== El registro correcto =====
  [`${G} · registro`, 'Vecino nuevo con Google se registra (lote de 3: DNI, perfil y datos privados)', 'nuevo1', 'tx', RUTA, registro(), 'ok'],
  [`${G} · registro`, 'DNI con ceros a la izquierda (00000001) vale', 'nuevo1', 'tx', RUTA, registro('nuevo1', { dni: '00000001' }), 'ok'],
  [`${G} · registro`, 'Teléfono 900000000 vale (empieza por 9)', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { telefono: '900000000' }) }), 'ok'],
  [`${G} · registro`, 'Versión del aviso 2 vale', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { avisoVersion: 2 }) }), 'ok'],
  [`${G} · registro`, 'Perfil con los campos opcionales de la app (bio) vale', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { bio: 'Hola' }) }), 'ok'],
  [`${G} · registro`, 'Perfil con `fcmToken` NO (el token va aparte, en users/{uid}/dispositivo/fcm)', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { bio: 'Hola', fcmToken: 'tok' }) }), 'no'],
  [`${G} · registro`, 'Un segundo vecino se registra con otro DNI', 'nuevo2', 'tx', 'users/nuevo2', registro('nuevo2', { dni: '87654321' }), 'ok'],

  // ===== Quién puede registrarse: solo Google =====
  [`${G} · proveedor`, 'Cuenta de correo y contraseña SIN perfil NO se registra', 'pwdnuevo', 'tx', 'users/pwdnuevo', registro('pwdnuevo'), 'no'],
  [`${G} · proveedor`, 'Sin sesión NO se registra', 'anon', 'tx', RUTA, registro(), 'no'],
  [`${G} · proveedor`, 'Cuenta de correo con perfil NO escribe un reporte (active() exige Google)', 'pwd', 'set', 'reportes/rp1', { reportedBy: 'pwd', motivo: 'x' }, 'no'],
  [`${G} · proveedor`, 'Cuenta de correo con perfil NO edita su perfil', 'pwd', 'update', 'users/pwd', { bio: 'hola' }, 'no'],
  [`${G} · proveedor`, 'La misma cuenta con Google SÍ edita su perfil (control)', 'alice', 'update', 'users/alice', { bio: 'hola' }, 'ok'],
  [`${G} · proveedor`, 'Cuenta de correo con perfil NO escribe en la bandeja de otro (notificación)', 'pwd', 'set', 'users/alice/notificaciones/nx', { titulo: 'x', descripcion: 'y', leida: false, tipo: 'comunidad', timestamp: 1 }, 'no'],
  [`${G} · proveedor`, 'Cuenta de Google con perfil SÍ escribe un reporte (control)', 'alice', 'set', 'reportes/rp1', { reportedBy: 'alice', motivo: 'x' }, 'ok'],

  // ===== Sin perfil completo no hay active() =====
  [`${G} · sin perfil`, 'Cuenta de Google SIN perfil NO escribe un reporte', 'sinperfil', 'set', 'reportes/rp1', { reportedBy: 'sinperfil', motivo: 'x' }, 'no'],
  [`${G} · sin perfil`, 'Cuenta de Google SIN perfil NO edita un perfil (ni el suyo, que no existe)', 'sinperfil', 'update', 'users/sinperfil', { bio: 'x' }, 'no'],
  [`${G} · sin perfil`, 'Cuenta de Google SIN perfil NO escribe en la bandeja de otro', 'sinperfil', 'set', 'users/alice/notificaciones/nx', { titulo: 'x', descripcion: 'y', leida: false, tipo: 'comunidad', timestamp: 1 }, 'no'],
  [`${G} · sin perfil`, 'Cuenta de Google SIN perfil NO envía una solicitud de chofer', 'sinperfil', 'tx', 'solicitudes_chofer/sinperfil', [['solicitudes_chofer/sinperfil', { uid: 'sinperfil', estado: 'Pendiente' }], ['solicitudes_chofer/sinperfil/documentos/direccion', { direccion: 'Jirón Los Pinos 123', referencia: '' }]], 'no'],
  [`${G} · sin perfil`, 'Cuenta de Google SIN perfil NO crea datos privados sueltos', 'sinperfil', 'set', 'users/sinperfil/privado/datos', datos('sinperfil'), 'no'],
  [`${G} · sin perfil`, 'Cuenta de Google SIN perfil SÍ puede LEER lo público (como hoy: cualquier sesión lee)', 'sinperfil', 'get', 'users/alice', null, 'ok'],
  [`${G} · sin perfil`, 'Vecino suspendido sigue sin escribir (control)', 'susp', 'set', 'reportes/rp2', { reportedBy: 'susp', motivo: 'x' }, 'no'],

  // ===== El lote debe estar completo (los tres se exigen entre sí) =====
  [`${G} · lote`, 'Sin el documento del DNI NO', 'nuevo1', 'tx', RUTA, sin(registro(), 0), 'no'],
  [`${G} · lote`, 'Sin el perfil NO', 'nuevo1', 'tx', RUTA, sin(registro(), 1), 'no'],
  [`${G} · lote`, 'Sin los datos privados NO', 'nuevo1', 'tx', RUTA, sin(registro(), 2), 'no'],
  [`${G} · lote`, 'Solo el perfil, suelto, NO', 'nuevo1', 'set', RUTA, perfil('nuevo1'), 'no'],
  [`${G} · lote`, 'Solo el documento del DNI, suelto, NO (la cuenta no tiene perfil ni datos)', 'nuevo1', 'set', 'dnis/12345678', reserva('nuevo1'), 'no'],
  [`${G} · lote`, 'Solo los datos privados, sueltos, NO', 'nuevo1', 'set', 'users/nuevo1/privado/datos', datos('nuevo1'), 'no'],
  [`${G} · lote`, 'El DNI del documento `dnis` distinto del de los datos privados NO', 'nuevo1', 'tx', RUTA, [['dnis/12345678', reserva('nuevo1')], [RUTA, perfil('nuevo1')], ['users/nuevo1/privado/datos', datos('nuevo1', { dni: '12345679' })]], 'no'],
  [`${G} · lote`, 'El documento del DNI a nombre de otra cuenta NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { n: reserva('nuevo2') }), 'no'],
  [`${G} · lote`, 'El perfil con el uid de otra cuenta NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { uid: 'nuevo2' }) }), 'no'],
  [`${G} · lote`, 'Crear el perfil y los datos de OTRA cuenta NO', 'nuevo1', 'tx', 'users/nuevo2', [['dnis/12345678', reserva('nuevo2')], ['users/nuevo2', perfil('nuevo2')], ['users/nuevo2/privado/datos', datos('nuevo2')]], 'no'],

  // ===== DNI único =====
  [`${G} · DNI único`, 'Registrarse con un DNI que YA tiene cuenta (11111111, de Alice) NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { dni: '11111111' }), 'no'],
  [`${G} · DNI único`, 'Dos registros seguidos con el mismo DNI: el segundo NO (el primero ya está en la base)', 'nuevo2', 'tx', 'users/nuevo2', registro('nuevo2', { dni: '12345678' }), 'no', { 'dnis/12345678': { uid: 'nuevo1', creadoEn: hace(60000) } }],
  [`${G} · DNI único`, 'Un vecino con perfil NO reclama un segundo DNI creando otro documento', 'alice', 'set', 'dnis/12345678', reserva('alice'), 'no'],
  [`${G} · DNI único`, 'Un vecino con perfil NO repite el registro con otro DNI', 'alice', 'tx', 'users/alice', [['dnis/12345678', reserva('alice')], ['users/alice', perfil('alice')], ['users/alice/privado/datos', datos('alice')]], 'no'],
  [`${G} · DNI único`, 'Nadie reemplaza el documento de un DNI (ni su dueña)', 'alice', 'set', 'dnis/11111111', reserva('alice'), 'no'],
  [`${G} · DNI único`, 'Nadie actualiza el documento de un DNI (ni su dueña)', 'alice', 'update', 'dnis/11111111', { uid: 'alice' }, 'no'],
  [`${G} · DNI único`, 'Ni el admin actualiza un documento de DNI', 'admin', 'update', 'dnis/11111111', { uid: 'bob' }, 'no'],
  [`${G} · DNI único`, 'La dueña NO borra su documento de DNI', 'alice', 'delete', 'dnis/11111111', null, 'no'],
  [`${G} · DNI único`, 'Otro vecino NO borra el DNI ajeno', 'bob', 'delete', 'dnis/11111111', null, 'no'],
  [`${G} · DNI único`, '«LIBERAR DNI»: el admin (correo y contraseña) borra un documento de DNI', 'admin', 'delete', 'dnis/11111111', null, 'ok'],
  [`${G} · DNI único`, '«Liberar DNI» también lo puede hacer un admin con Google', 'adminGoogle', 'delete', 'dnis/11111111', null, 'ok'],
  [`${G} · DNI único`, 'Tras liberar un DNI, otra cuenta puede registrarse con él', 'nuevo1', 'tx', RUTA, registro('nuevo1', { dni: '33333333' }), 'ok'],
  [`${G} · DNI único`, 'Los vecinos NO leen documentos de DNI (la app no pregunta si un DNI existe): ni el propio', 'alice', 'get', 'dnis/11111111', null, 'no'],
  [`${G} · DNI único`, 'Otro vecino NO lee el DNI ajeno', 'bob', 'get', 'dnis/11111111', null, 'no'],
  [`${G} · DNI único`, 'Una cuenta de Google sin perfil NO lee documentos de DNI', 'sinperfil', 'get', 'dnis/11111111', null, 'no'],
  [`${G} · DNI único`, 'Sin sesión NO lee documentos de DNI', 'anon', 'get', 'dnis/11111111', null, 'no'],
  [`${G} · DNI único`, 'Nadie lista los DNI (vecino)', 'alice', 'list', 'dnis', null, 'no'],
  [`${G} · DNI único`, 'El admin lee un documento de DNI', 'admin', 'get', 'dnis/11111111', null, 'ok'],
  [`${G} · DNI único`, 'El admin lista los DNI', 'admin', 'list', 'dnis', null, 'ok'],

  // ===== Forma del documento de DNI =====
  ...['1234567', '123456789', 'abcdefgh', '1234 678', '12.345.67'].map((id) => [`${G} · forma DNI`, `Documento de DNI con id «${id}» NO`, 'nuevo1', 'tx', RUTA, [[`dnis/${id}`, reserva('nuevo1')], [RUTA, perfil('nuevo1')], ['users/nuevo1/privado/datos', datos('nuevo1', { dni: id })]], 'no']),
  [`${G} · forma DNI`, 'Documento de DNI con `creadoEn` del reloj del cliente NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { n: reserva('nuevo1', { creadoEn: new Date() }) }), 'no'],
  [`${G} · forma DNI`, 'Documento de DNI con un campo de más NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { n: reserva('nuevo1', { nombre: 'x' }) }), 'no'],
  [`${G} · forma DNI`, 'Documento de DNI sin `uid` NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { n: sinKey(reserva('nuevo1'), 'uid') }), 'no'],
  [`${G} · forma DNI`, 'Documento de DNI sin `creadoEn` NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { n: sinKey(reserva('nuevo1'), 'creadoEn') }), 'no'],

  // ===== Forma de los datos privados del registro =====
  ...['dni', 'telefono', 'correo', 'avisoVersion', 'avisoEn'].map((k) => [`${G} · datos`, `Datos privados sin «${k}» NO`, 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: sinKey(datos('nuevo1'), k) }), 'no']),
  [`${G} · datos`, 'Datos privados con un campo de más NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { direccion: 'Calle 1' }) }), 'no'],
  ...['1234567', '123456789', '1234567a', '12 34567'].map((v) => [`${G} · datos`, `DNI «${v}» en los datos NO`, 'nuevo1', 'tx', RUTA, [[`dnis/12345678`, reserva('nuevo1')], [RUTA, perfil('nuevo1')], ['users/nuevo1/privado/datos', datos('nuevo1', { dni: v })]], 'no']),
  [`${G} · datos`, 'DNI numérico (no texto) en los datos NO', 'nuevo1', 'tx', RUTA, [['dnis/12345678', reserva('nuevo1')], [RUTA, perfil('nuevo1')], ['users/nuevo1/privado/datos', datos('nuevo1', { dni: 12345678 })]], 'no'],
  ...['98765432', '9876543210', '887654321', '98765432a', '+51987654321', '987 654 321', ''].map((v) => [`${G} · datos`, `Teléfono «${v}» NO`, 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { telefono: v }) }), 'no']),
  [`${G} · datos`, 'Teléfono numérico (no texto) NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { telefono: 987654321 }) }), 'no'],
  [`${G} · datos`, 'Correo distinto del de la sesión de Google NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { correo: 'otra@example.com' }) }), 'no'],
  [`${G} · datos`, 'Correo vacío NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { correo: '' }) }), 'no'],
  [`${G} · datos`, 'Cuenta de Google con el correo SIN verificar NO se registra', 'noverif', 'tx', 'users/noverif', registro('noverif'), 'no'],
  [`${G} · datos`, 'avisoVersion 0 NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { avisoVersion: 0 }) }), 'no'],
  [`${G} · datos`, 'avisoVersion 1001 NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { avisoVersion: 1001 }) }), 'no'],
  [`${G} · datos`, 'avisoVersion decimal NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { avisoVersion: 1.5 }) }), 'no'],
  [`${G} · datos`, 'avisoVersion como texto NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { avisoVersion: '1' }) }), 'no'],
  [`${G} · datos`, 'avisoEn del reloj del cliente NO (el consentimiento lleva la hora del servidor)', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { avisoEn: new Date() }) }), 'no'],
  [`${G} · datos`, 'avisoEn como número NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { d: datos('nuevo1', { avisoEn: 1700000000000 }) }), 'no'],

  // ===== Forma del perfil del registro =====
  [`${G} · perfil`, 'Nombre de 1 carácter NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { nombre: 'A' }) }), 'no'],
  [`${G} · perfil`, 'Nombre de 2 caracteres vale', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { nombre: 'Ana' }) }), 'ok'],
  [`${G} · perfil`, 'Nombre de 80 caracteres vale', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { nombre: T(80) }) }), 'ok'],
  [`${G} · perfil`, 'Nombre de 81 caracteres NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { nombre: T(81) }) }), 'no'],
  [`${G} · perfil`, 'Sin nombre NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: sinKey(perfil('nuevo1'), 'nombre') }), 'no'],
  [`${G} · perfil`, 'Nombre que no es texto NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { nombre: 12 }) }), 'no'],
  [`${G} · perfil`, 'Sin `uid` en el perfil NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: sinKey(perfil('nuevo1'), 'uid') }), 'no'],
  ...['esAdmin', 'esVendedor', 'esChofer', 'suspendido'].map((k) => [`${G} · perfil`, `Perfil que nace con «${k}: true» NO`, 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { [k]: true }) }), 'no']),
  [`${G} · perfil`, 'Perfil que nace con un vencimiento de membresía NO', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { venceTaxi: new Date() }) }), 'no'],
  [`${G} · perfil`, 'Perfil con `dni` o `telefono` públicos NO (spec 010)', 'nuevo1', 'tx', RUTA, registro('nuevo1', { p: perfil('nuevo1', { telefono: '987654321' }) }), 'no'],

  // ===== El admin NO queda fuera (decisión 0021): entra con correo y contraseña =====
  [`${G} · admin`, 'Admin con correo y contraseña escribe una noticia', 'admin', 'set', 'noticias/nx', { titulo: 'x' }, 'ok'],
  [`${G} · admin`, 'Admin con correo y contraseña edita appConfig', 'admin', 'set', 'appConfig/home', { frase: 'Hola' }, 'ok'],
  [`${G} · admin`, 'Admin con correo y contraseña suspende a un vecino', 'admin', 'update', 'users/alice', { suspendido: true }, 'ok'],
  [`${G} · admin`, 'Admin con correo y contraseña escribe una notificación a un vecino', 'admin', 'set', 'users/alice/notificaciones/nx', { titulo: 'x', descripcion: 'y', leida: false, tipo: 'comunidad', timestamp: 1 }, 'ok'],
  [`${G} · admin`, 'Admin con correo y contraseña lee los datos privados de un vecino', 'admin', 'get', 'users/alice/privado/datos', null, 'ok'],
  [`${G} · admin`, 'Admin con correo y contraseña lista los datos privados (búsqueda por grupo)', 'admin', 'cgroup', 'privado', null, 'ok'],
  [`${G} · admin`, 'Admin con correo y contraseña lee los reportes de la app', 'admin', 'list', 'reportes_app', null, 'ok'],
  [`${G} · admin`, 'Admin con correo y contraseña publica una versión (appConfig/version)', 'admin', 'set', 'appConfig/version', { versionCode: 26112501, versionName: '1.1', apkUrl: 'https://ejemplo.com/a.apk', sha256: 'a'.repeat(64), minimaVersionCode: 0, notas: '', tamanoBytes: 1000 }, 'ok'],
  [`${G} · admin`, 'Admin con Google también escribe una noticia', 'adminGoogle', 'set', 'noticias/nx', { titulo: 'x' }, 'ok'],
  [`${G} · admin`, 'Admin con Google también lee los datos privados', 'adminGoogle', 'get', 'users/alice/privado/datos', null, 'ok'],
  [`${G} · admin`, 'Un vecino (Google) NO escribe noticias (control)', 'alice', 'set', 'noticias/nx', { titulo: 'x' }, 'no'],
  [`${G} · admin`, 'Una cuenta de correo SIN el claim `admin` NO escribe noticias', 'pwd', 'set', 'noticias/nx', { titulo: 'x' }, 'no'],

  // ===== Datos privados: lectura y edición =====
  [`${G} · edición`, 'El dueño lee sus datos privados', 'alice', 'get', 'users/alice/privado/datos', null, 'ok'],
  [`${G} · edición`, 'Otro vecino NO lee los datos privados', 'bob', 'get', 'users/alice/privado/datos', null, 'no'],
  [`${G} · edición`, 'El dueño cambia su teléfono (formato válido)', 'alice', 'update', 'users/alice/privado/datos', { telefono: '922222222' }, 'ok'],
  [`${G} · edición`, 'El dueño NO pone un teléfono de 8 dígitos', 'alice', 'update', 'users/alice/privado/datos', { telefono: '92222222' }, 'no'],
  [`${G} · edición`, 'El dueño NO pone un teléfono que no empieza por 9', 'alice', 'update', 'users/alice/privado/datos', { telefono: '822222222' }, 'no'],
  [`${G} · edición`, 'El dueño NO cambia su correo', 'alice', 'update', 'users/alice/privado/datos', { correo: 'otra@example.com' }, 'no'],
  [`${G} · edición`, 'El dueño NO cambia la hora de su consentimiento', 'alice', 'update', 'users/alice/privado/datos', { avisoEn: SV }, 'no'],
  [`${G} · edición`, 'El dueño NO baja la versión del aviso', 'alice', 'update', 'users/alice/privado/datos', { avisoVersion: 0, avisoEn: SV }, 'no'],
  [`${G} · edición`, 'El dueño acepta una versión NUEVA del aviso (sube la versión con la hora del servidor)', 'alice', 'update', 'users/alice/privado/datos', { avisoVersion: 2, avisoEn: SV }, 'ok'],
  [`${G} · edición`, 'Subir la versión del aviso con una hora del cliente NO', 'alice', 'update', 'users/alice/privado/datos', { avisoVersion: 2, avisoEn: new Date() }, 'no'],
  [`${G} · edición`, 'Subir la versión del aviso sin cambiar la hora NO', 'alice', 'update', 'users/alice/privado/datos', { avisoVersion: 2 }, 'no'],
  [`${G} · edición`, 'El dueño NO borra sus datos privados', 'alice', 'delete', 'users/alice/privado/datos', null, 'no'],
  [`${G} · edición`, 'El dueño NO cambia su DNI mientras siga reservado', 'alice', 'update', 'users/alice/privado/datos', { dni: '99999999' }, 'no'],
  [`${G} · edición`, 'El dueño NO cambia su DNI aunque cree otro documento de DNI (el anterior sigue reservado)', 'alice', 'tx', 'users/alice/privado/datos', [['users/alice/privado/datos', { dni: '99999999' }, 'update'], ['dnis/99999999', reserva('alice')]], 'no'],
  [`${G} · edición`, 'Una cuenta de correo con perfil NO edita sus datos privados', 'pwd', 'update', 'users/pwd/privado/datos', { telefono: '922222222' }, 'no', { 'users/pwd/privado/datos': { dni: '77777777', telefono: '977777777', correo: 'pwd@example.com', avisoVersion: 1, avisoEn: hace(1000) } }],

  // ===== «Liberar DNI» y volver a poner el DNI =====
  [`${G} · liberar`, 'Con el DNI LIBERADO el vecino pone un DNI nuevo (cambia `dni` y reclama el documento nuevo en el mismo lote)', 'carl', 'tx', 'users/carl/privado/datos', [['users/carl/privado/datos', { dni: '34343434' }, 'update'], ['dnis/34343434', reserva('carl')]], 'ok', { 'users/carl/privado/datos': { dni: '33333333', telefono: '933333333', correo: 'carl@example.com', avisoVersion: 1, avisoEn: hace(1000) } }],
  [`${G} · liberar`, 'Con el DNI liberado, cambiar `dni` SIN reclamar el nuevo NO', 'carl', 'update', 'users/carl/privado/datos', { dni: '34343434' }, 'no', { 'users/carl/privado/datos': { dni: '33333333', telefono: '933333333', correo: 'carl@example.com', avisoVersion: 1, avisoEn: hace(1000) } }],
  [`${G} · liberar`, 'Reclamar un documento nuevo SIN cambiar `dni` en los datos NO', 'carl', 'set', 'dnis/34343434', reserva('carl'), 'no', { 'users/carl/privado/datos': { dni: '33333333', telefono: '933333333', correo: 'carl@example.com', avisoVersion: 1, avisoEn: hace(1000) } }],
  [`${G} · liberar`, 'Si el DNI anterior sigue reservado, NO se puede reclamar otro', 'carl', 'tx', 'users/carl/privado/datos', [['users/carl/privado/datos', { dni: '34343434' }, 'update'], ['dnis/34343434', reserva('carl')]], 'no', { 'users/carl/privado/datos': { dni: '33333333', telefono: '933333333', correo: 'carl@example.com', avisoVersion: 1, avisoEn: hace(1000) }, 'dnis/33333333': { uid: 'carl', creadoEn: hace(1000) } }],
  [`${G} · liberar`, 'Reclamar un DNI que ya tiene otra cuenta NO (aunque el propio esté liberado)', 'carl', 'tx', 'users/carl/privado/datos', [['users/carl/privado/datos', { dni: '22222222' }, 'update'], ['dnis/22222222', reserva('carl')]], 'no', { 'users/carl/privado/datos': { dni: '33333333', telefono: '933333333', correo: 'carl@example.com', avisoVersion: 1, avisoEn: hace(1000) } }],
  [`${G} · liberar`, 'Reclamar el documento de DNI a nombre de otra cuenta NO', 'carl', 'tx', 'users/carl/privado/datos', [['users/carl/privado/datos', { dni: '34343434' }, 'update'], ['dnis/34343434', reserva('bob')]], 'no', { 'users/carl/privado/datos': { dni: '33333333', telefono: '933333333', correo: 'carl@example.com', avisoVersion: 1, avisoEn: hace(1000) } }],
  [`${G} · liberar`, 'Reclamar un DNI con formato inválido NO', 'carl', 'tx', 'users/carl/privado/datos', [['users/carl/privado/datos', { dni: '3434' }, 'update'], ['dnis/3434', reserva('carl')]], 'no', { 'users/carl/privado/datos': { dni: '33333333', telefono: '933333333', correo: 'carl@example.com', avisoVersion: 1, avisoEn: hace(1000) } }],

  // ===== «Corregir teléfono» (admin) =====
  [`${G} · corregir teléfono`, 'El admin corrige el teléfono de un vecino (solo ese campo)', 'admin', 'update', 'users/alice/privado/datos', { telefono: '955555555' }, 'ok'],
  [`${G} · corregir teléfono`, 'El admin con Google también lo corrige', 'adminGoogle', 'update', 'users/alice/privado/datos', { telefono: '955555555' }, 'ok'],
  [`${G} · corregir teléfono`, 'El admin NO pone un teléfono con formato inválido', 'admin', 'update', 'users/alice/privado/datos', { telefono: '12345' }, 'no'],
  [`${G} · corregir teléfono`, 'El admin NO cambia el DNI de un vecino (se corrige liberándolo)', 'admin', 'update', 'users/alice/privado/datos', { dni: '99999999' }, 'no'],
  [`${G} · corregir teléfono`, 'El admin NO cambia el correo', 'admin', 'update', 'users/alice/privado/datos', { correo: 'otra@example.com' }, 'no'],
  [`${G} · corregir teléfono`, 'El admin NO toca el consentimiento', 'admin', 'update', 'users/alice/privado/datos', { avisoVersion: 5, avisoEn: SV }, 'no'],
  [`${G} · corregir teléfono`, 'El admin NO cambia teléfono y DNI a la vez', 'admin', 'update', 'users/alice/privado/datos', { telefono: '955555555', dni: '99999999' }, 'no'],
  [`${G} · corregir teléfono`, 'El admin NO crea datos privados de otro', 'admin', 'set', 'users/nuevo1/privado/datos', datos('nuevo1'), 'no'],
  [`${G} · corregir teléfono`, 'El admin borra datos privados (como hoy)', 'admin', 'delete', 'users/alice/privado/datos', null, 'ok'],
  [`${G} · corregir teléfono`, 'Un vecino NO corrige el teléfono de otro', 'bob', 'update', 'users/alice/privado/datos', { telefono: '955555555' }, 'no'],

  // ===== Token de notificaciones (decisión 0023): fuera del perfil público, en users/{uid}/dispositivo/fcm =====
  [`${G} · token`, 'El dueño guarda su token (fcmToken + hora del servidor)', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN(), 'ok'],
  [`${G} · token`, 'El dueño actualiza su token', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ fcmToken: T(200) }), 'ok', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'Token de 20 caracteres vale', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ fcmToken: T(20) }), 'ok'],
  [`${G} · token`, 'Token de 4096 caracteres vale', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ fcmToken: T(4096) }), 'ok'],
  [`${G} · token`, 'Token de 19 caracteres NO', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ fcmToken: T(19) }), 'no'],
  [`${G} · token`, 'Token de 4097 caracteres NO', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ fcmToken: T(4097) }), 'no'],
  [`${G} · token`, 'Token que no es texto NO', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ fcmToken: 12345 }), 'no'],
  [`${G} · token`, 'Token con un campo de más NO', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ extra: 1 }), 'no'],
  [`${G} · token`, 'Token sin la hora NO', 'alice', 'set', 'users/alice/dispositivo/fcm', { fcmToken: T(163) }, 'no'],
  [`${G} · token`, 'Token con la hora del reloj del cliente NO', 'alice', 'set', 'users/alice/dispositivo/fcm', TOKEN({ actualizadoEn: new Date() }), 'no'],
  [`${G} · token`, 'Otro vecino NO escribe el token ajeno', 'bob', 'set', 'users/alice/dispositivo/fcm', TOKEN(), 'no'],
  [`${G} · token`, 'Una cuenta de correo y contraseña NO guarda token', 'pwd', 'set', 'users/pwd/dispositivo/fcm', TOKEN(), 'no'],
  [`${G} · token`, 'Una cuenta de Google SIN perfil NO guarda token (hay que reintentar tras el registro)', 'sinperfil', 'set', 'users/sinperfil/dispositivo/fcm', TOKEN(), 'no'],
  [`${G} · token`, 'Un vecino suspendido NO guarda token', 'susp', 'set', 'users/susp/dispositivo/fcm', TOKEN(), 'no'],
  [`${G} · token`, 'Sin sesión NO guarda token', 'anon', 'set', 'users/alice/dispositivo/fcm', TOKEN(), 'no'],
  [`${G} · token`, 'El dueño lee su token', 'alice', 'get', 'users/alice/dispositivo/fcm', null, 'ok', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'Otro vecino NO lee el token ajeno', 'bob', 'get', 'users/alice/dispositivo/fcm', null, 'no', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'Ni el admin lee tokens desde las reglas (las Functions usan el SDK de administración)', 'admin', 'get', 'users/alice/dispositivo/fcm', null, 'no', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'Sin sesión NO lee tokens', 'anon', 'get', 'users/alice/dispositivo/fcm', null, 'no', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'Nadie lista los tokens (vecino)', 'alice', 'cgroup', 'dispositivo', null, 'no', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'El dueño borra su token', 'alice', 'delete', 'users/alice/dispositivo/fcm', null, 'ok', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'El admin borra un token', 'admin', 'delete', 'users/alice/dispositivo/fcm', null, 'ok', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'Otro vecino NO borra el token ajeno', 'bob', 'delete', 'users/alice/dispositivo/fcm', null, 'no', { 'users/alice/dispositivo/fcm': { fcmToken: T(163), actualizadoEn: hace(60000) } }],
  [`${G} · token`, 'Solo existe el documento «fcm» (otro id denegado)', 'alice', 'set', 'users/alice/dispositivo/otro', TOKEN(), 'no'],
  [`${G} · token`, 'El perfil público NO admite añadir \`fcmToken\` (editar)', 'alice', 'update', 'users/alice', { fcmToken: T(163) }, 'no'],
  [`${G} · token`, 'Un perfil viejo con \`fcmToken\` puede quitárselo (limpieza)', 'alice', 'update', 'users/alice', { fcmToken: firestore.FieldValue.delete() }, 'ok', { 'users/alice': { uid: 'alice', nombre: 'Alice', esVendedor: false, esChofer: false, bio: '', fcmToken: T(163) } }],
  [`${G} · token`, 'Un perfil viejo con \`fcmToken\` NO lo cambia a otro valor', 'alice', 'update', 'users/alice', { fcmToken: T(170) }, 'no', { 'users/alice': { uid: 'alice', nombre: 'Alice', esVendedor: false, esChofer: false, bio: '', fcmToken: T(163) } }],
];

module.exports = { casos };
