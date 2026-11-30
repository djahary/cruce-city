// Pruebas del script de respaldo local (decisión 0030, punto 4): codificación, negativas de seguridad e ida y vuelta en el EMULADOR.
// Nunca toca producción: el script se niega sin FIRESTORE_EMULATOR_HOST salvo con --produccion --confirmo=SI y una llave, y aquí no se da ninguna.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const admin = require('firebase-admin');
const R = require('../scripts/respaldo-firestore.js');

const SCRIPT = path.join(__dirname, '..', 'scripts', 'respaldo-firestore.js');
const F = admin.firestore;
const HOST = process.env.FIRESTORE_EMULATOR_HOST;

function correr(args, env = {}) {
  // Entorno limpio: sin emulador ni llave salvo lo que cada prueba ponga.
  const base = { ...process.env };
  delete base.FIRESTORE_EMULATOR_HOST;
  delete base.GOOGLE_APPLICATION_CREDENTIALS;
  return spawnSync(process.execPath, [SCRIPT, ...args], { env: { ...base, ...env }, encoding: 'utf8' });
}
const carpetaTemporal = () => fs.mkdtempSync(path.join(os.tmpdir(), 'respaldo-prueba-'));

test('codificar/decodificar: ida y vuelta de todos los tipos de Firestore', () => {
  admin.apps.length || admin.initializeApp({ projectId: 'demo-respaldo' });
  const db = admin.firestore();
  const datos = {
    texto: 'ñandú 😀', n: 7, d: 3.25, si: true, nada: null, inf: Infinity, nan: NaN,
    fecha: new F.Timestamp(1700000000, 123456000), punto: new F.GeoPoint(-7.4, -79.5), ref: db.doc('users/u1'),
    bytes: Buffer.from([0, 1, 2, 255]), lista: [1, 'a', { x: new F.Timestamp(5, 6) }], mapa: { hondo: { __t: 'fingido', v: 1 } },
  };
  const json = R.codificar(datos, F);
  const viaTexto = JSON.parse(JSON.stringify(json));
  const vuelta = R.decodificar(viaTexto, F, db);
  assert.strictEqual(vuelta.texto, datos.texto);
  assert.ok(Number.isNaN(vuelta.nan));
  assert.strictEqual(vuelta.inf, Infinity);
  assert.ok(vuelta.fecha.isEqual(datos.fecha));
  assert.ok(vuelta.punto.isEqual(datos.punto));
  assert.strictEqual(vuelta.ref.path, 'users/u1');
  assert.deepStrictEqual([...vuelta.bytes], [0, 1, 2, 255]);
  assert.ok(vuelta.lista[2].x.isEqual(new F.Timestamp(5, 6)));
  assert.deepStrictEqual(vuelta.mapa, { hondo: { __t: 'fingido', v: 1 } }, 'un mapa del usuario con la clave __t no se confunde con una marca de tipo');
});

test('estaDentro: detecta el repositorio (también con ../ y mayúsculas en Windows)', () => {
  assert.ok(R.estaDentro(path.join(R.REPO, 'respaldos'), R.REPO));
  assert.ok(R.estaDentro(path.join(R.REPO, 'functions', '..', 'x', 'y'), R.REPO));
  assert.ok(R.estaDentro(R.REPO, R.REPO));
  assert.ok(!R.estaDentro(os.tmpdir(), R.REPO));
  assert.ok(!R.estaDentro(path.join(path.dirname(R.REPO), 'otra-carpeta'), R.REPO));
  if (process.platform === 'win32') assert.ok(R.estaDentro(path.join(R.REPO.toUpperCase(), 'xyz'), R.REPO));
});

test('respaldar se niega: destino dentro del repositorio', () => {
  const r = correr(['respaldar', `--destino=${path.join(R.REPO, 'respaldos-no')}`], { FIRESTORE_EMULATOR_HOST: '127.0.0.1:1' });
  assert.strictEqual(r.status, 2, r.stderr);
  assert.match(r.stderr, /DENTRO del repositorio/);
  assert.ok(!fs.existsSync(path.join(R.REPO, 'respaldos-no')), 'no debe crear la carpeta');
});

test('respaldar se niega: sin emulador y sin --produccion --confirmo=SI', () => {
  const d = carpetaTemporal();
  let r = correr(['respaldar', `--destino=${d}`]);
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /--produccion --confirmo=SI/);
  r = correr(['respaldar', `--destino=${d}`, '--produccion']);
  assert.strictEqual(r.status, 2);
});

test('respaldar se niega: producción sin llave, llave dentro del repo o llave que no es de cuenta de servicio', () => {
  const d = carpetaTemporal();
  const prod = ['respaldar', `--destino=${d}`, '--produccion', '--confirmo=SI'];
  let r = correr(prod);
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /GOOGLE_APPLICATION_CREDENTIALS/);

  // Llave dentro del repositorio (archivo falso en una carpeta que se borra al final)
  const dentro = path.join(R.REPO, 'functions', 'test', `.llave-falsa-${process.pid}.json`);
  fs.writeFileSync(dentro, JSON.stringify({ type: 'service_account', project_id: 'x', private_key: 'SECRETO-DE-PRUEBA' }));
  try {
    r = correr(prod, { GOOGLE_APPLICATION_CREDENTIALS: dentro });
    assert.strictEqual(r.status, 2);
    assert.match(r.stderr, /DENTRO del repositorio/);
    assert.ok(!(r.stdout + r.stderr).includes('SECRETO-DE-PRUEBA'), 'no imprime la llave');
    assert.ok(!(r.stdout + r.stderr).includes(dentro), 'no imprime la ruta de la llave');
  } finally {
    fs.rmSync(dentro, { force: true });
  }

  // Llave fuera del repo pero que no es de cuenta de servicio
  const fuera = path.join(carpetaTemporal(), 'llave.json');
  fs.writeFileSync(fuera, JSON.stringify({ hola: 'mundo' }));
  r = correr(prod, { GOOGLE_APPLICATION_CREDENTIALS: fuera });
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /no es una llave/);
});

test('restaurar y comparar se niegan sin emulador (nunca contra producción)', () => {
  const d = carpetaTemporal();
  fs.writeFileSync(path.join(d, 'manifiesto.json'), JSON.stringify({ version: 1, colecciones: {} }));
  for (const orden of ['restaurar', 'comparar']) {
    const r = correr([orden, `--desde=${d}`, '--produccion', '--confirmo=SI']);
    assert.strictEqual(r.status, 2, orden);
    assert.match(r.stderr, /solo funciona contra un emulador/);
  }
  const r = correr(['restaurar', `--desde=${d}`], { FIRESTORE_EMULATOR_HOST: 'ejemplo.com:8080' });
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /no apunta a esta computadora/);
});



test('nombresDeReglas: lee las colecciones de las reglas, con comodín recursivo y subcolecciones comodín', () => {
  const texto = `rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    // match /fantasma/{id} { }  (comentado)
    match /users/{uid} {
      allow read: if request.auth != null && {'a': 1}.a == 1;
      function f() { return true; }
      match /privado/datos { allow read: if true; }
      match /imagenes/{imgId} { allow read: if true; }
    }
    match /{path=**}/messages/{id} { allow read: if true; }
    match /store/{docId}/{subcoleccion}/{itemId} { allow read: if true; }
    match /appConfig/version { allow read: if true; }
    match /appConfig/{configId} { allow read: if true; }
  }
}`;
  const r = R.nombresDeReglas(texto);
  assert.deepStrictEqual([...r.nombres].sort(), ['appConfig', 'imagenes', 'messages', 'privado', 'users']);
  assert.deepStrictEqual([...r.comodines], ['store']);
  assert.deepStrictEqual(r.avisos, []);
  // Una colección con nombre comodín a más profundidad no se sabe leer: se avisa
  assert.ok(R.nombresDeReglas('match /a/{x}/b/{y}/{z}/{w} { }').avisos.length === 1);
});

test('nombresDeReglas con las reglas reales: trae lo que se espera (y ya no hay subcolecciones con nombre comodín: el popup `store` se retiró en la 0034)', () => {
  // Solo las reglas VIVAS: la candidata del paso B es histórico (conserva el popup `store` y no tiene los carteles)
  for (const f of ['firestore.rules']) {
    const r = R.nombresDeReglas(fs.readFileSync(path.join(R.REPO, f), 'utf8'));
    for (const n of ['users', 'privado', 'imagenes', 'messages', 'comentarios', 'documentos', 'auditoria', 'membresia_pagos', 'carteles']) assert.ok(r.nombres.has(n), `${f}: falta ${n}`);
    assert.ok(!r.nombres.has('databases') && !r.nombres.has('documents'), 'no confunde la cabecera con una colección');
    assert.deepStrictEqual([...r.comodines], [], f);
    assert.deepStrictEqual(r.avisos, [], f);
  }
});

test('ida y vuelta en el emulador: por omisión ≈ 1 lectura por documento; --exhaustivo y --fantasmas; partes que suman el todo; restaurar y comparar', { skip: !HOST }, async () => {
  const proyecto = `demo-respaldo-${process.pid}`;
  const entorno = { FIRESTORE_EMULATOR_HOST: HOST, GCLOUD_PROJECT: proyecto };
  const app = admin.initializeApp({ projectId: proyecto }, `respaldo-${process.pid}`);
  const db = app.firestore();
  // Documentos de todo tipo, subcolecciones a tres niveles, un padre «fantasma» con colección CONOCIDA (messages), una colección que las reglas
  // no nombran (avisos), una subcolección que las reglas no nombran (nivel3) y la subcolección comodín de `store` (con padre inexistente).
  await db.doc('users/ana').set({ nombre: 'Ana', creado: new F.Timestamp(1700000000, 5000), ubicacion: new F.GeoPoint(1, 2), otro: db.doc('users/beto'), vacio: {}, lista: [] });
  await db.doc('users/beto').set({ nombre: 'Beto', n: 3, d: 2.5, nan: NaN });
  await db.doc('users/ana/privado/datos').set({ dni: '11111111', bytes: Buffer.from('hola') });
  await db.doc('productos/p1').set({ titulo: 'Pan' });
  await db.doc('productos/p1/imagenes/foto0').set({ version: 1, data: 'x'.repeat(50000) });
  await db.doc('productos/p1/imagenes/foto0/nivel3/a').set({ ok: true }); // `nivel3` no está en las reglas
  await db.doc('chats/sinpadre/messages/m1').set({ texto: 'hola' }); // el padre `chats/sinpadre` NO existe
  await db.doc('fantasma/padre/hijos/h1').set({ titulo: 'Hijo' }); // `fantasma/padre` NO existe; subcolección con nombre comodín en las reglas sintéticas de abajo
  for (let i = 0; i < 650; i++) await db.doc(`avisos/a${String(i).padStart(4, '0')}`).set({ i }); // `avisos` no está en las reglas; más de una página (300)

  const destino = carpetaTemporal();
  // Reglas sintéticas con las colecciones del ejemplo y una subcolección con NOMBRE comodín (las reglas reales ya no tienen ninguna)
  const reglas = path.join(carpetaTemporal(), 'reglas-de-prueba.rules');
  fs.writeFileSync(reglas, `rules_version = '2';\nservice cloud.firestore {\n  match /databases/{database}/documents {\n    match /users/{uid} { match /privado/datos { allow read: if true; } }\n    match /productos/{id} { match /imagenes/{i} { allow read: if true; } }\n    match /chats/{id} { match /messages/{m} { allow read: if true; } }\n    match /fantasma/{docId}/{subcoleccion}/{itemId} { allow read: if true; }\n  }\n}\n`);
  const hacer = (...extra) => {
    const r = correr(['respaldar', `--destino=${destino}`, `--reglas=${reglas}`, ...extra], entorno);
    assert.strictEqual(r.status, 0, r.stderr + r.stdout);
    const carpeta = r.stdout.match(/Carpeta: (.+)/)[1].trim();
    const manifiesto = JSON.parse(fs.readFileSync(path.join(carpeta, 'manifiesto.json'), 'utf8'));
    const rutas = new Set();
    for (const c of Object.values(manifiesto.colecciones)) for (const l of fs.readFileSync(path.join(carpeta, c.archivo), 'utf8').split('\n').filter(Boolean)) rutas.add(JSON.parse(l).ruta);
    return { carpeta, manifiesto, rutas, lecturas: manifiesto.lecturasEstimadas.total, stdout: r.stdout };
  };

  // Por omisión: consultas de grupo según las reglas
  const base = hacer();
  assert.strictEqual(base.manifiesto.modo, 'conocidas');
  assert.strictEqual(base.manifiesto.colecciones.avisos.documentos, 650, 'las raíces que las reglas no nombran también se leen, y se pagina');
  for (const ruta of ['users/ana', 'users/ana/privado/datos', 'productos/p1/imagenes/foto0', 'chats/sinpadre/messages/m1', 'fantasma/padre/hijos/h1']) assert.ok(base.rutas.has(ruta), `por omisión debe traer ${ruta}`);
  assert.ok(!base.rutas.has('productos/p1/imagenes/foto0/nivel3/a'), 'una subcolección que las reglas no nombran NO se ve por omisión (por eso existe --exhaustivo)');
  const docs = base.manifiesto.documentos;
  assert.ok(base.lecturas <= docs * 1.15 + 5, `por omisión cuesta ≈ 1 lectura por documento (${base.lecturas} lecturas para ${docs} documentos)`);

  // --exhaustivo halla la subcolección que las reglas no nombran, pero no los padres inexistentes; --fantasmas halla todo
  const exh = hacer('--exhaustivo');
  assert.ok(exh.rutas.has('productos/p1/imagenes/foto0/nivel3/a'));
  assert.ok(!exh.rutas.has('chats/sinpadre/messages/m1'), 'sin --fantasmas no se visitan los padres inexistentes');
  assert.ok(exh.lecturas > base.lecturas * 1.5, 'exhaustivo cuesta bastante más');
  const todo = hacer('--fantasmas');
  for (const ruta of ['productos/p1/imagenes/foto0/nivel3/a', 'chats/sinpadre/messages/m1', 'fantasma/padre/hijos/h1']) assert.ok(todo.rutas.has(ruta), `--fantasmas debe traer ${ruta}`);

  // Repartir en partes: --colecciones y --sin-colecciones suman exactamente el respaldo por omisión, sin repetir
  const parte1 = hacer('--colecciones=users,privado,imagenes,fantasma');
  const parte2 = hacer('--colecciones=avisos,chats,messages');
  const parte3 = hacer('--sin-colecciones=users,privado,imagenes,fantasma,avisos,chats,messages');
  const union = [...parte1.rutas, ...parte2.rutas, ...parte3.rutas];
  assert.strictEqual(union.length, new Set(union).size, 'las partes no se repiten');
  assert.deepStrictEqual([...new Set(union)].sort(), [...base.rutas].sort(), 'las tres partes suman lo mismo que el respaldo completo');
  assert.ok(parte1.rutas.has('fantasma/padre/hijos/h1') && parte1.rutas.has('users/ana/privado/datos'));
  assert.ok(parte2.rutas.has('chats/sinpadre/messages/m1') && parte2.manifiesto.colecciones.avisos.documentos === 650);

  // Vaciar y restaurar el respaldo completo (--fantasmas) y comparar; y lo mismo con el de por omisión
  for (const [nombre, resp] of [['--fantasmas', todo], ['por omisión', base]]) {
    const re = correr(['restaurar', `--desde=${resp.carpeta}`, '--vaciar', `--proyecto=${proyecto}`], entorno);
    assert.strictEqual(re.status, 0, `${nombre}: ${re.stderr}${re.stdout}`);
    const co = correr(['comparar', `--desde=${resp.carpeta}`, `--proyecto=${proyecto}`], entorno);
    assert.strictEqual(co.status, 0, `${nombre}: ${co.stderr}${co.stdout}`);
    assert.match(co.stdout, /faltan 0 · sobran 0 · distintos 0/, nombre);
  }

  // Los datos restaurados son iguales campo por campo
  const ana = (await db.doc('users/ana').get()).data();
  assert.ok(ana.creado.isEqual(new F.Timestamp(1700000000, 5000)));
  assert.ok(ana.ubicacion.isEqual(new F.GeoPoint(1, 2)));
  assert.strictEqual(ana.otro.path, 'users/beto');
  assert.ok(Number.isNaN((await db.doc('users/beto').get()).data().nan));
  assert.strictEqual(Buffer.from((await db.doc('users/ana/privado/datos').get()).data().bytes).toString(), 'hola');

  // Un cambio en la base se detecta (comparar da 1)
  await db.doc('users/beto').update({ n: 4 });
  await db.doc('avisos/extra').set({ x: 1 });
  let r = correr(['comparar', `--desde=${base.carpeta}`, `--proyecto=${proyecto}`], entorno);
  assert.strictEqual(r.status, 1);
  assert.match(r.stdout, /sobran 1 · distintos 1/);

  // Un archivo dañado se detecta al restaurar, antes de escribir nada
  const archivo = path.join(base.carpeta, 'avisos.ndjson');
  fs.writeFileSync(archivo, fs.readFileSync(archivo, 'utf8').replace('"i":5}', '"i":999}'));
  r = correr(['restaurar', `--desde=${base.carpeta}`, `--proyecto=${proyecto}`], entorno);
  assert.strictEqual(r.status, 2);
  assert.match(r.stderr, /dañado/);

  await fetch(`http://${HOST}/emulator/v1/projects/${proyecto}/databases/(default)/documents`, { method: 'DELETE' });
  await app.delete();
  fs.rmSync(destino, { recursive: true, force: true });
});
