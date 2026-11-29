// Pruebas de functions/scripts/limpiar-produccion.js (paso 4 de la 020). SOLO emuladores: nunca contra producción.
// Las negativas no necesitan emulador (el programa se niega antes de tocar nada); la ida y vuelta usa el de pruebas (FIRESTORE/AUTH_EMULATOR_HOST).
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const admin = require('firebase-admin');
const L = require('../scripts/limpiar-produccion.js');
const R = require('../scripts/respaldo-firestore.js');

const SCRIPT = path.join(__dirname, '..', 'scripts', 'limpiar-produccion.js');
const HOST = process.env.FIRESTORE_EMULATOR_HOST;
const AUTH = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const HAY_EMULADOR = !!(HOST && AUTH);

function correr(args, env = {}, input = '') {
  const base = { ...process.env };
  for (const k of ['FIRESTORE_EMULATOR_HOST', 'FIREBASE_AUTH_EMULATOR_HOST', 'GOOGLE_APPLICATION_CREDENTIALS', 'GCLOUD_PROJECT', 'GOOGLE_CLOUD_PROJECT']) delete base[k];
  return spawnSync(process.execPath, [SCRIPT, ...args], { env: { ...base, ...env }, encoding: 'utf8', input, timeout: 120000 });
}
const salida = (r) => `${r.stdout}${r.stderr}`;
const carpeta = () => fs.mkdtempSync(path.join(os.tmpdir(), 'limpiar-prueba-'));

test('contarPorColeccion y resumenCuentas: solo conteos, dominios y permisos', () => {
  const c = L.contarPorColeccion(['users/a', 'users/b', 'users/a/privado/datos', 'notificaciones/n1', 'users/a/notificaciones/n2']);
  assert.deepStrictEqual(c.get('users'), { primer: 2, anidadas: 0 });
  assert.deepStrictEqual(c.get('privado'), { primer: 0, anidadas: 1 });
  assert.deepStrictEqual(c.get('notificaciones'), { primer: 1, anidadas: 1 });
  const r = L.resumenCuentas([
    { email: 'Ana@Example.com', providerData: [{ providerId: 'google.com' }], customClaims: {} },
    { email: 'adm@test.local', providerData: [{ providerId: 'password' }], customClaims: { admin: true } },
    { providerData: [] },
  ]);
  assert.strictEqual(r.total, 3);
  assert.strictEqual(r.admins, 1);
  assert.strictEqual(r.sinCorreo, 1);
  assert.strictEqual(r.dominios.get('example.com'), 1);
  assert.strictEqual(r.proveedores.get('(sin proveedor)'), 1);
});

test('se niega: sin --confirmo=SI no borra (y no toca nada)', () => {
  let r = correr(['--borrar', '--proyecto=x'], { FIRESTORE_EMULATOR_HOST: '127.0.0.1:1', FIREBASE_AUTH_EMULATOR_HOST: '127.0.0.1:2', GCLOUD_PROJECT: 'x' });
  assert.strictEqual(r.status, 2, salida(r));
  assert.match(r.stderr, /--confirmo=SI/);
  r = correr(['--borrar', '--confirmo=NO', '--proyecto=x'], { FIRESTORE_EMULATOR_HOST: '127.0.0.1:1', FIREBASE_AUTH_EMULATOR_HOST: '127.0.0.1:2', GCLOUD_PROJECT: 'x' });
  assert.strictEqual(r.status, 2);
});

test('se niega: --inventario y --borrar juntos; argumento desconocido', () => {
  assert.strictEqual(correr(['--inventario', '--borrar', '--confirmo=SI']).status, 2);
  assert.strictEqual(correr(['--hacer-algo']).status, 2);
});

test('se niega: el emulador está apagado (o no es local)', () => {
  const apagado = { FIRESTORE_EMULATOR_HOST: '127.0.0.1:1', FIREBASE_AUTH_EMULATOR_HOST: '127.0.0.1:2', GCLOUD_PROJECT: 'demo-x' };
  let r = correr(['--inventario'], apagado);
  assert.strictEqual(r.status, 2, salida(r));
  assert.match(r.stderr, /No hay un emulador escuchando/);
  r = correr(['--borrar', '--confirmo=SI', '--proyecto=demo-x'], apagado, 'demo-x\n');
  assert.strictEqual(r.status, 2, salida(r));
  assert.match(r.stderr, /No hay un emulador escuchando/);
  r = correr(['--inventario'], { FIRESTORE_EMULATOR_HOST: 'ejemplo.com:8080', FIREBASE_AUTH_EMULATOR_HOST: 'ejemplo.com:9099', GCLOUD_PROJECT: 'demo-x' });
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /no apuntan a esta computadora/);
  r = correr(['--inventario'], { FIRESTORE_EMULATOR_HOST: '127.0.0.1:8080' });
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /hacen falta FIRESTORE_EMULATOR_HOST y FIREBASE_AUTH_EMULATOR_HOST/);
});

test('se niega en producción: sin llave, llave dentro del repo, llave inválida, proyecto distinto — y nunca imprime la llave', () => {
  let r = correr(['--inventario']);
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /GOOGLE_APPLICATION_CREDENTIALS/);

  const dentro = path.join(R.REPO, 'functions', 'test', `.llave-falsa-${process.pid}.json`);
  fs.writeFileSync(dentro, JSON.stringify({ type: 'service_account', project_id: 'otro', private_key: 'SECRETO-DE-PRUEBA' }));
  try {
    r = correr(['--inventario'], { GOOGLE_APPLICATION_CREDENTIALS: dentro });
    assert.strictEqual(r.status, 2);
    assert.match(r.stderr, /DENTRO del repositorio/);
    assert.ok(!salida(r).includes('SECRETO-DE-PRUEBA') && !salida(r).includes(dentro), 'no imprime la llave ni su ruta');
  } finally {
    fs.rmSync(dentro, { force: true });
  }

  const fuera = path.join(carpeta(), 'llave.json');
  fs.writeFileSync(fuera, JSON.stringify({ hola: 'mundo' }));
  r = correr(['--inventario'], { GOOGLE_APPLICATION_CREDENTIALS: fuera });
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /no es una llave/);

  // Llave bien formada (falsa) de otro proyecto: con un --proyecto distinto se niega ANTES de abrir ninguna conexión
  fs.writeFileSync(fuera, JSON.stringify({ type: 'service_account', project_id: 'proyecto-de-la-llave', private_key: 'SECRETO-DE-PRUEBA', client_email: 'x@x.iam.gserviceaccount.com' }));
  r = correr(['--borrar', '--confirmo=SI', '--proyecto=otro-proyecto'], { GOOGLE_APPLICATION_CREDENTIALS: fuera }, 'otro-proyecto\n');
  assert.strictEqual(r.status, 2, salida(r));
  assert.match(r.stderr, /NO es el de la llave/);
  assert.ok(!salida(r).includes('proyecto-de-la-llave') && !salida(r).includes('SECRETO-DE-PRUEBA'), 'no imprime ni el id de la llave ni su clave');
  r = correr(['--borrar', '--confirmo=SI'], { GOOGLE_APPLICATION_CREDENTIALS: fuera });
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /Hace falta --proyecto/);
});

test('--respaldo-antes: se niega con un destino dentro del repositorio o sin destino', { skip: !HAY_EMULADOR }, () => {
  const env = { FIRESTORE_EMULATOR_HOST: HOST, FIREBASE_AUTH_EMULATOR_HOST: AUTH, GCLOUD_PROJECT: `demo-limpiar-neg-${process.pid}` };
  let r = correr(['--respaldo-antes', `--destino=${path.join(R.REPO, 'respaldo-no')}`], env);
  assert.strictEqual(r.status, 2, salida(r));
  assert.match(r.stderr, /DENTRO del repositorio/);
  assert.ok(!fs.existsSync(path.join(R.REPO, 'respaldo-no')));
  r = correr(['--respaldo-antes'], env);
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /necesita --destino/);
});

test('ida y vuelta en el emulador: inventario sin datos personales, negativas que no borran, borrar con tope y reanudar, en cero', { skip: !HAY_EMULADOR }, async () => {
  const proyecto = `demo-limpiar-${process.pid}`;
  const env = { FIRESTORE_EMULATOR_HOST: HOST, FIREBASE_AUTH_EMULATOR_HOST: AUTH, GCLOUD_PROJECT: proyecto };
  const app = admin.initializeApp({ projectId: proyecto }, `limpiar-${process.pid}`);
  const db = app.firestore();
  const auth = app.auth();
  await fetch(`http://${HOST}/emulator/v1/projects/${proyecto}/databases/(default)/documents`, { method: 'DELETE' });
  await fetch(`http://${AUTH}/emulator/v1/projects/${proyecto}/accounts`, { method: 'DELETE' });

  // Datos con «datos personales» que NO deben salir en pantalla, subcolecciones a dos niveles, una que las reglas no nombran y un padre fantasma
  await db.doc('users/ana').set({ nombre: 'Ana Pérez Secreta', bio: 'texto-privado-1' });
  await db.doc('users/ana/privado/datos').set({ dni: '11223344', telefono: '987654321', correo: 'ana.secreta@example.com' });
  await db.doc('productos/p1').set({ titulo: 'Pan' });
  await db.doc('productos/p1/imagenes/foto0/nivel3/a').set({ ok: true }); // `nivel3` no está en las reglas; `foto0` no existe
  await db.doc('store/metadata/promociones_popup/pp1').set({ titulo: 'Pop' }); // padre inexistente
  for (let i = 0; i < 25; i++) await db.doc(`avisos/a${String(i).padStart(3, '0')}`).set({ i });
  await auth.createUser({ uid: 'u1', email: 'ana.secreta@example.com', displayName: 'Ana Pérez Secreta' });
  await auth.createUser({ uid: 'u2', email: 'jefe@admin-prueba.pe', password: 'unaClave-Larga-123' });
  await auth.setCustomUserClaims('u2', { admin: true });
  const total = 1 + 1 + 1 + 1 + 1 + 25; // users/ana, privado/datos, productos/p1, nivel3/a, pp1, 25 avisos

  // Inventario: solo conteos
  let r = correr(['--inventario'], env);
  assert.strictEqual(r.status, 0, salida(r));
  assert.match(r.stdout, new RegExp(`TOTAL\\s+${total}\\b`));
  assert.match(r.stdout, /avisos\s+25/);
  assert.match(r.stdout, /nivel3\s+1/, 've la subcolección que las reglas no nombran');
  assert.match(r.stdout, /promociones_popup\s+1/, 've el documento bajo un padre inexistente');
  assert.match(r.stdout, /total 2 · con permiso de administrador 1/);
  assert.match(r.stdout, /example\.com 1/);
  assert.match(r.stdout, /admin-prueba\.pe 1/);
  for (const secreto of ['Pérez', 'Secreta', '11223344', '987654321', 'ana.secreta', 'texto-privado', 'jefe@', 'unaClave']) assert.ok(!salida(r).includes(secreto), `el inventario no debe mostrar «${secreto}»`);
  assert.strictEqual((await db.collection('avisos').count().get()).data().count, 25, 'el inventario no borra');

  // Negativas con emulador vivo: no borran
  const intactos = async () => (await db.collection('avisos').count().get()).data().count === 25 && (await auth.listUsers()).users.length === 2;
  r = correr(['--borrar', '--proyecto=' + proyecto], env, `${proyecto}\n`);
  assert.strictEqual(r.status, 2); assert.ok(await intactos(), 'sin --confirmo no borra');
  r = correr(['--borrar', '--confirmo=SI', '--proyecto=otro-proyecto'], env, 'otro-proyecto\n');
  assert.strictEqual(r.status, 2); assert.match(r.stderr, /NO es el del emulador/); assert.ok(await intactos(), 'con un proyecto distinto no borra');
  r = correr(['--borrar', '--confirmo=SI'], env, `${proyecto}\n`);
  assert.strictEqual(r.status, 2); assert.match(r.stderr, /Hace falta --proyecto/); assert.ok(await intactos(), 'sin --proyecto no borra');
  r = correr(['--borrar', '--confirmo=SI', `--proyecto=${proyecto}`], env, 'no-es-el-id\n');
  assert.strictEqual(r.status, 2); assert.match(r.stderr, /no es el ID del proyecto/); assert.ok(await intactos(), 'escribir otro id cancela');
  r = correr(['--borrar', '--confirmo=SI', `--proyecto=${proyecto}`], env, '');
  assert.strictEqual(r.status, 2); assert.ok(await intactos(), 'sin escribir nada (stdin cerrado) cancela');

  // Borrar con tope bajo: se detiene, NO toca las cuentas, código 4; repetir el mismo comando sigue y termina
  r = correr(['--borrar', '--confirmo=SI', `--proyecto=${proyecto}`, '--tope-dia=10', '--pausa=0'], env, `${proyecto}\n`);
  assert.strictEqual(r.status, 4, salida(r));
  assert.match(r.stdout, /MAÑANA repite el MISMO comando/);
  assert.strictEqual((await auth.listUsers()).users.length, 2, 'con la cuota agotada las cuentas siguen');
  const quedan = (await db.collection('avisos').count().get()).data().count;
  assert.ok(quedan > 0 && quedan < 25, `se borró una parte (quedan ${quedan} avisos)`);
  r = correr(['--inventario'], env);
  assert.doesNotMatch(r.stdout, new RegExp(`TOTAL\\s+${total}\\b`), 'el inventario refleja lo ya borrado');

  r = correr(['--borrar', '--confirmo=SI', `--proyecto=${proyecto}`, '--pausa=0'], env, `${proyecto}\n`);
  assert.strictEqual(r.status, 0, salida(r));
  assert.match(r.stdout, /La base quedó en CERO/);

  // Inventario en cero
  r = correr(['--inventario'], env);
  assert.strictEqual(r.status, 0);
  assert.match(r.stdout, /TOTAL\s+0\b/);
  assert.match(r.stdout, /total 0 · con permiso de administrador 0/);
  assert.strictEqual((await auth.listUsers()).users.length, 0);
  // Y repetir borrar sobre una base en cero no hace nada
  r = correr(['--borrar', '--confirmo=SI', `--proyecto=${proyecto}`], env, `${proyecto}\n`);
  assert.strictEqual(r.status, 0);
  assert.match(r.stdout, /ya está en cero/);

  await app.delete();
});

test('--respaldo-antes: respalda TODO antes de borrar; si el respaldo falla, no borra', { skip: !HAY_EMULADOR }, async () => {
  const proyecto = `demo-limpiar-resp-${process.pid}`;
  const env = { FIRESTORE_EMULATOR_HOST: HOST, FIREBASE_AUTH_EMULATOR_HOST: AUTH, GCLOUD_PROJECT: proyecto };
  const app = admin.initializeApp({ projectId: proyecto }, `limpiar-resp-${process.pid}`);
  const db = app.firestore();
  await fetch(`http://${HOST}/emulator/v1/projects/${proyecto}/databases/(default)/documents`, { method: 'DELETE' });
  await fetch(`http://${AUTH}/emulator/v1/projects/${proyecto}/accounts`, { method: 'DELETE' });
  await db.doc('users/ana').set({ nombre: 'Ana' });
  await db.doc('productos/p1/imagenes/foto0/nivel3/a').set({ ok: true }); // subcolección que las reglas no nombran: el respaldo previo debe traerla
  await db.doc('store/metadata/promociones_popup/pp1').set({ titulo: 'Pop' });
  const destino = carpeta();
  const r = correr(['--respaldo-antes', `--destino=${destino}`, '--borrar', '--confirmo=SI', `--proyecto=${proyecto}`, '--pausa=0'], env, `${proyecto}\n`);
  assert.strictEqual(r.status, 0, salida(r));
  assert.match(r.stdout, /Respaldo hecho/);
  const resp = fs.readdirSync(destino).find((x) => x.startsWith('respaldo-'));
  const manifiesto = JSON.parse(fs.readFileSync(path.join(destino, resp, 'manifiesto.json'), 'utf8'));
  assert.strictEqual(manifiesto.documentos, 3, 'trajo los 3 documentos, también el de la subcolección que las reglas no nombran y el del padre inexistente');
  assert.strictEqual((await db.collection('users').count().get()).data().count, 0, 'y después borró');

  // Si el respaldo falla (aquí: carpeta que no se puede crear porque «destino» es un archivo), no borra
  await db.doc('users/beto').set({ nombre: 'Beto' });
  const archivo = path.join(carpeta(), 'soy-un-archivo');
  fs.writeFileSync(archivo, 'x');
  const r2 = correr(['--respaldo-antes', `--destino=${path.join(archivo, 'dentro')}`, '--borrar', '--confirmo=SI', `--proyecto=${proyecto}`, '--pausa=0'], env, `${proyecto}\n`);
  assert.notStrictEqual(r2.status, 0, salida(r2));
  assert.strictEqual((await db.collection('users').count().get()).data().count, 1, 'si el respaldo falla, NO se borra');

  await fetch(`http://${HOST}/emulator/v1/projects/${proyecto}/databases/(default)/documents`, { method: 'DELETE' });
  await app.delete();
  fs.rmSync(destino, { recursive: true, force: true });
});
