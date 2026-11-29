#!/usr/bin/env node
/**
 * Prueba la copia de PASO A en los DOS sentidos (decisión 0026, punto 2) contra la instancia de PRUEBAS (8959/9959, `npm run emuladores:pruebas`).
 *
 *   Sentido «nuevo»: toda la batería de casos (los de admin llevan su entrada de auditoría, como las escribirán los paneles) + los casos de `pasoA.cases.js`.
 *   Sentido «viejo»: la misma batería con los casos de admin SIN entrada (AUDITORIA_AUTO=0), como los hacen hoy los paneles.
 *
 * Los casos que fallan en A son EXACTAMENTE los que el paso B exige o prohíbe (p. ej. «sin la entrada NO», «fotoPerfil NO»): su lista, revisada a mano, vive en
 * `sdd/specs/026-registro-con-google/paso-a-fallos-esperados.txt`. El script compara contra esa lista: un fallo NUEVO es una regresión del paso A; un caso que
 * «ya no falla» también se avisa (la lista quedó vieja).
 *
 *   node scripts/comparar-paso-a.js            compara con la lista y sale con 1 si hay diferencias
 *   node scripts/comparar-paso-a.js --escribir regenera la lista (revisarla antes de commitear)
 */
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');

const RAIZ = path.join(__dirname, '..', '..');
const A = process.env.REGLAS_A ? path.resolve(process.env.REGLAS_A) : path.join(RAIZ, 'sdd', 'specs', '026-registro-con-google', 'firestore.rules.paso-a.candidata'); // REGLAS_A=firestore.rules prueba el archivo vivo
const LISTA = path.join(RAIZ, 'sdd', 'specs', '026-registro-con-google', 'paso-a-fallos-esperados.txt');

function correr(etiqueta, env) {
  const r = spawnSync(process.execPath, [path.join(__dirname, 'pruebas-vivas.js'), 'test/firestore.rules.test.js'], {
    cwd: path.join(__dirname, '..'), encoding: 'utf8', maxBuffer: 1 << 29, env: { ...process.env, RULES_FILE: A, PASO: 'A', ...env },
  });
  if (r.status === 2) { console.error('✘ No hay instancia de pruebas en 8959/9959 (npm run emuladores:pruebas).'); process.exit(2); }
  const total = Number((/^# tests (\d+)/m.exec(r.stdout) || [])[1] || 0);
  const fallos = (r.stdout.match(/^not ok \d+ - .*/gm) || []).map((l) => l.replace(/^not ok \d+ - /, ''));
  console.log(`${etiqueta}: ${total} casos, ${fallos.length} fallan en el paso A`);
  return fallos;
}

const nuevo = correr('sentido nuevo (admin con entrada)', {});
const viejo = correr('sentido viejo (admin sin entrada)', { AUDITORIA_AUTO: '0' });
const actual = [...nuevo.map((t) => `[nuevo] ${t}`), ...viejo.map((t) => `[viejo] ${t}`)].sort();

if (process.argv.includes('--escribir')) {
  fs.writeFileSync(LISTA, actual.join('\n') + '\n');
  console.log(`✔ ${path.relative(RAIZ, LISTA)} escrito (${actual.length} líneas)`);
  process.exit(0);
}
const esperado = fs.existsSync(LISTA) ? fs.readFileSync(LISTA, 'utf8').split('\n').filter(Boolean).sort() : [];
const cuenta = (xs) => xs.reduce((m, x) => m.set(x, (m.get(x) || 0) + 1), new Map());
const ea = cuenta(esperado); const aa = cuenta(actual);
const nuevosFallos = [...aa].filter(([k, n]) => n > (ea.get(k) || 0)).map(([k]) => k);
const yaNoFallan = [...ea].filter(([k, n]) => n > (aa.get(k) || 0)).map(([k]) => k);
for (const t of nuevosFallos) console.log('✘ FALLO NUEVO en el paso A: ' + t);
for (const t of yaNoFallan) console.log('⚠ ya no falla (actualiza la lista): ' + t);
console.log(nuevosFallos.length ? '\n✘ El paso A tiene regresiones.' : '\n✔ Paso A: los únicos fallos son los esperados (lo que exige el paso B).');
process.exit(nuevosFallos.length ? 1 : 0);
