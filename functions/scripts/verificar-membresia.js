#!/usr/bin/env node
/**
 * Verificación de SOLO LECTURA de la spec 023 (membresía de tienda y taxi).
 *
 * Comprueba que los datos cumplen el contrato de `sdd/specs/023-membresia/spec.md`:
 *   1. productos, promociones y publicidad SIN `vendedorVenceEl`        -> desaparecerían de las listas con el cobro activo
 *   2. choferes_activos SIN `venceEl`                                    -> idem para los pasajeros
 *   3. productos / publicidad con `vendedorVenceEl` distinto del `venceTienda` de su vendedor (datos desfasados)
 *   4. choferes_activos con `venceEl` distinto del `venceTaxi` del chofer
 *   5. membresia_pagos con campos fuera del contrato (p. ej. un comprobante SUNAT), `operacion` que no sea de 8 dígitos
 *      o distinta del id del documento, o `reciboNumero` que no sea un entero >= 1
 *   6. regalos de bienvenida (membresia_ajustes) con un id que no sea `regalo_{uid}_{rol}`
 * Termina con código 1 si encuentra algo y con 0 si todo está limpio (sirve de puerta antes de F4 y tras la spec 020).
 *
 * Seguridad: solo corre contra emuladores locales (por defecto 127.0.0.1:8189). Producción exige `--produccion --confirmo=SI`
 * y credenciales de administrador; aun así NO escribe nada (lee solo los campos necesarios con select()).
 *
 * Uso: GCLOUD_PROJECT=crucecity node scripts/verificar-membresia.js        (o: npm run verificar:membresia)
 */
const admin = require('firebase-admin');

const args = process.argv.slice(2);
const produccion = args.includes('--produccion');
const confirmado = args.includes('--confirmo=SI');
if (!produccion) process.env.FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8189';
const host = process.env.FIRESTORE_EMULATOR_HOST;
const esLocal = typeof host === 'string' && /^(localhost|127\.0\.0\.1|\[::1\]|::1)(:\d+)?$/.test(host);

if (produccion) {
  if (!confirmado) { console.error('✘ Abortado: para mirar producción hace falta --produccion --confirmo=SI.'); process.exit(2); }
  if (esLocal) { console.error('✘ Abortado: hay FIRESTORE_EMULATOR_HOST definido; quítalo para mirar producción.'); process.exit(2); }
} else if (!esLocal) {
  console.error('✘ Abortado: no hay un emulador local (FIRESTORE_EMULATOR_HOST).');
  process.exit(2);
}

const PROJECT = process.env.GCLOUD_PROJECT || 'crucecity';
admin.initializeApp({ projectId: PROJECT });
const db = admin.firestore();
const ms = (t) => (t && typeof t.toMillis === 'function' ? t.toMillis() : null);
const PERMITIDOS = new Set(['uid', 'nombre', 'rol', 'codigo', 'monto', 'operacion', 'captura', 'estado', 'creadoEn',
  'motivo', 'reciboNumero', 'aprobadoEn', 'periodoDesde', 'periodoHasta', 'aprobadoPor', 'beneficiario']);

(async () => {
  console.log(`Verificación de la membresía (solo lectura) · proyecto ${PROJECT} · ${produccion ? 'PRODUCCIÓN' : 'emulador ' + host}`);
  const hallazgos = [];
  const informe = (ok, texto, detalle) => {
    console.log(`${ok ? '✔' : '✘'} ${texto}${detalle ? ' → ' + detalle : ''}`);
    if (!ok) hallazgos.push(texto);
  };

  // Perfiles: solo los dos vencimientos
  const perfiles = new Map();
  for (const d of (await db.collection('users').select('venceTienda', 'venceTaxi').get()).docs) {
    perfiles.set(d.id, { tienda: ms(d.get('venceTienda')), taxi: ms(d.get('venceTaxi')) });
  }
  const tienda = (uid) => (perfiles.get(uid) && perfiles.get(uid).tienda) || 0;
  const taxi = (uid) => (perfiles.get(uid) && perfiles.get(uid).taxi) || 0;

  // 1 y 3: productos, promociones y publicidad
  for (const [col, campoDueno] of [['productos', 'uidVendedor'], ['promociones', null], ['publicidad', 'uidVendedor']]) {
    const docs = (await db.collection(col).select('vendedorVenceEl', ...(campoDueno ? [campoDueno] : [])).get()).docs;
    const sin = docs.filter((d) => ms(d.get('vendedorVenceEl')) === null).map((d) => d.id);
    informe(sin.length === 0, `${col} sin vendedorVenceEl: ${sin.length} de ${docs.length}`, sin.slice(0, 5).join(', '));
    if (campoDueno) {
      const desf = docs.filter((d) => {
        const v = ms(d.get('vendedorVenceEl'));
        return v !== null && v !== tienda(d.get(campoDueno));
      }).map((d) => d.id);
      informe(desf.length === 0, `${col} con vendedorVenceEl distinto del venceTienda de su vendedor: ${desf.length}`, desf.slice(0, 5).join(', '));
    }
  }

  // 2 y 4: choferes activos
  const act = (await db.collection('choferes_activos').select('venceEl').get()).docs;
  const sinVence = act.filter((d) => ms(d.get('venceEl')) === null).map((d) => d.id);
  informe(sinVence.length === 0, `choferes_activos sin venceEl: ${sinVence.length} de ${act.length}`, sinVence.slice(0, 5).join(', '));
  const desfAct = act.filter((d) => ms(d.get('venceEl')) !== null && ms(d.get('venceEl')) !== taxi(d.id)).map((d) => d.id);
  informe(desfAct.length === 0, `choferes_activos con venceEl distinto del venceTaxi del chofer: ${desfAct.length}`, desfAct.slice(0, 5).join(', '));

  // 5: pagos
  const pagos = (await db.collection('membresia_pagos').get()).docs;
  const malos = [];
  for (const d of pagos) {
    const x = d.data();
    const extra = Object.keys(x).filter((k) => !PERMITIDOS.has(k));
    const problemas = [];
    if (extra.length) problemas.push('campos fuera del contrato: ' + extra.join(','));
    if (typeof x.operacion !== 'string' || !/^[0-9]{8}$/.test(x.operacion)) problemas.push('operacion no es texto de 8 dígitos');
    if (x.operacion !== d.id) problemas.push('operacion distinta del id');
    if (x.estado === 'Aprobado' && !(Number.isInteger(x.reciboNumero) && x.reciboNumero >= 1)) problemas.push('Aprobado sin reciboNumero entero >= 1');
    if (problemas.length) malos.push(`${d.id}: ${problemas.join('; ')}`);
  }
  informe(malos.length === 0, `membresia_pagos fuera del contrato: ${malos.length} de ${pagos.length}`, malos.slice(0, 3).join(' | '));

  // 6: regalos
  const aj = (await db.collection('membresia_ajustes').get()).docs;
  const regalosMal = aj.filter((d) => d.get('tipo') === 'regalo' && d.id !== `regalo_${d.get('uid')}_${d.get('rol')}`).map((d) => d.id);
  informe(regalosMal.length === 0, `regalos de bienvenida con id que no es regalo_{uid}_{rol}: ${regalosMal.length} de ${aj.filter((d) => d.get('tipo') === 'regalo').length}`, regalosMal.slice(0, 5).join(', '));

  console.log(hallazgos.length === 0 ? '\nRESULTADO: limpio (los datos cumplen el contrato de la membresía).' : `\nRESULTADO: ${hallazgos.length} hallazgo(s).`);
  process.exit(hallazgos.length === 0 ? 0 : 1);
})().catch((e) => { console.error('✘ Error:', e.message || e); process.exit(3); });
