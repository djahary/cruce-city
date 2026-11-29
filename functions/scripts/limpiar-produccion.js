#!/usr/bin/env node
/**
 * Paso 4 de la spec 020: dejar la base de PRODUCCIÓN en cero (Firestore y cuentas de Authentication) antes de abrir a los vecinos.
 * Lo ejecuta el dueño (🔒), guiado por `sdd/specs/020-salida-a-usuarios/guia-paso-4.md`. NO toca reglas ni índices.
 *
 *   --inventario                  (por omisión; SOLO LEE) cuenta documentos por colección y las cuentas de Authentication.
 *                                 Sin datos personales: solo conteos; de las cuentas, el dominio del correo, el proveedor y si tienen `admin`.
 *   --borrar --confirmo=SI        borra TODO lo de Firestore y TODAS las cuentas de Authentication. Exige --proyecto=<id> (igual al de la llave),
 *                                 muestra el inventario y pide escribir el id del proyecto. Lotes de 400 con pausas; tope diario de borrados.
 *   --respaldo-antes --destino=<carpeta fuera del repo>
 *                                 antes de borrar, corre respaldo-firestore.js (completo: --fantasmas) a esa carpeta. Si el respaldo falla, NO borra.
 *
 * Producción:   $env:GOOGLE_APPLICATION_CREDENTIALS = "<ruta de la llave, FUERA del repositorio>"   (la llave nunca se imprime)
 *               node scripts/limpiar-produccion.js --inventario
 *               node scripts/limpiar-produccion.js --respaldo-antes --destino=D:\respaldos --borrar --confirmo=SI --proyecto=<id>
 * Pruebas:      con FIRESTORE_EMULATOR_HOST y FIREBASE_AUTH_EMULATOR_HOST locales y GCLOUD_PROJECT (nunca contra producción).
 *
 * Opciones: --pausa=<ms entre lotes, 1500> · --tope-dia=<borrados por corrida, 18000> (Spark permite 20 000 borrados al día: si no alcanza, sigue
 * al día siguiente repitiendo el MISMO comando; lo ya borrado no se vuelve a tocar) · --proyecto=<id>.
 * Códigos de salida: 0 bien · 1 error inesperado · 2 se negó (no se cumplió una condición de seguridad; no se tocó nada) · 4 faltó cuota: continúa mañana.
 * La llave de la cuenta de servicio llega SOLO por GOOGLE_APPLICATION_CREDENTIALS, debe estar fuera del repositorio y no se imprime (ni su ruta).
 * El id del proyecto tampoco se imprime: lo escribe el dueño.
 */
const fs = require('node:fs');
const path = require('node:path');
const readline = require('node:readline');
const { spawnSync } = require('node:child_process');
const R = require('./respaldo-firestore.js');

const { Fallo, REPO } = R;
const LOTE = 400;

const dormir = (ms) => new Promise((r) => setTimeout(r, ms));

function parsear(argv) {
  const o = {};
  for (const a of argv) {
    const m = a.match(/^--([a-z-]+)(?:=(.*))?$/);
    if (!m) throw new Fallo(`argumento no entendido: ${a}`);
    o[m[1]] = m[2] === undefined ? true : m[2];
  }
  return o;
}

/** Abre Firestore y Auth. Emulador local, o producción con la llave de la cuenta de servicio. */
async function abrir(o, { exigeProyecto }) {
  const admin = require('firebase-admin');
  const hostFs = process.env.FIRESTORE_EMULATOR_HOST;
  const hostAuth = process.env.FIREBASE_AUTH_EMULATOR_HOST;
  let proyecto;
  let modo;
  if (hostFs || hostAuth) {
    if (!hostFs || !hostAuth) throw new Fallo('Para un emulador hacen falta FIRESTORE_EMULATOR_HOST y FIREBASE_AUTH_EMULATOR_HOST.');
    if (!R.esLocal(hostFs) || !R.esLocal(hostAuth)) throw new Fallo('Los emuladores no apuntan a esta computadora: me niego.');
    for (const h of [hostFs, hostAuth]) {
      try { await fetch(`http://${h}/`, { signal: AbortSignal.timeout(3000) }); } catch { throw new Fallo('No hay un emulador escuchando en esa dirección (¿está apagado?).'); }
    }
    proyecto = process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT;
    if (!proyecto) throw new Fallo('Con un emulador hace falta GCLOUD_PROJECT.');
    modo = 'emulador';
    admin.initializeApp({ projectId: proyecto });
  } else {
    const ruta = process.env.GOOGLE_APPLICATION_CREDENTIALS;
    if (!ruta) throw new Fallo('Falta la variable de entorno GOOGLE_APPLICATION_CREDENTIALS con la llave de la cuenta de servicio (guardada FUERA del repositorio).');
    if (!fs.existsSync(ruta)) throw new Fallo('GOOGLE_APPLICATION_CREDENTIALS no apunta a un archivo que exista.');
    if (R.estaDentro(ruta, REPO)) throw new Fallo('La llave de la cuenta de servicio está DENTRO del repositorio: sácala de ahí.');
    let llave;
    try { llave = JSON.parse(fs.readFileSync(ruta, 'utf8')); } catch { throw new Fallo('La llave no es un JSON válido.'); }
    if (llave.type !== 'service_account' || !llave.project_id || !llave.private_key) throw new Fallo('El archivo no es una llave de cuenta de servicio.');
    proyecto = llave.project_id;
    modo = 'produccion';
    if (exigeProyecto || o.proyecto) {
      if (!o.proyecto || o.proyecto === true) throw new Fallo('Hace falta --proyecto=<id del proyecto>.');
      if (o.proyecto !== proyecto) throw new Fallo('El --proyecto que escribiste NO es el de la llave de la cuenta de servicio. No toco nada.');
    }
    admin.initializeApp({ credential: admin.credential.cert(llave), projectId: proyecto });
  }
  if (modo === 'emulador' && (exigeProyecto || o.proyecto)) {
    if (!o.proyecto || o.proyecto === true) throw new Fallo('Hace falta --proyecto=<id del proyecto>.');
    if (o.proyecto !== proyecto) throw new Fallo('El --proyecto que escribiste NO es el del emulador (GCLOUD_PROJECT). No toco nada.');
  }
  return { admin, db: admin.firestore(), auth: admin.auth(), modo, proyecto };
}

// ---------------------------------------------------------------------------------------------------------------------------------
// Inventario (solo conteos)
// ---------------------------------------------------------------------------------------------------------------------------------

/** Recorre TODA la base (también padres inexistentes y subcolecciones que las reglas no nombran) y devuelve las rutas. */
async function rutasDeFirestore(ctx) {
  const rutas = [];
  const cuenta = R.nuevaCuenta();
  for await (const { ruta } of R.recorrer(ctx, { fantasmas: true, cuenta })) rutas.push(ruta);
  return { rutas, lecturas: R.lecturas(cuenta) };
}

function contarPorColeccion(rutas) {
  const m = new Map();
  for (const r of rutas) {
    const seg = r.split('/');
    const nombre = seg[seg.length - 2];
    const e = m.get(nombre) || { primer: 0, anidadas: 0 };
    if (seg.length === 2) e.primer += 1; else e.anidadas += 1;
    m.set(nombre, e);
  }
  return m;
}

async function listarCuentas(ctx) {
  const cuentas = [];
  let token;
  do {
    const p = await ctx.auth.listUsers(1000, token);
    cuentas.push(...p.users);
    token = p.pageToken;
  } while (token);
  return cuentas;
}

function resumenCuentas(cuentas) {
  const dominios = new Map();
  const proveedores = new Map();
  let admins = 0;
  let sinCorreo = 0;
  for (const u of cuentas) {
    const dom = u.email && u.email.includes('@') ? u.email.split('@')[1].toLowerCase() : null;
    if (dom) dominios.set(dom, (dominios.get(dom) || 0) + 1); else sinCorreo += 1;
    for (const p of u.providerData && u.providerData.length ? u.providerData.map((x) => x.providerId) : ['(sin proveedor)']) proveedores.set(p, (proveedores.get(p) || 0) + 1);
    if (u.customClaims && u.customClaims.admin === true) admins += 1;
  }
  return { total: cuentas.length, dominios, proveedores, admins, sinCorreo };
}

const lista = (m) => [...m.entries()].sort((a, b) => b[1] - a[1] || (a[0] < b[0] ? -1 : 1)).map(([k, v]) => `${k} ${v}`).join(' · ') || '(ninguno)';

async function inventario(ctx, { titulo = 'INVENTARIO' } = {}) {
  const { rutas, lecturas } = await rutasDeFirestore(ctx);
  const por = contarPorColeccion(rutas);
  const cuentas = resumenCuentas(await listarCuentas(ctx));
  console.log(`\n=== ${titulo} (${ctx.modo === 'emulador' ? 'EMULADOR' : 'PRODUCCIÓN'}; solo conteos, sin datos personales) ===`);
  console.log('\nFirestore — documentos por colección (a cualquier profundidad):');
  const nombres = [...por.keys()].sort();
  for (const n of nombres) {
    const e = por.get(n);
    console.log(`  ${n.padEnd(28)} ${String(e.primer + e.anidadas).padStart(6)}   (primer nivel ${e.primer} · dentro de otros documentos ${e.anidadas})`);
  }
  if (!nombres.length) console.log('  (no hay ninguna colección: la base está en cero)');
  console.log(`  ${'TOTAL'.padEnd(28)} ${String(rutas.length).padStart(6)}`);
  console.log('\nAuthentication — cuentas:');
  console.log(`  total ${cuentas.total} · con permiso de administrador ${cuentas.admins} · sin correo ${cuentas.sinCorreo}`);
  console.log(`  proveedores: ${lista(cuentas.proveedores)}`);
  console.log(`  dominios del correo: ${lista(cuentas.dominios)}`);
  console.log(`\n(Leer esto costó unas ${lecturas} lecturas de la cuota diaria.)`);
  return { documentos: rutas.length, cuentas: cuentas.total, rutas, colecciones: por, resumen: cuentas };
}

// ---------------------------------------------------------------------------------------------------------------------------------
// Borrar
// ---------------------------------------------------------------------------------------------------------------------------------

function preguntar(texto) {
  return new Promise((resolve) => {
    const rl = readline.createInterface({ input: process.stdin, output: process.stdout, terminal: false });
    let respondida = false;
    rl.question(texto, (a) => { respondida = true; rl.close(); resolve(a.trim()); });
    rl.on('close', () => { if (!respondida) resolve(''); });
  });
}

async function borrar(ctx, o) {
  const pausa = Number(o.pausa === undefined ? 1500 : o.pausa);
  const tope = Number(o['tope-dia'] === undefined ? 18000 : o['tope-dia']);
  if (!Number.isFinite(pausa) || pausa < 0 || !Number.isFinite(tope) || tope < 1) throw new Fallo('--pausa y --tope-dia deben ser números válidos.');

  if (o['respaldo-antes']) await hacerRespaldo(ctx, o);

  const antes = await inventario(ctx, { titulo: 'LO QUE SE VA A BORRAR' });
  if (antes.documentos === 0 && antes.cuentas === 0) {
    console.log('\nNo hay nada que borrar: la base ya está en cero.');
    return { borrados: 0, quedan: 0, completo: true };
  }
  console.log('\n⚠ Esto borra TODO lo de arriba (Firestore y TODAS las cuentas de Authentication). No toca reglas, índices ni la configuración del proyecto.');
  console.log('  No se puede deshacer (salvo con el respaldo, si lo pediste).');
  const escrito = await preguntar('\nPara continuar escribe el ID de tu proyecto y pulsa Enter (cualquier otra cosa cancela): ');
  if (escrito !== ctx.proyecto) throw new Fallo('Lo que escribiste no es el ID del proyecto. Cancelado: no se borró nada.');

  // 1. Firestore, en lotes de 400, con pausas y tope diario
  let borrados = 0;
  const rutas = antes.rutas.slice();
  // primero lo más hondo (las subcolecciones), por orden; da lo mismo para Firestore pero deja un estado intermedio más limpio
  rutas.sort((a, b) => b.split('/').length - a.split('/').length);
  let cortado = false;
  for (let i = 0; i < rutas.length; i += LOTE) {
    if (borrados >= tope) { cortado = true; break; }
    const trozo = rutas.slice(i, i + Math.min(LOTE, tope - borrados));
    const lote = ctx.db.batch();
    for (const r of trozo) lote.delete(ctx.db.doc(r));
    await lote.commit();
    borrados += trozo.length;
    console.log(`  borrados ${borrados} de ${rutas.length} documentos…`);
    if (borrados < rutas.length && borrados < tope && pausa) await dormir(pausa);
  }
  if (cortado || borrados < rutas.length) {
    console.log(`\n⏸ Llegué al tope de ${tope} borrados de esta corrida (la cuota gratuita de Google es de 20 000 al día).`);
    console.log(`  Quedan ${rutas.length - borrados} documentos y las cuentas de Authentication TODAVÍA NO se tocaron.`);
    console.log('  MAÑANA repite el MISMO comando: seguirá donde se quedó.');
    process.exitCode = 4;
    return { borrados, quedan: rutas.length - borrados, completo: false };
  }

  // 2. Authentication: todas las cuentas
  const cuentas = await listarCuentas(ctx);
  let cuentasBorradas = 0;
  for (let i = 0; i < cuentas.length; i += 1000) {
    const uids = cuentas.slice(i, i + 1000).map((u) => u.uid);
    const r = await ctx.auth.deleteUsers(uids);
    if (r.failureCount) throw new Error(`No se pudieron borrar ${r.failureCount} cuentas.`);
    cuentasBorradas += uids.length;
    console.log(`  borradas ${cuentasBorradas} de ${cuentas.length} cuentas…`);
  }
  console.log(`\n✔ Borrados ${borrados} documentos y ${cuentasBorradas} cuentas.`);

  // 3. Comprobación
  const despues = await inventario(ctx, { titulo: 'DESPUÉS DE BORRAR' });
  if (despues.documentos !== 0 || despues.cuentas !== 0) {
    console.log('\n✘ Quedó algo (ver arriba). Repite el mismo comando.');
    process.exitCode = 1;
    return { borrados, quedan: despues.documentos, completo: false };
  }
  console.log('\n✔ La base quedó en CERO (Firestore y Authentication).');
  return { borrados, quedan: 0, completo: true };
}

async function hacerRespaldo(ctx, o) {
  if (!o.destino || o.destino === true) throw new Fallo('--respaldo-antes necesita --destino=<carpeta fuera del repositorio>.');
  if (R.estaDentro(o.destino, REPO)) throw new Fallo('El destino del respaldo está DENTRO del repositorio: un respaldo tiene datos personales. Elige otra carpeta.');
  console.log('\n→ Respaldo completo antes de borrar…');
  const args = [path.join(__dirname, 'respaldo-firestore.js'), 'respaldar', `--destino=${o.destino}`, '--fantasmas'];
  if (ctx.modo === 'produccion') args.push('--produccion', '--confirmo=SI');
  else args.push(`--proyecto=${ctx.proyecto}`);
  const r = spawnSync(process.execPath, args, { stdio: ['ignore', 'inherit', 'inherit'], env: process.env });
  if (r.status !== 0) throw new Fallo('El respaldo falló: NO borro nada. Arregla el respaldo (o quita --respaldo-antes) y vuelve a intentar.');
  console.log('✔ Respaldo hecho. (No incluye las cuentas de Authentication.)');
}

// ---------------------------------------------------------------------------------------------------------------------------------

async function main() {
  const o = parsear(process.argv.slice(2));
  const quiereBorrar = !!o.borrar;
  if (o.inventario && quiereBorrar) throw new Fallo('--inventario y --borrar no van juntos.');
  if (quiereBorrar && o.confirmo !== 'SI') throw new Fallo('Para borrar hace falta --confirmo=SI (y --proyecto=<id>).');
  if (o['respaldo-antes'] && !quiereBorrar) {
    // Solo respaldo (sin borrar): útil para guardar lo que se quiera antes de decidir
    const ctx = await abrir(o, { exigeProyecto: false });
    await hacerRespaldo(ctx, o);
    return;
  }
  const ctx = await abrir(o, { exigeProyecto: quiereBorrar });
  if (quiereBorrar) await borrar(ctx, o);
  else await inventario(ctx);
}

if (require.main === module) {
  main().then(() => process.exit(process.exitCode || 0)).catch((e) => {
    console.error(e instanceof Fallo ? `✘ ${e.message}` : `✘ Error inesperado: ${e.message}`);
    process.exit(e instanceof Fallo ? 2 : 1);
  });
}

module.exports = { contarPorColeccion, resumenCuentas };
