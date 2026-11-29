import test from 'node:test';
import assert from 'node:assert/strict';
import { indexarPrivados, unirConPrivados, leerIdentidad, identidadCompleta } from './indice.js';

test('indexarPrivados: agrupa por uid y toma solo dni y telefono del documento "datos"', () => {
  const r = indexarPrivados([
    { uid: 'ana', id: 'datos', data: { dni: '11111111', telefono: '911111111', extra: 'x' } },
    { uid: 'beto', id: 'datos', data: { dni: '22222222', telefono: '922222222' } },
  ]);
  assert.deepEqual(r, {
    ana: { dni: '11111111', telefono: '911111111' },
    beto: { dni: '22222222', telefono: '922222222' },
  });
});

test('indexarPrivados: ignora otros documentos de "privado", entradas sin dueño y valores que no son texto', () => {
  const r = indexarPrivados([
    { uid: 'ana', id: 'otro', data: { dni: '1', telefono: '2' } },
    { uid: undefined, id: 'datos', data: { dni: '1', telefono: '2' } },
    { uid: 'cai', id: 'datos', data: { dni: 12345678, telefono: null } },
    null,
  ]);
  assert.deepEqual(r, { cai: { dni: '', telefono: '' } });
});

test('indexarPrivados: entrada vacía o nula da objeto vacío', () => {
  assert.deepEqual(indexarPrivados([]), {});
  assert.deepEqual(indexarPrivados(undefined), {});
});

test('unirConPrivados: añade dni y telefono; sin datos privados quedan vacíos; conserva el perfil', () => {
  const r = unirConPrivados(
    [{ id: 'ana', nombre: 'Ana', esVendedor: true }, { id: 'sin', nombre: 'Sin datos' }],
    { ana: { dni: '11111111', telefono: '911111111' } },
  );
  assert.deepEqual(r[0], { id: 'ana', nombre: 'Ana', esVendedor: true, dni: '11111111', telefono: '911111111' });
  assert.deepEqual(r[1], { id: 'sin', nombre: 'Sin datos', dni: '', telefono: '' });
});

test('unirConPrivados: no usa el dni/telefono antiguo del perfil (sin lectura del campo antiguo)', () => {
  const r = unirConPrivados([{ id: 'viejo', nombre: 'Viejo', dni: '99999999', telefono: '999999999' }], {});
  assert.equal(r[0].dni, '');
  assert.equal(r[0].telefono, '');
});

test('leerIdentidad: solo los 3 campos del contrato; null si el documento no existe', () => {
  assert.equal(leerIdentidad(undefined), null);
  assert.deepEqual(leerIdentidad({ dni: '1', fotoDni: 'a', fotoLicencia: 'b', basura: 'z' }), { dni: '1', fotoDni: 'a', fotoLicencia: 'b' });
});

test('identidadCompleta: exige dni y las dos fotos', () => {
  assert.equal(identidadCompleta(null), false);
  assert.equal(identidadCompleta({ dni: '1', fotoDni: 'a', fotoLicencia: '' }), false);
  assert.equal(identidadCompleta({ dni: '1', fotoDni: 'a', fotoLicencia: 'b' }), true);
});
