// Pruebas de firestore.rules con el emulador (spec 009, S1).
// Ejecutar: npm run test:rules   (desde functions/)
// Variables opcionales:
//   RULES_FILE  ruta de las reglas a probar (por defecto ../firestore.rules)
//   WRITE_DOC=1 regenera sdd/specs/009-seguridad/pruebas-reglas.md con los resultados
const { test, before, after, beforeEach } = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const firestoreCompat = () => require('firebase/compat/app').firestore;
const RULES = process.env.RULES_FILE || path.join(__dirname, '..', '..', 'firestore.rules');
const DOC_OUT = path.join(__dirname, '..', '..', 'sdd', 'specs', '009-seguridad', 'pruebas-reglas.md');

let env;
const results = [];

// ---------------------------------------------------------------------------
// Datos de partida (se recargan antes de cada caso)
// ---------------------------------------------------------------------------
const SEED = {
  'users/alice': { uid: 'alice', nombre: 'Alice', esVendedor: false, esChofer: false, bio: '' },
  'users/bob': { uid: 'bob', nombre: 'Bob', esVendedor: false, esChofer: false },
  'users/carl': { uid: 'carl', nombre: 'Carl' },
  'users/susp': { uid: 'susp', nombre: 'Suspendido', suspendido: true },
  'users/drv': { uid: 'drv', nombre: 'Chofer', esChofer: true },
  'users/drv2': { uid: 'drv2', nombre: 'Otro chofer', esChofer: true },
  'users/seller': { uid: 'seller', nombre: 'Vendedor', esVendedor: true },
  'users/bob/notificaciones/n1': { titulo: 'Hola', descripcion: 'x', leida: false, tipo: 'comunidad', timestamp: 1 },
  'users/alice/guardados/g1': { postId: 'post1' },
  'users/alice/amigos/bob': { friendUid: 'bob' },
  'users/bob/amigos/alice': { friendUid: 'alice' },
  'users/bob/solicitudes/alice': { senderUid: 'alice', status: 'pending' },
  'users/carl/callInvites/alice_bob_social': { channelId: 'alice_bob_social', fromUid: 'alice', status: 'ringing' },
  'chats/alice_bob_social': { participants: ['alice', 'bob'], lastMessage: 'hola' },
  'chats/alice_bob_social/messages/m1': { text: 'hola', senderId: 'alice' },
  'chats/bob_susp_social': { participants: ['bob', 'susp'] },
  'calls/alice_bob_social': { participants: {} },
  'pedidos/p1': { uidComprador: 'alice', uidVendedor: 'seller', estado: 'Pendiente', telefonoComprador: '911111111', telefonoVendedor: '933333333' },
  'viajes/alice': { idViaje: 'alice', uidPasajero: 'alice', uidChofer: '', estado: 'Solicitado', choferPreferido: '' },
  'viajes/bob': { idViaje: 'bob', uidPasajero: 'bob', uidChofer: 'drv', estado: 'Solicitado', choferPreferido: '', telefonoPasajero: '922222222', telefonoChofer: '944444444' },
  'choferes_activos/drv': { uid: 'drv' },
  'ratings/r1': { uidPasajero: 'bob', uidChofer: 'drv', rating: 5 },
  'publicaciones/post1': {
    uidAutor: 'alice', contenido: 'hola', likes: 0, likedBy: [], commentCount: 0, shareCount: 0, reportes: 0, destacado: false,
  },
  'publicaciones/post1/comentarios/c1': { uidAutor: 'bob', contenido: 'ok' },
  'noticias/n1': { titulo: 'Noticia' },
  'noticias/n1/comentarios/c1': { uidAutor: 'bob' },
  'obras/o1': { titulo: 'Obra' },
  'appConfig/home': { frase: 'x' },
  'appConfig/global': { x: 1 },
  'promociones/pr1': { titulo: 'P' },
  'publicidad/ad1': { uidVendedor: 'seller', activo: true },
  'productos/prod1': { uidVendedor: 'seller', nombre: 'Prod' },
  'solicitudes_chofer/alice': { uid: 'alice', estado: 'Pendiente' },
  'solicitudes_chofer/drv': { uid: 'drv', estado: 'Aprobado' },
  // Spec 010: datos personales fuera del perfil público
  // Spec 026: datos privados con el contrato nuevo (dni, telefono declarado, correo de Google, consentimiento) y el DNI reservado en dnis/{dni}
  'users/alice/privado/datos': { dni: '11111111', telefono: '911111111', correo: 'alice@example.com', avisoVersion: 1, avisoEn: new Date(1700000000000) },
  'users/bob/privado/datos': { dni: '22222222', telefono: '922222222', correo: 'bob@example.com', avisoVersion: 1, avisoEn: new Date(1700000000000) },
  'dnis/11111111': { uid: 'alice', creadoEn: new Date(1700000000000) },
  'dnis/22222222': { uid: 'bob', creadoEn: new Date(1700000000000) },
  'users/pwd': { uid: 'pwd', nombre: 'Cuenta de correo' }, // perfil de alguien que entra con correo y contraseña (no es Google)
  'solicitudes_chofer/drv/documentos/identidad': { dni: '44444444', fotoDni: 'AAAA', fotoLicencia: 'BBBB' },
  // Perfil de prueba ANTIGUO que aún trae dni/telefono (se limpian en la spec 020)
  'users/viejo': { uid: 'viejo', nombre: 'Viejo', dni: '55555555', telefono: '955555555' },
  'solicitudes_vendedor/sv1': { uid: 'alice', estado: 'Pendiente' },
  'solicitudes_publicidad/sp1': { uidVendedor: 'seller', estado: 'pendiente' },
  'resenas_tiendas/rt1': { uidUsuario: 'bob', uidVendedor: 'seller' },
  'resenas_productos/rp1': { uidUsuario: 'bob' },
  'compartidos/cp1': { uidUsuario: 'bob', postId: 'post1' },
  'reportes/rep1': { reportedBy: 'bob', reportedUser: 'carl' },
  'autoridades/a1': { cargo: 'Alcalde', nombreApellido: 'Autoridad de prueba' },
  'lideres/l1': { calle: 'Avenida Principal', nombreApellido: 'Líder de prueba', celular: '912345678' },
  'notificaciones/g1': { titulo: 'Global' },
  'alertas_seguridad/al1': { tipo: 'panico' },
};

async function seed() {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const [p, data] of Object.entries(SEED)) await db.doc(p).set(data);
  });
}

// ---------------------------------------------------------------------------
// Identidades
// ---------------------------------------------------------------------------
// Spec 026 (decisión 0020/0021): los vecinos entran con GOOGLE (con el correo verificado de su cuenta); los ADMIN de los paneles, con correo y
// contraseña (el claim `admin` no depende del proveedor). Identidades especiales:
//   adminGoogle  = admin que entra con Google (también vale)
//   pwd          = vecino con perfil pero con sesión de correo y contraseña (cuentas creadas por la API): NO debe escribir como vecino
//   sinperfil    = cuenta de Google SIN perfil todavía (recién autenticada, antes del registro): no tiene active()
//   nuevo1, nuevo2 = cuentas de Google sin perfil para los casos del registro
const PROVEEDOR = { pwd: 'password', pwdnuevo: 'password', admin: 'password' };
//   noverif      = Google con el correo SIN verificar;  pwdnuevo = correo y contraseña sin perfil
//   <uid>@vieja  = la misma cuenta pero con la sesión iniciada hace 20 minutos (spec 028: el reingreso reciente es de <= 10 min)
function dbFor(who) {
  const ahora = Math.floor(Date.now() / 1000);
  if (who === 'anon') return env.unauthenticatedContext().firestore();
  if (who === 'admin') return env.authenticatedContext('admin1', { admin: true, auth_time: ahora, firebase: { sign_in_provider: 'password' } }).firestore();
  if (who === 'adminGoogle') return env.authenticatedContext('admin2', { admin: true, auth_time: ahora, firebase: { sign_in_provider: 'google.com' } }).firestore();
  const vieja = who.endsWith('@vieja');
  const id = vieja ? who.slice(0, -'@vieja'.length) : who;
  return env.authenticatedContext(id, {
    auth_time: vieja ? ahora - 1200 : ahora,
    firebase: { sign_in_provider: PROVEEDOR[id] || 'google.com' },
    email: `${id}@example.com`,
    email_verified: id !== 'noverif',
  }).firestore(); // alice, bob, carl, susp, drv, drv2, seller, newbie, pwd, sinperfil, nuevo1, nuevo2…
}

const OPS = {
  get: (db, p) => db.doc(p).get(),
  list: (db, p) => db.collection(p).get(),
  query: (db, p, d) => db.collection(p).where(d[0], '==', d[1]).get(),
  queryArr: (db, p, d) => db.collection(p).where(d[0], 'array-contains', d[1]).get(),
  set: (db, p, d) => db.doc(p).set(d),
  merge: (db, p, d) => db.doc(p).set(d, { merge: true }),
  update: (db, p, d) => db.doc(p).update(d),
  delete: (db, p) => db.doc(p).delete(),
  cgroup: (db, p) => db.collectionGroup(p).get(),
  // Transacción con varias escrituras (spec 024: publicar versión + historial). d = [[ruta, datos], ...]; `p` solo describe el caso.
  // Cada entrada puede llevar un tercer valor: 'update' (t.update) o 'delete' (t.delete); sin él, t.set.
  tx: (db, p, d) => db.runTransaction(async (t) => {
    for (const [ruta, datos, modo] of d) {
      if (modo === 'delete') t.delete(db.doc(ruta));
      else if (modo === 'merge') t.set(db.doc(ruta), datos, { merge: true });
      else if (modo === 'update') t.update(db.doc(ruta), datos);
      else t.set(db.doc(ruta), datos);
    }
  }),
  rango: (db, p, d) => db.collection(p).where(d[0], '>', d[1]).get(), // lista con filtro `campo > límite` (membresía, spec 023)
  // Consulta con varias cláusulas, como las de las apps: d = { w: [[campo, op, valor], ...], o: ['campo', '__name__'], n: límite }
  consulta: (db, p, d) => {
    const { firestore: FS } = require('firebase/compat/app');
    let q = db.collection(p);
    for (const [campo, op, valor] of d.w) q = q.where(campo, op, valor);
    for (const campo of d.o || []) q = q.orderBy(campo === '__name__' ? FS.FieldPath.documentId() : campo);
    if (d.n) q = q.limit(d.n);
    return q.get();
  },
};

// ---------------------------------------------------------------------------
// Payloads REALES del Directorio (spec 018): salen de los mismos módulos que usan los clientes, no de copias a mano.
//  - web:   cruce-dashboard/src/directorio/validacion.js (normaliza) + repositorio.js (soloContrato: solo los campos CAMPOS)
//  - móvil: cruce-dashboard/app/.../data/DirectorioRepo.kt (mapOf con normalizarTexto / normalizarTelefono)
// validacion.js es ESM puro: se carga quitando `export` (sin dependencias). Los campos se LEEN de repositorio.js y de
// DirectorioRepo.kt; si alguien cambia el contrato en un cliente, la prueba "contrato de campos" falla.
// ---------------------------------------------------------------------------
const RAIZ = path.join(__dirname, '..', '..');
const leerFuente = (rel) => fs.readFileSync(path.join(RAIZ, rel), 'utf8');
const SRC_VALIDACION = 'cruce-dashboard/src/directorio/validacion.js';
const SRC_REPO_WEB = 'cruce-dashboard/src/directorio/repositorio.js';
const SRC_REPO_MOVIL = 'cruce-dashboard/app/src/main/java/com/mypk2/myapplication/data/DirectorioRepo.kt';
const VAL = new Function(leerFuente(SRC_VALIDACION).replace(/^export /gm, '') + '; return { validarAutoridad, validarLider };')();
const camposWeb = (clave) => {
  const m = leerFuente(SRC_REPO_WEB).match(new RegExp(clave + ':\\s*\\[([^\\]]*)\\]'));
  return m ? m[1].split(',').map((x) => x.trim().replace(/['"]/g, '')).filter(Boolean) : [];
};
const camposMovil = (funcion) => {
  const fuente = leerFuente(SRC_REPO_MOVIL);
  const ini = fuente.indexOf('suspend fun ' + funcion);
  const cuerpo = fuente.slice(ini, fuente.indexOf('suspend fun', ini + 10));
  return [...cuerpo.matchAll(/"(\w+)"\s+to\s/g)].map((x) => x[1]);
};
// Lo que enviaría el panel web (addDoc / updateDoc): valores validados y normalizados, solo los campos del contrato.
const webAutoridad = VAL.validarAutoridad({ cargo: '  Teniente Gobernador ', nombreApellido: ' Juan Pérez Rojas ' }).valores;
const webAutoridadConCelular = VAL.validarAutoridad({ cargo: 'Alcalde', nombreApellido: 'Juan Pérez', celular: '912 345-678' }).valores;
const webLider = VAL.validarLider({ calle: ' Jirón Los Olivos ', nombreApellido: 'Rosa Díaz', celular: '987 654-321' }).valores;
// Lo que enviaría el móvil (mismos campos; normalizarTexto = trim, normalizarTelefono = sin espacios ni guiones).
const movilAutoridad = { cargo: 'Alcalde'.trim(), nombreApellido: ' Luis Torres '.trim() };
const movilLider = { calle: 'Avenida Principal', nombreApellido: 'Ana Quispe', celular: '912 345-678'.replace(/[\s-]/g, '') };
const T = (n) => 'x'.repeat(n);
const AUT = { cargo: 'Regidor', nombreApellido: 'Persona Nueva' };
const DEL_CAMPO = require('firebase/compat/app').firestore.FieldValue.delete(); // deleteField(): quitar el celular de una autoridad
const LID = { calle: 'Jirón Sol', nombreApellido: 'Persona Nueva', celular: '987654321' };

// ---------------------------------------------------------------------------
// Casos: [grupo, descripción, identidad, operación, ruta, datos, resultado esperado ('ok' | 'no')]
// ---------------------------------------------------------------------------
const ALERTA_OK = { tipo: 'panico', mensaje: 'Botón presionado', ubicacion: 'Calle 1' };
const nuevoUser = { uid: 'newbie', nombre: 'Nuevo', esVendedor: false, esChofer: false, esAdmin: false };
// Topes de la spec 010 (el cliente declara el mismo número: ver la prueba de contrato del final)
const TOPE_FOTO = 300000;
const FOTO = (n) => 'x'.repeat(n);
const PRIV = { dni: '33333333', telefono: '933333333' };
const IDENT = { dni: '22222222', fotoDni: FOTO(1000), fotoLicencia: FOTO(1000) };

const { casos: CASOS_MEMBRESIA } = require('./membresia.cases');
const { casos: CASOS_VERSION, CAMPOS: CAMPOS_VERSION } = require('./version.cases');
const { casos: CASOS_REPORTES, CAMPOS: CAMPOS_REPORTE } = require('./reportes.cases');
const { casos: CASOS_REGISTRO } = require('./registro.cases');
const { casos: CASOS_DIRECCION } = require('./direccion.cases');
const { casos: CASOS_VIAJE } = require('./viaje.cases');
const { casos: CASOS_IMAGENES } = require('./imagenes.cases');
const { casos: CASOS_CARTEL } = require('./cartel.cases');
const { casos: CASOS_BAJA } = require('./baja.cases');
const { casos: CASOS_AUDITORIA, auditoriaAuto } = require('./auditoria.cases');
// La limpieza de vencidos (spec 031) es SOLO del paso B: contra el paso A no se carga (pasoA.cases.js comprueba que ahí no existe)
const CASOS_LIMPIEZA = process.env.PASO === 'A' ? [] : require('./limpieza.cases').casos;
// Paso A (decisión 0026): PASO=A añade los casos de «lo viejo sigue valiendo»; se corren contra firestore.rules.paso-a.candidata (scripts/comparar-paso-a.js)
const CASOS_PASO_A = process.env.PASO === 'A' ? require('./pasoA.cases').casos : [];
const C = [
  // ---- Sin sesión ----
  ['Sin sesión', 'No lee noticias', 'anon', 'get', 'noticias/n1', null, 'no'],
  ['Sin sesión', 'No lista usuarios', 'anon', 'list', 'users', null, 'no'],
  ['Sin sesión', 'No escribe en users', 'anon', 'merge', 'users/alice', { bio: 'x' }, 'no'],
  ['Sin sesión', 'No escribe en notificaciones de un usuario', 'anon', 'set', 'users/bob/notificaciones/x', { titulo: 'x' }, 'no'],
  ['Sin sesión', 'No lee notificaciones globales', 'anon', 'get', 'notificaciones/g1', null, 'no'],
  ['Sin sesión', 'No escribe en productos', 'anon', 'set', 'productos/x', { uidVendedor: 'seller' }, 'no'],

  // ---- users ----
  ['users', 'Vecino con sesión lee perfil de otro', 'alice', 'get', 'users/bob', null, 'ok'],
  ['users', 'Vecino con sesión lista usuarios', 'alice', 'list', 'users', null, 'ok'],
  // (El alta del perfil es ahora el lote del registro con Google: ver registro.cases.js. Un perfil suelto, sin los otros dos documentos, se rechaza.)
  ['users', 'Un perfil SUELTO (sin datos privados ni DNI en el lote) ya no se crea', 'newbie', 'set', 'users/newbie', nuevoUser, 'no'],
  ['users', 'Registro: no crea perfil con id ajeno', 'newbie', 'set', 'users/otro', nuevoUser, 'no'],
  ['users', 'Registro: no se crea como chofer', 'newbie', 'set', 'users/newbie', { ...nuevoUser, esChofer: true }, 'no'],
  ['users', 'Registro: no se crea como vendedor', 'newbie', 'set', 'users/newbie', { ...nuevoUser, esVendedor: true }, 'no'],
  ['users', 'Registro: no se crea como admin', 'newbie', 'set', 'users/newbie', { ...nuevoUser, esAdmin: true }, 'no'],
  ['users', 'Edita su bio', 'alice', 'update', 'users/alice', { bio: 'Hola' }, 'ok'],
  ['users', 'El token FCM YA NO se guarda en el perfil público (va en users/{uid}/dispositivo/fcm)', 'alice', 'update', 'users/alice', { fcmToken: 't' }, 'no'],
  ['users', 'No edita el perfil de otro vecino', 'alice', 'update', 'users/bob', { bio: 'hack' }, 'no'],
  ['users', 'No se vuelve chofer', 'alice', 'update', 'users/alice', { esChofer: true }, 'no'],
  ['users', 'No se vuelve vendedor', 'alice', 'update', 'users/alice', { esVendedor: true }, 'no'],
  ['users', 'No se vuelve admin (etiqueta)', 'alice', 'update', 'users/alice', { esAdmin: true }, 'no'],
  ['users', 'No se suspende / cambia su suspensión', 'alice', 'update', 'users/alice', { suspendido: true }, 'no'],
  ['users', 'No se pone motivo de suspensión', 'alice', 'update', 'users/alice', { motivoSuspension: 'x' }, 'no'],
  ['users', 'Pide ser chofer (choferStatus Pendiente)', 'alice', 'update', 'users/alice', { choferStatus: 'Pendiente' }, 'ok'],
  ['users', 'No se aprueba solo como chofer', 'alice', 'update', 'users/alice', { choferStatus: 'Aprobado' }, 'no'],
  ['users', 'No borra su perfil', 'alice', 'delete', 'users/alice', null, 'no'],
  ['users', 'Suspendido no edita su perfil', 'susp', 'update', 'users/susp', { bio: 'x' }, 'no'],
  ['users', 'Suspendido sí lee (la app lee su propio doc para avisar)', 'susp', 'get', 'users/susp', null, 'ok'],
  ['users', 'Admin suspende a un vecino', 'admin', 'update', 'users/alice', { suspendido: true, motivoSuspension: 'x' }, 'ok'],
  ['users', 'Admin asigna rol vendedor', 'admin', 'update', 'users/alice', { esVendedor: true }, 'ok'],
  ['users', 'Admin aprueba chofer', 'admin', 'update', 'users/alice', { esChofer: true, choferStatus: 'Aprobado' }, 'ok'],

  // ---- Notificaciones de usuario ----
  ['notificaciones (usuario)', 'Un vecino notifica a otro', 'alice', 'set', 'users/bob/notificaciones/x', { titulo: 'Llamada', tipo: 'llamada', leida: false, timestamp: 1 }, 'ok'],
  ['notificaciones (usuario)', 'Suspendido no notifica', 'susp', 'set', 'users/bob/notificaciones/x', { titulo: 'x' }, 'no'],
  ['notificaciones (usuario)', 'Dueño lee las suyas', 'bob', 'list', 'users/bob/notificaciones', null, 'ok'],
  ['notificaciones (usuario)', 'Otro vecino no lee las ajenas', 'alice', 'list', 'users/bob/notificaciones', null, 'no'],
  ['notificaciones (usuario)', 'Dueño marca leída', 'bob', 'update', 'users/bob/notificaciones/n1', { leida: true }, 'ok'],
  ['notificaciones (usuario)', 'Dueño no reescribe el título', 'bob', 'update', 'users/bob/notificaciones/n1', { titulo: 'otro' }, 'no'],
  ['notificaciones (usuario)', 'Dueño borra la suya', 'bob', 'delete', 'users/bob/notificaciones/n1', null, 'ok'],
  ['notificaciones (usuario)', 'Otro no borra la ajena', 'alice', 'delete', 'users/bob/notificaciones/n1', null, 'no'],
  ['notificaciones (usuario)', 'Admin notifica a todos', 'admin', 'set', 'users/bob/notificaciones/y', { titulo: 'Aviso' }, 'ok'],

  // ---- Amistades ----
  ['amigos / solicitudes', 'Escribe en la solicitud ajena con su propio uid', 'alice', 'set', 'users/carl/solicitudes/alice', { senderUid: 'alice', status: 'pending' }, 'ok'],
  ['amigos / solicitudes', 'No escribe en la solicitud ajena con otro uid', 'alice', 'set', 'users/carl/solicitudes/bob', { senderUid: 'bob' }, 'no'],
  ['amigos / solicitudes', 'Dueño lee sus solicitudes', 'bob', 'get', 'users/bob/solicitudes/alice', null, 'ok'],
  ['amigos / solicitudes', 'El remitente lee/borra su copia en el otro', 'alice', 'delete', 'users/bob/solicitudes/alice', null, 'ok'],
  ['amigos / solicitudes', 'Un tercero no lee solicitudes ajenas', 'carl', 'get', 'users/bob/solicitudes/alice', null, 'no'],
  ['amigos / solicitudes', 'Acepta amistad: escribe en amigos del otro con su uid', 'alice', 'set', 'users/carl/amigos/alice', { friendUid: 'alice' }, 'ok'],
  ['amigos / solicitudes', 'No escribe en amigos del otro con uid ajeno', 'alice', 'set', 'users/carl/amigos/bob', { friendUid: 'bob' }, 'no'],
  ['amigos / solicitudes', 'Escribe en sus propios amigos', 'alice', 'set', 'users/alice/amigos/carl', { friendUid: 'carl' }, 'ok'],
  ['amigos / solicitudes', 'Cualquier vecino lee amigos (perfil social)', 'carl', 'list', 'users/alice/amigos', null, 'ok'],
  ['amigos / solicitudes', 'Un tercero no borra una amistad ajena', 'carl', 'delete', 'users/alice/amigos/bob', null, 'no'],

  // ---- Invitaciones de llamada y guardados ----
  ['callInvites / guardados', 'Invita a un amigo (fromUid propio)', 'alice', 'set', 'users/bob/callInvites/ch1', { channelId: 'ch1', fromUid: 'alice', status: 'ringing' }, 'ok'],
  ['callInvites / guardados', 'No suplanta a otro como invitador', 'alice', 'set', 'users/bob/callInvites/ch1', { channelId: 'ch1', fromUid: 'carl' }, 'no'],
  ['callInvites / guardados', 'El invitado rechaza (borra su invitación)', 'carl', 'delete', 'users/carl/callInvites/alice_bob_social', null, 'ok'],
  ['callInvites / guardados', 'Otro no borra la invitación ajena', 'alice', 'delete', 'users/carl/callInvites/alice_bob_social', null, 'no'],
  ['callInvites / guardados', 'El invitado lee su invitación', 'carl', 'get', 'users/carl/callInvites/alice_bob_social', null, 'ok'],
  ['callInvites / guardados', 'Dueño guarda una publicación', 'alice', 'set', 'users/alice/guardados/g2', { postId: 'post2' }, 'ok'],
  ['callInvites / guardados', 'Otro no lee los guardados ajenos', 'bob', 'get', 'users/alice/guardados/g1', null, 'no'],
  ['callInvites / guardados', 'Otro no escribe guardados ajenos', 'bob', 'set', 'users/alice/guardados/g2', { postId: 'x' }, 'no'],

  // ---- Lecturas de documentos que aún no existen (la app escucha antes de crear) ----
  ['Doc inexistente', 'Vecino lee su solicitud de vendedor que aún no envió', 'bob', 'get', 'solicitudes_vendedor/bob', null, 'ok'],
  ['Doc inexistente', 'Vecino lee su solicitud de chofer que aún no envió', 'bob', 'get', 'solicitudes_chofer/bob', null, 'ok'],
  ['Doc inexistente', 'Vecino lee un chat suyo que aún no existe (id con su uid)', 'carl', 'get', 'chats/alice_carl_social', null, 'ok'],
  ['Doc inexistente', 'Vecino lee un perfil que no existe', 'alice', 'get', 'users/fantasma', null, 'ok'],
  ['Doc inexistente', 'Vecino lee un guardado propio inexistente', 'alice', 'get', 'users/alice/guardados/nuevo', null, 'ok'],
  ['Doc inexistente', 'Vecino lee una notificación propia inexistente', 'bob', 'get', 'users/bob/notificaciones/nueva', null, 'ok'],
  ['Doc inexistente', 'Vecino lee su invitación a llamada inexistente', 'carl', 'get', 'users/carl/callInvites/otra', null, 'ok'],
  ['Doc inexistente', 'Chofer lee su ubicación activa inexistente', 'drv2', 'get', 'choferes_activos/drv2', null, 'ok'],

  // ---- Contenido administrado ----
  ['Contenido admin', 'Vecino lee noticias', 'alice', 'get', 'noticias/n1', null, 'ok'],
  ['Contenido admin', 'Vecino no crea noticias', 'alice', 'set', 'noticias/x', { titulo: 'x' }, 'no'],
  ['Contenido admin', 'Admin crea noticias', 'admin', 'set', 'noticias/x', { titulo: 'x' }, 'ok'],
  ['Contenido admin', 'Vecino no edita obras', 'alice', 'update', 'obras/o1', { titulo: 'x' }, 'no'],
  ['Contenido admin', 'Admin edita obras', 'admin', 'update', 'obras/o1', { titulo: 'x' }, 'ok'],
  ['Contenido admin', 'Vecino lee appConfig', 'alice', 'get', 'appConfig/home', null, 'ok'],
  ['Contenido admin', 'Vecino no edita appConfig', 'alice', 'update', 'appConfig/home', { frase: 'x' }, 'no'],
  ['Contenido admin', 'Admin edita appConfig', 'admin', 'set', 'appConfig/global', { x: 2 }, 'ok'],
  ['Contenido admin', 'Vecino no crea promociones', 'alice', 'set', 'promociones/x', { titulo: 'x' }, 'no'],
  ['Contenido admin', 'Admin borra promociones', 'admin', 'delete', 'promociones/pr1', null, 'ok'],
  ['Contenido admin', 'Vecino lee publicidad', 'alice', 'get', 'publicidad/ad1', null, 'ok'],
  ['Contenido admin', 'Vendedor no crea publicidad (la crea el admin)', 'seller', 'set', 'publicidad/x', { uidVendedor: 'seller' }, 'no'],
  ['Contenido admin', 'Admin crea publicidad', 'admin', 'set', 'publicidad/x', { uidVendedor: 'seller' }, 'ok'],

  // ---- Directorio real (spec 018, decisión 0012 §2). Emergencias se eliminó (0013): no hay regla ni prueba de appConfig/emergencias ----
  ['Directorio', 'Vecino lee autoridades', 'alice', 'list', 'autoridades', null, 'ok'],
  ['Directorio', 'Vecino lee líderes de calle', 'alice', 'list', 'lideres', null, 'ok'],
  ['Directorio', 'Sin sesión no lee autoridades', 'anon', 'list', 'autoridades', null, 'no'],
  ['Directorio', 'Sin sesión no lee líderes', 'anon', 'list', 'lideres', null, 'no'],
  ['Directorio', 'Vecino no crea autoridades', 'alice', 'set', 'autoridades/x', { cargo: 'Alcalde', nombreApellido: 'Otra Persona' }, 'no'],
  ['Directorio', 'Vecino no edita autoridades', 'alice', 'update', 'autoridades/a1', { nombreApellido: 'Otra Persona' }, 'no'],
  ['Directorio', 'Vecino no borra autoridades', 'alice', 'delete', 'autoridades/a1', null, 'no'],
  ['Directorio', 'Vecino no crea líderes', 'alice', 'set', 'lideres/x', { calle: 'Jirón Sol', nombreApellido: 'Otra Persona', celular: '987654321' }, 'no'],
  ['Directorio', 'Vecino no edita el celular de un líder', 'alice', 'update', 'lideres/l1', { celular: '900000000' }, 'no'],
  ['Directorio', 'Vecino no borra líderes', 'alice', 'delete', 'lideres/l1', null, 'no'],
  ['Directorio', 'Vendedor no escribe en el directorio', 'seller', 'set', 'lideres/x', { calle: 'Jirón Sol', nombreApellido: 'Otra Persona', celular: '987654321' }, 'no'],
  ['Directorio', 'Suspendido no escribe en el directorio', 'susp', 'set', 'autoridades/x', { cargo: 'Alcalde', nombreApellido: 'Otra Persona' }, 'no'],
  ['Directorio', 'Admin crea autoridad', 'admin', 'set', 'autoridades/x', { cargo: 'Regidor', nombreApellido: 'Persona Nueva' }, 'ok'],
  ['Directorio', 'Admin edita autoridad (campos concretos)', 'admin', 'update', 'autoridades/a1', { nombreApellido: 'Persona Editada' }, 'ok'],
  ['Directorio', 'Admin elimina autoridad', 'admin', 'delete', 'autoridades/a1', null, 'ok'],
  ['Directorio', 'Admin crea líder de calle', 'admin', 'set', 'lideres/x', { calle: 'Jirón Sol', nombreApellido: 'Persona Nueva', celular: '987654321' }, 'ok'],
  ['Directorio', 'Admin edita líder (campos concretos)', 'admin', 'update', 'lideres/l1', { celular: '900000000' }, 'ok'],
  ['Directorio', 'Admin elimina líder', 'admin', 'delete', 'lideres/l1', null, 'ok'],
  ['Directorio', 'appConfig/emergencias no existe para vecinos: no se crea', 'alice', 'set', 'appConfig/emergencias', { items: [] }, 'no'],

  // ---- Directorio: FORMA del documento (validación en las reglas) ----
  ['Directorio forma', 'Web: addDoc de autoridad con el payload real (campos recortados)', 'admin', 'set', 'autoridades/w1', webAutoridad, 'ok'],
  ['Directorio forma', 'Web: addDoc de líder con el payload real (celular normalizado)', 'admin', 'set', 'lideres/w1', webLider, 'ok'],
  ['Directorio forma', 'Web: updateDoc de autoridad con los campos del contrato', 'admin', 'update', 'autoridades/a1', webAutoridad, 'ok'],
  ['Directorio forma', 'Web: updateDoc de líder con los campos del contrato', 'admin', 'update', 'lideres/l1', webLider, 'ok'],
  ['Directorio forma', 'Móvil: add de autoridad con el payload real', 'admin', 'set', 'autoridades/m1', movilAutoridad, 'ok'],
  ['Directorio forma', 'Móvil: add de líder con el payload real (celular normalizado)', 'admin', 'set', 'lideres/m1', movilLider, 'ok'],
  ['Directorio forma', 'Móvil: update de autoridad con los campos del contrato', 'admin', 'update', 'autoridades/a1', movilAutoridad, 'ok'],
  ['Directorio forma', 'Móvil: update de líder con los campos del contrato', 'admin', 'update', 'lideres/l1', movilLider, 'ok'],
  ['Directorio forma', 'Largo mínimo exacto (2 caracteres) es válido', 'admin', 'set', 'autoridades/x', { cargo: T(2), nombreApellido: T(2) }, 'ok'],
  ['Directorio forma', 'Largo máximo exacto (80 caracteres) es válido', 'admin', 'set', 'autoridades/x', { cargo: T(80), nombreApellido: T(80) }, 'ok'],
  ['Directorio forma', 'Autoridad con un campo extra', 'admin', 'set', 'autoridades/x', { ...AUT, orden: 1 }, 'no'],
  ['Directorio forma', 'Líder con un campo extra', 'admin', 'set', 'lideres/x', { ...LID, telefono: '987654321' }, 'no'],
  ['Directorio forma', 'Editar autoridad agregando un campo extra', 'admin', 'update', 'autoridades/a1', { ...AUT, orden: 1 }, 'no'],
  ['Directorio forma', 'Editar líder agregando un campo extra', 'admin', 'update', 'lideres/l1', { ...LID, extra: 'x' }, 'no'],
  ['Directorio forma', 'Autoridad sin nombreApellido', 'admin', 'set', 'autoridades/x', { cargo: 'Regidor' }, 'no'],
  // ---- Autoridad con CELULAR opcional (decisión 0033) ----
  ['Directorio celular', 'Autoridad SIN celular vale (sigue igual)', 'admin', 'set', 'autoridades/x', AUT, 'ok'],
  ['Directorio celular', 'Autoridad con un celular válido (9 dígitos, empieza por 9)', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '912345678' }, 'ok'],
  ['Directorio celular', 'Celular 900000000 y 999999999 (los extremos) valen', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '999999999' }, 'ok'],
  ['Directorio celular', 'Un update que AGREGA el celular a una autoridad que no lo tenía', 'admin', 'update', 'autoridades/a1', { celular: '987654321' }, 'ok'],
  ['Directorio celular', 'Un update que QUITA el celular (deleteField)', 'admin', 'update', 'autoridades/a1', { celular: DEL_CAMPO }, 'ok', { 'autoridades/a1': { ...AUT, celular: '912345678' } }],
  ['Directorio celular', 'Un update que CAMBIA el celular por otro válido', 'admin', 'update', 'autoridades/a1', { celular: '955555555' }, 'ok', { 'autoridades/a1': { ...AUT, celular: '912345678' } }],
  ['Directorio celular', 'Celular de 8 dígitos NO', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '91234567' }, 'no'],
  ['Directorio celular', 'Celular de 10 dígitos NO', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '9123456789' }, 'no'],
  ['Directorio celular', 'Celular que empieza por 8 NO', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '812345678' }, 'no'],
  ['Directorio celular', 'Celular con espacios o guiones NO', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '912 345 678' }, 'no'],
  ['Directorio celular', 'Celular vacío ("") NO: sin número = sin campo', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '' }, 'no'],
  ['Directorio celular', 'Celular numérico (no texto) NO', 'admin', 'set', 'autoridades/x', { ...AUT, celular: 912345678 }, 'no'],
  ['Directorio celular', 'Celular nulo NO', 'admin', 'set', 'autoridades/x', { ...AUT, celular: null }, 'no'],
  ['Directorio celular', 'Un update con un celular inválido NO', 'admin', 'update', 'autoridades/a1', { celular: '12345' }, 'no'],
  ['Directorio celular', 'Con celular, un campo extra NO', 'admin', 'set', 'autoridades/x', { ...AUT, celular: '912345678', telefono: '987654321' }, 'no'],
  ['Directorio celular', 'Quitar el cargo sigue siendo obligatorio aunque haya celular', 'admin', 'set', 'autoridades/x', { nombreApellido: 'Persona Nueva', celular: '912345678' }, 'no'],
  ['Directorio celular', 'Un vecino NO escribe el celular de una autoridad', 'alice', 'update', 'autoridades/a1', { celular: '987654321' }, 'no'],
  ['Directorio celular', 'Un vecino NO crea una autoridad con celular', 'alice', 'set', 'autoridades/x', { ...AUT, celular: '912345678' }, 'no'],
  ['Directorio celular', 'Sin sesión NO escribe el celular', 'anon', 'set', 'autoridades/x', { ...AUT, celular: '912345678' }, 'no'],
  ['Directorio celular', 'Un vecino SÍ lee la autoridad con su celular (es público para los vecinos con sesión)', 'alice', 'get', 'autoridades/a1', null, 'ok', { 'autoridades/a1': { ...AUT, celular: '912345678' } }],
  ['Directorio celular', 'Sin sesión NO lee la autoridad con celular', 'anon', 'get', 'autoridades/a1', null, 'no', { 'autoridades/a1': { ...AUT, celular: '912345678' } }],
  ['Directorio forma', 'Líder sin celular', 'admin', 'set', 'lideres/x', { calle: 'Jirón Sol', nombreApellido: 'Persona Nueva' }, 'no'],
  ['Directorio forma', 'Autoridad con cargo de 1 carácter', 'admin', 'set', 'autoridades/x', { ...AUT, cargo: T(1) }, 'no'],
  ['Directorio forma', 'Autoridad con cargo de 81 caracteres', 'admin', 'set', 'autoridades/x', { ...AUT, cargo: T(81) }, 'no'],
  ['Directorio forma', 'Autoridad con nombre de 1 carácter', 'admin', 'set', 'autoridades/x', { ...AUT, nombreApellido: T(1) }, 'no'],
  ['Directorio forma', 'Autoridad con nombre de 81 caracteres', 'admin', 'set', 'autoridades/x', { ...AUT, nombreApellido: T(81) }, 'no'],
  ['Directorio forma', 'Líder con calle de 1 carácter', 'admin', 'set', 'lideres/x', { ...LID, calle: T(1) }, 'no'],
  ['Directorio forma', 'Líder con calle de 81 caracteres', 'admin', 'set', 'lideres/x', { ...LID, calle: T(81) }, 'no'],
  ['Directorio forma', 'Líder con nombre de 81 caracteres', 'admin', 'set', 'lideres/x', { ...LID, nombreApellido: T(81) }, 'no'],
  ['Directorio forma', 'Líder con celular de 8 dígitos', 'admin', 'set', 'lideres/x', { ...LID, celular: '98765432' }, 'no'],
  ['Directorio forma', 'Líder con celular de 10 dígitos', 'admin', 'set', 'lideres/x', { ...LID, celular: '9876543210' }, 'no'],
  ['Directorio forma', 'Líder con celular que no empieza por 9', 'admin', 'set', 'lideres/x', { ...LID, celular: '887654321' }, 'no'],
  ['Directorio forma', 'Líder con celular con espacios sin normalizar', 'admin', 'set', 'lideres/x', { ...LID, celular: '987 654 321' }, 'no'],
  ['Directorio forma', 'Líder con celular con letras', 'admin', 'set', 'lideres/x', { ...LID, celular: '98765432a' }, 'no'],
  ['Directorio forma', 'Líder con celular como número y no texto', 'admin', 'set', 'lideres/x', { ...LID, celular: 987654321 }, 'no'],
  ['Directorio forma', 'Autoridad con cargo que no es texto', 'admin', 'set', 'autoridades/x', { ...AUT, cargo: 12345 }, 'no'],
  ['Directorio forma', 'Editar líder dejando el celular de 8 dígitos', 'admin', 'update', 'lideres/l1', { celular: '98765432' }, 'no'],
  ['Directorio forma', 'Editar autoridad dejando el cargo de 1 carácter', 'admin', 'update', 'autoridades/a1', { cargo: T(1) }, 'no'],

  // ---- Privacidad de datos personales (spec 010, decisión 0014) ----
  // users/{uid}/privado/datos: lectura
  ['Privacidad', 'El dueño lee sus datos privados', 'alice', 'get', 'users/alice/privado/datos', null, 'ok'],
  ['Privacidad', 'El admin lee los datos privados de un vecino', 'admin', 'get', 'users/alice/privado/datos', null, 'ok'],
  ['Privacidad', 'Otro vecino NO lee los datos privados', 'bob', 'get', 'users/alice/privado/datos', null, 'no'],
  ['Privacidad', 'Un vendedor NO lee los datos privados de otro', 'seller', 'get', 'users/alice/privado/datos', null, 'no'],
  ['Privacidad', 'Sin sesión NO lee datos privados', 'anon', 'get', 'users/alice/privado/datos', null, 'no'],
  ['Privacidad', 'Otro vecino NO lista la subcolección privado de alguien', 'bob', 'list', 'users/alice/privado', null, 'no'],
  ['Privacidad', 'Consulta de grupo `privado`: el admin sí (búsqueda del panel)', 'admin', 'cgroup', 'privado', null, 'ok'],
  ['Privacidad', 'Consulta de grupo `privado`: un vecino NO', 'alice', 'cgroup', 'privado', null, 'no'],
  ['Privacidad', 'Consulta de grupo `privado`: sin sesión NO', 'anon', 'cgroup', 'privado', null, 'no'],
  // users/{uid}/privado/datos: escritura
  ['Privacidad', 'Los datos privados YA NO se crean aparte (solo en el lote del registro)', 'carl', 'set', 'users/carl/privado/datos', PRIV, 'no'],
  ['Privacidad', 'Nadie crea datos privados a nombre de otro', 'bob', 'set', 'users/carl/privado/datos', PRIV, 'no'],
  ['Privacidad', 'El admin NO escribe datos privados ajenos', 'admin', 'set', 'users/carl/privado/datos', PRIV, 'no'],
  ['Privacidad', 'El suspendido no crea datos privados', 'susp', 'set', 'users/susp/privado/datos', PRIV, 'no'],
  ['Privacidad', 'El dueño cambia su teléfono', 'alice', 'update', 'users/alice/privado/datos', { telefono: '922222222' }, 'ok'],
  ['Privacidad', 'El dueño NO cambia su DNI', 'alice', 'update', 'users/alice/privado/datos', { dni: '99999999' }, 'no'],
  ['Privacidad', 'Datos privados con un campo extra', 'carl', 'set', 'users/carl/privado/datos', { ...PRIV, direccion: 'Calle 1' }, 'no'],
  ['Privacidad', 'Datos privados sin teléfono', 'carl', 'set', 'users/carl/privado/datos', { dni: '33333333' }, 'no'],
  ['Privacidad', 'Datos privados con DNI que no es texto', 'carl', 'set', 'users/carl/privado/datos', { ...PRIV, dni: 33333333 }, 'no'],
  ['Privacidad', 'Datos privados con DNI de 21 caracteres', 'carl', 'set', 'users/carl/privado/datos', { ...PRIV, dni: FOTO(21) }, 'no'],
  ['Privacidad', 'Solo existe el documento `datos` (otro id denegado)', 'carl', 'set', 'users/carl/privado/otro', PRIV, 'no'],
  ['Privacidad', 'El admin borra datos privados', 'admin', 'delete', 'users/alice/privado/datos', null, 'ok'],
  ['Privacidad', 'El dueño NO borra sus datos privados', 'alice', 'delete', 'users/alice/privado/datos', null, 'no'],
  // Perfil público: ya no admite dni ni telefono
  ['Privacidad', 'Un vecino lee el perfil público de otro', 'alice', 'get', 'users/bob', null, 'ok'],
  ['Privacidad', 'Registro con `telefono` en el perfil público', 'newbie', 'set', 'users/newbie', { ...nuevoUser, telefono: '999999999' }, 'no'],
  ['Privacidad', 'Registro con `dni` en el perfil público', 'newbie', 'set', 'users/newbie', { ...nuevoUser, dni: '12345678' }, 'no'],
  ['Privacidad', 'Editar el perfil: no se añade `telefono`', 'alice', 'update', 'users/alice', { telefono: '911111111' }, 'no'],
  ['Privacidad', 'Editar el perfil: no se añade `dni`', 'alice', 'update', 'users/alice', { dni: '11111111' }, 'no'],
  ['Privacidad', 'El admin tampoco añade `dni` al perfil público', 'admin', 'update', 'users/alice', { dni: '11111111' }, 'no'],
  ['Privacidad', 'El admin crea un perfil con `telefono`: denegado', 'admin', 'set', 'users/nuevo2', { uid: 'nuevo2', nombre: 'X', telefono: '9' }, 'no'],
  ['Privacidad', 'Editar el perfil con campos normales sigue permitido', 'alice', 'update', 'users/alice', { bio: 'Hola' }, 'ok'],
  ['Privacidad', 'Perfil antiguo (con dni/telefono): el admin sigue pudiendo suspenderlo', 'admin', 'update', 'users/viejo', { suspendido: true }, 'ok'],
  ['Privacidad', 'Perfil antiguo: el admin NO cambia su teléfono', 'admin', 'update', 'users/viejo', { telefono: '900000000' }, 'no'],
  ['Privacidad', 'Perfil antiguo: el admin NO cambia su DNI', 'admin', 'update', 'users/viejo', { dni: '1' }, 'no'],
  // solicitudes_chofer: el principal es público para vecinos, sin documentos personales
  ['Privacidad', 'Solicitud de chofer sin documentos en el principal (con su dirección en el lote)', 'bob', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { uid: 'bob', estado: 'Pendiente', placa: 'M2-1', modelo: 'Honda', color: 'Roja' }], [`solicitudes_chofer/bob/documentos/direccion`, { direccion: 'Jirón Los Pinos 123, Mz B', referencia: 'frente al parque' }]], 'ok'],
  ['Privacidad', 'Solicitud de chofer con `dni` en el principal', 'bob', 'set', 'solicitudes_chofer/bob', { uid: 'bob', estado: 'Pendiente', dni: '22222222' }, 'no'],
  ['Privacidad', 'Solicitud de chofer con `fotoDni` en el principal', 'bob', 'set', 'solicitudes_chofer/bob', { uid: 'bob', estado: 'Pendiente', fotoDni: 'AAAA' }, 'no'],
  ['Privacidad', 'Solicitud de chofer con `fotoLicencia` en el principal', 'bob', 'set', 'solicitudes_chofer/bob', { uid: 'bob', estado: 'Pendiente', fotoLicencia: 'AAAA' }, 'no'],
  ['Privacidad', 'fotoVehiculo en el tope exacto (300 000) es válida', 'bob', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { uid: 'bob', estado: 'Pendiente', fotoVehiculo: FOTO(TOPE_FOTO) }], [`solicitudes_chofer/bob/documentos/direccion`, { direccion: 'Jirón Los Pinos 123, Mz B', referencia: 'frente al parque' }]], 'ok'],
  ['Privacidad', 'fotoVehiculo con 300 001 caracteres', 'bob', 'set', 'solicitudes_chofer/bob', { uid: 'bob', estado: 'Pendiente', fotoVehiculo: FOTO(TOPE_FOTO + 1) }, 'no'],
  ['Privacidad', 'No se añade `fotoDni` al principal al editar', 'alice', 'update', 'solicitudes_chofer/alice', { fotoDni: 'AAAA' }, 'no'],
  ['Privacidad', 'El admin sigue aprobando con el principal sin documentos', 'admin', 'update', 'solicitudes_chofer/drv', { estado: 'Aprobado' }, 'ok'],
  ['Privacidad', 'Cualquier vecino lee el principal (vehículo y estado)', 'alice', 'get', 'solicitudes_chofer/drv', null, 'ok'],
  // solicitudes_chofer/{uid}/documentos/identidad
  ['Privacidad', 'El dueño lee sus documentos de identidad', 'drv', 'get', 'solicitudes_chofer/drv/documentos/identidad', null, 'ok'],
  ['Privacidad', 'El admin lee los documentos de identidad', 'admin', 'get', 'solicitudes_chofer/drv/documentos/identidad', null, 'ok'],
  ['Privacidad', 'Otro vecino NO lee los documentos de identidad', 'alice', 'get', 'solicitudes_chofer/drv/documentos/identidad', null, 'no'],
  ['Privacidad', 'Otro chofer NO lee los documentos de identidad', 'drv2', 'get', 'solicitudes_chofer/drv/documentos/identidad', null, 'no'],
  ['Privacidad', 'Sin sesión NO lee los documentos de identidad', 'anon', 'get', 'solicitudes_chofer/drv/documentos/identidad', null, 'no'],
  ['Privacidad', 'Otro vecino NO lista `documentos`', 'alice', 'list', 'solicitudes_chofer/drv/documentos', null, 'no'],
  ['Privacidad', 'El dueño sube sus documentos de identidad', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', IDENT, 'ok'],
  ['Privacidad', 'Nadie sube documentos a nombre de otro', 'alice', 'set', 'solicitudes_chofer/bob/documentos/identidad', IDENT, 'no'],
  ['Privacidad', 'El admin NO escribe documentos ajenos', 'admin', 'set', 'solicitudes_chofer/bob/documentos/identidad', IDENT, 'no'],
  ['Privacidad', 'El suspendido no sube documentos', 'susp', 'set', 'solicitudes_chofer/susp/documentos/identidad', IDENT, 'no'],
  ['Privacidad', 'El dueño reemplaza sus documentos', 'drv', 'set', 'solicitudes_chofer/drv/documentos/identidad', IDENT, 'ok'],
  ['Privacidad', 'fotoDni en el tope exacto (300 000)', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, fotoDni: FOTO(TOPE_FOTO) }, 'ok'],
  ['Privacidad', 'fotoDni con 300 001 caracteres', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, fotoDni: FOTO(TOPE_FOTO + 1) }, 'no'],
  ['Privacidad', 'fotoLicencia en el tope exacto (300 000)', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, fotoLicencia: FOTO(TOPE_FOTO) }, 'ok'],
  ['Privacidad', 'fotoLicencia con 300 001 caracteres', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, fotoLicencia: FOTO(TOPE_FOTO + 1) }, 'no'],
  ['Privacidad', 'Tres fotos al tope caben en un documento (≤ 1 MiB): las dos de identidad al tope', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, fotoDni: FOTO(TOPE_FOTO), fotoLicencia: FOTO(TOPE_FOTO) }, 'ok'],
  ['Privacidad', 'Documentos de identidad sin fotoLicencia', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { dni: '22222222', fotoDni: 'AAAA' }, 'no'],
  ['Privacidad', 'Documentos de identidad con un campo extra', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, fotoVehiculo: 'AAAA' }, 'no'],
  ['Privacidad', 'Documentos de identidad con DNI vacío', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, dni: '' }, 'no'],
  ['Privacidad', 'Documentos de identidad con foto que no es texto', 'bob', 'set', 'solicitudes_chofer/bob/documentos/identidad', { ...IDENT, fotoDni: 12345 }, 'no'],
  ['Privacidad', 'Solo existe `documentos/identidad` (otro id denegado)', 'bob', 'set', 'solicitudes_chofer/bob/documentos/otro', IDENT, 'no'],
  ['Privacidad', 'El admin borra los documentos de identidad', 'admin', 'delete', 'solicitudes_chofer/drv/documentos/identidad', null, 'ok'],
  ['Privacidad', 'El dueño NO borra sus documentos de identidad', 'drv', 'delete', 'solicitudes_chofer/drv/documentos/identidad', null, 'no'],

  // ---- Notificaciones globales ----
  ['notificaciones (global)', 'Vecino no crea difusión global', 'alice', 'set', 'notificaciones/x', { titulo: 'x' }, 'no'],
  ['notificaciones (global)', 'Vecino no lee difusiones', 'alice', 'get', 'notificaciones/g1', null, 'no'],
  ['notificaciones (global)', 'Admin crea difusión', 'admin', 'set', 'notificaciones/x', { titulo: 'Aviso' }, 'ok'],

  // ---- notificaciones/ultima_alerta (IoT retirado, spec 014) ----
  ['notificaciones/ultima_alerta (retirada)', 'Sin sesión no lee ultima_alerta (como hacía la página IoT por REST)', 'anon', 'get', 'notificaciones/ultima_alerta', null, 'no'],
  ['notificaciones/ultima_alerta (retirada)', 'Sin sesión no escribe ultima_alerta', 'anon', 'set', 'notificaciones/ultima_alerta', { estado: 'x' }, 'no'],
  ['notificaciones/ultima_alerta (retirada)', 'Vecino no escribe ultima_alerta', 'alice', 'set', 'notificaciones/ultima_alerta', { estado: 'x' }, 'no'],
  ['notificaciones/ultima_alerta (retirada)', 'Ni el admin escribe ultima_alerta', 'admin', 'set', 'notificaciones/ultima_alerta', { estado: 'x' }, 'no'],

  // ---- alertas_seguridad: retirada (spec 014) → denegado siempre ----
  ['alertas_seguridad (retirada)', 'Sin sesión no crea alertas', 'anon', 'set', 'alertas_seguridad/x', ALERTA_OK, 'no'],
  ['alertas_seguridad (retirada)', 'Sin sesión no lee alertas', 'anon', 'list', 'alertas_seguridad', null, 'no'],
  ['alertas_seguridad (retirada)', 'Vecino no crea alertas', 'alice', 'set', 'alertas_seguridad/x', ALERTA_OK, 'no'],
  ['alertas_seguridad (retirada)', 'Vecino no lee alertas', 'alice', 'get', 'alertas_seguridad/al1', null, 'no'],
  ['alertas_seguridad (retirada)', 'Ni el admin accede (colección retirada)', 'admin', 'list', 'alertas_seguridad', null, 'no'],
  ['alertas_seguridad (retirada)', 'Ni el admin crea alertas', 'admin', 'set', 'alertas_seguridad/x', ALERTA_OK, 'no'],
  ['alertas_seguridad (retirada)', 'Ni el admin borra alertas', 'admin', 'delete', 'alertas_seguridad/al1', null, 'no'],

  // ---- Comunidad ----
  ['publicaciones', 'Vecino lee publicaciones', 'carl', 'get', 'publicaciones/post1', null, 'ok'],
  ['publicaciones', 'Crea publicación propia', 'bob', 'set', 'publicaciones/new', { uidAutor: 'bob', contenido: 'x', likes: 0, likedBy: [] }, 'ok'],
  ['publicaciones', 'No crea publicación a nombre de otro', 'bob', 'set', 'publicaciones/new', { uidAutor: 'alice', contenido: 'x' }, 'no'],
  ['publicaciones', 'Suspendido no publica', 'susp', 'set', 'publicaciones/new', { uidAutor: 'susp', contenido: 'x' }, 'no'],
  ['publicaciones', 'Autor edita su contenido', 'alice', 'update', 'publicaciones/post1', { contenido: 'editado' }, 'ok'],
  ['publicaciones', 'Otro da like (likes + likedBy)', 'bob', 'update', 'publicaciones/post1', { likes: 1, likedBy: ['bob'] }, 'ok'],
  ['publicaciones', 'Otro cuenta un comentario y un compartido', 'bob', 'update', 'publicaciones/post1', { commentCount: 1, shareCount: 1 }, 'ok'],
  ['publicaciones', 'Otro reporta la publicación', 'bob', 'update', 'publicaciones/post1', { reportes: 1 }, 'ok'],
  ['publicaciones', 'Otro no cambia el contenido', 'bob', 'update', 'publicaciones/post1', { contenido: 'hack' }, 'no'],
  ['publicaciones', 'Otro no cambia el autor', 'bob', 'update', 'publicaciones/post1', { uidAutor: 'bob' }, 'no'],
  ['publicaciones', 'Otro no se destaca la publicación', 'bob', 'update', 'publicaciones/post1', { destacado: true }, 'no'],
  ['publicaciones', 'Otro no borra la publicación', 'bob', 'delete', 'publicaciones/post1', null, 'no'],
  ['publicaciones', 'Autor borra su publicación', 'alice', 'delete', 'publicaciones/post1', null, 'ok'],
  ['publicaciones', 'Admin destaca una publicación', 'admin', 'update', 'publicaciones/post1', { destacado: true }, 'ok'],
  ['publicaciones', 'Admin borra una publicación', 'admin', 'delete', 'publicaciones/post1', null, 'ok'],
  ['comentarios', 'Comenta como él mismo', 'bob', 'set', 'publicaciones/post1/comentarios/c2', { uidAutor: 'bob', contenido: 'x' }, 'ok'],
  ['comentarios', 'No comenta a nombre de otro', 'bob', 'set', 'publicaciones/post1/comentarios/c2', { uidAutor: 'alice' }, 'no'],
  ['comentarios', 'Cualquier vecino da like a un comentario', 'carl', 'update', 'publicaciones/post1/comentarios/c1', { likes: 1, likedBy: ['carl'] }, 'ok'],
  ['comentarios', 'Comenta una noticia', 'bob', 'set', 'noticias/n1/comentarios/c2', { uidAutor: 'bob', contenido: 'x' }, 'ok'],
  ['comentarios', 'No borra comentario ajeno', 'alice', 'delete', 'publicaciones/post1/comentarios/c1', null, 'no'],
  ['comentarios', 'Autor borra su comentario', 'bob', 'delete', 'publicaciones/post1/comentarios/c1', null, 'ok'],
  ['compartidos / reseñas', 'Comparte como él mismo', 'alice', 'set', 'compartidos/cp2', { uidUsuario: 'alice', postId: 'post1' }, 'ok'],
  ['compartidos / reseñas', 'No comparte a nombre de otro', 'alice', 'set', 'compartidos/cp2', { uidUsuario: 'bob' }, 'no'],
  ['compartidos / reseñas', 'Reseña de tienda propia', 'alice', 'set', 'resenas_tiendas/x', { uidUsuario: 'alice', uidVendedor: 'seller' }, 'ok'],
  ['compartidos / reseñas', 'No reseña a nombre de otro', 'alice', 'set', 'resenas_tiendas/x', { uidUsuario: 'bob' }, 'no'],
  ['compartidos / reseñas', 'Reseña de producto propia (hoy sin regla)', 'alice', 'set', 'resenas_productos/x', { uidUsuario: 'alice' }, 'ok'],
  ['compartidos / reseñas', 'No edita reseña ajena', 'alice', 'update', 'resenas_tiendas/rt1', { comentario: 'x' }, 'no'],
  ['compartidos / reseñas', 'Vendedor responde una reseña de su tienda', 'seller', 'update', 'resenas_tiendas/rt1', { respuestaVendedor: 'Gracias' }, 'ok'],
  ['compartidos / reseñas', 'Vendedor no cambia otras partes de la reseña', 'seller', 'update', 'resenas_tiendas/rt1', { calificacion: 5 }, 'no'],
  ['compartidos / reseñas', 'Lee reseñas de tiendas', 'alice', 'list', 'resenas_tiendas', null, 'ok'],

  // ---- Chats y llamadas ----
  ['chats', 'Participante lee el chat', 'alice', 'get', 'chats/alice_bob_social', null, 'ok'],
  ['chats', 'Participante lista sus chats (consulta por participants)', 'alice', 'queryArr', 'chats', ['participants', 'alice'], 'ok'],
  ['chats', 'No lista chats de otro (consulta por participants de otro)', 'carl', 'queryArr', 'chats', ['participants', 'alice'], 'no'],
  ['chats', 'Tercero no lee el chat', 'carl', 'get', 'chats/alice_bob_social', null, 'no'],
  ['chats', 'Participante escribe en el chat', 'alice', 'merge', 'chats/alice_bob_social', { lastMessage: 'hey' }, 'ok'],
  ['chats', 'Crea chat nuevo con su uid en el id', 'carl', 'merge', 'chats/alice_carl_store', { participants: ['alice', 'carl'] }, 'ok'],
  ['chats', 'No crea chat entre otros dos', 'carl', 'merge', 'chats/alice_bob_store', { participants: ['alice', 'bob'] }, 'no'],
  ['chats', 'Tercero no escribe en el chat', 'carl', 'merge', 'chats/alice_bob_social', { lastMessage: 'x' }, 'no'],
  ['chats', 'Participante lee mensajes', 'bob', 'list', 'chats/alice_bob_social/messages', null, 'ok'],
  ['chats', 'Participante envía mensaje', 'alice', 'set', 'chats/alice_bob_social/messages/m2', { text: 'x', senderId: 'alice' }, 'ok'],
  ['chats', 'Tercero no lee mensajes', 'carl', 'list', 'chats/alice_bob_social/messages', null, 'no'],
  ['chats', 'Tercero no envía mensajes', 'carl', 'set', 'chats/alice_bob_social/messages/m2', { text: 'x' }, 'no'],
  ['chats', 'Suspendido no escribe en su chat', 'susp', 'merge', 'chats/bob_susp_social', { lastMessage: 'x' }, 'no'],
  // Decisión 0029, punto 5 (paso B): los administradores NO leen los chats ni sus mensajes; los participantes, sí (en el paso A el admin sí los lee: pasoA.cases.js)
  ['chats', 'Un admin que NO participa NO lee el chat (por id)', 'admin', 'get', 'chats/alice_bob_social', null, 'no'],
  ['chats', 'Un admin con Google que NO participa NO lee el chat (por id)', 'adminGoogle', 'get', 'chats/alice_bob_social', null, 'no'],
  ['chats', 'Un admin NO lista los chats', 'admin', 'list', 'chats', null, 'no'],
  ['chats', 'Un admin NO lista los chats ni con la consulta por participantes de un vecino', 'admin', 'queryArr', 'chats', ['participants', 'alice'], 'no'],
  ['chats', 'Un admin NO lee un mensaje por id', 'admin', 'get', 'chats/alice_bob_social/messages/m1', null, 'no'],
  ['chats', 'Un admin NO lista los mensajes de un chat', 'admin', 'list', 'chats/alice_bob_social/messages', null, 'no'],
  ['chats', 'Un admin NO lee mensajes con una consulta de grupo', 'admin', 'cgroup', 'messages', null, 'no'],
  ['chats', 'Un admin NO escribe en el chat de otros', 'admin', 'merge', 'chats/alice_bob_social', { lastMessage: 'x' }, 'no'],
  ['chats', 'Un admin NO envía mensajes en el chat de otros', 'admin', 'set', 'chats/alice_bob_social/messages/m9', { text: 'x', senderId: 'admin1' }, 'no'],
  ['chats', 'El participante (alice) lee un mensaje por id', 'alice', 'get', 'chats/alice_bob_social/messages/m1', null, 'ok'],
  ['chats', 'El otro participante (bob) lee el chat por id', 'bob', 'get', 'chats/alice_bob_social', null, 'ok'],
  ['chats', 'El otro participante (bob) lee un mensaje por id', 'bob', 'get', 'chats/alice_bob_social/messages/m1', null, 'ok'],
  ['chats', 'El participante lista los mensajes de su chat', 'alice', 'list', 'chats/alice_bob_social/messages', null, 'ok'],
  ['chats', 'Un tercero NO lee un mensaje por id', 'carl', 'get', 'chats/alice_bob_social/messages/m1', null, 'no'],
  ['chats', 'Un chat entre un vecino y un admin: el admin SÍ lo lee solo si participa (su uid está en participants)', 'admin', 'get', 'chats/admin1_alice_social', null, 'ok', { 'chats/admin1_alice_social': { participants: ['admin1', 'alice'], lastMessage: 'hola' } }],
  ['calls', 'Participante crea/actualiza la llamada', 'alice', 'merge', 'calls/alice_bob_social', { participants: { alice: { agoraUid: 1 } } }, 'ok'],
  ['calls', 'Invitado a la llamada grupal (tiene callInvites) lee la llamada', 'carl', 'get', 'calls/alice_bob_social', null, 'ok'],
  ['calls', 'Sin sesión no lee llamadas', 'anon', 'get', 'calls/alice_bob_social', null, 'no'],
  ['calls', 'Sin sesión no escribe llamadas', 'anon', 'merge', 'calls/alice_bob_social', { x: 1 }, 'no'],
  ['calls', 'Suspendido no escribe llamadas', 'susp', 'merge', 'calls/alice_bob_social', { x: 1 }, 'no'],
  ['calls', 'Invitado se registra en la llamada tras borrar su invitación', 'drv', 'merge', 'calls/alice_bob_social', { participants: { drv: { agoraUid: 9 } } }, 'ok'],

  // ---- Tienda ----
  ['pedidos', 'Comprador lee su pedido', 'alice', 'get', 'pedidos/p1', null, 'ok'],
  ['pedidos', 'Vendedor lee el pedido', 'seller', 'get', 'pedidos/p1', null, 'ok'],
  ['pedidos', 'Tercero no lee el pedido', 'bob', 'get', 'pedidos/p1', null, 'no'],
  ['pedidos', 'Comprador consulta sus pedidos', 'alice', 'query', 'pedidos', ['uidComprador', 'alice'], 'ok'],
  ['pedidos', 'Vendedor consulta sus pedidos', 'seller', 'query', 'pedidos', ['uidVendedor', 'seller'], 'ok'],
  ['pedidos', 'Tercero no consulta pedidos ajenos', 'bob', 'query', 'pedidos', ['uidComprador', 'alice'], 'no'],
  ['pedidos', 'Crea pedido como comprador', 'bob', 'set', 'pedidos/p2', { uidComprador: 'bob', uidVendedor: 'seller' }, 'ok'],
  ['pedidos', 'Vendedor crea el pedido desde el chat (comprador ajeno)', 'seller', 'set', 'pedidos/p3', { uidComprador: 'bob', uidVendedor: 'seller' }, 'ok'],
  ['pedidos', 'Tercero no crea pedido entre otros dos', 'carl', 'set', 'pedidos/p3', { uidComprador: 'bob', uidVendedor: 'seller' }, 'no'],
  ['pedidos', 'No crea pedido a nombre de otro', 'bob', 'set', 'pedidos/p2', { uidComprador: 'alice', uidVendedor: 'seller' }, 'no'],
  ['pedidos', 'Vendedor actualiza el estado', 'seller', 'update', 'pedidos/p1', { estado: 'Entregado' }, 'ok'],
  ['pedidos', 'Tercero no actualiza el pedido', 'bob', 'update', 'pedidos/p1', { estado: 'x' }, 'no'],
  ['pedidos', 'Vecino no borra pedidos', 'alice', 'delete', 'pedidos/p1', null, 'no'],
  ['productos', 'Vecino lee productos', 'alice', 'list', 'productos', null, 'ok'],
  ['productos', 'Vendedor crea su producto', 'seller', 'set', 'productos/x', { uidVendedor: 'seller', nombre: 'x', vendedorVenceEl: new Date(0) }, 'ok'],
  ['productos', 'No vendedor no crea productos', 'alice', 'set', 'productos/x', { uidVendedor: 'alice' }, 'no'],
  ['productos', 'Vendedor no crea producto a nombre de otro', 'seller', 'set', 'productos/x', { uidVendedor: 'bob' }, 'no'],
  ['productos', 'Vendedor edita su producto', 'seller', 'update', 'productos/prod1', { nombre: 'nuevo' }, 'ok'],
  ['productos', 'Otro no edita el producto', 'alice', 'update', 'productos/prod1', { nombre: 'x' }, 'no'],
  ['productos', 'Cualquier vecino suma una vista', 'alice', 'merge', 'productos/prod1', { vistas: 3 }, 'ok'],
  ['productos', 'Cualquier vecino marca favorito (likes)', 'alice', 'merge', 'productos/prod1', { likes: 1 }, 'ok'],
  ['productos', 'Vecino no cambia el precio de otro', 'alice', 'merge', 'productos/prod1', { precio: 0 }, 'no'],
  ['productos', 'Vendedor ajeno no borra el producto', 'bob', 'delete', 'productos/prod1', null, 'no'],
  ['productos', 'Admin modera (borra) producto', 'admin', 'delete', 'productos/prod1', null, 'ok'],
  ['solicitudes', 'Pide ser chofer (id = uid), con su dirección en el lote', 'bob', 'tx', 'solicitudes_chofer/bob', [['solicitudes_chofer/bob', { uid: 'bob', estado: 'Pendiente' }], [`solicitudes_chofer/bob/documentos/direccion`, { direccion: 'Jirón Los Pinos 123, Mz B', referencia: 'frente al parque' }]], 'ok'],
  ['solicitudes', 'No pide ser chofer a nombre de otro', 'bob', 'set', 'solicitudes_chofer/alice', { uid: 'alice' }, 'no'],
  ['solicitudes', 'No se aprueba su propia solicitud', 'alice', 'update', 'solicitudes_chofer/alice', { estado: 'Aprobado' }, 'no'],
  ['solicitudes', 'Admin aprueba solicitud de chofer (con la dirección verificada en la misma operación)', 'admin', 'tx', 'solicitudes_chofer/alice', [['solicitudes_chofer/alice', { estado: 'Aprobado' }, 'update'], ['solicitudes_chofer/alice/documentos/direccion', { verificadaPor: 'admin1', verificadaEn: firestoreCompat().FieldValue.serverTimestamp() }, 'update']], 'ok', { 'solicitudes_chofer/alice/documentos/direccion': { direccion: 'Jirón Los Pinos 123, Mz B', referencia: '' } }],
  ['solicitudes', 'Vecinos leen solicitudes de choferes (lista de choferes)', 'bob', 'get', 'solicitudes_chofer/drv', null, 'ok'],
  ['solicitudes', 'Pide ser vendedor (id = uid, con su dirección en el lote)', 'bob', 'tx', 'solicitudes_vendedor/bob', [['solicitudes_vendedor/bob', { uid: 'bob', negocio: 'x' }], ['solicitudes_vendedor/bob/documentos/direccion', { direccion: 'Av. Principal 456, Lote 2', referencia: '' }]], 'ok'],
  ['solicitudes', 'No pide ser vendedor a nombre de otro', 'bob', 'set', 'solicitudes_vendedor/sv2', { uid: 'alice' }, 'no'],
  ['solicitudes', 'Admin borra solicitud de vendedor', 'admin', 'delete', 'solicitudes_vendedor/sv1', null, 'ok'],
  ['solicitudes', 'Vendedor pide publicidad', 'seller', 'set', 'solicitudes_publicidad/x', { uidVendedor: 'seller', estado: 'pendiente' }, 'ok'],
  ['solicitudes', 'No pide publicidad a nombre de otro', 'bob', 'set', 'solicitudes_publicidad/x', { uidVendedor: 'seller' }, 'no'],
  ['solicitudes', 'Admin publica / rechaza solicitud de publicidad', 'admin', 'update', 'solicitudes_publicidad/sp1', { estado: 'publicado' }, 'ok'],
  ['solicitudes', 'Vendedor sube su comprobante de pago', 'seller', 'update', 'solicitudes_publicidad/sp1', { comprobante: 'b64', estado: 'pagado' }, 'ok'],
  ['solicitudes', 'Otro vendedor no lee la solicitud de publicidad ajena', 'bob', 'get', 'solicitudes_publicidad/sp1', null, 'no'],
  ['solicitudes', 'Vendedor lee sus solicitudes de publicidad', 'seller', 'query', 'solicitudes_publicidad', ['uidVendedor', 'seller'], 'ok'],
  ['solicitudes', 'Vecino lee su propia solicitud de vendedor', 'alice', 'get', 'solicitudes_vendedor/sv1', null, 'ok'],
  ['solicitudes', 'Vecino no lee la solicitud de vendedor ajena', 'bob', 'get', 'solicitudes_vendedor/sv1', null, 'no'],
  ['solicitudes', 'Vendedor no se aprueba su publicidad', 'seller', 'update', 'solicitudes_publicidad/sp1', { estado: 'publicado' }, 'no'],

  // ---- iTaxi ----
  ['viajes', 'Pasajero crea su viaje (id = su uid)', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: '', estado: 'Solicitado' }, 'ok'],
  ['viajes', 'No crea viaje con id ajeno', 'carl', 'set', 'viajes/bob2', { idViaje: 'bob2', uidPasajero: 'carl' }, 'no'],
  ['viajes', 'No crea viaje a nombre de otro pasajero', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'alice' }, 'no'],
  ['viajes', 'Pasajero lee su viaje', 'alice', 'get', 'viajes/alice', null, 'ok'],
  ['viajes', 'Pasajero escucha su viaje ANTES de que exista (hallazgo de la prueba de humo)', 'carl', 'get', 'viajes/carl', null, 'ok'],
  ['viajes', 'Otro vecino no puede escuchar el viaje futuro de alguien más', 'bob', 'get', 'viajes/carl', null, 'no'],
  ['viajes', 'Chofer lee viajes disponibles', 'drv', 'get', 'viajes/alice', null, 'ok'],
  ['viajes', 'Chofer lista viajes (con el whereIn de la 029)', 'drv', 'consulta', 'viajes', { w: [['choferPreferido', 'in', ['', 'drv']]] }, 'ok'],
  ['viajes', 'Vecino no chofer no lee viajes ajenos', 'carl', 'get', 'viajes/alice', null, 'no'],
  ['viajes', 'Chofer contraoferta (reescribe el doc completo)', 'drv', 'set', 'viajes/alice', { idViaje: 'alice', uidPasajero: 'alice', uidChofer: 'drv', estado: 'ContraofertaChofer', precioPropuestoChofer: 5 }, 'ok'],
  ['viajes', 'Chofer no cambia el pasajero del viaje', 'drv', 'set', 'viajes/alice', { idViaje: 'alice', uidPasajero: 'carl', uidChofer: 'drv', estado: 'x' }, 'no'],
  ['viajes', 'Chofer no se asigna un viaje ya tomado por otro chofer', 'drv2', 'set', 'viajes/bob', { idViaje: 'bob', uidPasajero: 'bob', uidChofer: 'drv2', estado: 'x' }, 'no'],
  ['viajes', 'Chofer asignado finaliza el viaje', 'drv', 'update', 'viajes/bob', { estado: 'Finalizado' }, 'ok'],
  ['viajes', 'Vecino no chofer no actualiza viaje ajeno', 'carl', 'update', 'viajes/alice', { estado: 'x' }, 'no'],
  ['viajes', 'Pasajero cancela su viaje', 'alice', 'update', 'viajes/alice', { estado: 'Cancelado' }, 'ok'],
  ['viajes', 'Pasajero no cambia el pasajero', 'alice', 'update', 'viajes/alice', { uidPasajero: 'carl' }, 'no'],
  ['choferes_activos', 'Chofer transmite su ubicación', 'drv', 'set', 'choferes_activos/drv', { uid: 'drv', lat: 1, lng: 2, venceEl: new Date(0) }, 'ok'],
  ['choferes_activos', 'Chofer no transmite como otro', 'drv', 'set', 'choferes_activos/drv2', { uid: 'drv2' }, 'no'],
  ['choferes_activos', 'Chofer se desconecta', 'drv', 'delete', 'choferes_activos/drv', null, 'ok'],
  ['choferes_activos', 'Vecino ve choferes activos', 'alice', 'list', 'choferes_activos', null, 'ok'],

  // ---- Teléfono por operación (spec 010, T2.2 y T2.3): cada campo de teléfono solo lo fija su dueño ----
  // pedidos: comprador = alice, vendedor = seller (pedidos/p1 ya trae ambos teléfonos)
  ['Teléfono · pedidos', 'El comprador crea el pedido con SU teléfono', 'alice', 'set', 'pedidos/n1', { uidComprador: 'alice', uidVendedor: 'seller', estado: 'pendiente', telefonoComprador: '911111111' }, 'ok'],
  ['Teléfono · pedidos', 'El vendedor crea el pedido (desde el chat) con SU teléfono', 'seller', 'set', 'pedidos/n2', { uidComprador: 'alice', uidVendedor: 'seller', estado: 'pendiente', telefonoVendedor: '933333333' }, 'ok'],
  ['Teléfono · pedidos', 'El pedido nace sin teléfonos (el contacto es opcional)', 'alice', 'set', 'pedidos/n3', { uidComprador: 'alice', uidVendedor: 'seller', estado: 'pendiente' }, 'ok'],
  ['Teléfono · pedidos', 'El comprador crea el pedido poniendo el teléfono DEL VENDEDOR', 'alice', 'set', 'pedidos/n4', { uidComprador: 'alice', uidVendedor: 'seller', estado: 'pendiente', telefonoVendedor: '999999999' }, 'no'],
  ['Teléfono · pedidos', 'El vendedor crea el pedido poniendo el teléfono DEL COMPRADOR', 'seller', 'set', 'pedidos/n5', { uidComprador: 'alice', uidVendedor: 'seller', estado: 'pendiente', telefonoComprador: '999999999' }, 'no'],
  ['Teléfono · pedidos', 'El comprador NO cambia el teléfono del vendedor', 'alice', 'update', 'pedidos/p1', { telefonoVendedor: '900000000' }, 'no'],
  ['Teléfono · pedidos', 'El vendedor NO cambia el teléfono del comprador', 'seller', 'update', 'pedidos/p1', { telefonoComprador: '900000000' }, 'no'],
  ['Teléfono · pedidos', 'Nadie borra (vacía) el teléfono de la otra parte en un pedido', 'seller', 'update', 'pedidos/p1', { telefonoComprador: '' }, 'no'],
  ['Teléfono · pedidos', 'El comprador cambia SU teléfono', 'alice', 'update', 'pedidos/p1', { telefonoComprador: '922222222' }, 'ok'],
  ['Teléfono · pedidos', 'El vendedor cambia SU teléfono (al aceptar)', 'seller', 'update', 'pedidos/p1', { telefonoVendedor: '955555555' }, 'ok'],
  ['Teléfono · pedidos', 'El vendedor cambia el estado sin tocar los teléfonos', 'seller', 'update', 'pedidos/p1', { estado: 'Enviado' }, 'ok'],
  ['Teléfono · pedidos', 'El comprador cambia el estado sin tocar los teléfonos', 'alice', 'update', 'pedidos/p1', { estado: 'Cancelado' }, 'ok'],
  ['Teléfono · pedidos', 'Teléfono de más de 20 caracteres', 'alice', 'update', 'pedidos/p1', { telefonoComprador: '9'.repeat(21) }, 'no'],
  ['Teléfono · pedidos', 'Teléfono que no es texto', 'alice', 'update', 'pedidos/p1', { telefonoComprador: 911111111 }, 'no'],
  ['Teléfono · pedidos', 'El admin corrige un teléfono', 'admin', 'update', 'pedidos/p1', { telefonoComprador: '900000001' }, 'ok'],
  ['Teléfono · pedidos', 'La contraparte (vendedor) lee el teléfono del comprador dentro del pedido', 'seller', 'get', 'pedidos/p1', null, 'ok'],
  ['Teléfono · pedidos', 'La contraparte (comprador) lee el teléfono del vendedor dentro del pedido', 'alice', 'get', 'pedidos/p1', null, 'ok'],
  ['Teléfono · pedidos', 'Un tercero NO lee los teléfonos del pedido', 'carl', 'get', 'pedidos/p1', null, 'no'],
  // viajes: pasajero = alice (viajes/alice, sin chofer) y bob (viajes/bob, con chofer drv y ambos teléfonos)
  ['Teléfono · viajes', 'El pasajero crea su viaje con SU teléfono', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: '', estado: 'Solicitado', telefonoPasajero: '933333333', telefonoChofer: '' }, 'ok'],
  ['Teléfono · viajes', 'El modelo del viaje escribe telefonoChofer vacío al solicitar (sigue permitido)', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: '', estado: 'Solicitado', telefonoPasajero: '', telefonoChofer: '' }, 'ok'],
  ['Teléfono · viajes', 'El pasajero NO inventa el teléfono del chofer al solicitar', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: 'drv', estado: 'Solicitado', telefonoChofer: '999999999' }, 'no'],
  ['Teléfono · viajes', 'El pasajero NO inventa el teléfono del chofer aunque elija chofer', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: 'drv', estado: 'Solicitado', telefonoPasajero: '933333333', telefonoChofer: '999999999' }, 'no'],
  ['Teléfono · viajes', 'Solicitud NUEVA sobre el documento reutilizado (borra el chofer anterior)', 'bob', 'set', 'viajes/bob', { idViaje: 'bob', uidPasajero: 'bob', uidChofer: '', estado: 'Solicitado', telefonoPasajero: '922222222', telefonoChofer: '' }, 'ok'],
  ['Teléfono · viajes', 'El chofer acepta (reescribe el doc completo) con SU teléfono y el del pasajero intacto', 'drv', 'set', 'viajes/alice', { idViaje: 'alice', uidPasajero: 'alice', uidChofer: 'drv', estado: 'Aceptado', telefonoPasajero: '', telefonoChofer: '944444444' }, 'ok'],
  ['Teléfono · viajes', 'El chofer contraoferta con SU teléfono, sin tocar el del pasajero', 'drv', 'set', 'viajes/bob', { idViaje: 'bob', uidPasajero: 'bob', uidChofer: 'drv', estado: 'ContraofertaChofer', precioPropuestoChofer: 5, telefonoPasajero: '922222222', telefonoChofer: '944444444' }, 'ok'],
  ['Teléfono · viajes', 'El chofer NO cambia el teléfono del pasajero', 'drv', 'update', 'viajes/bob', { telefonoPasajero: '900000000' }, 'no'],
  ['Teléfono · viajes', 'El chofer NO borra el teléfono del pasajero', 'drv', 'update', 'viajes/bob', { telefonoPasajero: '' }, 'no'],
  ['Teléfono · viajes', 'El pasajero NO cambia el teléfono del chofer', 'bob', 'update', 'viajes/bob', { telefonoChofer: '900000000' }, 'no'],
  ['Teléfono · viajes', 'El pasajero acepta la contraoferta sin tocar el teléfono del chofer', 'bob', 'update', 'viajes/bob', { estado: 'Aceptado', precioFinal: 5 }, 'ok'],
  ['Teléfono · viajes', 'El pasajero cambia SU teléfono', 'bob', 'update', 'viajes/bob', { telefonoPasajero: '911111111' }, 'ok'],
  ['Teléfono · viajes', 'El pasajero cancela sin tocar los teléfonos', 'bob', 'update', 'viajes/bob', { estado: 'Cancelado' }, 'ok'],
  ['Teléfono · viajes', 'El chofer finaliza sin tocar los teléfonos', 'drv', 'update', 'viajes/bob', { estado: 'Finalizado' }, 'ok'],
  ['Teléfono · viajes', 'Teléfono del pasajero de más de 20 caracteres', 'bob', 'update', 'viajes/bob', { telefonoPasajero: '9'.repeat(21) }, 'no'],
  ['Teléfono · viajes', 'Teléfono del chofer que no es texto', 'drv', 'update', 'viajes/bob', { telefonoChofer: 944444444 }, 'no'],
  ['Teléfono · viajes', 'Otro chofer NO se asigna el viaje poniendo su teléfono', 'drv2', 'set', 'viajes/bob', { idViaje: 'bob', uidPasajero: 'bob', uidChofer: 'drv2', estado: 'x', telefonoPasajero: '922222222', telefonoChofer: '955555555' }, 'no'],
  ['Teléfono · viajes', 'La contraparte (pasajero) lee el teléfono del chofer dentro del viaje', 'bob', 'get', 'viajes/bob', null, 'ok'],
  ['Teléfono · viajes', 'La contraparte (chofer del viaje) lee el teléfono del pasajero dentro del viaje', 'drv', 'get', 'viajes/bob', null, 'ok'],
  ['Teléfono · viajes', 'Un vecino que no es parte NO lee el viaje con los teléfonos', 'carl', 'get', 'viajes/bob', null, 'no'],
  ['ratings', 'Pasajero califica', 'alice', 'set', 'ratings/x', { uidPasajero: 'alice', uidChofer: 'drv', rating: 4 }, 'ok'],
  ['ratings', 'No califica a nombre de otro', 'alice', 'set', 'ratings/x', { uidPasajero: 'bob', uidChofer: 'drv', rating: 1 }, 'no'],
  ['ratings', 'No edita calificación ajena', 'alice', 'update', 'ratings/r1', { rating: 1 }, 'no'],
  ['ratings', 'Vecino lee calificaciones', 'alice', 'query', 'ratings', ['uidChofer', 'drv'], 'ok'],

  // ---- Reportes ----
  ['reportes', 'Reporta a un vecino desde el chat (hoy sin regla)', 'alice', 'set', 'reportes/x', { reportedBy: 'alice', reportedUser: 'bob', chatId: 'alice_bob_social', reason: 'x' }, 'ok'],
  ['reportes', 'No reporta a nombre de otro', 'alice', 'set', 'reportes/x', { reportedBy: 'bob' }, 'no'],
  ['reportes', 'Vecino no lee reportes', 'alice', 'get', 'reportes/rep1', null, 'no'],
  ['reportes', 'Autor no edita su reporte', 'bob', 'update', 'reportes/rep1', { reason: 'x' }, 'no'],
  ['reportes', 'Admin lee reportes', 'admin', 'list', 'reportes', null, 'ok'],

  // ---- Colecciones retiradas (D3) ----
  ['Retiradas (D3)', 'carritos ya no tiene regla (lectura)', 'alice', 'get', 'carritos/x', null, 'no'],
  ['Retiradas (D3)', 'carritos ya no tiene regla (escritura)', 'alice', 'set', 'carritos/x', { a: 1 }, 'no'],
  ['Retiradas (D3)', 'posts_comunidad ya no tiene regla', 'alice', 'get', 'posts_comunidad/x', null, 'no'],
  ['Retiradas (D3)', 'directorio (sin uso) cerrado para vecinos', 'alice', 'set', 'directorio/x', { a: 1 }, 'no'],
  ['Retiradas (D3)', 'Colección desconocida denegada', 'alice', 'get', 'cualquier_cosa/x', null, 'no'],
  ...CASOS_MEMBRESIA,
  ...CASOS_VERSION,
  ...CASOS_REPORTES,
  ...CASOS_REGISTRO,
  ...CASOS_DIRECCION,
  ...CASOS_VIAJE,
  ...CASOS_IMAGENES,
  ...CASOS_CARTEL,
  ...CASOS_BAJA,
  ...CASOS_AUDITORIA,
  ...CASOS_LIMPIEZA,
  ...CASOS_PASO_A,
];

// ---------------------------------------------------------------------------
before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-crucecity',
    firestore: { rules: fs.readFileSync(RULES, 'utf8') },
  });
});

after(async () => {
  await env.cleanup();
  if (process.env.WRITE_DOC === '1') writeDoc();
});

beforeEach(async () => {
  await seed();
});

for (const [group, name, who, op0, p, data0, expected, extra] of C) {
  const want = expected === 'no' ? 'no' : 'ok';
  // Spec 030: las acciones sensibles de un admin exigen su entrada de auditoría en el mismo lote. Los casos de admin anteriores a la 030 se
  // envuelven aquí con una entrada válida (así siguen probando lo suyo); los casos de la propia 030 (grupo «Auditoría…») la arman a mano.
  const [op, data] = group.startsWith('Auditoría') ? [op0, data0] : auditoriaAuto(who, op0, p, data0, { ...SEED, ...(extra || {}) }, firestoreCompat().FieldValue.serverTimestamp());
  const title = `[${group}] ${name} (${who}, ${op0} ${p}) → ${want === 'ok' ? 'PERMITIDO' : 'DENEGADO'}`;
  test(title, async () => {
    if (extra) {
      await env.withSecurityRulesDisabled(async (ctx) => {
        const dbx = ctx.firestore();
        for (const [pp, dd] of Object.entries(extra)) await dbx.doc(pp).set(dd);
      });
    }
    const db = dbFor(who);
    let passed = false;
    try {
      const run = () => OPS[op](db, p, data);
      if (want === 'ok') await assertSucceeds(run());
      else await assertFails(run());
      passed = true;
    } finally {
      results.push({ group, name, who, op: op0, p, want, passed });
    }
    assert.ok(passed);
  });
}

function writeDoc() {
  const byGroup = new Map();
  for (const r of results) {
    if (!byGroup.has(r.group)) byGroup.set(r.group, []);
    byGroup.get(r.group).push(r);
  }
  const total = results.length;
  const okCount = results.filter((r) => r.passed).length;
  let md = `# Pruebas de reglas de Firestore — spec 009 (S1)\n\n`;
  md += `Generado por \`npm run test:rules\` con \`WRITE_DOC=1\` (emulador de Firestore, sin tocar producción).\n\n`;
  md += `**Resultado:** ${okCount} de ${total} casos coinciden con lo esperado.\n\n`;
  md += `Identidades: \`anon\` (sin sesión), \`admin\` (claim \`admin: true\`), \`alice\`/\`bob\`/\`carl\` (vecinos), \`susp\` (suspendido), \`drv\`/\`drv2\` (choferes), \`seller\` (vendedor), \`newbie\` (autenticado sin perfil aún).\n\n`;
  for (const [g, rows] of byGroup) {
    md += `## ${g}\n\n| Caso | Quién | Operación | Ruta | Esperado | Resultado |\n|---|---|---|---|---|---|\n`;
    for (const r of rows) {
      md += `| ${r.name} | \`${r.who}\` | ${r.op} | \`${r.p}\` | ${r.want === 'ok' ? 'permitido' : 'denegado'} | ${r.passed ? '✔' : '✘'} |\n`;
    }
    md += '\n';
  }
  fs.writeFileSync(DOC_OUT, md, 'utf8');
}

// ---------------------------------------------------------------------------
// Contrato de campos: lo que escriben los clientes debe ser EXACTAMENTE lo que las reglas aceptan (sin emulador).
// ---------------------------------------------------------------------------
test('Directorio: contrato de campos igual en reglas, panel web y admin móvil', () => {
  const reglas = fs.readFileSync(RULES, 'utf8');
  const enReglas = (fn) => {
    const m = reglas.match(new RegExp('function ' + fn + '\\(\\) \\{[\\s\\S]*?hasOnly\\(\\[([^\\]]*)\\]'));
    return [...m[1].matchAll(/'(\w+)'/g)].map((x) => x[1]);
  };
  const orden = (a) => [...a].sort();
  // Decisión 0033: la autoridad lleva `celular` OPCIONAL (hasOnly lo admite; hasAll solo exige cargo y nombreApellido)
  assert.deepStrictEqual(orden(enReglas('autoridadValida')), orden(['cargo', 'nombreApellido', 'celular']));
  assert.match(reglas, /function autoridadValida\(\) \{[\s\S]*?hasAll\(\['cargo', 'nombreApellido'\]\)/, 'hasAll de la autoridad: solo cargo y nombreApellido');
  assert.deepStrictEqual(orden(enReglas('liderValido')), orden(['calle', 'nombreApellido', 'celular']));
  assert.deepStrictEqual(orden(camposWeb('autoridades')), orden(enReglas('autoridadValida')), 'repositorio.js (autoridades)');
  assert.deepStrictEqual(orden(camposWeb('lideres')), orden(enReglas('liderValido')), 'repositorio.js (lideres)');
  // validarAutoridad: sin celular = sin el campo (nunca ""); con celular, lo lleva normalizado
  assert.deepStrictEqual(orden(Object.keys(webAutoridad)), orden(['cargo', 'nombreApellido']), 'validarAutoridad sin celular');
  assert.deepStrictEqual(orden(Object.keys(webAutoridadConCelular)), orden(enReglas('autoridadValida')), 'validarAutoridad con celular');
  assert.deepStrictEqual(orden(Object.keys(webLider)), orden(enReglas('liderValido')), 'validarLider');
  // Móvil (decisión 0033): los campos de la autoridad salen de DirectorioValidacion.datosAutoridad (`put("campo", …)`; el celular solo si hay número),
  // y al editar con el celular vacío DirectorioRepo.actualizarAutoridad lo QUITA con FieldValue.delete() (nunca guarda "").
  const ktVal = leerFuente('cruce-dashboard/app/src/main/java/com/mypk2/myapplication/data/DirectorioValidacion.kt');
  const iniDatos = ktVal.indexOf('fun datosAutoridad');
  const cuerpoDatos = ktVal.slice(iniDatos, ktVal.indexOf('\n    }\n', iniDatos));
  assert.deepStrictEqual(orden([...cuerpoDatos.matchAll(/put\("(\w+)"/g)].map((x) => x[1])), orden(enReglas('autoridadValida')), 'DirectorioValidacion.datosAutoridad');
  assert.match(cuerpoDatos, /if \(tel\.isNotEmpty\(\)\) put\("celular"/, 'el celular solo se escribe si hay número');
  const ktRepo = leerFuente(SRC_REPO_MOVIL);
  const cuerpoAct = ktRepo.slice(ktRepo.indexOf('suspend fun actualizarAutoridad'), ktRepo.indexOf('suspend fun eliminarAutoridad'));
  assert.match(cuerpoAct, /"celular"\] = FieldValue\.delete\(\)/, 'actualizarAutoridad quita el celular con FieldValue.delete()');
  for (const f of ['crearLider', 'actualizarLider']) {
    assert.deepStrictEqual(orden(camposMovil(f)), orden(enReglas('liderValido')), 'DirectorioRepo.kt ' + f);
  }
});

// ---------------------------------------------------------------------------
// Spec 010 · tope de una imagen en base64: EL MISMO número en cliente y reglas.
//  - Reglas: `topeFoto` usa 300000 (medición real: peor caso 219 426 en la app, 271 377 teórico; 3 fotos = 900 000 < 1 MiB).
//  - Cliente (Android, spec 021): `ImageHelper.MAX_BASE64_CHARS`. Mientras Android no la declare, la comparación queda PENDIENTE (skip).
// ---------------------------------------------------------------------------
test('Tope de foto: las reglas usan el mismo número que las pruebas (300000)', () => {
  const reglas = fs.readFileSync(RULES, 'utf8');
  const m = reglas.match(/function topeFoto\(v\) \{[\s\S]*?v\.size\(\) <= (\d+)/);
  assert.ok(m, 'no se encontró topeFoto() en firestore.rules');
  assert.strictEqual(Number(m[1]), TOPE_FOTO);
});

const SRC_IMAGE_HELPER = 'app/src/main/java/com/cruceelmilagro/app/utils/ImageHelper.kt';
const constanteCliente = (() => {
  try {
    const m = fs.readFileSync(path.join(__dirname, '..', '..', SRC_IMAGE_HELPER), 'utf8').match(/MAX_BASE64_CHARS\s*(?::\s*Int\s*)?=\s*([\d_]+)/);
    return m ? Number(m[1].replace(/_/g, '')) : null;
  } catch { return null; }
})();
test(
  'Tope de foto: ImageHelper.MAX_BASE64_CHARS (cliente) = tope de las reglas',
  { skip: constanteCliente === null ? 'PENDIENTE: Android aún no declara MAX_BASE64_CHARS en ImageHelper.kt (spec 021)' : false },
  () => {
    assert.strictEqual(constanteCliente, TOPE_FOTO, 'cliente y reglas deben usar el mismo tope');
  },
);

// ---------------------------------------------------------------------------
// Índices compuestos (spec 023, T7.1): firestore.indexes.json debe tener los que piden las consultas reales de las apps.
// Cada entrada = [colección, campos en orden]. Si una app añade una consulta con igualdad + rango (o rango + otro orden) hay que
// añadirla aquí y al archivo. (El emulador no exige índices: esta prueba evita olvidarlos antes de la F4.)
// ---------------------------------------------------------------------------
const INDICES_ESPERADOS = [
  ['productos', ['categoria', 'vendedorVenceEl']], // Tienda: categoría + vigencia, orden por vencimiento y luego id (el id es implícito)
  ['productos', ['uidVendedor', 'disponible', 'vendedorVenceEl']], // perfil de tienda visto por un vecino
  ['productos', ['uidVendedor', 'vendedorVenceEl']], // autocorrección del dueño (< y >)
  ['promociones', ['activa', 'vendedorVenceEl']],
  ['publicidad', ['activo', 'vendedorVenceEl']],
  ['choferes_activos', ['online', 'venceEl']],
  ['reportes_app', ['uid', 'creadoEn:DESCENDING']], // «Mis reportes» (spec 025): where uid == yo, orderBy creadoEn desc.
  // Bandeja de reportes de los paneles (spec 025, plan-web §3.2, decisión 0019): filtros por estado y/o categoría, más recientes primero.
  ['reportes_app', ['estado', 'creadoEn:DESCENDING']],
  ['reportes_app', ['categoria', 'creadoEn:DESCENDING']],
  ['reportes_app', ['estado', 'categoria', 'creadoEn:DESCENDING']],
  // Historial de acciones de los administradores (spec 030): de 20 en 20, filtro por admin y/o por acción, lo más reciente primero.
  ['auditoria', ['adminUid', 'en:DESCENDING']],
  ['auditoria', ['accion', 'en:DESCENDING']],
  ['auditoria', ['adminUid', 'accion', 'en:DESCENDING']],
  // Limpieza de datos vencidos (spec 031): el panel CUENTA lo vencido por tipo (estado + fecha de corte, calculada en el servidor al borrar).
  ['reportes_app', ['estado', 'actualizadoEn']],
  ['membresia_pagos', ['estado', 'resueltoEn']],
  ['membresia_pagos', ['nombre', 'aprobadoEn']],
  ['solicitudes_chofer', ['estado', 'resueltoEn']],
  ['solicitudes_vendedor', ['estado', 'resueltoEn']],
  // Perfil de la Comunidad (PerfilComunidadFragment.listenToPosts): where uidAutor == X, orderBy fecha desc. Lo halló la auditoría del 29-11 (decisión 0030).
  ['publicaciones', ['uidAutor', 'fecha:DESCENDING']],
  // (Cartel de Inicio, decisión 0034: SIN índice compuesto. Android consulta solo `hasta > ahora`, un campo, y filtra `activo` en el teléfono.)
];
test('Índices: firestore.indexes.json trae los compuestos de las consultas de la membresía', () => {
  const j = JSON.parse(fs.readFileSync(path.join(__dirname, '..', '..', 'firestore.indexes.json'), 'utf8'));
  const claves = new Set(j.indexes.map((i) => `${i.collectionGroup}|${i.queryScope}|${i.fields.map((f) => `${f.fieldPath}:${f.order}`).join(',')}`));
  for (const [col, campos] of INDICES_ESPERADOS) {
    const k = `${col}|COLLECTION|${campos.map((c) => (c.includes(':') ? c : `${c}:ASCENDING`)).join(',')}`;
    assert.ok(claves.has(k), `falta el índice ${k}`);
  }
  assert.strictEqual(j.indexes.length, INDICES_ESPERADOS.length, 'hay índices que ninguna consulta conocida necesita');
  for (const i of j.indexes) assert.ok(!i.fields.some((f) => f.fieldPath === '__name__'), 'no se declara __name__: Firestore lo añade solo');
});

// Spec 028: el vecino busca sus comentarios con una consulta de GRUPO por uidAutor: hace falta el índice de colección-grupo (fieldOverrides).
test('Índices: comentarios.uidAutor tiene índice de colección-grupo (baja de cuenta, spec 028)', () => {
  const j = JSON.parse(fs.readFileSync(path.join(__dirname, '..', '..', 'firestore.indexes.json'), 'utf8'));
  const o = (j.fieldOverrides || []).find((x) => x.collectionGroup === 'comentarios' && x.fieldPath === 'uidAutor');
  assert.ok(o, 'falta el fieldOverride de comentarios.uidAutor');
  assert.ok(o.indexes.some((i) => i.queryScope === 'COLLECTION_GROUP' && i.order === 'ASCENDING'), 'falta el alcance COLLECTION_GROUP');
});

// ---------------------------------------------------------------------------
// Spec 024 · contrato de `appConfig/version`: reglas, lo que lee Android y lo que escribe su script de humo deben usar los MISMOS campos.
// (El panel web y el Admin móvil aún no escriben este documento; cuando lo hagan, su repositorio se añade aquí.)
// ---------------------------------------------------------------------------
test('appConfig/version: contrato de campos igual en reglas, Android (VersionLogica.kt) y script de humo', () => {
  const reglas = fs.readFileSync(RULES, 'utf8');
  const fn = reglas.match(/function versionValida\(\) \{[\s\S]*?hasOnly\(\[([^\]]*)\]\)\s*&&\s*d\.keys\(\)\.hasAll\(\[([^\]]*)\]/);
  assert.ok(fn, 'no se encontró versionValida() en firestore.rules');
  const lista = (t) => [...t.matchAll(/'(\w+)'/g)].map((x) => x[1]).sort();
  const orden = (a) => [...a].sort();
  assert.deepStrictEqual(lista(fn[1]), orden(CAMPOS_VERSION), 'hasOnly de las reglas');
  assert.deepStrictEqual(lista(fn[2]), orden(CAMPOS_VERSION), 'hasAll de las reglas');
  const kt = leerFuente('app/src/main/java/com/cruceelmilagro/app/data/actualizacion/VersionLogica.kt');
  const enAndroid = [...kt.matchAll(/(?:largo\(|datos\[)"(\w+)"/g)].map((x) => x[1]);
  assert.deepStrictEqual(orden([...new Set(enAndroid)]), orden(CAMPOS_VERSION), 'campos que lee VersionLogica.interpretar');
  const py = leerFuente('sdd/tools/humo/version_local.py');
  const enHumo = [...py.matchAll(/^\s*"(\w+)": \{"(?:integer|string)Value"/gm)].map((x) => x[1]);
  assert.deepStrictEqual(orden(enHumo), orden(CAMPOS_VERSION), 'campos que escribe version_local.py');
});

// Historial `versiones_publicadas`: los campos de la entrada son los 7 del contrato + accion, publicadaEn y adminUid.
test('versiones_publicadas: la entrada del historial = contrato de appConfig/version + accion, publicadaEn y adminUid', () => {
  const reglas = fs.readFileSync(RULES, 'utf8');
  const fn = reglas.match(/function versionPublicadaValida\(\) \{[\s\S]*?hasOnly\(\[([^\]]*)\]\)\s*&&\s*d\.keys\(\)\.hasAll\(\[([^\]]*)\]/);
  assert.ok(fn, 'no se encontró versionPublicadaValida() en firestore.rules');
  const lista = (t) => [...t.matchAll(/'(\w+)'/g)].map((x) => x[1]).sort();
  const esperado = [...CAMPOS_VERSION, 'accion', 'publicadaEn', 'adminUid'].sort();
  assert.deepStrictEqual(lista(fn[1]), esperado, 'hasOnly de la entrada');
  assert.deepStrictEqual(lista(fn[2]), esperado, 'hasAll de la entrada');
  // historialCoincide compara cada uno de los 7 campos del contrato con appConfig/version
  const co = reglas.match(/function historialCoincide\(d\) \{[\s\S]*?\n    \}/)[0];
  for (const k of CAMPOS_VERSION) assert.ok(new RegExp(`d\\.${k} == getAfter\\(p\\)\\.data\\.get\\('${k}'`).test(co), `historialCoincide no compara «${k}»`);
});

// Reportes de problemas (spec 025): los 11 campos de la regla = los de los casos (que usan el payload que enviará Android).
test('reportes_app: contrato de campos igual en reglas y casos; la regla de estado solo toca estado/actualizadoEn/actualizadoPor', () => {
  const reglas = fs.readFileSync(RULES, 'utf8');
  const fn = reglas.match(/function reporteAppValido\(id\) \{[\s\S]*?hasOnly\(\[([^\]]*)\]\)\s*&&\s*d\.keys\(\)\.hasAll\(\[([^\]]*)\]/);
  assert.ok(fn, 'no se encontró reporteAppValido() en firestore.rules');
  const lista = (t) => [...t.matchAll(/'(\w+)'/g)].map((x) => x[1]).sort();
  assert.deepStrictEqual(lista(fn[1]), [...CAMPOS_REPORTE].sort(), 'hasOnly del reporte');
  assert.deepStrictEqual(lista(fn[2]), [...CAMPOS_REPORTE].sort(), 'hasAll del reporte');
  const av = reglas.match(/function reporteAvanza\(\) \{[\s\S]*?onlyChanges\(\[([^\]]*)\]\)/);
  assert.ok(av, 'no se encontró reporteAvanza()');
  assert.deepStrictEqual(lista(av[1]), ['actualizadoEn', 'actualizadoPor', 'estado']);
  // El límite por vecino (ventana móvil de 24 h): ultimoEn, desde y n; ya no lleva `dia` ni usa el calendario.
  for (const fn2 of ['limiteNuevo', 'limiteSigue']) {
    const m = reglas.match(new RegExp(`function ${fn2}\\([^)]*\\) \\{[\\s\\S]*?hasOnly\\(\\[([^\\]]*)\\]\\)`));
    assert.ok(m, `no se encontró ${fn2}()`);
    assert.deepStrictEqual(lista(m[1]), ['desde', 'n', 'ultimoEn'], `campos de ${fn2}`);
  }
  assert.ok(!/diaUtc|\.year\(\)|\.month\(\)|\.day\(\)/.test(reglas), 'las reglas ya no deben usar el día de calendario');
});
