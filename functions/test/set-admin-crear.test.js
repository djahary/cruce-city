// Pruebas de `set-admin.js --crear` (paso 4 de la 020): cuenta de administrador NUEVA con correo real y contraseña escrita en la terminal.
// Solo emulador de Auth (FIREBASE_AUTH_EMULATOR_HOST). Nunca producción.
const test = require('node:test');
const assert = require('node:assert');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const admin = require('firebase-admin');
const S = require('../scripts/set-admin.js');

const SCRIPT = path.join(__dirname, '..', 'scripts', 'set-admin.js');
const AUTH = process.env.FIREBASE_AUTH_EMULATOR_HOST;

function correr(args, input, env = {}) {
  const base = { ...process.env };
  for (const k of ['FIRESTORE_EMULATOR_HOST', 'FIREBASE_AUTH_EMULATOR_HOST', 'GOOGLE_APPLICATION_CREDENTIALS', 'GCLOUD_PROJECT', 'GOOGLE_CLOUD_PROJECT']) delete base[k];
  return spawnSync(process.execPath, [SCRIPT, ...args], { env: { ...base, ...env }, encoding: 'utf8', input, timeout: 60000 });
}
const salida = (r) => `${r.stdout}${r.stderr}`;

test('problemaConCorreo: rechaza correos inventados o de prueba y acepta uno real', () => {
  for (const c of ['12345678@cruceapp.pe', 'admin@test.local', 'a@example.com', 'a@ejemplo.com', 'a@x.localhost', 'sin-arroba', '']) assert.ok(S.problemaConCorreo(c), `debe rechazar «${c}»`);
  assert.strictEqual(S.problemaConCorreo('crucecity@gmail.com'), null);
});

test('validarClave: exige largo, mezcla y que no sea un DNI, el nombre, el correo ni «cruce»', () => {
  const ctx = { correo: 'crucecity@gmail.com', nombres: 'Juan Pérez' };
  for (const mala of ['12345678', '123456789012', 'corta1A!', 'solominusculaslargas', 'aaaaaaaaaaaaA1!', 'JuanPerez-2026-xyz', 'juan.PEREZ-solo-99', 'Crucecity-Fuerte-55!', 'Mi-admin-Bueno-77!', 'Clave-con-12345678-X']) {
    assert.ok(S.validarClave(mala, ctx).length > 0, `debe rechazar «${mala}»`);
  }
  for (const buena of ['Oso-Azul-Luna-Roja-93', 'tren Verde 5 montaña!', 'Pm9$kT2#vL8!qZ']) assert.deepStrictEqual(S.validarClave(buena, ctx), [], buena);
  assert.ok(S.validarClave('Péreź-Oso-Azul-93!', { ...ctx }).length > 0, 'ignora tildes al buscar el nombre');
});

test('--crear se niega sin tocar nada: DNI, correo inventado, sin proyecto, emulador remoto', () => {
  const env = { FIREBASE_AUTH_EMULATOR_HOST: AUTH || '127.0.0.1:1', GCLOUD_PROJECT: 'demo-crear-neg' };
  let r = correr(['12345678', '--crear'], '', env);
  assert.strictEqual(r.status, 1); assert.match(r.stderr, /CORREO real/);
  r = correr(['admin@cruceapp.pe', '--crear'], '', env);
  assert.strictEqual(r.status, 1); assert.match(r.stderr, /NO recibe correos/);
  r = correr(['crucecity@gmail.com', '--crear'], '', { FIREBASE_AUTH_EMULATOR_HOST: '127.0.0.1:1' });
  assert.strictEqual(r.status, 1); assert.match(r.stderr, /hay que decir el proyecto/);
  r = correr(['crucecity@gmail.com', '--crear', '--proyecto=demo-x'], '', { FIREBASE_AUTH_EMULATOR_HOST: 'ejemplo.com:9099' });
  assert.strictEqual(r.status, 1); assert.match(r.stderr, /no apunta a esta computadora/);
});

test('--crear en el emulador: cancelar, contraseña floja, no coinciden, existente y el camino feliz (con permiso admin y sin imprimir la contraseña)', { skip: !AUTH }, async () => {
  const proyecto = `demo-crear-${process.pid}`;
  const env = { FIREBASE_AUTH_EMULATOR_HOST: AUTH, GCLOUD_PROJECT: proyecto };
  const app = admin.initializeApp({ projectId: proyecto }, `crear-${process.pid}`);
  const auth = app.auth();
  await fetch(`http://${AUTH}/emulator/v1/projects/${proyecto}/accounts`, { method: 'DELETE' });
  const correo = 'duena.real@gmail.com';
  const buena = 'Oso-Azul-Luna-Roja-93';
  const cuantas = async () => (await auth.listUsers()).users.length;

  let r = correr([correo, '--crear'], 'NO\n', env);
  assert.strictEqual(r.status, 0, salida(r)); assert.match(r.stdout, /Cancelado/); assert.strictEqual(await cuantas(), 0);

  r = correr([correo, '--crear'], `SI\nAna Torres\n12345678\n12345678\n`, env);
  assert.strictEqual(r.status, 1, salida(r)); assert.match(r.stderr, /no sirve/); assert.strictEqual(await cuantas(), 0, 'una contraseña floja no crea la cuenta');
  assert.ok(!salida(r).includes('12345678\n12345678'), 'no repite lo escrito');

  r = correr([correo, '--crear'], `SI\nAna Torres\nAna-Torres-2026-Zz!\nAna-Torres-2026-Zz!\n`, env);
  assert.strictEqual(r.status, 1, salida(r)); assert.strictEqual(await cuantas(), 0, 'una contraseña con tu nombre no sirve');

  r = correr([correo, '--crear'], `SI\nAna Torres\n${buena}\n${buena}x\n`, env);
  assert.strictEqual(r.status, 1, salida(r)); assert.match(r.stderr, /No coinciden/); assert.strictEqual(await cuantas(), 0);

  r = correr([correo, '--crear'], `SI\nAna Torres\n${buena}\n${buena}\n`, env);
  assert.strictEqual(r.status, 0, salida(r));
  assert.match(r.stdout, /Cuenta creada y con permiso de administrador/);
  assert.match(r.stdout, /Restablecer contraseña/);
  assert.ok(!salida(r).includes(buena), 'la contraseña no se imprime nunca');
  const u = await auth.getUserByEmail(correo);
  assert.strictEqual(u.emailVerified, true);
  assert.deepStrictEqual(u.customClaims, { admin: true });
  assert.ok(u.passwordHash || u.providerData.some((p) => p.providerId === 'password'), 'tiene correo y contraseña');
  assert.strictEqual(await cuantas(), 1);

  // Entra de verdad con esa contraseña (emulador de Auth, mismo proyecto vía la clave de la API)
  const ingreso = await fetch(`http://${AUTH}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: correo, password: buena, returnSecureToken: true, tenantId: undefined }),
  });
  if (ingreso.ok) assert.ok((await ingreso.json()).idToken, 'entra con la contraseña que escribió');

  r = correr([correo, '--crear'], `SI\nAna Torres\nPm9$kT2#vL8!qZ\nPm9$kT2#vL8!qZ\n`, env);
  assert.strictEqual(r.status, 1, salida(r)); assert.match(r.stderr, /Ya existe una cuenta con ese correo/);

  await fetch(`http://${AUTH}/emulator/v1/projects/${proyecto}/accounts`, { method: 'DELETE' });
  await app.delete();
});

test('producción (sin emulador): --crear exige la LLAVE de la cuenta de servicio, de este proyecto, fuera del repo, y nunca la imprime', () => {
  const os = require('node:os');
  const fs = require('node:fs');
  const R = require('../scripts/respaldo-firestore.js');
  const sinEmu = {};
  // sin llave
  let r = correr(['crucecity@gmail.com', '--crear', '--proyecto=otro'], '', sinEmu);
  assert.strictEqual(r.status, 1, salida(r)); assert.match(r.stderr, /GOOGLE_APPLICATION_CREDENTIALS/);
  // llave dentro del repositorio
  const dentro = path.join(R.REPO, 'functions', 'test', `.llave-falsa-${process.pid}.json`);
  fs.writeFileSync(dentro, JSON.stringify({ type: 'service_account', project_id: 'proyecto-de-la-llave', private_key: 'SECRETO-DE-PRUEBA' }));
  try {
    r = correr(['crucecity@gmail.com', '--crear', '--proyecto=proyecto-de-la-llave'], '', { GOOGLE_APPLICATION_CREDENTIALS: dentro });
    assert.strictEqual(r.status, 1); assert.match(r.stderr, /DENTRO del repositorio/);
    assert.ok(!salida(r).includes('SECRETO-DE-PRUEBA') && !salida(r).includes(dentro), 'no imprime la llave ni su ruta');
  } finally { fs.rmSync(dentro, { force: true }); }
  // llave que no es de cuenta de servicio
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'set-admin-llave-'));
  const fuera = path.join(dir, 'llave.json');
  fs.writeFileSync(fuera, JSON.stringify({ hola: 'mundo' }));
  r = correr(['crucecity@gmail.com', '--crear', '--proyecto=x'], '', { GOOGLE_APPLICATION_CREDENTIALS: fuera });
  assert.strictEqual(r.status, 1); assert.match(r.stderr, /no es una llave/);
  // llave buena (falsa) de OTRO proyecto: se niega antes de pedir nada ni abrir conexiones, sin imprimir los ids
  fs.writeFileSync(fuera, JSON.stringify({ type: 'service_account', project_id: 'proyecto-de-la-llave', private_key: 'SECRETO-DE-PRUEBA', client_email: 'x@x.iam.gserviceaccount.com' }));
  r = correr(['crucecity@gmail.com', '--crear', '--proyecto=otro-proyecto'], 'SI\nAna\nOso-Azul-Luna-Roja-93\nOso-Azul-Luna-Roja-93\n', { GOOGLE_APPLICATION_CREDENTIALS: fuera });
  assert.strictEqual(r.status, 1, salida(r)); assert.match(r.stderr, /NO es el de la llave/);
  assert.ok(!salida(r).includes('proyecto-de-la-llave') && !salida(r).includes('otro-proyecto') && !salida(r).includes('SECRETO-DE-PRUEBA'), 'no imprime ni los ids ni la clave');
  assert.ok(!r.stdout.includes('Escribe SI'), 'se niega antes de preguntar nada');
  // Plan B (sin --crear): con llave de otro proyecto también se niega antes de preguntar
  r = correr(['crucecity@gmail.com', '--proyecto=otro-proyecto'], 'SI\n', { GOOGLE_APPLICATION_CREDENTIALS: fuera });
  assert.strictEqual(r.status, 1, salida(r)); assert.match(r.stderr, /NO es el de la llave/); assert.ok(!r.stdout.includes('Escribe SI'));
  fs.rmSync(dir, { recursive: true, force: true });
});
