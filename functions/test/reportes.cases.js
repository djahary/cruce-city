// Casos de reglas de los REPORTES DE PROBLEMAS de la app (spec 025). Los consume functions/test/firestore.rules.test.js.
// Formato de cada caso: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato de campos: sdd/specs/025-reportes-de-problemas/plan-seguridad.md. Crear un reporte = TRANSACCIÓN (operación `tx`) con el
// reporte + `reportes_app_limite/{uid}` (+ la captura si hay), como lo hará la app. Identidades de la semilla: alice y bob (vecinos con
// `nombre`), susp (suspendido), admin (uid admin1), anon.
const { firestore } = require('firebase/compat/app');

const SV = firestore.FieldValue.serverTimestamp();
const MIN = 60 * 1000;
const hace = (ms) => new Date(Date.now() - ms);
// Ventana móvil de 24 h (decisión 0018, adenda): ningún caso depende de la hora del día ni de fechas de calendario. Las edades se calculan
// al cargar el archivo; los márgenes (2 h, 23 h 50 min, 24 h 10 min, 25 h) toleran una suite de hasta ~10 minutos.
const H = 60 * MIN;
const DESDE_DENTRO = hace(2 * H);               // ventana abierta hace 2 h
const DESDE_BORDE = hace(23 * H + 50 * MIN);    // 23 h 50 min: casi al final, sigue dentro
const DESDE_JUSTO_VENCIDA = hace(24 * H + 10 * MIN); // 24 h 10 min: recién vencida
const DESDE_VENCIDA = hace(25 * H);             // vencida hace rato
const T = (n) => 'x'.repeat(n);
const TOPE = 200000; // tope de la captura de un reporte (decisión 0018); antes 300 000

const R = (cambios = {}) => ({
  uid: 'alice', nombre: 'Alice', categoria: 'tienda', descripcion: 'No me carga la lista de productos de la tienda.',
  appVersionName: '1.1', appVersionCode: 26112501, androidSdk: 34, modelo: 'Samsung SM-A135M',
  tieneCaptura: false, estado: 'nuevo', creadoEn: SV, ...cambios,
});
const CAMPOS = Object.keys(R());
const sin = (k) => { const o = R(); delete o[k]; return o; };
// Límite que escribe la app junto con el reporte:
//  · LIM()          = ventana NUEVA (primer reporte o ventana vencida): desde = hora del servidor, n = 1
//  · LIM_EN(n, ...) = MISMA ventana: desde igual al del documento anterior y n = anterior + 1
const LIM = (cambios = {}) => ({ ultimoEn: SV, desde: SV, n: 1, ...cambios });
const LIM_EN = (n, desde = DESDE_DENTRO, cambios = {}) => ({ ultimoEn: SV, desde, n, ...cambios });
const CAP = (cambios = {}) => ({ captura: 'AAAA', ...cambios });

const G = 'Reportes de la app';
const RID = 'reportes_app/r1';
const LID = 'reportes_app_limite/alice';
const ADJ = 'reportes_app/r1/adjuntos/captura';
// Publicar un reporte = reporte + límite (+ captura): una sola transacción
const enviar = (rep = R(), lim = LIM(), cap = null, id = 'r1', uid = 'alice') => [
  [`reportes_app/${id}`, rep], [`reportes_app_limite/${uid}`, lim], ...(cap ? [[`reportes_app/${id}/adjuntos/captura`, cap]] : []),
];

// Estados previos
// «Reciente» = un instante FUTURO (+1 h): la suite tarda minutos y los tiempos se calculan al cargar el archivo; un valor a «hace 1 minuto»
// dejaría de ser reciente a mitad de la corrida. Lo importante: la regla compara con `ultimoEn + 10 min`, así que vale para cualquier hora posterior.
const LIM_RECIENTE = { [LID]: { ultimoEn: new Date(Date.now() + 60 * MIN), desde: DESDE_DENTRO, n: 1 } };
// Límite anterior con el contador en n, la ventana abierta en `desde` y el último reporte hace `edadMs` (por defecto 30 minutos)
const PREV = (n, desde = DESDE_DENTRO, edadMs = 30 * MIN) => ({ [LID]: { ultimoEn: hace(edadMs), desde, n } });
const LIM_VIEJO = PREV(1);
const LIM_JUSTO = PREV(1, DESDE_DENTRO, 10 * MIN + 2000); // pasaron un poco más de 10 minutos
const EXR = { // un reporte de alice (y uno de bob) ya hecho, con su captura
  'reportes_app/r0': { ...R({ creadoEn: hace(60 * MIN), tieneCaptura: true }) },
  'reportes_app/r0/adjuntos/captura': { captura: 'AAAA' },
  'reportes_app/rb': { ...R({ uid: 'bob', nombre: 'Bob', creadoEn: hace(60 * MIN) }) },
};
const EXR_SINCAP = { 'reportes_app/r0': { ...R({ creadoEn: hace(60 * MIN), tieneCaptura: true }) } }; // dice tener captura pero ya no está
const EXR_VISTO = { 'reportes_app/r0': { ...R({ creadoEn: hace(60 * MIN), estado: 'visto', actualizadoEn: hace(30 * MIN), actualizadoPor: 'admin1' }) } };
const EXR_RESUELTO = { 'reportes_app/r0': { ...R({ creadoEn: hace(60 * MIN), estado: 'resuelto', actualizadoEn: hace(30 * MIN), actualizadoPor: 'admin1' }) } };
const AVANCE = (estado, cambios = {}) => ({ estado, actualizadoEn: SV, actualizadoPor: 'admin1', ...cambios });

const casos = [
  // ===== Crear =====
  [`${G} · crear`, 'Vecino envía su primer reporte (reporte + límite en una transacción)', 'alice', 'tx', RID, enviar(), 'ok'],
  [`${G} · crear`, 'Reporte con captura (tieneCaptura true y la captura en el mismo lote)', 'alice', 'tx', RID, enviar(R({ tieneCaptura: true }), LIM(), CAP()), 'ok'],
  [`${G} · crear`, 'Segundo reporte pasados más de 10 minutos (n = 2 en la misma ventana)', 'alice', 'tx', RID, enviar(R(), LIM_EN(2)), 'ok', LIM_JUSTO],
  [`${G} · crear`, 'Segundo reporte pasados 30 minutos (n = 2 en la misma ventana)', 'alice', 'tx', RID, enviar(R(), LIM_EN(2)), 'ok', LIM_VIEJO],
  [`${G} · crear`, 'Segundo reporte justo después del anterior: se rechaza (freno de 10 minutos)', 'alice', 'tx', RID, enviar(R(), LIM_EN(2)), 'no', LIM_RECIENTE],
  [`${G} · crear`, 'El reporte SIN escribir el límite se rechaza', 'alice', 'set', RID, R(), 'no'],
  [`${G} · crear`, 'El reporte con un límite de otra hora (fecha del cliente) se rechaza', 'alice', 'tx', RID, enviar(R(), LIM({ ultimoEn: new Date() })), 'no'],
  [`${G} · crear`, 'El reporte con el límite de OTRO vecino (no el suyo) se rechaza', 'alice', 'tx', RID, [[RID, R()], ['reportes_app_limite/bob', LIM()]], 'no'],
  [`${G} · crear`, 'Reporte a nombre de otro vecino', 'alice', 'tx', RID, enviar(R({ uid: 'bob' })), 'no'],
  [`${G} · crear`, 'Reporte con un nombre que no es el de su perfil', 'alice', 'tx', RID, enviar(R({ nombre: 'Administrador' })), 'no'],
  [`${G} · crear`, 'Vecino suspendido no envía reportes', 'susp', 'tx', RID, enviar(R({ uid: 'susp', nombre: 'Suspendido' }), LIM(), null, 'r1', 'susp'), 'no'],
  [`${G} · crear`, 'Sin sesión no envía reportes', 'anon', 'tx', RID, enviar(), 'no'],
  [`${G} · crear`, 'Dos vecinos distintos pueden enviar uno cada uno (cada uno con su límite)', 'bob', 'tx', 'reportes_app/rb2', enviar(R({ uid: 'bob', nombre: 'Bob' }), LIM(), null, 'rb2', 'bob'), 'ok', LIM_RECIENTE],
  ...CAMPOS.map((k) => [`${G} · forma`, `Sin el campo «${k}»`, 'alice', 'tx', RID, enviar(sin(k)), 'no']),
  [`${G} · forma`, 'Un campo de más', 'alice', 'tx', RID, enviar(R({ extra: 'x' })), 'no'],
  [`${G} · forma`, 'Un correo o teléfono como campo aparte', 'alice', 'tx', RID, enviar(R({ telefono: '987654321' })), 'no'],
  [`${G} · forma`, 'Estado distinto de «nuevo» al crear (visto)', 'alice', 'tx', RID, enviar(R({ estado: 'visto' })), 'no'],
  [`${G} · forma`, 'Estado «resuelto» al crear', 'alice', 'tx', RID, enviar(R({ estado: 'resuelto' })), 'no'],
  [`${G} · forma`, 'creadoEn del reloj del cliente', 'alice', 'tx', RID, enviar(R({ creadoEn: new Date() })), 'no'],
  [`${G} · forma`, 'Con campos de gestión del admin (actualizadoPor)', 'alice', 'tx', RID, enviar(R({ actualizadoPor: 'admin1' })), 'no'],

  // categoría
  ...['instalacion_actualizacion', 'iniciar_sesion', 'membresia', 'tienda', 'itaxi', 'comunidad', 'otra'].map((c) => [`${G} · categoría`, `Categoría «${c}» vale`, 'alice', 'tx', RID, enviar(R({ categoria: c })), 'ok']),
  [`${G} · categoría`, 'Categoría desconocida', 'alice', 'tx', RID, enviar(R({ categoria: 'spam' })), 'no'],
  [`${G} · categoría`, 'Categoría con mayúscula («Tienda»)', 'alice', 'tx', RID, enviar(R({ categoria: 'Tienda' })), 'no'],
  [`${G} · categoría`, 'Categoría vacía', 'alice', 'tx', RID, enviar(R({ categoria: '' })), 'no'],

  // descripción
  [`${G} · descripción`, 'De 10 caracteres vale', 'alice', 'tx', RID, enviar(R({ descripcion: T(10) })), 'ok'],
  [`${G} · descripción`, 'De 500 caracteres vale', 'alice', 'tx', RID, enviar(R({ descripcion: T(500) })), 'ok'],
  [`${G} · descripción`, 'De 9 caracteres NO', 'alice', 'tx', RID, enviar(R({ descripcion: T(9) })), 'no'],
  [`${G} · descripción`, 'De 501 caracteres NO', 'alice', 'tx', RID, enviar(R({ descripcion: T(501) })), 'no'],
  [`${G} · descripción`, 'Vacía NO', 'alice', 'tx', RID, enviar(R({ descripcion: '' })), 'no'],
  [`${G} · descripción`, 'Que no es texto NO', 'alice', 'tx', RID, enviar(R({ descripcion: 1234567890 })), 'no'],
  [`${G} · descripción`, 'Con 8 dígitos seguidos vale (código de versión)', 'alice', 'tx', RID, enviar(R({ descripcion: 'Falla desde la versión 26112501 al abrir.' })), 'ok'],
  [`${G} · descripción`, 'Con 9 dígitos seguidos (un celular) NO', 'alice', 'tx', RID, enviar(R({ descripcion: 'Llámenme al 987654321 por favor.' })), 'no'],
  [`${G} · descripción`, 'Con un DNI (8) y un celular (9) pegados NO', 'alice', 'tx', RID, enviar(R({ descripcion: 'Mi número es 987654321 gracias.' })), 'no'],
  [`${G} · descripción`, 'Con el celular DESPUÉS de un salto de línea NO (el punto cruza líneas)', 'alice', 'tx', RID, enviar(R({ descripcion: 'No abre la app.\n987654321\nGracias' })), 'no'],
  [`${G} · descripción`, 'Con un correo NO', 'alice', 'tx', RID, enviar(R({ descripcion: 'Escríbanme a juan@correo.com si pueden.' })), 'no'],
  [`${G} · descripción`, 'Con una arroba suelta NO', 'alice', 'tx', RID, enviar(R({ descripcion: 'Mi usuario es @juan en la red.' })), 'no'],
  [`${G} · descripción`, 'Con saltos de línea y tildes vale', 'alice', 'tx', RID, enviar(R({ descripcion: 'Al abrir «Tienda»:\n• se queda cargando\n• no muestra productos' })), 'ok'],

  // datos técnicos
  [`${G} · datos técnicos`, 'appVersionName de 30 caracteres vale', 'alice', 'tx', RID, enviar(R({ appVersionName: T(30) })), 'ok'],
  [`${G} · datos técnicos`, 'appVersionName vacío NO', 'alice', 'tx', RID, enviar(R({ appVersionName: '' })), 'no'],
  [`${G} · datos técnicos`, 'appVersionName de 31 NO', 'alice', 'tx', RID, enviar(R({ appVersionName: T(31) })), 'no'],
  [`${G} · datos técnicos`, 'appVersionCode 0 NO', 'alice', 'tx', RID, enviar(R({ appVersionCode: 0 })), 'no'],
  [`${G} · datos técnicos`, 'appVersionCode como texto NO', 'alice', 'tx', RID, enviar(R({ appVersionCode: '26112501' })), 'no'],
  [`${G} · datos técnicos`, 'appVersionCode decimal NO', 'alice', 'tx', RID, enviar(R({ appVersionCode: 1.5 })), 'no'],
  [`${G} · datos técnicos`, 'appVersionCode sobre el tope NO', 'alice', 'tx', RID, enviar(R({ appVersionCode: 2100000001 })), 'no'],
  [`${G} · datos técnicos`, 'androidSdk 21 vale', 'alice', 'tx', RID, enviar(R({ androidSdk: 21 })), 'ok'],
  [`${G} · datos técnicos`, 'androidSdk 36 vale', 'alice', 'tx', RID, enviar(R({ androidSdk: 36 })), 'ok'],
  [`${G} · datos técnicos`, 'androidSdk 20 NO', 'alice', 'tx', RID, enviar(R({ androidSdk: 20 })), 'no'],
  [`${G} · datos técnicos`, 'androidSdk 100 NO', 'alice', 'tx', RID, enviar(R({ androidSdk: 100 })), 'no'],
  [`${G} · datos técnicos`, 'androidSdk como texto («34») NO', 'alice', 'tx', RID, enviar(R({ androidSdk: '34' })), 'no'],
  [`${G} · datos técnicos`, 'modelo de 80 vale', 'alice', 'tx', RID, enviar(R({ modelo: T(80) })), 'ok'],
  [`${G} · datos técnicos`, 'modelo vacío NO', 'alice', 'tx', RID, enviar(R({ modelo: '' })), 'no'],
  [`${G} · datos técnicos`, 'modelo de 81 NO', 'alice', 'tx', RID, enviar(R({ modelo: T(81) })), 'no'],

  // captura
  [`${G} · captura`, 'tieneCaptura true SIN escribir la captura se rechaza', 'alice', 'tx', RID, enviar(R({ tieneCaptura: true })), 'no'],
  [`${G} · captura`, 'tieneCaptura false CON captura en el lote se rechaza', 'alice', 'tx', RID, enviar(R({ tieneCaptura: false }), LIM(), CAP()), 'no'],
  [`${G} · captura`, 'tieneCaptura que no es booleano', 'alice', 'tx', RID, enviar(R({ tieneCaptura: 'si' })), 'no'],
  [`${G} · captura`, 'Captura en el tope exacto (200 000) vale', 'alice', 'tx', RID, enviar(R({ tieneCaptura: true }), LIM(), CAP({ captura: T(TOPE) })), 'ok'],
  [`${G} · captura`, 'Captura de 200 001 caracteres NO', 'alice', 'tx', RID, enviar(R({ tieneCaptura: true }), LIM(), CAP({ captura: T(TOPE + 1) })), 'no'],
  [`${G} · captura`, 'Captura vacía NO', 'alice', 'tx', RID, enviar(R({ tieneCaptura: true }), LIM(), CAP({ captura: '' })), 'no'],
  [`${G} · captura`, 'Captura que no es texto NO', 'alice', 'tx', RID, enviar(R({ tieneCaptura: true }), LIM(), CAP({ captura: 12345 })), 'no'],
  [`${G} · captura`, 'Captura con un campo de más NO', 'alice', 'tx', RID, enviar(R({ tieneCaptura: true }), LIM(), CAP({ extra: 'x' })), 'no'],
  [`${G} · captura`, 'Captura con otro id que no sea «captura» NO', 'alice', 'tx', RID, [[RID, R({ tieneCaptura: true })], [LID, LIM()], ['reportes_app/r1/adjuntos/otra', CAP()]], 'no'],
  [`${G} · captura`, 'Captura con otro id (captura2) NO, aunque el reporte sea propio', 'alice', 'set', 'reportes_app/r0/adjuntos/captura2', CAP(), 'no', EXR],
  [`${G} · captura`, 'Reponer la captura de un reporte propio que dice tenerla (el admin la había borrado) vale', 'alice', 'set', 'reportes_app/r0/adjuntos/captura', CAP(), 'ok', EXR_SINCAP],
  [`${G} · captura`, 'Captura suelta para un reporte propio que dice NO tener captura NO', 'alice', 'set', 'reportes_app/r1/adjuntos/captura', CAP(), 'no', { 'reportes_app/r1': { ...R({ creadoEn: hace(60 * MIN) }) } }],
  [`${G} · captura`, 'Captura para el reporte de OTRO vecino NO', 'alice', 'set', 'reportes_app/rb/adjuntos/captura', CAP(), 'no', EXR],
  [`${G} · captura`, 'Captura de un reporte inexistente NO', 'alice', 'set', 'reportes_app/fantasma/adjuntos/captura', CAP(), 'no'],
  [`${G} · captura`, 'Nadie reemplaza una captura existente (update)', 'alice', 'update', 'reportes_app/r0/adjuntos/captura', { captura: 'BBBB' }, 'no', EXR],
  [`${G} · captura`, 'Nadie reemplaza una captura con set sobre el mismo id', 'alice', 'set', 'reportes_app/r0/adjuntos/captura', CAP({ captura: 'BBBB' }), 'no', EXR],
  [`${G} · captura`, 'El dueño NO borra su captura', 'alice', 'delete', 'reportes_app/r0/adjuntos/captura', null, 'no', EXR],
  [`${G} · captura`, 'El admin borra una captura (limpieza)', 'admin', 'delete', 'reportes_app/r0/adjuntos/captura', null, 'ok', EXR],
  [`${G} · captura`, 'El admin NO crea capturas (es del vecino)', 'admin', 'set', 'reportes_app/r0/adjuntos/captura2', CAP(), 'no', EXR],

  // ===== Leer =====
  [`${G} · leer`, 'El dueño lee su reporte', 'alice', 'get', 'reportes_app/r0', null, 'ok', EXR],
  [`${G} · leer`, 'Otro vecino NO lee el reporte ajeno', 'bob', 'get', 'reportes_app/r0', null, 'no', EXR],
  [`${G} · leer`, 'Sin sesión NO lee reportes', 'anon', 'get', 'reportes_app/r0', null, 'no', EXR],
  [`${G} · leer`, 'El admin lee un reporte', 'admin', 'get', 'reportes_app/r0', null, 'ok', EXR],
  [`${G} · leer`, '«Mis reportes»: el vecino lista los suyos (filtro uid)', 'alice', 'query', 'reportes_app', ['uid', 'alice'], 'ok', EXR],
  [`${G} · leer`, 'El vecino NO lista con el filtro de OTRO', 'alice', 'query', 'reportes_app', ['uid', 'bob'], 'no', EXR],
  [`${G} · leer`, 'El vecino NO lista todos los reportes (sin filtro)', 'alice', 'list', 'reportes_app', null, 'no', EXR],
  [`${G} · leer`, 'Sin sesión NO lista', 'anon', 'list', 'reportes_app', null, 'no', EXR],
  [`${G} · leer`, 'El admin lista todos', 'admin', 'list', 'reportes_app', null, 'ok', EXR],
  [`${G} · leer`, 'El dueño lee su captura', 'alice', 'get', 'reportes_app/r0/adjuntos/captura', null, 'ok', EXR],
  [`${G} · leer`, 'Otro vecino NO lee la captura ajena', 'bob', 'get', 'reportes_app/r0/adjuntos/captura', null, 'no', EXR],
  [`${G} · leer`, 'Sin sesión NO lee la captura', 'anon', 'get', 'reportes_app/r0/adjuntos/captura', null, 'no', EXR],
  [`${G} · leer`, 'El admin lee la captura', 'admin', 'get', 'reportes_app/r0/adjuntos/captura', null, 'ok', EXR],
  [`${G} · leer`, 'Un grupo de colecciones «adjuntos» no sirve para saltarse nada (vecino)', 'bob', 'cgroup', 'adjuntos', null, 'no', EXR],

  // ===== Estado (solo el admin, solo hacia adelante) =====
  [`${G} · estado`, 'Admin: nuevo → visto', 'admin', 'update', 'reportes_app/r0', AVANCE('visto'), 'ok', EXR],
  [`${G} · estado`, 'Admin: nuevo → resuelto (salta «visto»)', 'admin', 'update', 'reportes_app/r0', AVANCE('resuelto'), 'ok', EXR],
  [`${G} · estado`, 'Admin: visto → resuelto', 'admin', 'update', 'reportes_app/r0', AVANCE('resuelto'), 'ok', EXR_VISTO],
  [`${G} · estado`, 'Admin NO vuelve de visto a nuevo', 'admin', 'update', 'reportes_app/r0', AVANCE('nuevo'), 'no', EXR_VISTO],
  [`${G} · estado`, 'Admin NO vuelve de resuelto a visto', 'admin', 'update', 'reportes_app/r0', AVANCE('visto'), 'no', EXR_RESUELTO],
  [`${G} · estado`, 'Admin NO «avanza» al mismo estado (visto → visto)', 'admin', 'update', 'reportes_app/r0', AVANCE('visto'), 'no', EXR_VISTO],
  [`${G} · estado`, 'Admin NO pone un estado desconocido', 'admin', 'update', 'reportes_app/r0', AVANCE('cerrado'), 'no', EXR],
  [`${G} · estado`, 'Admin sin dejar quién y cuándo (falta actualizadoEn)', 'admin', 'update', 'reportes_app/r0', { estado: 'visto', actualizadoPor: 'admin1' }, 'no', EXR],
  [`${G} · estado`, 'Admin sin dejar quién (falta actualizadoPor)', 'admin', 'update', 'reportes_app/r0', { estado: 'visto', actualizadoEn: SV }, 'no', EXR],
  [`${G} · estado`, 'Admin con la fecha del cliente', 'admin', 'update', 'reportes_app/r0', AVANCE('visto', { actualizadoEn: new Date() }), 'no', EXR],
  [`${G} · estado`, 'Admin a nombre de otro admin', 'admin', 'update', 'reportes_app/r0', AVANCE('visto', { actualizadoPor: 'otro-admin' }), 'no', EXR],
  [`${G} · estado`, 'Admin NO cambia la descripción', 'admin', 'update', 'reportes_app/r0', AVANCE('visto', { descripcion: 'cambiada por el admin' }), 'no', EXR],
  [`${G} · estado`, 'Admin NO cambia solo la descripción', 'admin', 'update', 'reportes_app/r0', { descripcion: 'cambiada por el admin' }, 'no', EXR],
  [`${G} · estado`, 'Admin NO cambia a quién pertenece el reporte', 'admin', 'update', 'reportes_app/r0', AVANCE('visto', { uid: 'bob' }), 'no', EXR],
  [`${G} · estado`, 'Admin NO añade un campo', 'admin', 'update', 'reportes_app/r0', AVANCE('visto', { respuesta: 'hola' }), 'no', EXR],
  [`${G} · estado`, 'El dueño NO cambia el estado de su reporte', 'alice', 'update', 'reportes_app/r0', AVANCE('resuelto', { actualizadoPor: 'alice' }), 'no', EXR],
  [`${G} · estado`, 'El dueño NO edita su descripción', 'alice', 'update', 'reportes_app/r0', { descripcion: 'Otra descripción distinta.' }, 'no', EXR],
  [`${G} · estado`, 'Otro vecino NO toca el reporte ajeno', 'bob', 'update', 'reportes_app/r0', AVANCE('visto', { actualizadoPor: 'bob' }), 'no', EXR],
  [`${G} · estado`, 'Sin sesión NO toca reportes', 'anon', 'update', 'reportes_app/r0', AVANCE('visto'), 'no', EXR],
  [`${G} · estado`, 'Reemplazar un reporte existente con set (aunque sea válido) NO', 'alice', 'tx', 'reportes_app/r0', enviar(R(), LIM(), null, 'r0'), 'no', { ...EXR, ...LIM_VIEJO }],
  [`${G} · estado`, 'Ni el admin reemplaza el contenido con set', 'admin', 'set', 'reportes_app/r0', R({ estado: 'visto' }), 'no', EXR],

  // ===== Borrar =====
  [`${G} · borrar`, 'El dueño NO borra su reporte', 'alice', 'delete', 'reportes_app/r0', null, 'no', EXR],
  [`${G} · borrar`, 'Otro vecino NO borra', 'bob', 'delete', 'reportes_app/r0', null, 'no', EXR],
  [`${G} · borrar`, 'Sin sesión NO borra', 'anon', 'delete', 'reportes_app/r0', null, 'no', EXR],
  [`${G} · borrar`, 'El admin borra un reporte (limpieza)', 'admin', 'delete', 'reportes_app/r0', null, 'ok', EXR],

  // ===== Tope de 5 reportes por VENTANA MÓVIL de 24 h (decisión 0018, adenda): `desde` (hora del servidor) y `n` en el límite =====
  // Freno de 10 minutos con un anterior «hace 1 minuto»: al correr la suite habrán pasado unos 3-5 minutos, aún menos de 10 (si la suite
  // tardara más de 9 minutos este caso dejaría de ser estable). Detecta que alguien rebaje los 10 minutos a 1, 2 o 5.
  [`${G} · ventana`, 'Segundo reporte a los pocos minutos (menos de 10): se rechaza', 'alice', 'tx', RID, enviar(R(), LIM_EN(2)), 'no', PREV(1, DESDE_DENTRO, 1 * MIN)],
  [`${G} · ventana`, 'El reporte sin tocar un límite que ya existía se rechaza', 'alice', 'set', RID, R(), 'no', PREV(1)],
  // dentro de la ventana: 5.º sí, 6.º no
  [`${G} · ventana`, '1.er reporte: ventana NUEVA (desde = hora del servidor, n = 1)', 'alice', 'tx', RID, enviar(R(), LIM()), 'ok'],
  [`${G} · ventana`, '2.º reporte dentro de la ventana (desde igual, n = 2)', 'alice', 'tx', RID, enviar(R(), LIM_EN(2)), 'ok', PREV(1)],
  [`${G} · ventana`, '3.er reporte dentro de la ventana (n = 3)', 'alice', 'tx', RID, enviar(R(), LIM_EN(3)), 'ok', PREV(2)],
  [`${G} · ventana`, '4.º reporte dentro de la ventana (n = 4)', 'alice', 'tx', RID, enviar(R(), LIM_EN(4)), 'ok', PREV(3)],
  [`${G} · ventana`, 'El 5.º reporte dentro de la ventana SÍ (n = 5)', 'alice', 'tx', RID, enviar(R(), LIM_EN(5)), 'ok', PREV(4)],
  [`${G} · ventana`, 'El 6.º reporte dentro de la ventana NO (n = 6)', 'alice', 'tx', RID, enviar(R(), LIM_EN(6)), 'no', PREV(5)],
  [`${G} · ventana`, 'El 6.º NO ni «reiniciando» el contador a 1 con el mismo desde', 'alice', 'tx', RID, enviar(R(), LIM_EN(1)), 'no', PREV(5)],
  [`${G} · ventana`, 'El 6.º NO ni repitiendo n = 5', 'alice', 'tx', RID, enviar(R(), LIM_EN(5)), 'no', PREV(5)],
  [`${G} · ventana`, 'El 6.º NO ni abriendo una ventana nueva antes de tiempo (desde = ahora, n = 1)', 'alice', 'tx', RID, enviar(R(), LIM()), 'no', PREV(5)],
  [`${G} · ventana`, 'El 6.º NO con un desde del reloj del cliente (n = 1)', 'alice', 'tx', RID, enviar(R(), LIM({ desde: new Date() })), 'no', PREV(5)],
  // el borde de la ventana (23 h 50 min: sigue dentro)
  [`${G} · ventana`, 'Borde: a 23 h 50 min de abrirse la ventana el 5.º sigue valiendo', 'alice', 'tx', RID, enviar(R(), LIM_EN(5, DESDE_BORDE)), 'ok', PREV(4, DESDE_BORDE)],
  [`${G} · ventana`, 'Borde: a 23 h 50 min el 6.º NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(6, DESDE_BORDE)), 'no', PREV(5, DESDE_BORDE)],
  [`${G} · ventana`, 'Borde: a 23 h 50 min tampoco se abre una ventana nueva', 'alice', 'tx', RID, enviar(R(), LIM()), 'no', PREV(5, DESDE_BORDE)],
  // ventana vencida: vuelve a empezar con desde = ahora y n = 1
  [`${G} · ventana`, 'VENTANA VENCIDA (25 h): tras 5 reportes se abre una nueva, desde = ahora, n = 1', 'alice', 'tx', RID, enviar(R(), LIM()), 'ok', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Recién vencida (24 h 10 min): se abre una nueva', 'alice', 'tx', RID, enviar(R(), LIM()), 'ok', PREV(5, DESDE_JUSTO_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida: n = 2 NO (tiene que volver a 1)', 'alice', 'tx', RID, enviar(R(), LIM({ n: 2 })), 'no', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida: n = 5 NO', 'alice', 'tx', RID, enviar(R(), LIM({ n: 5 })), 'no', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida: seguir con el desde viejo y n = 1 NO (el desde lo fija el servidor)', 'alice', 'tx', RID, enviar(R(), LIM_EN(1, DESDE_VENCIDA)), 'no', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida: seguir con el desde viejo y n = 6 NO (no alarga la ventana)', 'alice', 'tx', RID, enviar(R(), LIM_EN(6, DESDE_VENCIDA)), 'no', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida: desde del reloj del cliente NO', 'alice', 'tx', RID, enviar(R(), LIM({ desde: new Date() })), 'no', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida: un desde inventado de hace una hora NO', 'alice', 'tx', RID, enviar(R(), LIM({ desde: hace(60 * MIN) })), 'no', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida con menos de 5 reportes también reinicia a n = 1', 'alice', 'tx', RID, enviar(R(), LIM()), 'ok', PREV(2, DESDE_VENCIDA)],
  [`${G} · ventana`, 'Ventana vencida y NO se pueden «sumar» n = 3 (de 2 a 3 con el desde viejo)', 'alice', 'tx', RID, enviar(R(), LIM_EN(3, DESDE_VENCIDA)), 'no', PREV(2, DESDE_VENCIDA)],
  // dentro de la ventana: el desde no se mueve
  [`${G} · ventana`, 'Dentro de la ventana: desde = hora del servidor con n + 1 NO (no se puede mover el inicio)', 'alice', 'tx', RID, enviar(R(), LIM({ n: 2 })), 'no', PREV(1)],
  [`${G} · ventana`, 'Dentro de la ventana: desde del cliente (otra fecha) con n + 1 NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(2, hace(60 * MIN))), 'no', PREV(1)],
  [`${G} · ventana`, 'Dentro de la ventana: desde más viejo que el anterior NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(2, DESDE_BORDE)), 'no', PREV(1)],
  [`${G} · ventana`, 'Dentro de la ventana: desde en el futuro NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(2, new Date(Date.now() + 5 * H))), 'no', PREV(1)],
  // forma del primer reporte
  [`${G} · ventana`, 'Primer reporte con un desde del reloj del cliente NO', 'alice', 'tx', RID, enviar(R(), LIM({ desde: new Date() })), 'no'],
  [`${G} · ventana`, 'Primer reporte con n = 2 NO', 'alice', 'tx', RID, enviar(R(), LIM({ n: 2 })), 'no'],
  [`${G} · ventana`, 'Primer reporte con n = 0 NO', 'alice', 'tx', RID, enviar(R(), LIM({ n: 0 })), 'no'],
  [`${G} · ventana`, 'Primer reporte con un desde como número NO', 'alice', 'tx', RID, enviar(R(), LIM({ desde: 1700000000000 })), 'no'],
  [`${G} · ventana`, 'Primer reporte con un desde como texto NO', 'alice', 'tx', RID, enviar(R(), LIM({ desde: 'hoy' })), 'no'],
  [`${G} · ventana`, 'Sin el campo «n» NO', 'alice', 'tx', RID, enviar(R(), { ultimoEn: SV, desde: SV }), 'no'],
  [`${G} · ventana`, 'Sin el campo «desde» NO', 'alice', 'tx', RID, enviar(R(), { ultimoEn: SV, n: 1 }), 'no'],
  [`${G} · ventana`, 'Con el campo viejo «dia» NO (el límite ya no lo lleva)', 'alice', 'tx', RID, enviar(R(), LIM({ dia: 20261126 })), 'no'],
  [`${G} · ventana`, 'Un campo de más en el límite NO', 'alice', 'tx', RID, enviar(R(), LIM({ extra: 1 })), 'no'],
  // el contador no salta, no retrocede, no se repite
  [`${G} · ventana`, 'CONTADOR QUE SALTA (de 1 a 3) NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(3)), 'no', PREV(1)],
  [`${G} · ventana`, 'CONTADOR QUE RETROCEDE (de 3 a 2) NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(2)), 'no', PREV(3)],
  [`${G} · ventana`, 'Contador que retrocede a 1 dentro de la ventana NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(1)), 'no', PREV(3)],
  [`${G} · ventana`, 'CONTADOR REPETIDO (3 → 3) NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(3)), 'no', PREV(3)],
  [`${G} · ventana`, 'Contador negativo NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(-1)), 'no', PREV(1)],
  [`${G} · ventana`, 'Contador decimal NO', 'alice', 'tx', RID, enviar(R(), LIM_EN(2.5)), 'no', PREV(1)],
  [`${G} · ventana`, 'Contador como texto NO', 'alice', 'tx', RID, enviar(R(), LIM_EN('2')), 'no', PREV(1)],
  // escribir el límite SOLO (sin reporte): se puede gastar el cupo, nunca reiniciarlo
  [`${G} · ventana`, 'Escribir el límite solo: n = 4 desde 3 en la misma ventana vale (quemar un cupo)', 'alice', 'set', LID, LIM_EN(4), 'ok', PREV(3)],
  [`${G} · ventana`, 'El dueño NO reinicia el contador escribiendo el límite solo (n = 1, mismo desde)', 'alice', 'set', LID, LIM_EN(1), 'no', PREV(3)],
  [`${G} · ventana`, 'El dueño NO abre una ventana nueva a mano dentro de la ventana (desde = ahora)', 'alice', 'set', LID, LIM(), 'no', PREV(5)],
  [`${G} · ventana`, 'El dueño NO pasa de 5 escribiendo el límite solo (n = 6)', 'alice', 'set', LID, LIM_EN(6), 'no', PREV(5)],
  [`${G} · ventana`, 'El dueño abre ventana nueva solo con la anterior vencida', 'alice', 'set', LID, LIM(), 'ok', PREV(5, DESDE_VENCIDA)],
  [`${G} · ventana`, 'El dueño NO crea su primer límite con n = 2', 'alice', 'set', LID, LIM({ n: 2 }), 'no'],
  [`${G} · ventana`, 'El dueño crea su primer límite con n = 1', 'alice', 'set', LID, LIM(), 'ok'],
  [`${G} · ventana`, 'El dueño NO borra su límite para reiniciar el contador', 'alice', 'delete', LID, null, 'no', PREV(5)],
  [`${G} · ventana`, 'El admin puede borrar un límite (desbloquear a un vecino)', 'admin', 'delete', LID, null, 'ok', PREV(5)],
  [`${G} · ventana`, 'Tras desbloquear (límite borrado) el vecino vuelve a n = 1 con ventana nueva', 'alice', 'tx', RID, enviar(R(), LIM()), 'ok'],

  // ===== Borrar la captura al resolver (decisión 0018 §3): el admin sí, el vecino no =====
  [`${G} · resolver`, 'Admin resuelve el reporte y borra su captura en la MISMA transacción', 'admin', 'tx', 'reportes_app/r0',
    [['reportes_app/r0', AVANCE('resuelto'), 'update'], ['reportes_app/r0/adjuntos/captura', null, 'delete']], 'ok', EXR],
  [`${G} · resolver`, 'Admin resuelve (visto → resuelto) y borra la captura', 'admin', 'tx', 'reportes_app/r0',
    [['reportes_app/r0', AVANCE('resuelto'), 'update'], ['reportes_app/r0/adjuntos/captura', null, 'delete']], 'ok', { ...EXR, ...EXR_VISTO }],
  [`${G} · resolver`, 'El dueño NO borra su captura (ni resolviendo su reporte)', 'alice', 'tx', 'reportes_app/r0',
    [['reportes_app/r0', AVANCE('resuelto', { actualizadoPor: 'alice' }), 'update'], ['reportes_app/r0/adjuntos/captura', null, 'delete']], 'no', EXR],
  [`${G} · resolver`, 'Otro vecino NO borra la captura ajena', 'bob', 'delete', 'reportes_app/r0/adjuntos/captura', null, 'no', EXR],
  [`${G} · resolver`, 'Sin sesión NO borra capturas', 'anon', 'delete', 'reportes_app/r0/adjuntos/captura', null, 'no', EXR],
  [`${G} · resolver`, 'Tras borrar la captura el reporte se sigue leyendo (dueño)', 'alice', 'get', 'reportes_app/r0', null, 'ok', EXR_SINCAP],

  // ===== Límite por vecino =====
  [`${G} · límite`, 'El dueño lee su límite', 'alice', 'get', LID, null, 'ok', LIM_RECIENTE],
  [`${G} · límite`, 'Otro vecino NO lee el límite ajeno', 'bob', 'get', LID, null, 'no', LIM_RECIENTE],
  [`${G} · límite`, 'Sin sesión NO lee límites', 'anon', 'get', LID, null, 'no', LIM_RECIENTE],
  [`${G} · límite`, 'El admin lee el límite', 'admin', 'get', LID, null, 'ok', LIM_RECIENTE],
  [`${G} · límite`, 'El dueño lo escribe la primera vez (solo bloquea a sí mismo)', 'alice', 'set', LID, LIM(), 'ok'],
  [`${G} · límite`, 'El dueño NO lo rebaja a una hora vieja', 'alice', 'set', LID, { ultimoEn: new Date(0) }, 'no', LIM_RECIENTE],
  [`${G} · límite`, 'El dueño NO lo actualiza antes de los 10 minutos', 'alice', 'set', LID, LIM_EN(2), 'no', LIM_RECIENTE],
  [`${G} · límite`, 'El dueño lo actualiza pasados los 10 minutos (n = 2 en la misma ventana)', 'alice', 'set', LID, LIM_EN(2), 'ok', LIM_JUSTO],
  [`${G} · límite`, 'Con un campo de más NO', 'alice', 'set', LID, LIM({ extra: 1 }), 'no'],
  [`${G} · límite`, 'Con la fecha del cliente NO', 'alice', 'set', LID, { ultimoEn: new Date() }, 'no'],
  [`${G} · límite`, 'Con un texto en lugar de fecha NO', 'alice', 'set', LID, { ultimoEn: 'ahora' }, 'no'],
  [`${G} · límite`, 'Sin campos NO', 'alice', 'set', LID, {}, 'no'],
  [`${G} · límite`, 'Escribir el límite de otro vecino NO', 'alice', 'set', 'reportes_app_limite/bob', LIM(), 'no'],
  [`${G} · límite`, 'Vecino suspendido NO escribe su límite', 'susp', 'set', 'reportes_app_limite/susp', LIM(), 'no'],
  [`${G} · límite`, 'Sin sesión NO escribe límites', 'anon', 'set', LID, LIM(), 'no'],
  [`${G} · límite`, 'El dueño NO borra su límite (se saltaría el freno)', 'alice', 'delete', LID, null, 'no', LIM_RECIENTE],
  [`${G} · límite`, 'El admin puede borrar un límite (desbloquear a un vecino)', 'admin', 'delete', LID, null, 'ok', LIM_RECIENTE],
  [`${G} · límite`, 'Nadie lista los límites (vecino)', 'alice', 'list', 'reportes_app_limite', null, 'no', LIM_RECIENTE],
];

module.exports = { casos, CAMPOS };
