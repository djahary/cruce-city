// PRUEBA DE RESIDUOS de «Eliminar mi cuenta» (spec 028, decisión 0025; criterio de aceptación «no queda ningún dato personal»).
// Siembra un vecino (bob) con datos en TODAS las rutas del plan (sdd/specs/028-eliminar-mi-cuenta/plan-seguridad.md §3), ejecuta el ORDEN REAL de la baja
// con las REGLAS REALES por el SDK de cliente (como lo hará la app) y RECORRE TODA LA BASE buscando su nombre, DNI, teléfono, correo y uid.
//   · Datos personales (nombre, DNI, teléfono, correo): NO debe quedar ninguno.
//   · uid (identificador sin datos una vez que no existe el perfil ni la cuenta): solo en las rutas permitidas por la decisión 0025.
// Si una ruta nueva guarda datos personales, hay que añadirla aquí. Ejecutar: RULES_FILE=<reglas> npm run test:rules:vivas -- test/baja.test.js
const { test, before, after } = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const { initializeTestEnvironment } = require('@firebase/rules-unit-testing');
const { firestore: FS } = require('firebase/compat/app');

const RULES = process.env.RULES_FILE || path.join(__dirname, '..', '..', 'firestore.rules');
const SV = FS.FieldValue.serverTimestamp();
const DEL = FS.FieldValue.delete();
const H1 = '0123456789abcdef';
const hace = (ms) => new Date(Date.now() - ms);

// Lo que identifica a bob
const NOMBRE = 'Bob Residuo';
const DNI = '22222222';
const TEL = '922222222';
const CORREO = 'bob@example.com';
const UID = 'bob';

let env;
before(async () => {
  env = await initializeTestEnvironment({ projectId: 'demo-crucecity', firestore: { rules: fs.readFileSync(RULES, 'utf8') } });
});
after(async () => { await env.cleanup(); });

const IMG = { version: H1, data: 'AAAA' };
const PAGO = (estado, op) => ({ uid: UID, nombre: NOMBRE, rol: 'tienda', codigo: 'CC-ABCDE', monto: 10, operacion: op, captura: 'AAAA', estado, creadoEn: hace(86400000), reciboNumero: 3 });

// ---------------------------------------------------------------------------------------------------------------------------------------
// Datos de partida: bob y todo lo que lo menciona (también en documentos de otras personas)
// ---------------------------------------------------------------------------------------------------------------------------------------
const SEMILLA = {
  // propios de bob
  'appConfig/membresia': { habilitada: true, cobroDesde: hace(10 * 86400000), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 },
  'users/bob': { uid: UID, nombre: NOMBRE, esVendedor: true, esChofer: true, fotoVersion: H1, bio: `Soy ${NOMBRE}`, venceTienda: hace(3 * 86400000), venceTaxi: hace(3 * 86400000) },
  'users/bob/privado/datos': { dni: DNI, telefono: TEL, correo: CORREO, avisoVersion: 1, avisoEn: new Date(1700000000000) },
  'dnis/22222222': { uid: UID, creadoEn: hace(86400000) },
  'users/bob/imagenes/avatar': IMG,
  'users/bob/imagenes/perfil': IMG,
  'users/bob/dispositivo/fcm': { fcmToken: 't'.repeat(30), actualizadoEn: hace(1000) },
  'users/bob/notificaciones/n1': { titulo: 'Hola', descripcion: 'x', leida: false, tipo: 'comunidad', timestamp: 1 },
  'users/bob/callInvites/ci1': { channelId: 'alice_bob_social', fromUid: 'alice', status: 'ringing' },
  'users/bob/guardados/g1': { postId: 'post1' },
  'users/bob/amigos/alice': { friendUid: 'alice' },
  'users/alice/amigos/bob': { friendUid: UID },
  'users/bob/solicitudes/carl': { senderUid: 'carl', status: 'pending' },
  'users/carl/solicitudes/bob': { senderUid: UID, status: 'pending' },
  'choferes_activos/bob': { uid: UID, nombre: NOMBRE, placa: 'M2-1', online: true, venceEl: hace(3 * 86400000) },
  // tienda de bob
  'productos/pb1': { uidVendedor: UID, vendedorNombre: NOMBRE, nombre: 'Arroz', imagenesVersion: H1, likedBy: ['alice'], vendedorVenceEl: hace(3 * 86400000) },
  'productos/pb1/imagenes/mini': IMG,
  'productos/pb1/imagenes/1': IMG,
  'promociones/prb': { targetId: UID, targetNombre: NOMBRE, activa: true, imagenesVersion: H1, vendedorVenceEl: hace(3 * 86400000) },
  'promociones/prb/imagenes/mini': IMG,
  'publicidad/adb': { uidVendedor: UID, nombreTienda: NOMBRE, activo: true, imagenesVersion: H1, vendedorVenceEl: hace(3 * 86400000) },
  'publicidad/adb/imagenes/mini': IMG,
  'solicitudes_publicidad/spb': { uidVendedor: UID, nombre: NOMBRE, estado: 'pendiente', comprobante: 'AAAA' },
  'resenas_tiendas/rtb': { uidUsuario: UID, nombreUsuario: NOMBRE, uidVendedor: 'seller' },
  'resenas_productos/rpb': { uidUsuario: UID, nombreUsuario: NOMBRE },
  'compartidos/cpb': { uidUsuario: UID, postId: 'post1' },
  // comunidad
  'publicaciones/pbob': { uidAutor: UID, contenido: `de ${NOMBRE}`, imagenesVersion: H1, likedBy: ['alice'] },
  'publicaciones/pbob/imagenes/mini': IMG,
  'publicaciones/pbob/comentarios/c1': { uidAutor: 'alice', nombreUsuario: 'Alice', contenido: 'Hola Bob' },
  'publicaciones/post1': { uidAutor: 'alice', contenido: 'Hola', likedBy: [UID] },
  'publicaciones/post1/comentarios/cb': { uidAutor: UID, nombreUsuario: NOMBRE, contenido: 'comentario de bob', likedBy: ['alice'] },
  'noticias/n1': { titulo: 'N' },
  'noticias/n1/comentarios/nb': { uidAutor: UID, nombreUsuario: NOMBRE, contenido: 'x' },
  'chats/alice_bob_social': { participants: ['alice', UID], lastMessage: `mi tel ${TEL}`, lastMessageSenderId: UID },
  'chats/alice_bob_social/messages/m1': { senderId: UID, text: `mi tel ${TEL}`, messageId: 'm1' },
  'chats/alice_bob_social/messages/m2': { senderId: 'alice', text: 'ok', messageId: 'm2' },
  // iTaxi y pedidos
  'viajes/bob': { idViaje: UID, uidPasajero: UID, pasajeroNombre: NOMBRE, telefonoPasajero: TEL, uidChofer: '', estado: 'Solicitado', choferPreferido: '' },
  'viajes/alice': { idViaje: 'alice', uidPasajero: 'alice', uidChofer: UID, estado: 'Finalizado', telefonoPasajero: '911111111', telefonoChofer: TEL, nombreChofer: NOMBRE, choferPreferido: '' },
  'pedidos/pb1': { uidComprador: UID, uidVendedor: 'seller', nombreComprador: NOMBRE, telefonoComprador: TEL, estado: 'Pendiente' },
  'pedidos/pb2': { uidComprador: 'alice', uidVendedor: UID, nombreVendedor: NOMBRE, telefonoVendedor: TEL, estado: 'Pendiente' },
  'ratings/rb1': { uidPasajero: UID, nombrePasajero: NOMBRE, uidChofer: 'drv', rating: 5 },
  'ratings/rb2': { uidPasajero: 'carl', uidChofer: UID, nombreChofer: NOMBRE, rating: 4 },
  // dinero
  'membresia_pagos/10000001': PAGO('Pendiente', '10000001'),
  'membresia_pagos/10000002': PAGO('Rechazado', '10000002'),
  'membresia_pagos/10000003': PAGO('Aprobado', '10000003'),
  'membresia_ajustes/aj1': { uid: UID, rol: 'tienda', tipo: 'regalo', dias: 7, motivo: 'Regalo de bienvenida', adminUid: 'admin1', fecha: hace(86400000) },
  // reportes y solicitudes de rol
  'reportes_app/rb1': { uid: UID, nombre: NOMBRE, categoria: 'otra', descripcion: 'Algo falla en la app', tieneCaptura: true, estado: 'nuevo', creadoEn: hace(86400000) },
  'reportes_app/rb1/adjuntos/captura': { captura: 'AAAA' },
  'reportes_app_limite/bob': { ultimoEn: hace(86400000), desde: hace(86400000), n: 1 },
  'reportes/repb': { reportedBy: UID, reportedUser: 'carl', reason: 'x' },
  'solicitudes_chofer/bob': { uid: UID, nombre: NOMBRE, placa: 'M2-1', estado: 'Aprobado' },
  'solicitudes_chofer/bob/documentos/identidad': { dni: DNI, fotoDni: 'AAAA', fotoLicencia: 'BBBB' },
  'solicitudes_chofer/bob/documentos/direccion': { direccion: 'Jirón de Bob 123, Mz B', referencia: 'frente al parque' },
  'solicitudes_vendedor/bob': { uid: UID, nombre: NOMBRE, negocio: 'Bodega', estado: 'Aprobado' },
  'solicitudes_vendedor/bob/documentos/direccion': { direccion: 'Av. de Bob 456, Lote 3', referencia: 'al lado del mercado' },
  // registro de acciones de los admins (spec 030): menciona el uid, nunca datos personales
  'auditoria/admin1_1': { adminUid: 'admin1', accion: 'pago_aprobado', ruta: 'membresia_pagos/10000003', uidAfectado: UID, resumen: 'recibo R-000003', en: hace(86400000) },
  // otras personas (no deben tocarse)
  'users/alice': { uid: 'alice', nombre: 'Alice' },
  'users/carl': { uid: 'carl', nombre: 'Carl' },
  'users/seller': { uid: 'seller', nombre: 'Vendedor', esVendedor: true },
  'users/drv': { uid: 'drv', nombre: 'Chofer', esChofer: true },
  'users/alice/privado/datos': { dni: '11111111', telefono: '911111111', correo: 'alice@example.com', avisoVersion: 1, avisoEn: new Date(1700000000000) },
  'dnis/11111111': { uid: 'alice', creadoEn: hace(86400000) },
};

async function sembrar() {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const [p, d] of Object.entries(SEMILLA)) await db.doc(p).set(d);
  });
}

// ---------------------------------------------------------------------------------------------------------------------------------------
// EL ORDEN REAL DE LA BAJA (el que implementará la app; ver plan §2). Cada fase es idempotente. `db` = el cliente del propio vecino.
// ---------------------------------------------------------------------------------------------------------------------------------------
async function borrarTodo(db, docs) {
  for (let i = 0; i < docs.length; i += 400) {
    const b = db.batch();
    for (const d of docs.slice(i, i + 400)) b.delete(d.ref);
    await b.commit();
  }
}
const consulta = (db, col, campo, valor) => db.collection(col).where(campo, '==', valor).get().then((s) => s.docs);
const hijos = (db, ruta) => db.collection(ruta).get().then((s) => s.docs);

let FASE = 0; // fase en curso (para decir en qué fase falló una regla)
async function ejecutarBaja(db, uid, cortarTras = 99) {
  try { return await ejecutarBajaInterna(db, uid, cortarTras); } catch (e) { e.message = `[fase ${FASE + 1}] ${e.message}`; throw e; }
}
async function ejecutarBajaInterna(db, uid, cortarTras) {
  const u = `users/${uid}`;
  let fase = 0;
  FASE = 0;
  const alTerminar = () => { fase += 1; FASE = fase; return fase >= cortarTras; };
  // 1. La marca (reingreso reciente). Al REANUDAR ya la tiene: se salta el paso.
  if (!(await db.doc(u).get()).data().enBaja) await db.doc(u).update({ enBaja: SV });
  if (alTerminar()) return;
  // 2. Sacarlo de circulación: ubicación en vivo, productos, banners y anuncios de su tienda (primero sus imágenes)
  await db.doc(`choferes_activos/${uid}`).delete();
  for (const [col, campo] of [['productos', 'uidVendedor'], ['promociones', 'targetId'], ['publicidad', 'uidVendedor']]) {
    for (const d of await consulta(db, col, campo, uid)) { await borrarTodo(db, await hijos(db, `${col}/${d.id}/imagenes`)); await d.ref.delete(); }
  }
  if (alTerminar()) return;
  // 3. Contenido propio: publicaciones (con lo que cuelga: comentarios e imágenes), comentarios en las ajenas y en noticias (consulta de grupo), reseñas, compartidos, ratings
  for (const d of await consulta(db, 'publicaciones', 'uidAutor', uid)) {
    await borrarTodo(db, await hijos(db, `publicaciones/${d.id}/comentarios`));
    await borrarTodo(db, await hijos(db, `publicaciones/${d.id}/imagenes`));
    await d.ref.delete();
  }
  await borrarTodo(db, await db.collectionGroup('comentarios').where('uidAutor', '==', uid).get().then((s) => s.docs));
  for (const col of ['resenas_tiendas', 'resenas_productos', 'compartidos']) await borrarTodo(db, await consulta(db, col, 'uidUsuario', uid));
  await borrarTodo(db, await consulta(db, 'ratings', 'uidPasajero', uid));
  await borrarTodo(db, await consulta(db, 'ratings', 'uidChofer', uid));
  if (alTerminar()) return;
  // 4. Relaciones: amistades y solicitudes (la propia y el espejo en la otra persona), guardados, notificaciones, invitaciones; sus mensajes y el último mensaje de los chats
  for (const sub of ['amigos', 'solicitudes']) {
    for (const d of await hijos(db, `${u}/${sub}`)) { await db.doc(`users/${d.id}/${sub}/${uid}`).delete(); await d.ref.delete(); }
  }
  for (const sub of ['guardados', 'notificaciones', 'callInvites']) await borrarTodo(db, await hijos(db, `${u}/${sub}`));
  for (const chat of await db.collection('chats').where('participants', 'array-contains', uid).get().then((s) => s.docs)) {
    await borrarTodo(db, await db.collection(`chats/${chat.id}/messages`).where('senderId', '==', uid).get().then((s) => s.docs));
    if (chat.data().lastMessageSenderId === uid) await chat.ref.update({ lastMessage: '' });
  }
  if (alTerminar()) return;
  // 5. Con otras personas: pedidos y viajes ajenos se ANONIMIZAN (su teléfono y su nombre); sus viajes como pasajero se borran
  for (const d of await consulta(db, 'pedidos', 'uidComprador', uid)) await d.ref.update({ telefonoComprador: '', nombreComprador: 'Vecino eliminado' });
  for (const d of await consulta(db, 'pedidos', 'uidVendedor', uid)) await d.ref.update({ telefonoVendedor: '', nombreVendedor: 'Vecino eliminado' });
  for (const d of await consulta(db, 'viajes', 'uidChofer', uid)) await d.ref.update({ telefonoChofer: '', nombreChofer: 'Vecino eliminado' });
  await db.doc(`viajes/${uid}`).delete();
  if (alTerminar()) return;
  // 6. Dinero: pagos pendientes y rechazados se borran; los aprobados se anonimizan; solicitudes de publicidad
  for (const d of await consulta(db, 'membresia_pagos', 'uid', uid)) {
    if (d.data().estado === 'Aprobado') await d.ref.update({ nombre: 'Cuenta eliminada', captura: DEL });
    else await d.ref.delete();
  }
  await borrarTodo(db, await consulta(db, 'solicitudes_publicidad', 'uidVendedor', uid));
  if (alTerminar()) return;
  // 7. Reportes (la captura antes que el reporte), su freno y sus denuncias
  for (const d of await consulta(db, 'reportes_app', 'uid', uid)) { await borrarTodo(db, await hijos(db, `reportes_app/${d.id}/adjuntos`)); await d.ref.delete(); }
  await db.doc(`reportes_app_limite/${uid}`).delete();
  await borrarTodo(db, await consulta(db, 'reportes', 'reportedBy', uid));
  if (alTerminar()) return;
  // 8. Solicitudes de rol con sus documentos (identidad y dirección)
  // OJO: la colección `documentos` NO se puede listar (cada documento tiene su propia regla: `identidad` y `direccion`): se borran por id conocido
  for (const id of ['identidad', 'direccion']) await db.doc(`solicitudes_chofer/${uid}/documentos/${id}`).delete();
  await db.doc(`solicitudes_chofer/${uid}`).delete();
  await db.doc(`solicitudes_vendedor/${uid}/documentos/direccion`).delete();
  await db.doc(`solicitudes_vendedor/${uid}`).delete();
  if (alTerminar()) return;
  // 9. Dispositivo e imágenes del perfil
  await db.doc(`${u}/dispositivo/fcm`).delete();
  await borrarTodo(db, await hijos(db, `${u}/imagenes`));
  if (alTerminar()) return;
  // 10. LOTE FINAL (atómico): perfil + datos privados + DNI + la constancia del consentimiento
  const datos = (await db.doc(`${u}/privado/datos`).get()).data();
  await db.runTransaction(async (t) => {
    t.delete(db.doc(u));
    t.delete(db.doc(`${u}/privado/datos`));
    t.delete(db.doc(`dnis/${datos.dni}`));
    t.set(db.doc(`consentimientos/${uid}`), { avisoVersion: datos.avisoVersion, avisoEn: datos.avisoEn, bajaEn: SV });
  });
}

// ---------------------------------------------------------------------------------------------------------------------------------------
// Barrido de toda la base (SDK de administración de las pruebas: sin reglas)
// ---------------------------------------------------------------------------------------------------------------------------------------
async function barrer() {
  const hallazgos = []; // {ruta, que}
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    // Las pruebas usan el SDK compat de cliente: no tiene listCollections(); se recorren las colecciones conocidas y sus subcolecciones por el barrido de grupo.
    const RAICES = [...new Set(Object.keys(SEMILLA).map((p) => p.split('/')[0])), 'consentimientos'];
    const SUBS = [...new Set(Object.keys(SEMILLA).filter((p) => p.split('/').length > 2).map((p) => p.split('/').filter((_, i) => i % 2 === 0).slice(1).join('/')))];
    const vistos = new Set();
    const recorrer = async (ruta, subs) => {
      const s = await db.collection(ruta).get();
      for (const d of s.docs) {
        vistos.add(d.ref.path);
        for (const sub of subs) await recorrer(`${d.ref.path}/${sub}`, subs);
      }
    };
    const subcols = [...new Set(Object.keys(SEMILLA).filter((p) => p.split('/').length > 2).map((p) => p.split('/')[2]))];
    for (const r of RAICES) await recorrer(r, subcols);
    for (const ruta of vistos) {
      const doc = await db.doc(ruta).get();
      const texto = JSON.stringify(doc.data() || {}) + ' ' + ruta;
      if (texto.includes(NOMBRE)) hallazgos.push({ ruta, que: 'nombre' });
      if (texto.includes(DNI)) hallazgos.push({ ruta, que: 'dni' });
      if (texto.includes(TEL)) hallazgos.push({ ruta, que: 'telefono' });
      if (texto.includes(CORREO)) hallazgos.push({ ruta, que: 'correo' });
      if (new RegExp(`(^|[^a-z])${UID}([^a-z]|$)`).test(texto)) hallazgos.push({ ruta, que: 'uid' });
    }
  });
  return hallazgos;
}

// Restos permitidos (decisión 0025): solo el uid, sin ningún dato personal
const UID_PERMITIDO = [
  /^publicaciones\/[^/]+$/, /^publicaciones\/[^/]+\/comentarios\/[^/]+$/, /^productos\/[^/]+$/, // `likedBy` de contenido ajeno
  /^membresia_ajustes\//, /^membresia_pagos\/10000003$/, // pagos anonimizados y ajustes (contabilidad)
  /^auditoria\//, /^consentimientos\/bob$/, // registro de acciones de los admins y constancia del consentimiento
  /^chats\/alice_bob_social(\/messages\/m2)?$/, // el chat de la otra persona y SUS mensajes (el id y `participants` llevan el uid huérfano)
  /^viajes\/alice$/, /^pedidos\/pb[12]$/, // viajes y pedidos de otras personas (la parte de bob quedó anonimizada)
  /^users\/(alice|carl)\//, // espejos que ya no deben quedar: se comprueban aparte
];

test('Eliminar mi cuenta: el orden real, con las reglas reales, no deja datos personales de bob', async () => {
  await sembrar();
  const antes = await barrer();
  assert.ok(antes.length > 30, 'la semilla debe tener a bob en muchas rutas (hay ' + antes.length + ')');
  const db = env.authenticatedContext(UID, { auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'google.com' }, email: CORREO, email_verified: true }).firestore();
  await ejecutarBaja(db, UID);

  const restos = await barrer();
  const datos = restos.filter((h) => h.que !== 'uid');
  assert.deepStrictEqual(datos, [], 'quedan datos personales de bob: ' + JSON.stringify(datos));
  const uids = restos.filter((h) => h.que === 'uid' && !UID_PERMITIDO.slice(0, -1).some((re) => re.test(h.ruta)));
  assert.deepStrictEqual(uids, [], 'quedan uid de bob en rutas no permitidas: ' + JSON.stringify(uids));

  // Lo que se anonimizó queda anonimizado
  await env.withSecurityRulesDisabled(async (ctx) => {
    const d = ctx.firestore();
    const pago = (await d.doc('membresia_pagos/10000003').get()).data();
    assert.strictEqual(pago.nombre, 'Cuenta eliminada'); assert.ok(!('captura' in pago));
    assert.strictEqual(pago.monto, 10); assert.strictEqual(pago.reciboNumero, 3);
    assert.ok(!(await d.doc('membresia_pagos/10000001').get()).exists); assert.ok(!(await d.doc('membresia_pagos/10000002').get()).exists);
    const ped = (await d.doc('pedidos/pb1').get()).data();
    assert.strictEqual(ped.telefonoComprador, ''); assert.strictEqual(ped.nombreComprador, 'Vecino eliminado');
    const c = (await d.doc('consentimientos/bob').get()).data();
    assert.deepStrictEqual(Object.keys(c).sort(), ['avisoEn', 'avisoVersion', 'bajaEn']);
    // Lo de las demás personas sigue ahí
    for (const p of ['users/alice', 'users/alice/privado/datos', 'dnis/11111111', 'publicaciones/post1', 'chats/alice_bob_social/messages/m2']) {
      assert.ok((await d.doc(p).get()).exists, `se borró algo que no era de bob: ${p}`);
    }
    assert.ok(!(await d.doc('users/alice/amigos/bob').get()).exists, 'el espejo de la amistad debe haberse borrado');
    assert.ok(!(await d.doc('users/carl/solicitudes/bob').get()).exists, 'el espejo de la solicitud de amistad debe haberse borrado');
    // El DNI quedó libre: otra cuenta lo puede registrar
    assert.ok(!(await d.doc('dnis/22222222').get()).exists, 'el DNI debe quedar libre');
  });
});

test('Eliminar mi cuenta: el DNI liberado lo puede registrar otra cuenta de Google', async () => {
  await sembrar();
  const db = env.authenticatedContext(UID, { auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'google.com' }, email: CORREO, email_verified: true }).firestore();
  await ejecutarBaja(db, UID);
  const nuevo = env.authenticatedContext('nuevo1', { auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'google.com' }, email: 'nuevo1@example.com', email_verified: true }).firestore();
  await nuevo.runTransaction(async (t) => {
    t.set(nuevo.doc('dnis/22222222'), { uid: 'nuevo1', creadoEn: SV });
    t.set(nuevo.doc('users/nuevo1'), { uid: 'nuevo1', nombre: 'Nuevo Uno' });
    t.set(nuevo.doc('users/nuevo1/privado/datos'), { dni: '22222222', telefono: '911111112', correo: 'nuevo1@example.com', avisoVersion: 1, avisoEn: SV });
  });
});

// Se corta la baja tras cada fase (la app se cierra, se va la red) y se REANUDA desde el principio: debe terminar igual que sin cortes.
for (const k of [1, 2, 3, 4, 5, 6, 7, 8, 9]) {
  test(`Eliminar mi cuenta: interrumpida tras la fase ${k} y reanudada, termina sin datos personales`, async () => {
    await sembrar();
    const db = env.authenticatedContext(UID, { auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'google.com' }, email: CORREO, email_verified: true }).firestore();
    await ejecutarBaja(db, UID, k);
    // a medias, el vecino sigue pudiendo leer su perfil con la marca puesta (la app la ve al abrir y sigue)
    let perfil;
    await env.withSecurityRulesDisabled(async (c) => { perfil = (await c.firestore().doc('users/bob').get()).data(); });
    assert.ok(perfil && perfil.enBaja, 'la marca debe quedar puesta');
    await ejecutarBaja(db, UID);
    const restos = (await barrer()).filter((h) => h.que !== 'uid');
    assert.deepStrictEqual(restos, [], 'quedan datos personales tras reanudar: ' + JSON.stringify(restos));
  });
}

// Decisión 0027, punto 4: cuando un ADMIN completa una baja atascada, escribe la constancia del consentimiento en la MISMA transacción que `baja_completada`
// (igual que la baja hecha por el vecino), con los datos de `privado/datos`: así nunca se pierde la prueba de que el vecino aceptó el aviso.
test('Completar baja (admin): perfil + datos + DNI + constancia + entrada de auditoría en una transacción; la constancia no lleva datos personales', async () => {
  await sembrar();
  await env.withSecurityRulesDisabled(async (c) => { const d0 = c.firestore(); await d0.doc('users/bob').update({ enBaja: hace(3600000) }); await d0.doc('auditoria_contador/admin1').set({ n: 1, ultimoEn: hace(86400000) }); });
  const adm = env.authenticatedContext('admin1', { admin: true, auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'password' } }).firestore();
  const datos = (await adm.doc('users/bob/privado/datos').get()).data();
  await adm.runTransaction(async (t) => {
    t.delete(adm.doc('users/bob'));
    t.delete(adm.doc('users/bob/privado/datos'));
    t.delete(adm.doc(`dnis/${datos.dni}`));
    t.set(adm.doc('consentimientos/bob'), { avisoVersion: datos.avisoVersion, avisoEn: datos.avisoEn, bajaEn: SV });
    t.update(adm.doc('auditoria_contador/admin1'), { n: 2, ultimoEn: SV });
    t.set(adm.doc('auditoria/admin1_2'), { adminUid: 'admin1', accion: 'baja_completada', ruta: 'users/bob', uidAfectado: UID, resumen: 'baja atascada completada', en: SV });
  });
  await env.withSecurityRulesDisabled(async (ctx) => {
    const d = ctx.firestore();
    for (const p of ['users/bob', 'users/bob/privado/datos', 'dnis/22222222']) assert.ok(!(await d.doc(p).get()).exists, 'debe estar borrado: ' + p);
    const c = (await d.doc('consentimientos/bob').get()).data();
    assert.deepStrictEqual(Object.keys(c).sort(), ['avisoEn', 'avisoVersion', 'bajaEn']);
    assert.strictEqual(c.avisoVersion, datos.avisoVersion);
    assert.strictEqual(c.avisoEn.toMillis(), datos.avisoEn.toMillis());
    for (const p of ['consentimientos/bob', 'auditoria/admin1_2']) {
      const t = JSON.stringify((await d.doc(p).get()).data());
      for (const x of [DNI, TEL, CORREO, NOMBRE]) assert.ok(!t.includes(x), `${p} no debe llevar «${x}»`);
    }
  });
});

test('Completar baja (admin): SIN la entrada de auditoría se rechaza (paso B)', { skip: process.env.PASO === 'A' }, async () => {
  await sembrar();
  await env.withSecurityRulesDisabled(async (c) => { const d0 = c.firestore(); await d0.doc('users/bob').update({ enBaja: hace(3600000) }); await d0.doc('auditoria_contador/admin1').set({ n: 1, ultimoEn: hace(86400000) }); });
  const adm = env.authenticatedContext('admin1', { admin: true, auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'password' } }).firestore();
  const datos = (await adm.doc('users/bob/privado/datos').get()).data();
  const sin = adm.runTransaction(async (t) => {
    t.delete(adm.doc('users/bob'));
    t.delete(adm.doc('users/bob/privado/datos'));
    t.delete(adm.doc(`dnis/${datos.dni}`));
    t.set(adm.doc('consentimientos/bob'), { avisoVersion: datos.avisoVersion, avisoEn: datos.avisoEn, bajaEn: SV });
  });
  await assert.rejects(sin, /PERMISSION_DENIED|permission/i);
});
