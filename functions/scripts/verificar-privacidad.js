#!/usr/bin/env node
/**
 * Verificación de SOLO LECTURA de la spec 010 (privacidad de datos personales).
 *
 * Comprueba que la base no guarda datos personales donde los ve cualquier vecino:
 *   - users/{uid}                 con `dni` o `telefono`            -> debe dar 0
 *   - solicitudes_chofer/{uid}    con `dni`, `fotoDni` o `fotoLicencia` en el documento principal -> debe dar 0
 * (esos datos viven en users/{uid}/privado/datos y solicitudes_chofer/{uid}/documentos/identidad).
 *
 * Usa consultas de conteo (count) sobre el campo, así que no descarga documentos ni fotos y cuesta casi nada de cuota.
 * Termina con código 1 si encuentra algo (sirve de puerta antes de F4 y tras la limpieza de la spec 020), con 0 si todo está limpio.
 *
 * Seguridad: solo corre contra emuladores locales (FIRESTORE_EMULATOR_HOST en localhost/127.0.0.1). Para mirar producción hay
 * que pasar `--produccion --confirmo=SI` y tener credenciales de administrador (GOOGLE_APPLICATION_CREDENTIALS o ADC); aun así no escribe nada.
 *
 * Uso (emuladores):
 *   FIRESTORE_EMULATOR_HOST=127.0.0.1:8189 GCLOUD_PROJECT=crucecity node scripts/verificar-privacidad.js
 */
const admin = require('firebase-admin');

const args = process.argv.slice(2);
const produccion = args.includes('--produccion');
const confirmado = args.includes('--confirmo=SI');
if (!produccion) process.env.FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8189'; // puerto de firebase.json
const host = process.env.FIRESTORE_EMULATOR_HOST;
const esLocal = typeof host === 'string' && /^(localhost|127\.0\.0\.1|\[::1\]|::1)(:\d+)?$/.test(host);

if (produccion) {
  if (!confirmado) {
    console.error('✘ Abortado: para mirar producción hace falta --produccion --confirmo=SI.');
    process.exit(2);
  }
  if (esLocal) {
    console.error('✘ Abortado: hay FIRESTORE_EMULATOR_HOST definido; quítalo para mirar producción (o quita --produccion).');
    process.exit(2);
  }
} else if (!esLocal) {
  console.error('✘ Abortado: no hay un emulador local (FIRESTORE_EMULATOR_HOST). Este script solo corre contra emuladores salvo --produccion --confirmo=SI.');
  process.exit(2);
}

const PROJECT = process.env.GCLOUD_PROJECT || 'crucecity';
admin.initializeApp({ projectId: PROJECT });
const db = admin.firestore();

// [colección, campo, qué significa encontrarlo]
const REVISAR = [
  ['users', 'dni', 'el perfil público guarda el DNI'],
  ['users', 'telefono', 'el perfil público guarda el teléfono'],
  ['solicitudes_chofer', 'dni', 'la solicitud pública guarda el DNI'],
  ['solicitudes_chofer', 'fotoDni', 'la solicitud pública guarda la foto del DNI'],
  ['solicitudes_chofer', 'fotoLicencia', 'la solicitud pública guarda la foto de la licencia'],
];

(async () => {
  console.log(`Verificación de privacidad (solo lectura) · proyecto ${PROJECT} · ${produccion ? 'PRODUCCIÓN' : 'emulador ' + host}`);
  let hallazgos = 0;
  for (const [col, campo, significado] of REVISAR) {
    // orderBy(campo) solo devuelve los documentos que TIENEN ese campo; count() no descarga datos.
    const r = await db.collection(col).orderBy(campo).count().get();
    const n = r.data().count;
    hallazgos += n;
    console.log(`${n === 0 ? '✔' : '✘'} ${col}.${campo}: ${n} documento(s)${n ? ' → ' + significado : ''}`);
  }
  // Informativo: lo que SÍ debe existir en la estructura nueva.
  const priv = await db.collectionGroup('privado').count().get();
  const ident = await db.collectionGroup('documentos').count().get();
  console.log(`· users/*/privado: ${priv.data().count} documento(s) · solicitudes_chofer/*/documentos: ${ident.data().count} documento(s)`);
  console.log(hallazgos === 0 ? '\nRESULTADO: limpio (0 datos personales en documentos públicos).' : `\nRESULTADO: ${hallazgos} hallazgo(s). La base aún arrastra datos personales públicos.`);
  process.exit(hallazgos === 0 ? 0 : 1);
})().catch((e) => { console.error('✘ Error:', e.message || e); process.exit(3); });
