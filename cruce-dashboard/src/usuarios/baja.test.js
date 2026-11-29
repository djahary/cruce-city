import test from 'node:test';
import assert from 'node:assert/strict';
import { UMBRAL_ATASCADA_MS, bajaDe, estadoDeBaja, antiguedadDe, puedeCompletarBaja, documentosDeLaBaja, constanciaDeBaja } from './baja.js';

const HORA = 60 * 60 * 1000;
const AHORA = 1700000000000;

test('bajaDe: la marca enBaja o null', () => {
  assert.deepEqual(bajaDe({ enBaja: { toMillis: () => 5 } }), { enBaja: 5 });
  assert.deepEqual(bajaDe({ enBaja: new Date(7) }), { enBaja: 7 });
  for (const sin of [{}, null, undefined, { enBaja: null }, { enBaja: 0 }]) assert.equal(bajaDe(sin), null);
});

test('estadoDeBaja: ninguna, en proceso (≤ 1 h) y atascada (> 1 h)', () => {
  assert.equal(UMBRAL_ATASCADA_MS, HORA);
  assert.equal(estadoDeBaja({}, AHORA), 'ninguna');
  assert.equal(estadoDeBaja({ enBaja: AHORA - 5 * 60000 }, AHORA), 'en-proceso');
  assert.equal(estadoDeBaja({ enBaja: AHORA - HORA }, AHORA), 'en-proceso', 'justo 1 h todavía no');
  assert.equal(estadoDeBaja({ enBaja: AHORA - HORA - 1 }, AHORA), 'atascada');
  assert.equal(estadoDeBaja({ enBaja: AHORA + 5000 }, AHORA), 'en-proceso', 'reloj atrasado: no se da por atascada');
});

test('puedeCompletarBaja: solo las atascadas', () => {
  assert.equal(puedeCompletarBaja({ enBaja: AHORA - 2 * HORA }, AHORA), true);
  assert.equal(puedeCompletarBaja({ enBaja: AHORA - 60000 }, AHORA), false);
  assert.equal(puedeCompletarBaja({}, AHORA), false);
});

test('antiguedadDe', () => {
  assert.equal(antiguedadDe(AHORA - 10000, AHORA), 'hace menos de 1 min');
  assert.equal(antiguedadDe(AHORA - 5 * 60000, AHORA), 'hace 5 min');
  assert.equal(antiguedadDe(AHORA - 3 * HORA, AHORA), 'hace 3 h');
  assert.equal(antiguedadDe(AHORA - 24 * HORA, AHORA), 'hace 1 día');
  assert.equal(antiguedadDe(AHORA - 72 * HORA, AHORA), 'hace 3 días');
  assert.equal(antiguedadDe(AHORA + 1000, AHORA), 'hace menos de 1 min');
});

test('documentosDeLaBaja: datos, DNI (si es válido) y perfil al final', () => {
  assert.deepEqual(documentosDeLaBaja('u1', '12345678'), ['users/u1/privado/datos', 'dnis/12345678', 'users/u1']);
  assert.deepEqual(documentosDeLaBaja('u1', ''), ['users/u1/privado/datos', 'users/u1']);
  assert.deepEqual(documentosDeLaBaja('u1', '123'), ['users/u1/privado/datos', 'users/u1']);
  assert.deepEqual(documentosDeLaBaja('u1', null), ['users/u1/privado/datos', 'users/u1']);
});

test('constanciaDeBaja: solo avisoVersion y avisoEn, sin DNI, teléfono, correo ni nombre (decisión 0027)', () => {
  const datos = { dni: '12345678', telefono: '987654321', correo: 'a@b.c', nombre: 'Ana', avisoVersion: '2026-11', avisoEn: { s: 1 } };
  const c = constanciaDeBaja(datos);
  assert.deepEqual(Object.keys(c).sort(), ['avisoEn', 'avisoVersion']);
  assert.equal(c.avisoVersion, '2026-11');
  assert.deepEqual(constanciaDeBaja({ avisoVersion: 'v1' }), { avisoVersion: 'v1', avisoEn: null });
  for (const sin of [{}, { dni: '12345678' }, null, undefined]) assert.equal(constanciaDeBaja(sin), null);
  assert.ok(!JSON.stringify(c).match(/\d{9}|@/));
});
