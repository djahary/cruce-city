#!/usr/bin/env node
/**
 * Corre las pruebas (reglas, set-admin, login por DNI) contra la instancia de PRUEBAS ya viva.
 *
 * Por qué existe: en Windows cada `firebase emulators:exec` deja un java.exe del Firestore huérfano. En su lugar se levanta
 * UNA vez la instancia de pruebas (`npm run emuladores:pruebas`, puertos propios 8959/9959, proyecto demo-crucecity, que no choca
 * con la de desarrollo en 8189/9199) y se reutiliza aquí. Antes de cada corrida limpia las cuentas y los datos de demo-crucecity
 * (las pruebas de admin-claim crean siempre los mismos correos) y no toca el proyecto `crucecity` de los otros emuladores.
 *
 * Uso: npm run test:rules:vivas   (con la instancia de pruebas arriba)
 */
const { spawnSync } = require('node:child_process');
const path = require('node:path');

const FS = '127.0.0.1:8959';
const AUTH = '127.0.0.1:9959';
const PROJECT = 'demo-crucecity';

(async () => {
  try {
    await fetch(`http://${AUTH}/emulator/v1/projects/${PROJECT}/accounts`, { method: 'DELETE' });
    await fetch(`http://${FS}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: 'DELETE' });
  } catch (e) {
    console.error('✘ No hay instancia de pruebas en 8959/9959. Levántala una vez con: npm run emuladores:pruebas');
    process.exit(2);
  }
  // Sin argumentos se corre CADA archivo por separado y en este orden: node --test los ordena por nombre y admin-claim (que usa las reglas ya cargadas en
  // el emulador, no las carga él) fallaba en una instancia recién levantada. firestore.rules.test.js y baja.test.js cargan las reglas antes.
  const archivos = process.argv.length > 2 ? [process.argv.slice(2)] : ['test/firestore.rules.test.js', 'test/baja.test.js', 'test/respaldo.test.js', 'test/limpiar-produccion.test.js', 'test/set-admin-crear.test.js', 'test/admin-claim.test.js', 'test/login-dni.test.js'].map((a) => [a]);
  let estado = 0;
  for (const lote of archivos) {
    const r = spawnSync(process.execPath, ['--test', '--test-concurrency=1', ...lote], {
      cwd: path.join(__dirname, '..'),
      stdio: 'inherit',
      env: { ...process.env, FIRESTORE_EMULATOR_HOST: FS, FIREBASE_AUTH_EMULATOR_HOST: AUTH, GCLOUD_PROJECT: PROJECT },
    });
    if ((r.status ?? 1) !== 0) estado = r.status ?? 1;
  }
  process.exit(estado);
})();
