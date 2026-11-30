// Pruebas de la validación del Directorio. Se corren con `npm test` (node --test, sin dependencias).
import test from 'node:test';
import assert from 'node:assert/strict';
import {
  LARGO_MAX, normalizarCelular, validarTexto, validarCelular, validarCelularOpcional, validarAutoridad, validarLider,
} from './validacion.js';

test('texto: acepta y recorta espacios sobrantes', () => {
  assert.deepEqual(validarTexto('  Teniente Gobernador  ', 'el cargo'), { ok: true, valor: 'Teniente Gobernador' });
});

test('texto: vacío, solo espacios y undefined/null se rechazan', () => {
  for (const v of ['', '   ', '\t\n', undefined, null]) {
    const r = validarTexto(v, 'el cargo');
    assert.equal(r.ok, false, `debería rechazar ${JSON.stringify(v)}`);
    assert.match(r.error, /Escribe el cargo/);
  }
});

test('texto: límites 2 y 80 caracteres (después de recortar)', () => {
  assert.equal(validarTexto('A', 'el cargo').ok, false);
  assert.equal(validarTexto(' A ', 'el cargo').ok, false, 'un solo carácter con espacios no cuenta');
  assert.equal(validarTexto('Ab', 'el cargo').ok, true);
  assert.equal(validarTexto('a'.repeat(LARGO_MAX), 'el cargo').ok, true);
  const largo = validarTexto('a'.repeat(LARGO_MAX + 1), 'el cargo');
  assert.equal(largo.ok, false);
  assert.match(largo.error, /máximo 80/);
  assert.equal(validarTexto(`  ${'a'.repeat(LARGO_MAX)}  `, 'el cargo').ok, true, 'los espacios de los lados no cuentan');
});

test('texto: conserva tildes y eñes', () => {
  assert.equal(validarTexto('Jirón Los Pinos Ñandú', 'la calle').valor, 'Jirón Los Pinos Ñandú');
});

test('normalizarCelular: quita espacios y guiones, nada más', () => {
  assert.equal(normalizarCelular(' 987 654-321 '), '987654321');
  assert.equal(normalizarCelular('987-654-321'), '987654321');
  assert.equal(normalizarCelular(undefined), '');
  assert.equal(normalizarCelular('+51987654321'), '+51987654321');
});

test('celular: válido, con espacios y guiones se normaliza', () => {
  assert.deepEqual(validarCelular('987654321'), { ok: true, valor: '987654321' });
  assert.deepEqual(validarCelular('987 654 321'), { ok: true, valor: '987654321' });
  assert.deepEqual(validarCelular(' 987-654-321 '), { ok: true, valor: '987654321' });
  assert.equal(validarCelular('900000000').ok, true);
});

test('celular: vacío, 8 y 10 dígitos, no empieza por 9, letras y signos se rechazan', () => {
  assert.match(validarCelular('').error, /Escribe el número/);
  assert.match(validarCelular('   ').error, /Escribe el número/);
  assert.match(validarCelular('98765432').error, /9 números/);
  assert.match(validarCelular('9876543210').error, /9 números/);
  assert.match(validarCelular('187654321').error, /empezar con 9/);
  assert.match(validarCelular('087654321').error, /empezar con 9/);
  assert.match(validarCelular('98765432a').error, /solo números/);
  assert.match(validarCelular('+51987654321').error, /solo números/);
  assert.match(validarCelular('987.654.321').error, /solo números/);
  assert.match(validarCelular('９８７６５４３２１').error, /solo números/, 'dígitos de ancho completo no valen');
});

test('autoridad: devuelve solo los campos del contrato, ya normalizados (el celular es opcional)', () => {
  const r = validarAutoridad({ cargo: ' Alcalde ', nombreApellido: ' Juan Pérez ', extra: 'x' });
  assert.equal(r.ok, true);
  assert.deepEqual(r.valores, { cargo: 'Alcalde', nombreApellido: 'Juan Pérez' });
  assert.equal('celular' in r.valores, false, 'sin celular no hay campo (nunca "")');
  assert.deepEqual(r.errores, {});
});

test('autoridad con celular (decisión 0033): se normaliza y se incluye', () => {
  const r = validarAutoridad({ cargo: 'Alcalde', nombreApellido: 'Juan Pérez', celular: ' 987 654-321 ', extra: 'x' });
  assert.equal(r.ok, true);
  assert.deepEqual(r.valores, { cargo: 'Alcalde', nombreApellido: 'Juan Pérez', celular: '987654321' });
});

test('autoridad: celular vacío, solo espacios o guiones = sin campo; undefined y null también', () => {
  for (const v of ['', '   ', ' - ', undefined, null]) {
    const r = validarAutoridad({ cargo: 'Alcalde', nombreApellido: 'Juan Pérez', celular: v });
    assert.equal(r.ok, true, JSON.stringify(v));
    assert.equal('celular' in r.valores, false, JSON.stringify(v));
  }
});

test('autoridad: celular mal escrito se rechaza con la misma regla de los líderes (8 dígitos, no empieza con 9, letras)', () => {
  for (const [v, patron] of [['98765432', /9 números/], ['9876543210', /9 números/], ['887654321', /empezar con 9/], ['98765432a', /solo números/], ['+51987654321', /solo números/]]) {
    const r = validarAutoridad({ cargo: 'Alcalde', nombreApellido: 'Juan Pérez', celular: v });
    assert.equal(r.ok, false, v);
    assert.match(r.errores.celular, patron, v);
    assert.deepEqual(Object.keys(r.errores), ['celular']);
  }
});

test('validarCelularOpcional: vacío = ok sin valor; con texto delega en validarCelular', () => {
  assert.deepEqual(validarCelularOpcional(''), { ok: true, valor: undefined });
  assert.deepEqual(validarCelularOpcional('987654321'), { ok: true, valor: '987654321' });
  assert.equal(validarCelularOpcional('12').ok, false);
});

test('autoridad: un error por campo', () => {
  const r = validarAutoridad({ cargo: '', nombreApellido: 'x' });
  assert.equal(r.ok, false);
  assert.deepEqual(Object.keys(r.errores).sort(), ['cargo', 'nombreApellido']);
  assert.deepEqual(r.valores, {});
});

test('autoridad: sin datos no revienta', () => {
  assert.equal(validarAutoridad(undefined).ok, false);
  assert.equal(validarAutoridad({}).ok, false);
});

test('líder: válido, con celular normalizado y solo los 3 campos del contrato', () => {
  const r = validarLider({ calle: ' Calle Lima ', nombreApellido: 'María Vargas', celular: '987 654 321', otro: 1 });
  assert.equal(r.ok, true);
  assert.deepEqual(r.valores, { calle: 'Calle Lima', nombreApellido: 'María Vargas', celular: '987654321' });
});

test('líder: errores independientes por campo', () => {
  const r = validarLider({ calle: 'Calle Lima', nombreApellido: '', celular: '12345' });
  assert.equal(r.ok, false);
  assert.deepEqual(Object.keys(r.errores).sort(), ['celular', 'nombreApellido']);
  assert.deepEqual(r.valores, { calle: 'Calle Lima' });
});
