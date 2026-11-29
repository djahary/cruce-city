#!/usr/bin/env node
/**
 * Carga un archivo de reglas en UN proyecto de un emulador de Firestore ya vivo (no toca los demás proyectos de esa instancia).
 *
 *   node scripts/cargar-reglas-emulador.js --reglas=<archivo> --proyecto=demo-pasob [--host=127.0.0.1:8959]
 *
 * Por qué existe: el emulador guarda las reglas POR PROYECTO. Así una misma instancia puede tener, a la vez, el proyecto de pruebas de Seguridad
 * (`demo-crucecity`), uno con la candidata del paso B (`demo-pasob`) y no pisar el de desarrollo del 8189, que recarga `firestore.rules` solo.
 * Se niega si el host no es local. Nunca habla con producción.
 */
const fs = require('node:fs');
const path = require('node:path');

const args = Object.fromEntries(process.argv.slice(2).map((a) => { const m = a.match(/^--([a-z-]+)=(.*)$/); return m ? [m[1], m[2]] : [a, true]; }));
const host = args.host || process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8959';
const proyecto = args.proyecto;
const archivo = args.reglas;

function fallo(m) { console.error(`✘ ${m}`); process.exit(2); }
if (!/^(localhost|127\.0\.0\.1|\[::1\]|::1)(:\d+)?$/.test(host)) fallo('El host no es local: me niego.');
if (!proyecto || proyecto === true) fallo('Falta --proyecto=<id>.');
if (!archivo || archivo === true || !fs.existsSync(archivo)) fallo('Falta --reglas=<archivo> (o no existe).');

(async () => {
  const contenido = fs.readFileSync(archivo, 'utf8');
  const r = await fetch(`http://${host}/emulator/v1/projects/${proyecto}:securityRules`, {
    method: 'PUT',
    body: JSON.stringify({ rules: { files: [{ name: 'firestore.rules', content: contenido }] } }),
  });
  if (!r.ok) fallo(`El emulador rechazó las reglas (HTTP ${r.status}): ${(await r.text()).slice(0, 400)}`);
  console.log(`✔ Reglas de ${path.basename(archivo)} cargadas en el proyecto ${proyecto} del emulador ${host}`);
})().catch((e) => fallo(`No pude hablar con el emulador en ${host}: ${e.message}`));
