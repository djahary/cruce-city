#!/usr/bin/env node
/**
 * Prepara el «paso B» en una instancia de emuladores PROPIA (por omisión la de pruebas de Seguridad: Firestore 8959 / Auth 9959),
 * sin tocar el 8189/9199 de desarrollo (decisión 0030, punto 10):
 *   1. carga la CANDIDATA (sdd/specs/026-registro-con-google/firestore.rules.candidata = paso B) en cada proyecto pedido;
 *   2. siembra cada proyecto con la semilla de la forma nueva (`seed-emuladores.js --forma=nueva`), que sirve a los tres clientes.
 *
 *   node scripts/preparar-paso-b.js [--proyectos=demo-pasob,crucecity] [--escenario=activa] [--fs=127.0.0.1:8959] [--auth=127.0.0.1:9959]
 *
 * Por omisión prepara DOS proyectos de la misma instancia:
 *   - `demo-pasob`: el que usa el panel web (VITE_FIREBASE_PROJECT_ID=demo-pasob) y, con su local.properties, el Admin móvil.
 *   - `crucecity`: el id que traen las apps móviles en su google-services.json (el emulador usa el id del proyecto de la app).
 * Es repetible: vuelve a cargar las reglas y a sembrar (la semilla sobrescribe sus documentos). Si hay que empezar limpio:
 *   curl -X DELETE http://127.0.0.1:8959/emulator/v1/projects/<id>/databases/(default)/documents    y   la misma ruta de Auth (…/accounts).
 */
const { spawnSync } = require('node:child_process');
const path = require('node:path');

const args = Object.fromEntries(process.argv.slice(2).map((a) => { const m = a.match(/^--([a-z-]+)=(.*)$/); return m ? [m[1], m[2]] : [a, true]; }));
const FS = args.fs || '127.0.0.1:8959';
const AUTH = args.auth || '127.0.0.1:9959';
const proyectos = String(args.proyectos || 'demo-pasob,crucecity').split(',').map((x) => x.trim()).filter(Boolean);
const escenario = args.escenario || 'activa';
const CANDIDATA = path.join(__dirname, '..', '..', 'sdd', 'specs', '026-registro-con-google', 'firestore.rules.candidata');
const esLocal = (h) => /^(localhost|127\.0\.0\.1|\[::1\]|::1)(:\d+)?$/.test(h);

if (!esLocal(FS) || !esLocal(AUTH)) { console.error('✘ Los hosts deben ser locales.'); process.exit(2); }
if (/:(8189|9199)$/.test(FS) || /:(8189|9199)$/.test(AUTH)) { console.error('✘ Me niego a tocar el 8189/9199 (emulador de desarrollo): usa otra instancia.'); process.exit(2); }

for (const proyecto of proyectos) {
  const env = { ...process.env, FIRESTORE_EMULATOR_HOST: FS, FIREBASE_AUTH_EMULATOR_HOST: AUTH, GCLOUD_PROJECT: proyecto };
  for (const [script, extra] of [['cargar-reglas-emulador.js', [`--reglas=${CANDIDATA}`, `--proyecto=${proyecto}`, `--host=${FS}`]], ['seed-emuladores.js', ['--forma=nueva', `--escenario=${escenario}`]]]) {
    const r = spawnSync(process.execPath, [path.join(__dirname, script), ...extra], { env, stdio: ['ignore', 'pipe', 'inherit'], encoding: 'utf8' });
    if (r.status !== 0) { console.error(`✘ ${script} falló para ${proyecto}`); process.exit(r.status || 1); }
    console.log(`[${proyecto}] ${r.stdout.trim().split('\n').pop().slice(0, 100)}`);
  }
}
console.log(`✔ Paso B listo en ${proyectos.join(' y ')} (Firestore ${FS}, Auth ${AUTH}). El 8189/9199 no se tocó.`);
