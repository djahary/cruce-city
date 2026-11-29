#!/usr/bin/env node
/**
 * Asigna (o quita) el custom claim `admin: true` a un usuario de Firebase Auth.
 *
 * Uso (desde functions/):
 *   node scripts/set-admin.js correo@ejemplo.com            -> hace admin
 *   node scripts/set-admin.js 12345678                      -> un DNI de 8 dígitos equivale a 12345678@cruceapp.pe
 *   node scripts/set-admin.js correo@ejemplo.com --revoke   -> quita el permiso
 *   node scripts/set-admin.js correo-real@gmail.com --crear --proyecto=<id>
 *                                                            -> CREA la cuenta (contraseña nueva escrita en tu terminal, sin eco) y le da el permiso.
 *                                                               Paso 4 de la 020 (sdd/specs/020-salida-a-usuarios/guia-paso-4.md): usa la LLAVE de la
 *                                                               cuenta de servicio (GOOGLE_APPLICATION_CREDENTIALS) con el Admin SDK, no tus credenciales de usuario.
 *   (sin --crear) también acepta --proyecto=<id>; si GOOGLE_APPLICATION_CREDENTIALS apunta a una llave, el proyecto debe ser el de la llave.
 *
 * Contra PRODUCCIÓN pide confirmación escrita. Credenciales: Application Default
 * Credentials (`gcloud auth application-default login`) o la variable
 * GOOGLE_APPLICATION_CREDENTIALS apuntando a una clave de servicio FUERA del repo.
 * Contra el emulador (FIREBASE_AUTH_EMULATOR_HOST definido) no pide nada.
 *
 * Por qué REST y no firebase-admin: con credenciales de USUARIO (gcloud ADC), firebase-admin no envía el
 * encabezado `x-goog-user-project` y Identity Toolkit responde 403 ("requires a quota project").
 * Aquí se llama a la API REST y se envía ese encabezado cuando hace falta.
 *
 * Este archivo no contiene contraseñas ni claves. El usuario se crea antes en
 * Firebase Console → Authentication → Agregar usuario.
 */
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const readline = require('node:readline');

const IDT = 'https://identitytoolkit.googleapis.com';

/** Un DNI de 8 dígitos se convierte en su correo sintético (igual que la app de vecinos). */
function normalizarCorreo(entrada) {
  const v = String(entrada || '').trim();
  return /^\d{8}$/.test(v) ? `${v}@cruceapp.pe` : v;
}

/** Ruta del archivo de credenciales que usará ADC (o null si no hay). */
function rutaCredenciales(env = process.env) {
  if (env.GOOGLE_APPLICATION_CREDENTIALS) return env.GOOGLE_APPLICATION_CREDENTIALS;
  const base = process.platform === 'win32'
    ? path.join(env.APPDATA || '', 'gcloud')
    : path.join(env.CLOUDSDK_CONFIG || path.join(os.homedir(), '.config', 'gcloud'));
  const f = path.join(base, 'application_default_credentials.json');
  return fs.existsSync(f) ? f : null;
}

/** ¿Las credenciales son de usuario (gcloud ADC)? Solo esas necesitan `x-goog-user-project`. */
function esCredencialDeUsuario(env = process.env) {
  try {
    const f = rutaCredenciales(env);
    return f ? JSON.parse(fs.readFileSync(f, 'utf8')).type === 'authorized_user' : false;
  } catch {
    return false;
  }
}

/** Token de acceso por ADC (solo producción). */
async function tokenADC() {
  const { applicationDefault } = require('firebase-admin/app');
  const t = await applicationDefault().getAccessToken();
  return t.access_token;
}

class AdminError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
  }
}

async function llamar(url, cuerpo, headers) {
  const r = await fetch(url, { method: 'POST', headers: { 'content-type': 'application/json', ...headers }, body: JSON.stringify(cuerpo) });
  const texto = await r.text();
  let json = {};
  try { json = texto ? JSON.parse(texto) : {}; } catch { /* respuesta no JSON */ }
  if (!r.ok) {
    const msg = (json.error && json.error.message) || texto || `HTTP ${r.status}`;
    if (r.status === 403 && /quota project/i.test(msg + texto)) {
      throw new AdminError('auth/quota-project', 'Identity Toolkit exige un proyecto de cuota (x-goog-user-project) y las credenciales no lo tienen.');
    }
    throw new AdminError(`http/${r.status}`, msg);
  }
  return json;
}

/**
 * Asigna/quita el claim. Opciones:
 *   projectId, email (o DNI), revoke,
 *   baseUrl      (por defecto Identity Toolkit real; el emulador usa su propia URL),
 *   getToken     (async () => string; por defecto ADC),
 *   quotaProject (proyecto de cuota; se envía como x-goog-user-project).
 * Devuelve { uid, email, admin }.
 */
async function setAdminClaim({ projectId, email, revoke = false, baseUrl = IDT, getToken = tokenADC, quotaProject = null }) {
  const correo = normalizarCorreo(email);
  const headers = { authorization: `Bearer ${await getToken()}` };
  if (quotaProject) headers['x-goog-user-project'] = quotaProject;
  const raiz = `${baseUrl}/v1/projects/${projectId}`;

  const found = await llamar(`${raiz}/accounts:lookup`, { email: [correo] }, headers);
  const user = found.users && found.users[0];
  if (!user) throw new AdminError('auth/user-not-found', `No existe un usuario con el correo "${correo}".`);

  let claims = {};
  try { claims = user.customAttributes ? JSON.parse(user.customAttributes) : {}; } catch { claims = {}; }
  if (revoke) delete claims.admin;
  else claims.admin = true;

  await llamar(`${raiz}/accounts:update`, { localId: user.localId, customAttributes: JSON.stringify(claims) }, headers);
  return { uid: user.localId, email: correo, admin: !revoke };
}

// ---------------------------------------------------------------------------------------------------------------------------------
// --crear: cuenta de administrador NUEVA con un correo REAL del dueño (paso 4 de la 020)
// ---------------------------------------------------------------------------------------------------------------------------------

/** Dominios que NO reciben correo (inventados o de prueba): con ellos no se puede recuperar una contraseña. */
const DOMINIOS_SIN_CORREO = ['cruceapp.pe', 'test.local', 'example.com', 'example.org', 'ejemplo.com', 'localhost', 'invalid', 'local'];

/** Devuelve un texto con el problema, o null si el correo sirve para una cuenta de administrador real. */
function problemaConCorreo(correo) {
  const c = String(correo || '').trim().toLowerCase();
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(c)) return 'No parece un correo (falta algo como nombre@dominio.com).';
  const dominio = c.split('@')[1];
  if (DOMINIOS_SIN_CORREO.includes(dominio) || DOMINIOS_SIN_CORREO.some((d) => dominio.endsWith('.' + d))) {
    return 'Ese dominio es inventado o de prueba y NO recibe correos: no podrías recuperar la contraseña. Usa un correo real tuyo.';
  }
  return null;
}

const sinTildes = (t) => String(t).normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

/** Lista de problemas de una contraseña de administrador (vacía = sirve). No guarda ni imprime la contraseña. */
function validarClave(clave, { correo = '', nombres = '' } = {}) {
  const p = [];
  const c = String(clave || '');
  const norm = sinTildes(c);
  if (c.length < 12) p.push('Debe tener al menos 12 caracteres.');
  const clases = [/[a-z]/, /[A-Z]/, /[0-9]/, /[^A-Za-z0-9]/].filter((re) => re.test(c)).length;
  if (clases < 3) p.push('Mezcla al menos 3 tipos: minúsculas, mayúsculas, números y símbolos.');
  if (/^[0-9]+$/.test(c)) p.push('No puede ser solo números (ni un DNI).');
  if (/[0-9]{8}/.test(c)) p.push('No puede contener 8 números seguidos (parecería un DNI).');
  if (/(.)\1{3,}/.test(c)) p.push('No repitas el mismo carácter varias veces seguidas.');
  const prohibidas = ['crucecity', 'cruce', 'milagro', 'pacasmayo', 'password', 'contrasena', 'qwerty', 'abcdef', '123456', 'admin'];
  const local = sinTildes(String(correo).split('@')[0] || '');
  if (local.length >= 4) prohibidas.push(local);
  for (const palabra of sinTildes(nombres).split(/[^a-z]+/).filter((x) => x.length >= 3)) prohibidas.push(palabra);
  for (const x of new Set(prohibidas)) if (norm.includes(x)) { p.push('No puede contener tu nombre, tu correo ni palabras como «cruce» o «admin».'); break; }
  return p;
}

/** Entrada por líneas desde la terminal (o de un archivo redirigido). Con terminal real, `oculto` no muestra lo que se escribe. */
function crearEntrada() {
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout, terminal: !!process.stdin.isTTY });
  const cola = [];
  const esperas = [];
  rl.on('line', (l) => (esperas.length ? esperas.shift()(l) : cola.push(l)));
  rl.on('close', () => { while (esperas.length) esperas.shift()(''); });
  const original = rl._writeToOutput ? rl._writeToOutput.bind(rl) : null;
  return {
    leer(pregunta, { oculto = false } = {}) {
      process.stdout.write(pregunta);
      const mudo = oculto && process.stdin.isTTY && original;
      if (mudo) rl._writeToOutput = () => {};
      return new Promise((resolve) => {
        const fin = (l) => { if (mudo) { rl._writeToOutput = original; process.stdout.write('\n'); } resolve(String(l).replace(/\r$/, '')); };
        if (cola.length) fin(cola.shift()); else esperas.push(fin);
      });
    },
    cerrar() { rl.close(); },
  };
}

function ask(question) {
  const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
  return new Promise((resolve) => rl.question(question, (a) => { rl.close(); resolve(a.trim()); }));
}

async function main() {
  const args = process.argv.slice(2);
  const entrada = args.find((a) => !a.startsWith('--'));
  const revoke = args.includes('--revoke');
  const crear = args.includes('--crear');
  const proyectoArg = (args.find((a) => a.startsWith('--proyecto=')) || '').slice('--proyecto='.length) || null;
  if (crear) return crearAdmin({ entrada, proyectoArg });
  if (!entrada) {
    console.error('Falta el correo o DNI.\nUso: node scripts/set-admin.js correo@ejemplo.com [--revoke]');
    process.exit(1);
  }
  const correo = normalizarCorreo(entrada);

  const projectId = proyectoArg || process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT || 'crucecity';
  const emuHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;
  const opts = { projectId, email: correo, revoke };

  if (emuHost) {
    opts.baseUrl = `http://${emuHost}/identitytoolkit.googleapis.com`;
    opts.getToken = async () => 'owner';
  } else {
    if (process.env.GOOGLE_APPLICATION_CREDENTIALS) {
      try {
        if (leerLlave().project_id !== projectId) throw new Error('El --proyecto que escribiste NO es el de la llave de la cuenta de servicio. No toco nada.');
      } catch (e) { console.error(`\n✘ ${e.message}`); process.exit(1); }
    }
    console.log(`\n⚠️  Vas a ${revoke ? 'QUITAR' : 'DAR'} permiso de administrador a "${correo}"`);
    console.log(`   en el proyecto REAL "${projectId}" (producción).`);
    const answer = await ask('   Escribe SI para continuar: ');
    if (answer !== 'SI') {
      console.log('Cancelado. No se cambió nada.');
      process.exit(0);
    }
    if (esCredencialDeUsuario()) opts.quotaProject = process.env.GOOGLE_CLOUD_QUOTA_PROJECT || projectId;
  }

  try {
    const r = await setAdminClaim(opts);
    console.log(`\n✔ ${r.admin ? 'Ahora es administrador' : 'Ya no es administrador'}: ${r.email} (uid ${r.uid}).`);
    console.log('  El cambio se aplica en su próximo inicio de sesión (que cierre sesión y vuelva a entrar).');
  } catch (e) {
    if (e.code === 'auth/user-not-found') {
      console.error(`\n✘ ${e.message}`);
      console.error('  Créalo primero en Firebase Console → Authentication → Agregar usuario.');
    } else if (e.code === 'auth/quota-project') {
      console.error(`\n✘ ${e.message}`);
      console.error(`  Ejecuta: gcloud auth application-default set-quota-project ${projectId}`);
    } else {
      console.error('\n✘ Error:', e.message || e);
      if (/credential|Could not load the default credentials/i.test(String(e.message))) {
        console.error('  Falta autenticación: ejecuta `gcloud auth application-default login` o define GOOGLE_APPLICATION_CREDENTIALS.');
      }
    }
    process.exit(1);
  }
}

/**
 * Abre el Admin SDK para el paso 4 (decisión del prompt 39): con la LLAVE de la cuenta de servicio (GOOGLE_APPLICATION_CREDENTIALS, que sigue vigente
 * hasta que el administrador nuevo entre a los paneles) o contra un emulador local. Es el mismo camino que usan el respaldo, la limpieza y la semilla.
 * Lanza un Error con un texto para el dueño si algo no es seguro (llave ausente, dentro del repositorio, inválida o de otro proyecto). Nunca imprime la
 * llave, su ruta ni el id del proyecto.
 */
function abrirAdminSdk(projectId) {
  const admin = require('firebase-admin');
  const host = process.env.FIREBASE_AUTH_EMULATOR_HOST;
  if (host) {
    if (!/^(localhost|127\.0\.0\.1|\[::1\]|::1)(:\d+)?$/.test(host)) throw new Error('El emulador de Auth no apunta a esta computadora: me niego.');
    return { app: admin.initializeApp({ projectId }, `set-admin-${process.pid}`), modo: 'emulador' };
  }
  const llave = leerLlave();
  if (llave.project_id !== projectId) throw new Error('El --proyecto que escribiste NO es el de la llave de la cuenta de servicio. No toco nada.');
  return { app: admin.initializeApp({ credential: admin.credential.cert(llave), projectId }, `set-admin-${process.pid}`), modo: 'produccion' };
}

/** Lee y valida la llave de la cuenta de servicio (la que dice GOOGLE_APPLICATION_CREDENTIALS). Lanza Error con un texto para el dueño. */
function leerLlave() {
  const ruta = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  if (!ruta) throw new Error('Falta la variable de entorno GOOGLE_APPLICATION_CREDENTIALS con la llave de la cuenta de servicio (la del paso 1 de la guía, fuera del repositorio).');
  if (!fs.existsSync(ruta)) throw new Error('GOOGLE_APPLICATION_CREDENTIALS no apunta a un archivo que exista.');
  if (require('./respaldo-firestore.js').estaDentro(ruta, path.resolve(__dirname, '..', '..'))) throw new Error('La llave de la cuenta de servicio está DENTRO del repositorio: sácala de ahí.');
  let llave;
  try { llave = JSON.parse(fs.readFileSync(ruta, 'utf8')); } catch { throw new Error('La llave no es un JSON válido.'); }
  if (llave.type !== 'service_account' || !llave.project_id || !llave.private_key) throw new Error('El archivo no es una llave de cuenta de servicio.');
  return llave;
}

/** Flujo completo de --crear (interactivo). Termina el proceso con código 0 (hecho o cancelado) o 1 (error). */
async function crearAdmin({ entrada, proyectoArg }) {
  const salir = (m, codigo = 1) => { console.error(`\n✘ ${m}`); process.exit(codigo); };
  if (!entrada) salir('Falta el correo.\nUso: node scripts/set-admin.js tu-correo-real@gmail.com --crear --proyecto=<id>');
  if (/^\d{8}$/.test(entrada)) salir('Con --crear hace falta un CORREO real, no un DNI.');
  const correo = String(entrada).trim().toLowerCase();
  const mal = problemaConCorreo(correo);
  if (mal) salir(mal);

  const projectId = proyectoArg || process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT;
  if (!projectId) salir('Con --crear hay que decir el proyecto: --proyecto=<id> (no uso uno por omisión).');
  let sdk;
  try { sdk = abrirAdminSdk(projectId); } catch (e) { salir(e.message); }
  const enEmulador = sdk.modo === 'emulador';

  const ent = crearEntrada();
  try {
    console.log(`\n⚠️  Vas a CREAR la cuenta de administrador "${correo}"${enEmulador ? ' en un EMULADOR (prueba).' : ' en el proyecto REAL (producción).'}`);
    if ((await ent.leer('   Escribe SI para continuar: ')).trim() !== 'SI') { console.log('Cancelado. No se cambió nada.'); return process.exit(0); }
    const nombres = await ent.leer('   Escribe tu nombre y apellido (solo para comprobar que la contraseña no los contenga; no se guarda): ');
    const clave = await ent.leer('   Contraseña nueva (no se verá al escribir): ', { oculto: true });
    const problemas = validarClave(clave, { correo, nombres });
    if (problemas.length) salir(`Esa contraseña no sirve:\n  - ${problemas.join('\n  - ')}\n  Vuelve a ejecutar el comando y elige otra.`);
    const repetida = await ent.leer('   Escríbela otra vez: ', { oculto: true });
    if (repetida !== clave) salir('No coinciden. No se creó nada. Vuelve a ejecutar el comando.');

    const auth = sdk.app.auth();
    let usuario;
    try {
      usuario = await auth.createUser({ email: correo, password: clave, emailVerified: true });
    } catch (e) {
      if (e && e.code === 'auth/email-already-exists') {
        salir(`Ya existe una cuenta con ese correo. Si es la tuya, dale solo el permiso: node scripts/set-admin.js ${correo} --proyecto=<id>`);
      }
      throw e;
    }
    await auth.setCustomUserClaims(usuario.uid, { admin: true });
    console.log(`\n✔ Cuenta creada y con permiso de administrador: ${correo} (uid ${usuario.uid}).`);
    console.log('  Entra a los paneles con ese correo y la contraseña que acabas de escribir (la primera vez, cierra sesión si ya tenías otra).');
    console.log('  Para CAMBIAR la contraseña más adelante: consola de Firebase → Authentication → Usuarios → ⋮ junto a tu cuenta → «Restablecer contraseña»:');
    console.log('  te llega un correo a ese correo REAL (por eso no se usan correos inventados).');
  } catch (e) {
    salir(`Error: ${e.message || e}${/credential|permission|PERMISSION/i.test(String(e.message)) ? '\n  Revisa que la llave de la cuenta de servicio siga vigente (paso 1 de la guía) y sea de tu proyecto.' : ''}`);
  } finally {
    ent.cerrar();
  }
  return undefined;
}

module.exports = { setAdminClaim, normalizarCorreo, esCredencialDeUsuario, rutaCredenciales, IDT, problemaConCorreo, validarClave };
if (require.main === module) main();
