// Prueba de punta a punta del claim `admin` (spec 009, S1+S2) con los emuladores de Auth y Firestore:
// crear usuario -> set-admin -> iniciar sesión -> token -> regla de Firestore.
// Además prueba el arreglo de set-admin.js con credenciales de usuario (encabezado x-goog-user-project).
// Se ejecuta con `npm run test:rules` (los emuladores los levanta firebase emulators:exec).
const { test, before } = require('node:test');
const assert = require('node:assert');
const http = require('node:http');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const admin = require('firebase-admin');
const { setAdminClaim, normalizarCorreo, esCredencialDeUsuario } = require('../scripts/set-admin.js');

const PROJECT = process.env.GCLOUD_PROJECT || 'demo-crucecity';
const AUTH = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const FS = process.env.FIRESTORE_EMULATOR_HOST;
const PASS = 'Prueba-Local-123'; // solo existe en el emulador
const EMU = () => ({ projectId: PROJECT, baseUrl: `http://${AUTH}/identitytoolkit.googleapis.com`, getToken: async () => 'owner' });

before(() => {
  assert.ok(AUTH && FS, 'Ejecuta con: npm run test:rules (necesita los emuladores de Auth y Firestore)');
  if (!admin.apps.length) admin.initializeApp({ projectId: PROJECT });
});

async function signIn(email) {
  const r = await fetch(`http://${AUTH}/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=fake`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, password: PASS, returnSecureToken: true }),
  });
  const j = await r.json();
  assert.ok(j.idToken, 'no se pudo iniciar sesión: ' + JSON.stringify(j));
  return j.idToken;
}

function claimsOf(idToken) {
  return JSON.parse(Buffer.from(idToken.split('.')[1], 'base64url').toString('utf8'));
}

async function createNoticia(idToken, id) {
  const r = await fetch(`http://${FS}/v1/projects/${PROJECT}/databases/(default)/documents/noticias?documentId=${id}`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${idToken}` },
    body: JSON.stringify({ fields: { titulo: { stringValue: 'Prueba' } } }),
  });
  return r.status;
}

test('usuario SIN claim: inicia sesión pero no puede escribir noticias', async () => {
  await admin.auth().createUser({ email: 'vecino@test.local', password: PASS });
  const token = await signIn('vecino@test.local');
  assert.notStrictEqual(claimsOf(token).admin, true);
  assert.strictEqual(await createNoticia(token, 'v1'), 403);
});

test('set-admin da el claim y la regla deja escribir', async () => {
  const u = await admin.auth().createUser({ email: 'admin@test.local', password: PASS });
  const r = await setAdminClaim({ ...EMU(), email: 'admin@test.local' });
  assert.deepStrictEqual(r, { uid: u.uid, email: 'admin@test.local', admin: true });
  const token = await signIn('admin@test.local'); // el claim llega en el siguiente inicio de sesión
  assert.strictEqual(claimsOf(token).admin, true);
  assert.strictEqual(await createNoticia(token, 'a1'), 200);
});

test('set-admin conserva otros claims al asignar y al quitar', async () => {
  const u = await admin.auth().createUser({ email: 'otros@test.local', password: PASS });
  await admin.auth().setCustomUserClaims(u.uid, { rol: 'tesorero' });
  await setAdminClaim({ ...EMU(), email: 'otros@test.local' });
  assert.deepStrictEqual((await admin.auth().getUser(u.uid)).customClaims, { rol: 'tesorero', admin: true });
  await setAdminClaim({ ...EMU(), email: 'otros@test.local', revoke: true });
  assert.deepStrictEqual((await admin.auth().getUser(u.uid)).customClaims, { rol: 'tesorero' });
});

test('--revoke quita el claim y la regla vuelve a denegar', async () => {
  await setAdminClaim({ ...EMU(), email: 'admin@test.local', revoke: true });
  const token = await signIn('admin@test.local');
  assert.notStrictEqual(claimsOf(token).admin, true);
  assert.strictEqual(await createNoticia(token, 'a2'), 403);
});

test('un DNI de 8 dígitos equivale a DNI@cruceapp.pe', async () => {
  assert.strictEqual(normalizarCorreo('12345678'), '12345678@cruceapp.pe');
  assert.strictEqual(normalizarCorreo(' 12345678 '), '12345678@cruceapp.pe');
  assert.strictEqual(normalizarCorreo('persona@ejemplo.com'), 'persona@ejemplo.com');
  assert.strictEqual(normalizarCorreo('1234567'), '1234567'); // no es DNI: se deja igual
  const u = await admin.auth().createUser({ email: '87654321@cruceapp.pe', password: PASS });
  const r = await setAdminClaim({ ...EMU(), email: '87654321' });
  assert.strictEqual(r.uid, u.uid);
});

test('set-admin con un correo inexistente falla con auth/user-not-found', async () => {
  await assert.rejects(() => setAdminClaim({ ...EMU(), email: 'nadie@test.local' }), (e) => e.code === 'auth/user-not-found');
});

// ---------------------------------------------------------------------------
// Arreglo del bug: con credenciales de usuario Identity Toolkit exige x-goog-user-project.
// Servidor simulado que responde 403 "requires a quota project" si falta el encabezado.
// ---------------------------------------------------------------------------
function servidorSimulado() {
  const llamadas = [];
  const usuario = { localId: 'uid-sim', email: 'sim@test.local', customAttributes: '{"rol":"x"}' };
  const server = http.createServer((req, res) => {
    let body = '';
    req.on('data', (c) => (body += c));
    req.on('end', () => {
      llamadas.push({ url: req.url, headers: req.headers, body: body ? JSON.parse(body) : {} });
      if (!req.headers['x-goog-user-project']) {
        res.writeHead(403, { 'content-type': 'application/json' });
        return res.end(JSON.stringify({ error: { code: 403, message: 'Your application is authenticating by using local Application Default Credentials. The identitytoolkit.googleapis.com API requires a quota project, which is not set by default.' } }));
      }
      res.writeHead(200, { 'content-type': 'application/json' });
      if (req.url.endsWith('accounts:lookup')) return res.end(JSON.stringify({ users: [usuario] }));
      if (req.url.endsWith('accounts:update')) { usuario.customAttributes = JSON.parse(body).customAttributes; return res.end('{}'); }
      res.end('{}');
    });
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve({ server, llamadas, usuario, base: `http://127.0.0.1:${server.address().port}` })));
}

test('credenciales de usuario SIN quotaProject: error claro auth/quota-project (reproduce el bug)', async () => {
  const s = await servidorSimulado();
  try {
    await assert.rejects(
      () => setAdminClaim({ projectId: 'crucecity', email: 'sim@test.local', baseUrl: s.base, getToken: async () => 'tok' }),
      (e) => e.code === 'auth/quota-project',
    );
  } finally { s.server.close(); }
});

test('credenciales de usuario CON quotaProject: envía x-goog-user-project y asigna el claim', async () => {
  const s = await servidorSimulado();
  try {
    const r = await setAdminClaim({ projectId: 'crucecity', email: 'sim@test.local', baseUrl: s.base, getToken: async () => 'tok', quotaProject: 'crucecity' });
    assert.deepStrictEqual(r, { uid: 'uid-sim', email: 'sim@test.local', admin: true });
    assert.ok(s.llamadas.every((l) => l.headers['x-goog-user-project'] === 'crucecity' && l.headers.authorization === 'Bearer tok'));
    assert.deepStrictEqual(JSON.parse(s.usuario.customAttributes), { rol: 'x', admin: true });
    assert.ok(s.llamadas[0].url.startsWith('/v1/projects/crucecity/accounts:lookup'));
  } finally { s.server.close(); }
});

test('esCredencialDeUsuario distingue gcloud ADC (authorized_user) de una clave de servicio', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'cred-'));
  const user = path.join(dir, 'user.json');
  const sa = path.join(dir, 'sa.json');
  fs.writeFileSync(user, JSON.stringify({ type: 'authorized_user', client_id: 'x' }));
  fs.writeFileSync(sa, JSON.stringify({ type: 'service_account', project_id: 'x' }));
  assert.strictEqual(esCredencialDeUsuario({ GOOGLE_APPLICATION_CREDENTIALS: user }), true);
  assert.strictEqual(esCredencialDeUsuario({ GOOGLE_APPLICATION_CREDENTIALS: sa }), false);
  assert.strictEqual(esCredencialDeUsuario({ GOOGLE_APPLICATION_CREDENTIALS: path.join(dir, 'no-existe.json') }), false);
  fs.rmSync(dir, { recursive: true, force: true });
});
