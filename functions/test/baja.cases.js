// Casos de reglas de «ELIMINAR MI CUENTA» (spec 028, decisión 0025). Los consume functions/test/firestore.rules.test.js.
// Formato: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato: sdd/specs/028-eliminar-mi-cuenta/plan-seguridad.md
//   users/{uid}.enBaja = hora del servidor, una vez, con sesión de Google de <= 10 min; habilita los borrados del dueño (sin ella, no se borra nada ajeno
//   al perfil). Lote final atómico: users/{uid} + privado/datos + dnis/{dni} + consentimientos/{uid} (la constancia sobrevive, sin DNI ni teléfono).
// Identidades: bob = el vecino que se da de baja; alice, carl = otros vecinos; «bob@vieja» = bob con la sesión iniciada hace 20 minutos.
const { firestore } = require('firebase/compat/app');

const SV = firestore.FieldValue.serverTimestamp();
const DEL = firestore.FieldValue.delete();
const hace = (ms) => new Date(Date.now() - ms);
const G = 'Baja de cuenta';
const sinKey = (o, k) => { const c = { ...o }; delete c[k]; return c; };

// Perfiles de la semilla del arnés, con y sin la marca de baja
const PERFIL = {
  bob: { uid: 'bob', nombre: 'Bob', esVendedor: false, esChofer: false },
  alice: { uid: 'alice', nombre: 'Alice', esVendedor: false, esChofer: false, bio: '' },
  drv: { uid: 'drv', nombre: 'Chofer', esChofer: true },
  seller: { uid: 'seller', nombre: 'Vendedor', esVendedor: true },
};
const EN_BAJA = (uid = 'bob', extra = {}) => ({ [`users/${uid}`]: { ...PERFIL[uid], enBaja: hace(60000), ...extra } });
const DIR = { direccion: 'Jirón Los Pinos 123, Mz B Lt 4', referencia: 'frente al parque' };
const IDENT = { dni: '22222222', fotoDni: 'AAAA', fotoLicencia: 'BBBB' };
const REP = { uid: 'bob', nombre: 'Bob', categoria: 'otra', descripcion: 'Algo falla en la app', appVersionName: '1.0', appVersionCode: 1, androidSdk: 34, modelo: 'X', tieneCaptura: true, estado: 'nuevo', creadoEn: hace(86400000) };
const PAGO = (estado) => ({ uid: 'bob', nombre: 'Bob', rol: 'tienda', codigo: 'CC-ABCDE', monto: 10, operacion: '11112222', captura: 'AAAA', estado, creadoEn: hace(86400000), reciboNumero: 3, periodoDesde: hace(0), periodoHasta: hace(-86400000 * 30) });

const casos = [];

// ===== La marca de baja =====
const marca = (uid = 'bob') => ({ [`users/${uid}`]: PERFIL[uid] });
casos.push(
  [`${G} · marca`, 'El vecino se marca en baja con la hora del servidor y sesión reciente', 'bob', 'update', 'users/bob', { enBaja: SV }, 'ok'],
  [`${G} · marca`, 'Con la sesión iniciada hace 20 minutos NO (reingreso reciente)', 'bob@vieja', 'update', 'users/bob', { enBaja: SV }, 'no'],
  [`${G} · marca`, 'Con una hora del cliente NO', 'bob', 'update', 'users/bob', { enBaja: new Date() }, 'no'],
  [`${G} · marca`, 'La marca va SOLA (con otro campo NO)', 'bob', 'update', 'users/bob', { enBaja: SV, bio: 'x' }, 'no'],
  [`${G} · marca`, 'Una sola vez: si ya la tiene, NO la repite', 'bob', 'update', 'users/bob', { enBaja: SV }, 'no', EN_BAJA()],
  [`${G} · marca`, 'Otro vecino NO marca en baja a alguien', 'carl', 'update', 'users/bob', { enBaja: SV }, 'no'],
  [`${G} · marca`, 'Un vecino suspendido NO se marca en baja (no se escapa de la suspensión: lo completa el admin)', 'susp', 'update', 'users/susp', { enBaja: SV }, 'no'],
  [`${G} · marca`, 'Una cuenta de correo y contraseña NO se marca', 'pwd', 'update', 'users/pwd', { enBaja: SV }, 'no'],
  [`${G} · marca`, 'El dueño NO quita la marca', 'bob', 'update', 'users/bob', { enBaja: DEL }, 'no', EN_BAJA()],
  [`${G} · marca`, 'El dueño NO la cambia por otra hora', 'bob', 'update', 'users/bob', { enBaja: hace(1000) }, 'no', EN_BAJA()],
  [`${G} · marca`, 'El admin quita la marca (con su entrada de auditoría)', 'admin', 'update', 'users/bob', { enBaja: DEL }, 'ok', EN_BAJA()],
  [`${G} · marca`, 'Una edición normal del perfil sigue valiendo (sin tocar la marca)', 'bob', 'update', 'users/bob', { bio: 'hola' }, 'ok', EN_BAJA()],
  [`${G} · marca`, 'Un vecino en baja ya NO puede cambiar su rol', 'bob', 'update', 'users/bob', { esVendedor: true }, 'no', EN_BAJA()],
);

// ===== Borrados del dueño: con la marca sí, sin ella no, otro vecino no =====
// [descripción, ruta, documentos sembrados, quién (por defecto bob)]
const BORRA = [
  ['su solicitud de chofer', 'solicitudes_chofer/bob', { 'solicitudes_chofer/bob': { uid: 'bob', estado: 'Pendiente' } }],
  ['su dirección de chofer', 'solicitudes_chofer/bob/documentos/direccion', { 'solicitudes_chofer/bob/documentos/direccion': DIR }],
  ['sus documentos de identidad de chofer (DNI y licencia)', 'solicitudes_chofer/bob/documentos/identidad', { 'solicitudes_chofer/bob/documentos/identidad': IDENT }],
  ['su solicitud de vendedor', 'solicitudes_vendedor/bob', { 'solicitudes_vendedor/bob': { uid: 'bob', estado: 'PENDIENTE' } }],
  ['la dirección de su solicitud de vendedor', 'solicitudes_vendedor/bob/documentos/direccion', { 'solicitudes_vendedor/bob': { uid: 'bob', estado: 'PENDIENTE' }, 'solicitudes_vendedor/bob/documentos/direccion': DIR }],
  ['su reporte de problemas', 'reportes_app/rb1', { 'reportes_app/rb1': REP }],
  ['la captura de su reporte (antes que el reporte)', 'reportes_app/rb1/adjuntos/captura', { 'reportes_app/rb1': REP, 'reportes_app/rb1/adjuntos/captura': { captura: 'AAAA' } }],
  ['su freno de reportes', 'reportes_app_limite/bob', { 'reportes_app_limite/bob': { ultimoEn: hace(86400000), desde: hace(86400000), n: 1 } }],
  ['su denuncia de contenido', 'reportes/rep1', {}],
  ['un pago pendiente', 'membresia_pagos/11112222', { 'membresia_pagos/11112222': PAGO('Pendiente') }],
  ['un pago rechazado', 'membresia_pagos/11112222', { 'membresia_pagos/11112222': PAGO('Rechazado') }],
  ['su solicitud de publicidad', 'solicitudes_publicidad/spb', { 'solicitudes_publicidad/spb': { uidVendedor: 'bob', estado: 'pendiente' } }],
  ['un anuncio de su tienda', 'publicidad/adb', { 'publicidad/adb': { uidVendedor: 'bob', activo: true, vendedorVenceEl: new Date(Date.now() + 86400000) } }],
  ['una imagen del anuncio de su tienda', 'publicidad/adb/imagenes/mini', { 'publicidad/adb': { uidVendedor: 'bob', activo: true }, 'publicidad/adb/imagenes/mini': { version: '0123456789abcdef', data: 'AAAA' } }],
  ['un banner de su tienda', 'promociones/prb', { 'promociones/prb': { targetId: 'bob', activa: true, vendedorVenceEl: new Date(Date.now() + 86400000) } }],
  ['una imagen del banner de su tienda', 'promociones/prb/imagenes/mini', { 'promociones/prb': { targetId: 'bob', activa: true }, 'promociones/prb/imagenes/mini': { version: '0123456789abcdef', data: 'AAAA' } }],
  ['una calificación que dio como pasajero', 'ratings/r1', {}],
  ['su comentario en una noticia', 'noticias/n1/comentarios/c1', {}],
  ['su aviso de dispositivo (FCM)', 'users/bob/dispositivo/fcm', { 'users/bob/dispositivo/fcm': { fcmToken: 'x'.repeat(30), actualizadoEn: hace(1000) } }],
];
for (const [desc, ruta, siembra] of BORRA) {
  casos.push(
    [`${G} · borrados`, `Con la marca, borra ${desc}`, 'bob', 'delete', ruta, null, 'ok', { ...siembra, ...EN_BAJA() }],
    [`${G} · borrados`, `SIN la marca NO borra ${desc}`, 'bob', 'delete', ruta, null, ruta.endsWith('/fcm') ? 'ok' : 'no', siembra],
    [`${G} · borrados`, `Otro vecino (aunque esté en baja) NO borra ${desc} de bob`, 'carl', 'delete', ruta, null, 'no', { ...siembra, ...EN_BAJA(), 'users/carl': { uid: 'carl', nombre: 'Carl', enBaja: hace(60000) } }],
  );
}
casos.push(
  [`${G} · borrados`, 'Con la marca, el chofer borra la calificación donde fue calificado', 'drv', 'delete', 'ratings/r1', null, 'ok', EN_BAJA('drv')],
  [`${G} · borrados`, 'SIN la marca, el chofer NO borra la calificación', 'drv', 'delete', 'ratings/r1', null, 'no'],
  [`${G} · borrados`, 'Con la marca, el autor de la publicación borra los comentarios que cuelgan de ella', 'alice', 'delete', 'publicaciones/post1/comentarios/c1', null, 'ok', EN_BAJA('alice')],
  [`${G} · borrados`, 'SIN la marca, el autor de la publicación NO borra comentarios ajenos', 'alice', 'delete', 'publicaciones/post1/comentarios/c1', null, 'no'],
  [`${G} · borrados`, 'Con la marca, el comentario de un tercero en OTRA publicación NO se borra', 'carl', 'delete', 'publicaciones/post1/comentarios/c1', null, 'no', { 'users/carl': { uid: 'carl', nombre: 'Carl', enBaja: hace(60000) } }],
  [`${G} · borrados`, 'El vecino borra su propio comentario de la Comunidad (siempre pudo)', 'bob', 'delete', 'publicaciones/post1/comentarios/c1', null, 'ok'],
  [`${G} · borrados`, 'Con la marca, el vendedor borra el anuncio de OTRA tienda NO', 'seller', 'delete', 'publicidad/adb', null, 'no', { 'publicidad/adb': { uidVendedor: 'bob', activo: true }, ...EN_BAJA('seller') }],
  [`${G} · borrados`, 'Una cuenta de correo y contraseña con la marca NO borra', 'pwd', 'delete', 'reportes/repP', null, 'no', { 'reportes/repP': { reportedBy: 'pwd' }, 'users/pwd': { uid: 'pwd', nombre: 'Cuenta', enBaja: hace(60000) } }],
  [`${G} · borrados`, 'Un vecino suspendido con la marca NO borra (lo completa el admin)', 'susp', 'delete', 'reportes/repS', null, 'no', { 'reportes/repS': { reportedBy: 'susp' }, 'users/susp': { uid: 'susp', nombre: 'Susp', suspendido: true, enBaja: hace(60000) } }],
  [`${G} · borrados`, 'Las imágenes del perfil las borra el dueño, con o sin la marca', 'bob', 'delete', 'users/bob/imagenes/avatar', null, 'ok', { 'users/bob/imagenes/avatar': { version: '0123456789abcdef', data: 'AAAA' } }],
);

// ===== Pagos aprobados: se anonimizan, no se borran =====
const ANON = { nombre: 'Cuenta eliminada', captura: DEL };
const P3 = { 'membresia_pagos/11112222': PAGO('Aprobado') };
casos.push(
  [`${G} · pagos`, 'Con la marca, el dueño NO borra un pago aprobado', 'bob', 'delete', 'membresia_pagos/11112222', null, 'no', { ...P3, ...EN_BAJA() }],
  [`${G} · pagos`, 'Con la marca, anonimiza un pago aprobado (nombre «Cuenta eliminada» y sin captura)', 'bob', 'update', 'membresia_pagos/11112222', ANON, 'ok', { ...P3, ...EN_BAJA() }],
  [`${G} · pagos`, 'SIN la marca NO anonimiza', 'bob', 'update', 'membresia_pagos/11112222', ANON, 'no', P3],
  [`${G} · pagos`, 'Anonimizar con OTRO nombre NO', 'bob', 'update', 'membresia_pagos/11112222', { nombre: 'Otro', captura: DEL }, 'no', { ...P3, ...EN_BAJA() }],
  [`${G} · pagos`, 'Anonimizar dejando la captura NO', 'bob', 'update', 'membresia_pagos/11112222', { nombre: 'Cuenta eliminada' }, 'no', { ...P3, ...EN_BAJA() }],
  [`${G} · pagos`, 'Anonimizar tocando el monto NO', 'bob', 'update', 'membresia_pagos/11112222', { ...ANON, monto: 1 }, 'no', { ...P3, ...EN_BAJA() }],
  [`${G} · pagos`, 'Anonimizar tocando el recibo NO', 'bob', 'update', 'membresia_pagos/11112222', { ...ANON, reciboNumero: 99 }, 'no', { ...P3, ...EN_BAJA() }],
  [`${G} · pagos`, 'Anonimizar un pago PENDIENTE por esta vía NO (los pendientes se borran)', 'bob', 'update', 'membresia_pagos/11112222', ANON, 'no', { 'membresia_pagos/11112222': PAGO('Pendiente'), ...EN_BAJA() }],
  [`${G} · pagos`, 'Otro vecino NO anonimiza el pago de bob', 'carl', 'update', 'membresia_pagos/11112222', ANON, 'no', { ...P3, ...EN_BAJA(), 'users/carl': { uid: 'carl', nombre: 'Carl', enBaja: hace(60000) } }],
);

// ===== Lote final: perfil + datos privados + DNI (+ la constancia del consentimiento) =====
const CONSENT = { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: SV };
const LOTE = (o = {}) => [
  ['users/bob', null, 'delete'],
  ['users/bob/privado/datos', null, 'delete'],
  ['dnis/22222222', null, 'delete'],
  ['consentimientos/bob', { ...CONSENT, ...o }, undefined],
];
const sin = (i) => LOTE().filter((_, k) => k !== i);
casos.push(
  [`${G} · lote final`, 'Perfil + datos privados + DNI + constancia en un lote (con la marca)', 'bob', 'tx', 'users/bob', LOTE(), 'ok', EN_BAJA()],
  [`${G} · lote final`, 'SIN la marca el lote NO pasa', 'bob', 'tx', 'users/bob', LOTE(), 'no'],
  [`${G} · lote final`, 'Con la sesión vieja el lote SÍ pasa (la marca ya está puesta)', 'bob@vieja', 'tx', 'users/bob', LOTE(), 'ok', EN_BAJA()],
  [`${G} · lote final`, 'Sin la constancia del consentimiento NO (el perfil no desaparece sin ella)', 'bob', 'tx', 'users/bob', sin(3), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Sin borrar el DNI NO (no queda un DNI huérfano)', 'bob', 'tx', 'users/bob', sin(2), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Sin borrar los datos privados NO', 'bob', 'tx', 'users/bob', sin(1), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Datos privados + DNI sin borrar el perfil NO', 'bob', 'tx', 'users/bob/privado/datos', sin(0), 'no', EN_BAJA()],
  [`${G} · lote final`, 'El perfil SOLO (sin lote) NO', 'bob', 'delete', 'users/bob', null, 'no', EN_BAJA()],
  [`${G} · lote final`, 'Los datos privados SOLOS NO', 'bob', 'delete', 'users/bob/privado/datos', null, 'no', EN_BAJA()],
  [`${G} · lote final`, 'El DNI SOLO NO', 'bob', 'delete', 'dnis/22222222', null, 'no', EN_BAJA()],
  [`${G} · lote final`, 'Borrar el DNI de OTRA persona NO (aunque el resto del lote esté bien)', 'bob', 'tx', 'users/bob',
    [['users/bob', null, 'delete'], ['users/bob/privado/datos', null, 'delete'], ['dnis/11111111', null, 'delete'], ['consentimientos/bob', CONSENT]], 'no', EN_BAJA()],
  [`${G} · lote final`, 'El lote correcto + borrar ADEMÁS el DNI de otra persona NO', 'bob', 'tx', 'users/bob', [...LOTE(), ['dnis/11111111', null, 'delete']], 'no', EN_BAJA()],
  [`${G} · lote final`, 'Otro vecino NO borra el perfil de bob', 'carl', 'tx', 'users/bob', LOTE(), 'no', { ...EN_BAJA(), 'users/carl': { uid: 'carl', nombre: 'Carl', enBaja: hace(60000) } }],
  [`${G} · lote final`, 'Constancia con otra versión del aviso NO (copia fiel)', 'bob', 'tx', 'users/bob', LOTE({ avisoVersion: 2 }), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Constancia con otra fecha de aceptación NO', 'bob', 'tx', 'users/bob', LOTE({ avisoEn: new Date(1600000000000) }), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Constancia con la fecha de baja del cliente NO', 'bob', 'tx', 'users/bob', LOTE({ bajaEn: new Date() }), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Constancia con el DNI adentro NO (sin datos personales)', 'bob', 'tx', 'users/bob', LOTE({ dni: '22222222' }), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Constancia con el teléfono adentro NO', 'bob', 'tx', 'users/bob', LOTE({ telefono: '922222222' }), 'no', EN_BAJA()],
  [`${G} · lote final`, 'Un vecino suspendido NO hace el lote (lo completa el admin)', 'bob', 'tx', 'users/bob', LOTE(), 'no', EN_BAJA('bob', { suspendido: true })],
  [`${G} · lote final`, 'El admin completa una baja atascada SIN la constancia NO (paso B, 0027 punto 4): la transacción debe dejar consentimientos/{uid}', 'admin', 'tx', 'users/bob', sin(3), 'no', EN_BAJA()],
  [`${G} · lote final`, 'El admin completa una baja atascada con la constancia y su entrada de auditoría', 'admin', 'tx', 'users/bob', LOTE(), 'ok', EN_BAJA()],
  [`${G} · lote final`, 'El admin borra el perfil SOLO (sin constancia) NO', 'admin', 'tx', 'users/bob', [['users/bob', null, 'delete']], 'no', EN_BAJA()],
  [`${G} · lote final`, 'La constancia del admin con otra versión del aviso NO (copia fiel)', 'admin', 'tx', 'users/bob', LOTE({ avisoVersion: 2 }), 'no', EN_BAJA()],
  [`${G} · lote final`, 'El admin deja la constancia al completar la baja', 'admin', 'tx', 'users/bob', LOTE(), 'ok', EN_BAJA()],
);

// ===== La constancia del consentimiento =====
casos.push(
  [`${G} · constancia`, 'El dueño NO la crea fuera de su baja', 'bob', 'set', 'consentimientos/bob', CONSENT, 'no'],
  [`${G} · constancia`, 'El dueño la crea con la marca (sola)', 'bob', 'set', 'consentimientos/bob', CONSENT, 'ok', EN_BAJA()],
  [`${G} · constancia`, 'Otro vecino NO la crea', 'carl', 'set', 'consentimientos/bob', CONSENT, 'no', EN_BAJA()],
  [`${G} · constancia`, 'Se puede reescribir si el vecino vuelve a darse de baja (misma regla)', 'bob', 'set', 'consentimientos/bob', CONSENT, 'ok',
    { ...EN_BAJA(), 'consentimientos/bob': { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: hace(86400000) } }],
  [`${G} · constancia`, 'Solo el admin la lee', 'admin', 'get', 'consentimientos/bob', null, 'ok', { 'consentimientos/bob': { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: hace(1000) } }],
  [`${G} · constancia`, 'El dueño NO la lee', 'bob', 'get', 'consentimientos/bob', null, 'no', { 'consentimientos/bob': { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: hace(1000) } }],
  [`${G} · constancia`, 'El dueño NO la borra', 'bob', 'delete', 'consentimientos/bob', null, 'no', { ...EN_BAJA(), 'consentimientos/bob': { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: hace(1000) } }],
  [`${G} · constancia`, 'La constancia no se puede actualizar a mano (versión distinta)', 'admin', 'update', 'consentimientos/bob', { avisoVersion: 5 }, 'no', { 'consentimientos/bob': { avisoVersion: 1, avisoEn: new Date(1700000000000), bajaEn: hace(1000) } }],
);

// ===== Lo que dejan al irse: pedidos, viajes y chats de otras personas (se anonimiza la parte del vecino) =====
casos.push(
  [`${G} · anonimizar`, 'El comprador vacía su teléfono y su nombre en un pedido', 'alice', 'update', 'pedidos/p1', { telefonoComprador: '', nombreComprador: 'Vecino eliminado' }, 'ok'],
  [`${G} · anonimizar`, 'El vendedor vacía su teléfono y su nombre en un pedido', 'seller', 'update', 'pedidos/p1', { telefonoVendedor: '', nombreVendedor: 'Vecino eliminado' }, 'ok'],
  [`${G} · anonimizar`, 'El comprador NO vacía el teléfono del vendedor', 'alice', 'update', 'pedidos/p1', { telefonoVendedor: '' }, 'no'],
  [`${G} · anonimizar`, 'El chofer vacía su teléfono y su nombre en un viaje terminado', 'drv', 'update', 'viajes/bob', { telefonoChofer: '', nombreChofer: 'Vecino eliminado' }, 'ok'],
  [`${G} · anonimizar`, 'Un participante vacía el último mensaje del chat', 'alice', 'update', 'chats/alice_bob_social', { lastMessage: '' }, 'ok'],
  [`${G} · anonimizar`, 'El remitente borra su mensaje del chat', 'alice', 'delete', 'chats/alice_bob_social/messages/m1', null, 'ok'],
);

// ===== Comentarios de noticias: guardan el uid del autor (para poder borrarlos al darse de baja) =====
casos.push(
  [`${G} · comentarios`, 'Comentar una noticia con su uidAutor vale', 'bob', 'set', 'noticias/n1/comentarios/c2', { uidAutor: 'bob', contenido: 'x' }, 'ok'],
  [`${G} · comentarios`, 'Comentar una noticia SIN uidAutor NO', 'bob', 'set', 'noticias/n1/comentarios/c2', { contenido: 'x' }, 'no'],
  [`${G} · comentarios`, 'Comentar una noticia con el uid de OTRO NO', 'bob', 'set', 'noticias/n1/comentarios/c2', { uidAutor: 'alice', contenido: 'x' }, 'no'],
  [`${G} · comentarios`, 'El admin comenta una noticia sin uidAutor', 'admin', 'set', 'noticias/n1/comentarios/c2', { contenido: 'x' }, 'ok'],
  [`${G} · comentarios`, 'Consulta de grupo «comentarios» (para buscar los propios por uidAutor) con sesión', 'bob', 'cgroup', 'comentarios', null, 'ok'],
  [`${G} · comentarios`, 'Consulta de grupo «comentarios» sin sesión NO', 'anon', 'cgroup', 'comentarios', null, 'no'],
);

// ===== La baja se REANUDA: repetir un borrado cuyo documento ya no existe no debe fallar (hallazgo de la prueba de residuos, baja.test.js) =====
const VENCIDO = { 'appConfig/membresia': { habilitada: true, cobroDesde: hace(10 * 86400000), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 } };
casos.push(
  [G + ' · reanudar', 'El pasajero borra su viaje aunque ya no exista (el id es su uid)', 'carl', 'delete', 'viajes/carl', null, 'ok'],
  [G + ' · reanudar', 'Otro vecino NO borra el viaje (inexistente) de carl', 'alice', 'delete', 'viajes/carl', null, 'no'],
  [G + ' · reanudar', 'Con la marca, repite el borrado de su solicitud de vendedor ya borrada', 'bob', 'delete', 'solicitudes_vendedor/bob', null, 'ok', EN_BAJA()],
  [G + ' · reanudar', 'SIN la marca NO repite el borrado de la solicitud de vendedor', 'bob', 'delete', 'solicitudes_vendedor/bob', null, 'no'],
  [G + ' · reanudar', 'Otro vecino NO borra la solicitud de vendedor (inexistente) de bob', 'carl', 'delete', 'solicitudes_vendedor/bob', null, 'no', { ...EN_BAJA(), 'users/carl': { uid: 'carl', nombre: 'Carl', enBaja: hace(60000) } }],
  [G + ' · reanudar', 'Con la marca, repite el borrado de la dirección del vendedor aunque el padre ya no exista', 'bob', 'delete', 'solicitudes_vendedor/bob/documentos/direccion', null, 'ok', EN_BAJA()],
  [G + ' · reanudar', 'SIN la marca NO repite el borrado de la dirección del vendedor', 'bob', 'delete', 'solicitudes_vendedor/bob/documentos/direccion', null, 'no'],
  [G + ' · reanudar', 'Con la marca, repite el borrado de los documentos del chofer ya borrados', 'bob', 'delete', 'solicitudes_chofer/bob/documentos/identidad', null, 'ok', EN_BAJA()],
  [G + ' · reanudar', 'Repite el borrado de su ubicación en vivo aunque ya no exista', 'bob', 'delete', 'choferes_activos/bob', null, 'ok'],
  [G + ' · reanudar', 'Con la marca, repite el borrado de su freno de reportes', 'bob', 'delete', 'reportes_app_limite/bob', null, 'ok', EN_BAJA()],
);

// ===== El vecino puede ENCONTRAR lo suyo aunque su membresía esté vencida (hallazgos de la prueba de residuos) =====
const PR = { 'promociones/prb': { targetId: 'seller', targetNombre: 'Tienda', activa: true, vendedorVenceEl: hace(3 * 86400000) }, ...VENCIDO };
casos.push(
  [G + ' · encontrar', 'El vendedor con la membresía VENCIDA lee su banner (targetId = su uid)', 'seller', 'get', 'promociones/prb', null, 'ok', PR],
  [G + ' · encontrar', 'El vendedor con la membresía vencida lista SUS banners (where targetId == su uid)', 'seller', 'query', 'promociones', ['targetId', 'seller'], 'ok', PR],
  [G + ' · encontrar', 'Otro vecino NO lee el banner de un vendedor vencido', 'carl', 'get', 'promociones/prb', null, 'no', PR],
  [G + ' · encontrar', 'Otro vecino NO lista los banners de un vendedor vencido (where targetId == seller)', 'carl', 'query', 'promociones', ['targetId', 'seller'], 'no', PR],
  [G + ' · encontrar', 'Un vecino NO lista todos los banners sin filtro cuando hay uno vencido', 'carl', 'list', 'promociones', null, 'no', PR],
  [G + ' · encontrar', 'Quien denunció lee SU denuncia', 'bob', 'get', 'reportes/rep1', null, 'ok'],
  [G + ' · encontrar', 'Quien denunció lista SUS denuncias (where reportedBy == su uid)', 'bob', 'query', 'reportes', ['reportedBy', 'bob'], 'ok'],
  [G + ' · encontrar', 'Otro vecino NO lee la denuncia ajena', 'alice', 'get', 'reportes/rep1', null, 'no'],
  [G + ' · encontrar', 'Otro vecino NO lista las denuncias de bob', 'alice', 'query', 'reportes', ['reportedBy', 'bob'], 'no'],
  [G + ' · encontrar', 'Un vecino NO lista todas las denuncias sin filtro', 'alice', 'list', 'reportes', null, 'no'],
  [G + ' · encontrar', 'El admin lista todas las denuncias', 'admin', 'list', 'reportes', null, 'ok'],
);

module.exports = { casos };
