import test from 'node:test';
import assert from 'node:assert/strict';
import { armarDatos, validarFormulario, formDesdeDatos, cargarDatosDelScript, FORMULARIO_VACIO } from './formulario.js';
import { clasificarVersion, entradaDe, cambioDesde } from './lectura.js';
import { accionDe, subeLaObligacion } from './diferencias.js';
import { fechaHoraLima } from './codigo.js';

const SHA = 'a'.repeat(64);
const URL_OK = 'https://github.com/djahary/cruce-city/releases/download/v1.2/cruce-26112601.apk';
const PUB = { versionCode: 26112501, versionName: '1.1', apkUrl: URL_OK.replace('v1.2', 'v1.1').replace('26112601', '26112501'), sha256: 'b'.repeat(64), minimaVersionCode: 0, notas: 'Vieja', tamanoBytes: 7000000 };
const FORM = { ...FORMULARIO_VACIO, versionCode: '26112601', versionName: '1.2', apkUrl: URL_OK, sha256: SHA, tamanoBytes: '7202699', notas: 'Mejoras.' };

test('armarDatos: texto a los 7 campos con sus tipos', () => {
  assert.deepEqual(armarDatos(FORM), { versionCode: 26112601, versionName: '1.2', apkUrl: URL_OK, sha256: SHA, minimaVersionCode: 0, notas: 'Mejoras.', tamanoBytes: 7202699 });
});

test('armarDatos: recorta, normaliza la huella y acepta espacios en los números', () => {
  const d = armarDatos({ ...FORM, versionCode: ' 26112601 ', versionName: ' 1.2 ', apkUrl: ` ${URL_OK} `, sha256: 'AA:BB'.repeat(1) + ' ' + 'cc', tamanoBytes: '7 202 699', notas: '  hola \n' });
  assert.equal(d.versionCode, 26112601);
  assert.equal(d.versionName, '1.2');
  assert.equal(d.apkUrl, URL_OK);
  assert.equal(d.sha256, 'aabbcc');
  assert.equal(d.tamanoBytes, 7202699);
  assert.equal(d.notas, 'hola');
});

test('armarDatos: lo que no es un número queda como texto para que se señale el error', () => {
  assert.equal(armarDatos({ ...FORM, versionCode: '26112601.5' }).versionCode, '26112601.5');
  assert.equal(armarDatos({ ...FORM, tamanoBytes: 'siete' }).tamanoBytes, 'siete');
  assert.equal(armarDatos({ ...FORM, versionCode: '' }).versionCode, '');
});

test('armarDatos: la opcional conserva la mínima publicada; la obligatoria la sube al código; las avanzadas mandan', () => {
  const publicado = { ...PUB, minimaVersionCode: 26112501 };
  assert.equal(armarDatos(FORM, publicado).minimaVersionCode, 26112501);
  assert.equal(armarDatos(FORM, null).minimaVersionCode, 0);
  assert.equal(armarDatos({ ...FORM, tipo: 'obligatoria' }, publicado).minimaVersionCode, 26112601);
  assert.equal(armarDatos({ ...FORM, minimaAvanzada: '26112550' }, publicado).minimaVersionCode, 26112550);
  assert.equal(armarDatos({ ...FORM, minimaAvanzada: 'x' }, publicado).minimaVersionCode, 'x');
});

test('validarFormulario: un formulario bueno pasa y devuelve los datos', () => {
  const r = validarFormulario(FORM, { publicado: PUB });
  assert.equal(r.ok, true);
  assert.deepEqual(r.errores, {});
  assert.equal(r.datos.versionCode, 26112601);
});

test('validarFormulario: vacío dice «Escribe…» por campo, sin errores técnicos', () => {
  const r = validarFormulario(FORMULARIO_VACIO);
  assert.equal(r.ok, false);
  for (const c of ['versionCode', 'versionName', 'apkUrl', 'sha256', 'tamanoBytes']) assert.match(r.errores[c], /Escribe|Pega/, c);
  assert.equal(r.errores.notas, undefined, 'las notas pueden ir vacías');
});

test('validarFormulario: cada error del plan §5.1 se señala en su campo', () => {
  const casos = [
    [{ versionCode: '1' }, 'versionCode'], // no AAMMDDNN
    [{ versionCode: '26112501' }, 'versionCode'], // no mayor que el publicado
    [{ apkUrl: 'http://x.com/a.apk' }, 'apkUrl'],
    [{ sha256: 'a'.repeat(63) }, 'sha256'],
    [{ tamanoBytes: '0' }, 'tamanoBytes'],
    [{ notas: 'Llama al 987654321' }, 'notas'],
    [{ notas: 'Escribe a x@y.com' }, 'notas'],
    [{ minimaAvanzada: '26112602' }, 'minimaVersionCode'],
  ];
  for (const [cambio, campo] of casos) {
    const r = validarFormulario({ ...FORM, ...cambio }, { publicado: PUB });
    assert.equal(r.ok, false, JSON.stringify(cambio));
    assert.ok(r.errores[campo], `${JSON.stringify(cambio)} → ${JSON.stringify(r.errores)}`);
  }
});

test('validarFormulario: la huella con mayúsculas y «:» se normaliza y vale', () => {
  const r = validarFormulario({ ...FORM, sha256: Array(32).fill('AB').join(':') }, { publicado: PUB });
  assert.equal(r.ok, true);
  assert.equal(r.datos.sha256, 'ab'.repeat(32));
});

test('validarFormulario: corregir la versión actual permite el mismo código', () => {
  const f = { ...FORM, versionCode: '26112501', notas: 'Corregida' };
  assert.equal(validarFormulario(f, { publicado: PUB }).ok, false);
  assert.equal(validarFormulario(f, { publicado: PUB, mismoCodigo: true }).ok, true);
});

test('formDesdeDatos: reparte la mínima entre el tipo y las avanzadas', () => {
  const base = { ...PUB, versionCode: 26112601 };
  assert.equal(formDesdeDatos({ ...base, minimaVersionCode: 0 }).tipo, 'opcional');
  assert.equal(formDesdeDatos({ ...base, minimaVersionCode: 26112601 }).tipo, 'obligatoria');
  const parcial = formDesdeDatos({ ...base, minimaVersionCode: 26112550 });
  assert.equal(parcial.tipo, 'opcional');
  assert.equal(parcial.minimaAvanzada, '26112550');
  assert.equal(formDesdeDatos({ versionCode: 5 }).apkUrl, '');
});

test('formDesdeDatos y armarDatos hacen ida y vuelta', () => {
  const datos = { versionCode: 26112601, versionName: '1.2', apkUrl: URL_OK, sha256: SHA, minimaVersionCode: 26112601, notas: 'N', tamanoBytes: 7202699 };
  assert.deepEqual(armarDatos(formDesdeDatos(datos)), datos);
  const parcial = { ...datos, minimaVersionCode: 26112550 };
  assert.deepEqual(armarDatos(formDesdeDatos(parcial)), parcial);
});

test('cargarDatosDelScript: rellena el formulario y trae «comprobado»', () => {
  const json = { ...PUB, versionCode: 26112601, _script: { archivo: 'cruce.apk', verificadoEn: '2026-11-25T20:00:00.000Z' } };
  const r = cargarDatosDelScript(JSON.stringify(json));
  assert.equal(r.ok, true);
  assert.equal(r.form.versionCode, '26112601');
  assert.equal(r.comprobadoEn, '2026-11-25T20:00:00.000Z');
  assert.deepEqual(r.descartados, []);
  assert.deepEqual(r.faltan, []);
});

test('cargarDatosDelScript: descarta lo que no es del contrato y sin verificadoEn no hay «comprobado»', () => {
  const r = cargarDatosDelScript(JSON.stringify({ ...PUB, publicadoPor: 'x@y.com', _script: { verificadoEn: null } }));
  assert.equal(r.ok, true);
  assert.deepEqual(r.descartados, ['publicadoPor']);
  assert.equal(r.comprobadoEn, null);
  assert.equal(cargarDatosDelScript(JSON.stringify(PUB)).comprobadoEn, null);
});

test('cargarDatosDelScript: lo incompleto avisa qué falta; lo que no es JSON o no es una versión se rechaza', () => {
  const r = cargarDatosDelScript(JSON.stringify({ versionCode: 26112601, versionName: '1.2' }));
  assert.equal(r.ok, true);
  assert.deepEqual(r.faltan, ['apkUrl', 'sha256', 'minimaVersionCode', 'notas', 'tamanoBytes']);
  for (const malo of ['', 'no es json', '[]', 'null', '5', '{}', '{"otra":1}']) assert.equal(cargarDatosDelScript(malo).ok, false, malo);
  assert.match(cargarDatosDelScript('no es json').error, /JSON/);
});

test('clasificarVersion: vacío, ok y mal formado', () => {
  assert.deepEqual(clasificarVersion(null), { estado: 'vacio' });
  assert.deepEqual(clasificarVersion(undefined), { estado: 'vacio' });
  assert.equal(clasificarVersion(PUB).estado, 'ok');
  assert.deepEqual(clasificarVersion(PUB).datos, PUB);
  const mal = clasificarVersion({ ...PUB, sha256: 'x' });
  assert.equal(mal.estado, 'malformado');
  assert.ok(mal.errores.sha256);
  assert.equal(clasificarVersion({ versionCode: 5 }).estado, 'malformado');
});

test('clasificarVersion: solo conserva los 7 campos', () => {
  assert.equal(clasificarVersion({ ...PUB, extra: 1 }).estado, 'malformado', 'sobra un campo: las reglas lo rechazarían');
});

test('entradaDe: fecha en milisegundos y tolerante con lo que falta', () => {
  const e = entradaDe('h1', { ...PUB, accion: 'publicada', publicadaEn: { toMillis: () => 1700000000000 }, adminUid: 'u1' });
  assert.equal(e.publicadaEn, 1700000000000);
  assert.equal(e.accion, 'publicada');
  assert.equal(e.versionCode, PUB.versionCode);
  const vacia = entradaDe('h2', {});
  assert.equal(vacia.publicadaEn, 0);
  assert.equal(vacia.versionName, '');
  assert.equal(entradaDe('h3', { publicadaEn: null }).publicadaEn, 0, 'serverTimestamp aún sin confirmar');
});

test('cambioDesde: detecta que otra persona cambió lo publicado', () => {
  assert.equal(cambioDesde(PUB, { ...PUB }), false);
  assert.equal(cambioDesde(null, null), false);
  assert.equal(cambioDesde(null, PUB), true);
  assert.equal(cambioDesde(PUB, null), true);
  assert.equal(cambioDesde(PUB, { ...PUB, minimaVersionCode: 26112501 }), true);
  assert.equal(cambioDesde(PUB, { ...PUB, notas: 'otra' }), true);
});

test('accionDe: los cuatro códigos del historial', () => {
  const nuevo = { ...PUB, versionCode: 26112601 };
  assert.equal(accionDe(null, nuevo), 'publicada');
  assert.equal(accionDe(PUB, nuevo), 'publicada');
  assert.equal(accionDe(PUB, { ...nuevo, minimaVersionCode: 26112601 }), 'publicada', 'una versión nueva obligatoria sigue siendo «publicada»');
  assert.equal(accionDe(PUB, { ...PUB, minimaVersionCode: 26112501 }), 'obligatoria');
  assert.equal(accionDe({ ...PUB, minimaVersionCode: 26112501 }, { ...PUB, minimaVersionCode: 0 }), 'obligacion_quitada');
  assert.equal(accionDe(PUB, { ...PUB, notas: 'Corregida' }), 'corregida');
  assert.equal(accionDe({ ...PUB, minimaVersionCode: 5 }, { ...PUB, minimaVersionCode: 9 }), 'corregida');
});

test('subeLaObligacion: solo cuando la mínima crece', () => {
  assert.equal(subeLaObligacion(PUB, { ...PUB, minimaVersionCode: 26112501 }), true);
  assert.equal(subeLaObligacion(null, { ...PUB, minimaVersionCode: 5 }), true);
  assert.equal(subeLaObligacion({ ...PUB, minimaVersionCode: 5 }, { ...PUB, minimaVersionCode: 5 }), false);
  assert.equal(subeLaObligacion({ ...PUB, minimaVersionCode: 5 }, { ...PUB, minimaVersionCode: 0 }), false);
  assert.equal(subeLaObligacion(PUB, PUB), false);
});

test('fechaHoraLima: hora de Lima (UTC−5) y guion si no hay fecha', () => {
  const t = fechaHoraLima(Date.UTC(2026, 10, 25, 19, 30));
  assert.match(t, /25/);
  assert.match(t, /2026/);
  assert.match(t, /14:30/);
  assert.equal(fechaHoraLima(0), '—');
  assert.equal(fechaHoraLima(NaN), '—');
});
