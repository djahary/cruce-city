import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import {
  CAMPOS, validarVersion, normalizarSha, validarNotas, validarUrl, esEnlaceDeReleases, avisoDeNombre, validarPublicacion,
} from './validacion.js';

const SHA = 'a'.repeat(64);
const OK = {
  versionCode: 26112501, versionName: '1.1', apkUrl: 'https://github.com/djahary/cruce-city/releases/download/v1.1/cruce-26112501.apk',
  sha256: SHA, minimaVersionCode: 0, notas: 'Mejoras y correcciones.', tamanoBytes: 7202699,
};
const con = (c) => ({ ...OK, ...c });
const sin = (k) => { const o = { ...OK }; delete o[k]; return o; };
const falla = (datos, campo) => { const r = validarVersion(datos); assert.equal(r.ok, false, `debía fallar: ${JSON.stringify(datos)}`); if (campo) assert.ok(r.errores[campo], `sin error en ${campo}: ${JSON.stringify(r.errores)}`); return r; };

test('un documento correcto es válido y no tiene errores', () => {
  assert.deepEqual(validarVersion(OK), { ok: true, errores: {} });
});

test('los 7 campos del contrato son los que dice la spec', () => {
  assert.deepEqual(CAMPOS, ['versionCode', 'versionName', 'apkUrl', 'sha256', 'minimaVersionCode', 'notas', 'tamanoBytes']);
});

test('no es un objeto: se rechaza con un error de forma', () => {
  for (const malo of [null, undefined, 'x', 5, [], true]) assert.equal(validarVersion(malo).ok, false, String(malo));
  assert.ok(validarVersion(null).errores._forma);
});

test('falta un campo: se rechaza y se nombra', () => {
  for (const k of CAMPOS) falla(sin(k), k);
});

test('sobra un campo: se rechaza', () => {
  const r = falla(con({ extra: 1 }));
  assert.match(r.errores._extra, /extra/);
  falla(con({ publicadoPor: 'admin@ejemplo.com' }));
});

test('un campo con undefined cuenta como ausente (Firestore no lo guarda)', () => {
  falla(con({ notas: undefined }), 'notas');
});

test('versionCode: límites 0, 1, tope, tope + 1, tipos erróneos', () => {
  assert.equal(validarVersion(con({ versionCode: 1 })).ok, true);
  assert.equal(validarVersion(con({ versionCode: 2100000000 })).ok, true);
  for (const malo of [0, -5, 2100000001, '26112501', 26112501.5, null, NaN, Infinity]) falla(con({ versionCode: malo, minimaVersionCode: 0 }), 'versionCode');
});

test('versionName: 1 a 30 caracteres, texto', () => {
  assert.equal(validarVersion(con({ versionName: 'v'.repeat(30) })).ok, true);
  for (const malo of ['', 'v'.repeat(31), 1.1, null]) falla(con({ versionName: malo }), 'versionName');
});

test('versionName cuenta caracteres, no unidades UTF-16 (como las reglas)', () => {
  assert.equal(validarVersion(con({ versionName: '😀'.repeat(30) })).ok, true);
  falla(con({ versionName: '😀'.repeat(31) }), 'versionName');
});

test('apkUrl: https sin espacios, hasta 500', () => {
  assert.equal(validarVersion(con({ apkUrl: 'https://' + 'a'.repeat(492) })).ok, true);
  for (const malo of ['http://ejemplo.com/a.apk', 'http://localhost:8089/a.apk', 'ftp://x.com/a.apk', 'javascript:alert(1)', 'HTTPS://ejemplo.com/a.apk',
    '', 'https://', 'https://ejemplo.com/cruce city.apk', 'https://' + 'a'.repeat(493), 12345, null]) falla(con({ apkUrl: malo }), 'apkUrl');
});

test('sha256: 64 hexadecimales en minúsculas, nada más', () => {
  assert.equal(validarVersion(con({ sha256: '0123456789abcdef'.repeat(4) })).ok, true);
  for (const malo of ['A'.repeat(64), 'a'.repeat(63), 'a'.repeat(65), 'a'.repeat(63) + 'g', 'aa:'.repeat(31) + 'aa', 'a'.repeat(64) + '\n', '', 12345, null]) falla(con({ sha256: malo }), 'sha256');
});

test('minimaVersionCode: 0 hasta el versionCode, entero', () => {
  assert.equal(validarVersion(con({ minimaVersionCode: 0 })).ok, true);
  assert.equal(validarVersion(con({ minimaVersionCode: 26112501 })).ok, true);
  for (const malo of [26112502, -1, '0', 0.5, null]) falla(con({ minimaVersionCode: malo }), 'minimaVersionCode');
});

test('minimaVersionCode no puede pasar de un versionCode inválido a «válida» por accidente', () => {
  falla(con({ versionCode: 0, minimaVersionCode: 0 }), 'versionCode');
});

test('notas: vacías valen; 2000 valen; 2001 no; solo texto', () => {
  assert.equal(validarVersion(con({ notas: '' })).ok, true);
  assert.equal(validarVersion(con({ notas: 'n'.repeat(2000) })).ok, true);
  assert.equal(validarVersion(con({ notas: 'Qué hay de nuevo:\n• Más rápido' })).ok, true);
  for (const malo of ['n'.repeat(2001), ['a'], null, 5]) falla(con({ notas: malo }), 'notas');
});

test('tamanoBytes: 1 a 2 GiB, entero', () => {
  assert.equal(validarVersion(con({ tamanoBytes: 1 })).ok, true);
  assert.equal(validarVersion(con({ tamanoBytes: 2147483648 })).ok, true);
  for (const malo of [0, -1, 2147483649, 7.5, '7202699', null]) falla(con({ tamanoBytes: malo }), 'tamanoBytes');
});

test('los mensajes están en español y sin códigos técnicos', () => {
  const r = validarVersion({ versionCode: 'x', versionName: '', apkUrl: 'http://x', sha256: 'A', minimaVersionCode: -1, notas: 5, tamanoBytes: 0 });
  assert.equal(Object.keys(r.errores).length, 7);
  for (const m of Object.values(r.errores)) assert.doesNotMatch(m, /permission|undefined|null|NaN|\[object/i, m);
});

test('normalizarSha quita espacios y «:» y pasa a minúsculas', () => {
  assert.equal(normalizarSha('AA:BB:cc'), 'aabbcc');
  assert.equal(normalizarSha('  AB CD\n'), 'abcd');
  assert.equal(normalizarSha(null), '');
  const bytes31 = Array(31).fill('AB').join(':');
  const bytes32 = Array(32).fill('AB').join(':');
  assert.equal(validarVersion(con({ sha256: normalizarSha(bytes31) })).ok, false, '31 bytes = 62 hex: no alcanzan');
  assert.equal(validarVersion(con({ sha256: normalizarSha(bytes32) })).ok, true, '32 bytes con «:» (formato de apksigner) = 64 hex');
});

test('validarNotas: teléfono y correo son error; JASS es aviso', () => {
  assert.deepEqual(validarNotas('Mejoras y correcciones.'), { ok: true, errores: [], avisos: [] });
  assert.equal(validarNotas('Escríbenos al 987654321').ok, false);
  assert.equal(validarNotas('Llama al 987 654 321').ok, false);
  assert.equal(validarNotas('Llama al 987-654-321').ok, false);
  assert.equal(validarNotas('Versión 26112501').ok, true, '8 dígitos no es teléfono');
  assert.equal(validarNotas('Escribe a directiva@ejemplo.com').ok, false);
  const jass = validarNotas('Arreglo del recibo de la JASS');
  assert.equal(jass.ok, true);
  assert.equal(jass.avisos.length, 1);
  assert.equal(validarNotas('El jassmín florece').avisos.length, 0, 'no es la palabra JASS');
  assert.equal(validarNotas(null).ok, true);
});

test('validarUrl: https, sin espacios, no una página; aviso si no es de GitHub Releases', () => {
  assert.deepEqual(validarUrl(OK.apkUrl), { ok: true, errores: [], avisos: [] });
  assert.equal(validarUrl('http://github.com/a/b/releases/download/v1/x.apk').ok, false);
  assert.equal(validarUrl('https://github.com/a/b/releases/download/v1/x y.apk').ok, false);
  assert.equal(validarUrl('https://github.com/a/b/releases/download/v1/x.apk\n').ok, false, 'salto de línea');
  assert.equal(validarUrl('https://ejemplo.com/descargas.html').ok, false);
  assert.equal(validarUrl('https://ejemplo.com/descargas.HTM?x=1#y').ok, false);
  assert.equal(validarUrl('https://').ok, false);
  assert.equal(validarUrl('').ok, false);
  assert.equal(validarUrl('https://' + 'a'.repeat(493)).ok, false);
  const otra = validarUrl('https://ejemplo.com/cruce.apk');
  assert.equal(otra.ok, true);
  assert.equal(otra.avisos.length, 1);
  assert.equal(esEnlaceDeReleases(OK.apkUrl), true);
  assert.equal(esEnlaceDeReleases('https://github.com/djahary/cruce-city/releases/latest'), false);
});

test('avisoDeNombre: 1.2 y 1.2.3 no avisan', () => {
  assert.equal(avisoDeNombre('1.2'), '');
  assert.equal(avisoDeNombre('1.2.3'), '');
  assert.notEqual(avisoDeNombre('beta'), '');
  assert.notEqual(avisoDeNombre('1'), '');
});

test('validarPublicacion: el caso normal pasa; sin lo publicado también', () => {
  assert.equal(validarPublicacion(OK).ok, true);
  assert.equal(validarPublicacion(con({ versionCode: 26112601 }), { publicado: OK }).ok, true);
});

test('validarPublicacion: el código debe tener forma AAMMDDNN', () => {
  for (const malo of [1, 3, 26113201, 26131501, 26112500, 260101, 100000000]) {
    const r = validarPublicacion(con({ versionCode: malo, minimaVersionCode: 0 }));
    assert.equal(r.ok, false, String(malo));
    assert.ok(r.errores.versionCode, String(malo));
  }
});

test('validarPublicacion: debe ser mayor que el publicado; el mismo solo al corregir', () => {
  const publicado = OK;
  assert.ok(validarPublicacion(con({ versionCode: 26112401 }), { publicado }).errores.versionCode, 'menor');
  assert.ok(validarPublicacion(OK, { publicado }).errores.versionCode, 'igual');
  assert.equal(validarPublicacion(con({ notas: 'otra' }), { publicado, mismoCodigo: true }).ok, true, 'corregir la actual');
  assert.ok(validarPublicacion(con({ versionCode: 26112401 }), { publicado, mismoCodigo: true }).errores.versionCode, 'corregir no permite bajar');
});

test('validarPublicacion: enlace a una página, notas con teléfono y avisos', () => {
  assert.ok(validarPublicacion(con({ apkUrl: 'https://ejemplo.com/pagina.html' })).errores.apkUrl);
  assert.ok(validarPublicacion(con({ notas: 'Llama al 987654321' })).errores.notas);
  const r = validarPublicacion(con({ apkUrl: 'https://ejemplo.com/cruce.apk', notas: 'Cosas de la JASS', versionName: 'beta' }));
  assert.equal(r.ok, true);
  assert.equal(r.avisos.length, 3);
});

test('validarPublicacion: es más estricta que las reglas, nunca más permisiva', () => {
  for (const malo of [con({ apkUrl: 'http://x.com/a.apk' }), con({ sha256: 'A'.repeat(64) }), sin('notas'), con({ extra: 1 })]) {
    assert.equal(validarPublicacion(malo).ok, false);
  }
});

// ─────────── Paridad con las reglas: mismos casos que `npm run test:rules:vivas` ───────────
// Recorre los casos de `appConfig/version` de functions/test/version.cases.js (admin + set/update sobre el documento) y exige que
// `validarVersion` diga lo mismo que las reglas. Pide `npm ci` en `functions/` (usa firebase/compat); si falta, se omite y se ve en el informe.
const requerir = createRequire(import.meta.url);
let cases = null;
try {
  // version.cases.js usa `firestore.FieldValue` de firebase/compat: hay que cargar el módulo de Firestore desde functions/ antes.
  createRequire(new URL('../../../functions/test/x.js', import.meta.url))('firebase/compat/firestore');
  cases = requerir('../../../functions/test/version.cases.js');
} catch (e) { if (e.code !== 'MODULE_NOT_FOUND') throw e; }

test('paridad con las reglas: cada caso admin de appConfig/version da el mismo veredicto', { skip: cases ? false : 'faltan las dependencias de functions/ (npm ci); no verificado' }, () => {
  const P = 'appConfig/version';
  const delContrato = cases.casos.filter((c) => c[2] === 'admin' && c[4] === P && (c[3] === 'set' || c[3] === 'update'));
  assert.ok(delContrato.length >= 60, `se esperaban muchos casos, hay ${delContrato.length}`);
  const distintos = [];
  for (const [, descripcion, , op, , datos, esperado, previo] of delContrato) {
    const resultado = op === 'update' ? { ...((previo && previo[P]) || {}), ...datos } : datos;
    const mio = validarVersion(resultado).ok ? 'ok' : 'no';
    if (mio !== esperado) distintos.push(`${descripcion}: reglas=${esperado}, panel=${mio}`);
  }
  assert.deepEqual(distintos, [], `el validador y las reglas discrepan en ${distintos.length} caso(s)`);
});

test('paridad: el documento de partida de los casos es válido y trae exactamente los campos del contrato', { skip: cases ? false : 'faltan las dependencias de functions/; no verificado' }, () => {
  assert.deepEqual([...cases.CAMPOS].sort(), [...CAMPOS].sort());
  assert.equal(validarVersion(cases.V_OK).ok, true);
});
