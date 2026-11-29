import test from 'node:test';
import assert from 'node:assert/strict';
import {
  SUFIJO_MAPA, LIMITES_DIRECCION, leerDireccion, direccionUtil, yaVerificada, urlDeMapa, motivoSinAprobar, marcaDeVerificacion, coleccionDeSolicitud,
} from './direccion.js';
import { validarTelefonoDeclarado, cambioDeTelefono, esDniValido, puedeLiberarDni, textoDeTelefono, LEYENDA_TELEFONO } from './cuenta.js';

const DIR = { direccion: 'Jr. Los Pinos 123, Mz B Lt 4', referencia: 'Frente al parque', verificadaPor: '', verificadaEn: 0 };

// ───────── 027: dirección ─────────
test('la localidad del mapa vive en UNA constante y es la confirmada por el dueño', () => {
  assert.equal(SUFIJO_MAPA, 'Pacasmayo, La Libertad, Perú');
});

test('límites del contrato: dirección 10–150, referencia hasta 100', () => {
  assert.deepEqual(LIMITES_DIRECCION, { direccion: { min: 10, max: 150 }, referencia: { max: 100 } });
});

test('leerDireccion: los 4 campos, tolerante, y null si el documento no existe', () => {
  assert.equal(leerDireccion(null), null);
  assert.equal(leerDireccion(undefined), null);
  assert.equal(leerDireccion('x'), null);
  const d = leerDireccion({ direccion: 'Jr. Los Pinos 123', referencia: '', verificadaPor: 'admin1', verificadaEn: { toMillis: () => 1700000000000 } });
  assert.deepEqual(d, { direccion: 'Jr. Los Pinos 123', referencia: '', verificadaPor: 'admin1', verificadaEn: 1700000000000 });
  const vacio = leerDireccion({});
  assert.deepEqual(vacio, { direccion: '', referencia: '', verificadaPor: '', verificadaEn: 0 });
  assert.equal(leerDireccion({ direccion: 5, referencia: null }).direccion, '');
});

test('direccionUtil: al menos 10 caracteres de verdad', () => {
  assert.equal(direccionUtil(DIR), true);
  assert.equal(direccionUtil({ ...DIR, direccion: 'corta' }), false);
  assert.equal(direccionUtil({ ...DIR, direccion: '          ' }), false);
  assert.equal(direccionUtil(null), false);
});

test('yaVerificada: necesita uid y fecha', () => {
  assert.equal(yaVerificada(DIR), false);
  assert.equal(yaVerificada({ ...DIR, verificadaPor: 'admin1', verificadaEn: 5 }), true);
  assert.equal(yaVerificada({ ...DIR, verificadaPor: 'admin1' }), false);
  assert.equal(yaVerificada(null), false);
});

test('urlDeMapa: búsqueda por texto con la localidad, sin coordenadas, bien codificada', () => {
  const u = urlDeMapa('Jr. Los Pinos 123, Mz B Lt 4');
  assert.ok(u.startsWith('https://www.google.com/maps/search/?api=1&query='));
  const q = decodeURIComponent(u.split('query=')[1]);
  assert.equal(q, `Jr. Los Pinos 123, Mz B Lt 4, ${SUFIJO_MAPA}`);
  assert.doesNotMatch(u, /[0-9]+\.[0-9]+,-?[0-9]+\.[0-9]+/, 'sin coordenadas');
});

test('urlDeMapa: caracteres especiales no rompen el enlace ni inyectan parámetros', () => {
  const u = urlDeMapa('Av. "Sol" & Luna #5?x=1&y=2');
  assert.equal(u.split('&').length, 2, 'solo api=1 y query: el & del texto va codificado');
  assert.equal(decodeURIComponent(u.split('query=')[1]), `Av. "Sol" & Luna #5?x=1&y=2, ${SUFIJO_MAPA}`);
  assert.doesNotMatch(u, /[ "<>]/);
});

test('urlDeMapa: espacios sobrantes se limpian y un valor vacío no revienta', () => {
  assert.equal(decodeURIComponent(urlDeMapa('  Jr.   Sol   10  ').split('query=')[1]), `Jr. Sol 10, ${SUFIJO_MAPA}`);
  assert.ok(urlDeMapa(null).includes('query='));
});

test('motivoSinAprobar: cada caso dice por qué no se puede, y vacío cuando sí', () => {
  assert.match(motivoSinAprobar({ fase: 'cargando' }), /Cargando/);
  assert.match(motivoSinAprobar({ fase: 'error' }), /No se pudo leer la dirección/);
  assert.match(motivoSinAprobar({ fase: 'faltante' }), /Falta la dirección/);
  assert.match(motivoSinAprobar({ fase: 'faltante' }), /rechazarla/);
  assert.match(motivoSinAprobar({ fase: 'listo', direccion: { ...DIR, direccion: 'x' }, verificada: true }), /texto válido/);
  assert.match(motivoSinAprobar({ fase: 'listo', direccion: DIR, verificada: false }), /Dirección verificada en persona/);
  assert.equal(motivoSinAprobar({ fase: 'listo', direccion: DIR, verificada: true }), '');
  assert.notEqual(motivoSinAprobar({ fase: 'raro' }), '');
});

test('una verificación de antes NO basta: aunque la dirección ya tenga marca, hay que marcar la casilla de nuevo', () => {
  const antes = { ...DIR, verificadaPor: 'admin1', verificadaEn: 10 };
  assert.match(motivoSinAprobar({ fase: 'listo', direccion: antes, verificada: false }), /verificada en persona/);
});

test('marcaDeVerificacion: exactamente verificadaPor y verificadaEn', () => {
  const marca = { servidor: true };
  const m = marcaDeVerificacion('admin1', marca);
  assert.deepEqual(Object.keys(m).sort(), ['verificadaEn', 'verificadaPor']);
  assert.equal(m.verificadaPor, 'admin1');
  assert.equal(m.verificadaEn, marca);
});

test('coleccionDeSolicitud: chofer y vendedor', () => {
  assert.equal(coleccionDeSolicitud('chofer'), 'solicitudes_chofer');
  assert.equal(coleccionDeSolicitud('vendedor'), 'solicitudes_vendedor');
  assert.equal(coleccionDeSolicitud('otro'), 'solicitudes_chofer');
});

// ───────── 026: teléfono y DNI ─────────
test('teléfono: 9 dígitos que empiezan por 9, normalizado', () => {
  assert.deepEqual(validarTelefonoDeclarado('987 654-321'), { ok: true, valor: '987654321' });
  assert.deepEqual(validarTelefonoDeclarado('912345678'), { ok: true, valor: '912345678' });
});

test('teléfono: rechaza vacío, letras, largo y primer dígito, con mensaje en español', () => {
  for (const malo of ['', '   ', '98765432', '9876543210', '812345678', '98765432a', '+51987654321', null, undefined]) {
    const r = validarTelefonoDeclarado(malo);
    assert.equal(r.ok, false, String(malo));
    assert.match(r.error, /[A-Za-zÁ-ú]/);
  }
  assert.match(validarTelefonoDeclarado('812345678').error, /empezar con 9/);
  assert.match(validarTelefonoDeclarado('98765').error, /9 números/);
});

test('cambioDeTelefono: SOLO telefono (las reglas rechazan cualquier otro campo)', () => {
  assert.deepEqual(cambioDeTelefono('987654321'), { telefono: '987654321' });
  assert.deepEqual(Object.keys(cambioDeTelefono('987654321')), ['telefono']);
});

test('DNI: 8 dígitos como texto; solo se ofrece «Liberar DNI» si hay uno válido', () => {
  assert.equal(esDniValido('12345678'), true);
  for (const malo of ['1234567', '123456789', '1234567a', '', ' 12345678', 12345678, null, undefined]) assert.equal(esDniValido(malo), false, String(malo));
  assert.equal(puedeLiberarDni({ dni: '12345678' }), true);
  assert.equal(puedeLiberarDni({ dni: '' }), false);
  assert.equal(puedeLiberarDni({}), false);
  assert.equal(puedeLiberarDni(null), false);
});

test('textoDeTelefono: el número va con la leyenda «declarado, no verificado»', () => {
  assert.equal(LEYENDA_TELEFONO, 'declarado, no verificado');
  assert.equal(textoDeTelefono('987654321'), '987654321 (declarado, no verificado)');
  assert.equal(textoDeTelefono(''), 'N/A');
  assert.equal(textoDeTelefono(undefined), 'N/A');
});

// Paridad con las reglas candidatas (solo lectura; si el archivo no está —p. ej. en el repositorio público— se omite y se ve en el informe).
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
const candidata = fileURLToPath(new URL('../../../sdd/specs/026-registro-con-google/firestore.rules.candidata', import.meta.url));
test('los límites coinciden con los de las reglas candidatas', { skip: existsSync(candidata) ? false : 'no está firestore.rules.candidata en este equipo; no verificado' }, () => {
  const reglas = readFileSync(candidata, 'utf8');
  const d = /d\.direccion\.size\(\) >= (\d+) && d\.direccion\.size\(\) <= (\d+)/.exec(reglas);
  const r = /d\.referencia\.size\(\) <= (\d+)/.exec(reglas);
  assert.ok(d && r, 'no encontré los límites en las reglas');
  assert.equal(Number(d[1]), LIMITES_DIRECCION.direccion.min);
  assert.equal(Number(d[2]), LIMITES_DIRECCION.direccion.max);
  assert.equal(Number(r[1]), LIMITES_DIRECCION.referencia.max);
  assert.match(reglas, /d\.keys\(\)\.hasOnly\(\['direccion', 'referencia'\]\)/);
  assert.match(reglas, /onlyChanges\(\['verificadaPor', 'verificadaEn'\]\)/);
});
