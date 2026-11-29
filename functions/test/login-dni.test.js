// Prueba del helper aCorreo del panel web (spec 009, S2): DNI de 8 dígitos -> DNI@cruceapp.pe, o correo normal.
const { test } = require('node:test');
const assert = require('node:assert');
const path = require('node:path');
const { pathToFileURL } = require('node:url');

const ruta = pathToFileURL(path.join(__dirname, '..', '..', 'cruce-dashboard', 'src', 'firebase', 'aCorreo.js')).href;

test('un DNI de 8 dígitos se convierte en DNI@cruceapp.pe', async () => {
  const { aCorreo } = await import(ruta);
  assert.deepStrictEqual(aCorreo('12345678'), { correo: '12345678@cruceapp.pe' });
  assert.deepStrictEqual(aCorreo('  12345678 '), { correo: '12345678@cruceapp.pe' });
});

test('un correo normal se deja igual', async () => {
  const { aCorreo } = await import(ruta);
  assert.deepStrictEqual(aCorreo(' persona@ejemplo.com '), { correo: 'persona@ejemplo.com' });
});

test('números con otra longitud, vacío o mal formado dan un mensaje claro', async () => {
  const { aCorreo } = await import(ruta);
  for (const malo of ['1234567', '123456789', '', '   ', 'abc', 'a@b', 'a b@c.com']) {
    const r = aCorreo(malo);
    assert.ok(r.error && !r.correo, `debería rechazar "${malo}"`);
  }
  assert.match(aCorreo('1234567').error, /8 dígitos/);
});
