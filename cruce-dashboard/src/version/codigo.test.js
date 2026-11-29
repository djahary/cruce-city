import test from 'node:test';
import assert from 'node:assert/strict';
import { esAAMMDDNN, aammddHoy, partesLima, proponerCodigo, formatoTamano, minimaParaTipo } from './codigo.js';

// Instantes en UTC; Lima es UTC−5 todo el año (sin horario de verano).
const utc = (anio, mes, dia, h = 12, m = 0) => Date.UTC(anio, mes - 1, dia, h, m);

test('esAAMMDDNN: formas válidas e inválidas', () => {
  for (const bueno of [26112501, 26112599, 26010101, 24022901, 99123199]) assert.equal(esAAMMDDNN(bueno), true, String(bueno));
  for (const malo of [26112500, 26113201, 26131501, 26110001, 26112900 + 0, 25022901, 260101, 3, 1, 100000000, 26112501.5, '26112501', null, NaN, 2100000000]) {
    assert.equal(esAAMMDDNN(malo), false, String(malo));
  }
});

test('esAAMMDDNN: febrero respeta los años bisiestos', () => {
  assert.equal(esAAMMDDNN(24022901), true, '2024 fue bisiesto');
  assert.equal(esAAMMDDNN(25022901), false, '2025 no');
  assert.equal(esAAMMDDNN(28022901), true, '2028 sí');
  assert.equal(esAAMMDDNN(26043101), false, 'abril tiene 30');
});

test('hora de Lima: a las 00:30 de Lima ya es el día siguiente en UTC pero no en Lima', () => {
  assert.deepEqual(partesLima(utc(2026, 11, 26, 4, 59)), { anio: 2026, mes: 11, dia: 25 }, '23:59 del 25 en Lima');
  assert.deepEqual(partesLima(utc(2026, 11, 26, 5, 0)), { anio: 2026, mes: 11, dia: 26 }, '00:00 del 26 en Lima');
  assert.equal(aammddHoy(utc(2026, 11, 26, 3, 0)), 261125);
});

test('proponerCodigo: sin nada publicado o con un código viejo empieza en 01 de hoy', () => {
  assert.deepEqual(proponerCodigo(null, utc(2026, 11, 25)), { ok: true, codigo: 26112501 });
  assert.deepEqual(proponerCodigo(undefined, utc(2026, 11, 25)), { ok: true, codigo: 26112501 });
  assert.deepEqual(proponerCodigo(1, utc(2026, 11, 25)), { ok: true, codigo: 26112501 }, 'APK de debug con código 1');
  assert.deepEqual(proponerCodigo(26111001, utc(2026, 11, 25)), { ok: true, codigo: 26112501 }, 'día anterior');
});

test('proponerCodigo: el mismo día sigue con el NN siguiente', () => {
  assert.deepEqual(proponerCodigo(26112501, utc(2026, 11, 25)), { ok: true, codigo: 26112502 });
  assert.deepEqual(proponerCodigo(26112508, utc(2026, 11, 25)), { ok: true, codigo: 26112509 });
});

test('proponerCodigo: tope de 99 por día', () => {
  assert.deepEqual(proponerCodigo(26112598, utc(2026, 11, 25)), { ok: true, codigo: 26112599 });
  const r = proponerCodigo(26112599, utc(2026, 11, 25));
  assert.equal(r.ok, false);
  assert.match(r.error, /99/);
});

test('proponerCodigo: cambio de año y de mes', () => {
  assert.deepEqual(proponerCodigo(26123101, utc(2027, 1, 2)), { ok: true, codigo: 27010201 });
  assert.deepEqual(proponerCodigo(26113001, utc(2026, 12, 1)), { ok: true, codigo: 26120101 });
  assert.equal(proponerCodigo(null, utc(2028, 2, 29)).codigo, 28022901);
});

test('proponerCodigo: medianoche de Lima (no de UTC)', () => {
  // 25-11 22:00 en Lima es 26-11 03:00 UTC: sigue siendo el 25.
  assert.equal(proponerCodigo(null, utc(2026, 11, 26, 3, 0)).codigo, 26112501);
  assert.equal(proponerCodigo(null, utc(2026, 11, 26, 5, 0)).codigo, 26112601);
});

test('proponerCodigo: un último con fecha futura (reloj atrasado) se sigue sumando', () => {
  assert.deepEqual(proponerCodigo(26113001, utc(2026, 11, 25)), { ok: true, codigo: 26113002 });
});

test('proponerCodigo: acepta Date y milisegundos', () => {
  assert.equal(proponerCodigo(null, new Date(utc(2026, 11, 25))).codigo, 26112501);
});

test('formatoTamano: mismos ejemplos que VersionLogica.formatoTamano de Android', () => {
  assert.equal(formatoTamano(7202699), '6,9 MB');
  assert.equal(formatoTamano(7075470), '6,7 MB');
  assert.equal(formatoTamano(1073741824), '1 GB');
  assert.equal(formatoTamano(Math.round(7.4 * 1073741824)), '7,4 GB');
  assert.equal(formatoTamano(1048576), '1 MB', 'el «,0» se quita');
  assert.equal(formatoTamano(7 * 1048576), '7 MB');
  assert.equal(formatoTamano(1536 * 1024), '1,5 MB');
  assert.equal(formatoTamano(2147483648), '2 GB');
  assert.equal(formatoTamano(1048575), '1023 KB', 'KB entero, sin decimales');
  assert.equal(formatoTamano(1024), '1 KB');
  assert.equal(formatoTamano(1023), '1023 B');
  assert.equal(formatoTamano(1), '1 B');
});

test('formatoTamano: redondeo mitad hacia arriba (como Java) con valores exactos en binario', () => {
  assert.equal(formatoTamano(6.125 * 1048576), '6,1 MB');
  assert.equal(formatoTamano(6.25 * 1048576), '6,3 MB', 'empate: sube');
  assert.equal(formatoTamano(6.75 * 1048576), '6,8 MB');
  assert.equal(formatoTamano(6.96875 * 1048576), '7 MB', '6,97 sube a 7,0 y pierde el «,0»');
});

test('minimaParaTipo: opcional conserva, obligatoria sube, ninguna baja a 0', () => {
  const publicado = { minimaVersionCode: 26112501 };
  assert.equal(minimaParaTipo('opcional', publicado, 26112601), 26112501);
  assert.equal(minimaParaTipo('opcional', null, 26112601), 0);
  assert.equal(minimaParaTipo('opcional', { minimaVersionCode: 26112601 }, 26112601), 26112601);
  assert.equal(minimaParaTipo('opcional', { minimaVersionCode: 26112901 }, 26112601), 26112601, 'nunca más que el nuevo código');
  assert.equal(minimaParaTipo('obligatoria', publicado, 26112601), 26112601);
  assert.equal(minimaParaTipo('ninguna', publicado, 26112601), 0);
  assert.equal(minimaParaTipo('opcional', { minimaVersionCode: 'x' }, 26112601), 0);
});
