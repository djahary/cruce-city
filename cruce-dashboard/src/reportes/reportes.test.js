import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { CATEGORIAS, CODIGOS_CATEGORIA, etiquetaDeCategoria } from './categorias.js';
import { ESTADOS, etiquetaDeEstado, tonoDeEstado, siguientesEstados, cambioDeEstado } from './estados.js';
import { nombreDeAndroid, androidCompleto } from './android.js';
import { reporteDe, resumenDe, capturaComoImagen, nombreParaAbrir } from './lectura.js';
import { consultaDe, mensajeVacio, PESTANAS, FILTROS_INICIALES } from './filtros.js';
import { textoDeContador, textoAccesibleDeContador, debeRecontar, RECONTAR_CADA_MS } from './contador.js';

// ───────── categorías ─────────
test('categorías: las 7 del contrato, con su nombre en español', () => {
  assert.deepEqual(CODIGOS_CATEGORIA, ['instalacion_actualizacion', 'iniciar_sesion', 'membresia', 'tienda', 'itaxi', 'comunidad', 'otra']);
  assert.equal(CATEGORIAS.length, 7);
  assert.equal(etiquetaDeCategoria('instalacion_actualizacion'), 'Instalación o actualización');
  assert.equal(etiquetaDeCategoria('iniciar_sesion'), 'Iniciar sesión');
  assert.equal(etiquetaDeCategoria('membresia'), 'Membresía');
  assert.equal(etiquetaDeCategoria('itaxi'), 'iTaxi');
});

test('categorías: un código desconocido, vacío o que no es texto se muestra como «Otra»', () => {
  for (const x of ['cerrado', '', 'TIENDA', null, undefined, 5]) assert.equal(etiquetaDeCategoria(x), 'Otra', String(x));
});

test('categorías: coinciden con las de las reglas (firestore.rules, solo lectura)', () => {
  const ruta = fileURLToPath(new URL('../../../firestore.rules', import.meta.url));
  if (!existsSync(ruta)) return;
  const m = /d\.categoria in \[([^\]]+)\]/.exec(readFileSync(ruta, 'utf8'));
  assert.ok(m, 'no encontré la lista de categorías en las reglas');
  const enReglas = [...m[1].matchAll(/'([a-z_]+)'/g)].map((x) => x[1]);
  assert.deepEqual([...enReglas].sort(), [...CODIGOS_CATEGORIA].sort());
});

// ───────── estados ─────────
test('estados: nuevo → visto → resuelto, con su nombre y su tono', () => {
  assert.deepEqual(ESTADOS, ['nuevo', 'visto', 'resuelto']);
  assert.equal(etiquetaDeEstado('nuevo'), 'Nuevo');
  assert.equal(etiquetaDeEstado('resuelto'), 'Resuelto');
  assert.equal(etiquetaDeEstado('x'), 'Desconocido');
  assert.equal(tonoDeEstado('nuevo'), 'accent');
  assert.equal(tonoDeEstado('visto'), 'info');
  assert.equal(tonoDeEstado('resuelto'), 'success');
  assert.equal(tonoDeEstado('x'), 'neutral');
});

test('siguientesEstados: solo hacia adelante, sin repetir; el salto nuevo → resuelto vale', () => {
  assert.deepEqual(siguientesEstados('nuevo'), ['visto', 'resuelto']);
  assert.deepEqual(siguientesEstados('visto'), ['resuelto']);
  assert.deepEqual(siguientesEstados('resuelto'), []);
  assert.deepEqual(siguientesEstados('cerrado'), []);
  assert.deepEqual(siguientesEstados(undefined), []);
});

test('cambioDeEstado: exactamente estado, actualizadoEn y actualizadoPor', () => {
  const marca = { marca: 'servidor' };
  const c = cambioDeEstado('visto', 'admin1', marca);
  assert.deepEqual(Object.keys(c).sort(), ['actualizadoEn', 'actualizadoPor', 'estado']);
  assert.equal(c.estado, 'visto');
  assert.equal(c.actualizadoPor, 'admin1');
  assert.equal(c.actualizadoEn, marca);
});

// Paridad con las reglas: los casos de estado del admin de functions/test/reportes.cases.js (si hay dependencias de functions/).
const requerir = createRequire(import.meta.url);
let cases = null;
try {
  createRequire(new URL('../../../functions/test/x.js', import.meta.url))('firebase/compat/firestore');
  cases = requerir('../../../functions/test/reportes.cases.js');
} catch (e) { if (e.code !== 'MODULE_NOT_FOUND') throw e; }

test('paridad con las reglas: cada cambio de estado del admin da el mismo veredicto que siguientesEstados', { skip: cases ? false : 'faltan las dependencias de functions/ (npm ci); no verificado' }, () => {
  const delAdmin = cases.casos.filter(([, , quien, op, ruta, datos]) => quien === 'admin' && op === 'update' && ruta === 'reportes_app/r0'
    && datos && Object.keys(datos).sort().join() === 'actualizadoEn,actualizadoPor,estado'
    && datos.actualizadoPor === 'admin1' && !(datos.actualizadoEn instanceof Date) && typeof datos.estado === 'string');
  assert.ok(delAdmin.length >= 6, `se esperaban los casos de estado, hay ${delAdmin.length}`);
  const distintos = [];
  for (const [, descripcion, , , , datos, esperado, previo] of delAdmin) {
    const antes = previo['reportes_app/r0'].estado;
    const mio = siguientesEstados(antes).includes(datos.estado) ? 'ok' : 'no';
    if (mio !== esperado) distintos.push(`${descripcion}: reglas=${esperado}, panel=${mio}`);
  }
  assert.deepEqual(distintos, []);
});

test('paridad: los 11 campos del reporte son los del contrato', { skip: cases ? false : 'faltan las dependencias de functions/; no verificado' }, () => {
  const r = reporteDe('r1', {});
  for (const campo of cases.CAMPOS) assert.ok(campo in r, campo);
});

// ───────── Android ─────────
test('nombreDeAndroid: del 21 al 36, «API n» fuera del cuadro y texto neutro sin número', () => {
  assert.equal(nombreDeAndroid(21), 'Android 5.0');
  assert.equal(nombreDeAndroid(28), 'Android 9');
  assert.equal(nombreDeAndroid(31), 'Android 12');
  assert.equal(nombreDeAndroid(32), 'Android 12L');
  assert.equal(nombreDeAndroid(34), 'Android 14');
  assert.equal(nombreDeAndroid(36), 'Android 16');
  assert.equal(nombreDeAndroid(99), 'API 99');
  assert.equal(nombreDeAndroid(20), 'API 20');
  assert.equal(nombreDeAndroid(undefined), 'Android desconocido');
  assert.equal(nombreDeAndroid('34'), 'Android desconocido');
});

test('androidCompleto: «Android 14 (API 34)» o solo «API 99»', () => {
  assert.equal(androidCompleto(34), 'Android 14 (API 34)');
  assert.equal(androidCompleto(99), 'API 99');
});

// ───────── lectura ─────────
const DATOS = {
  uid: 'alice', nombre: 'Alice', categoria: 'tienda', descripcion: 'No me carga la lista.', appVersionName: '1.1', appVersionCode: 26112501,
  androidSdk: 34, modelo: 'Samsung SM-A135M', tieneCaptura: true, estado: 'nuevo', creadoEn: { toMillis: () => 1700000000000 },
};

test('reporteDe: los 11 campos, con la fecha en milisegundos', () => {
  const r = reporteDe('r1', DATOS);
  assert.equal(r.id, 'r1');
  assert.equal(r.nombre, 'Alice');
  assert.equal(r.creadoEn, 1700000000000);
  assert.equal(r.tieneCaptura, true);
  assert.equal(r.actualizadoEn, 0);
  assert.equal(r.androidSdk, 34);
});

test('reporteDe: con datos faltantes o de otro tipo no rompe', () => {
  const r = reporteDe('r2', { nombre: 5, appVersionCode: '26112501', tieneCaptura: 'si', creadoEn: null, categoria: null });
  assert.equal(r.nombre, '');
  assert.equal(r.appVersionCode, 0);
  assert.equal(r.tieneCaptura, false);
  assert.equal(r.creadoEn, 0);
  assert.equal(reporteDe('r3').descripcion, '');
  assert.equal(reporteDe('r4', undefined).estado, '');
  assert.equal(reporteDe('r5', null).estado, '');
});

test('reporteDe: lee también los campos de gestión tras el primer cambio', () => {
  const r = reporteDe('r1', { ...DATOS, estado: 'visto', actualizadoEn: new Date(1700000100000), actualizadoPor: 'admin1' });
  assert.equal(r.actualizadoEn, 1700000100000);
  assert.equal(r.actualizadoPor, 'admin1');
});

test('resumenDe: una línea y corta en 80 con «…»', () => {
  assert.equal(resumenDe('Hola  mundo\n\nlinea'), 'Hola mundo linea');
  assert.equal(resumenDe('a'.repeat(80)), 'a'.repeat(80));
  assert.equal(resumenDe('a'.repeat(81)), `${'a'.repeat(80)}…`);
  assert.equal(resumenDe('😀'.repeat(81), 80), `${'😀'.repeat(80)}…`);
  assert.equal(resumenDe(null), '');
  assert.equal(resumenDe('x'.repeat(30), 10), `${'x'.repeat(10)}…`);
});

test('capturaComoImagen: con prefijo, sin prefijo (JPEG, PNG, WebP) y basura', () => {
  assert.equal(capturaComoImagen('data:image/png;base64,iVBORw0KGgo='), 'data:image/png;base64,iVBORw0KGgo=');
  assert.equal(capturaComoImagen('/9j/4AAQSkZJRg=='), 'data:image/jpeg;base64,/9j/4AAQSkZJRg==');
  assert.equal(capturaComoImagen('iVBORw0KGgo='), 'data:image/png;base64,iVBORw0KGgo=');
  assert.equal(capturaComoImagen('UklGRiQAAABXRUJQ'), 'data:image/webp;base64,UklGRiQAAABXRUJQ');
});

test('capturaComoImagen: rechaza lo que no es una imagen en base64', () => {
  for (const malo of ['', '   ', null, undefined, 5, 'esto no es base64!', 'AAAA', '<img src=x onerror=alert(1)>', 'data:text/html;base64,PGh0bWw+',
    'data:image/svg+xml;base64,PHN2Zz4=', 'data:image/png;base64,<script>', 'javascript:alert(1)']) {
    assert.equal(capturaComoImagen(malo), null, String(malo));
  }
});

test('nombreParaAbrir: con y sin nombre', () => {
  assert.equal(nombreParaAbrir({ nombre: 'Ana Quispe' }), 'Abrir el reporte de Ana Quispe');
  assert.equal(nombreParaAbrir({ nombre: '' }), 'Abrir el reporte de un vecino');
});

// ───────── filtros ─────────
test('consultaDe: cada combinación pide el índice que dice el plan (§3.2)', () => {
  assert.deepEqual(consultaDe({ estado: 'todos', categoria: 'todas' }), { donde: [], orden: ['creadoEn', 'desc'], indice: null });
  assert.deepEqual(consultaDe({ estado: 'nuevo', categoria: 'todas' }), { donde: [['estado', 'nuevo']], orden: ['creadoEn', 'desc'], indice: 'estado + creadoEn' });
  assert.deepEqual(consultaDe({ estado: 'todos', categoria: 'tienda' }), { donde: [['categoria', 'tienda']], orden: ['creadoEn', 'desc'], indice: 'categoria + creadoEn' });
  const ambos = consultaDe({ estado: 'resuelto', categoria: 'itaxi' });
  assert.deepEqual(ambos.donde, [['estado', 'resuelto'], ['categoria', 'itaxi']]);
  assert.equal(ambos.indice, 'estado + categoria + creadoEn');
});

test('consultaDe: valores que no son del contrato se ignoran; sin argumentos = todo', () => {
  assert.deepEqual(consultaDe({ estado: 'cerrado', categoria: 'xyz' }).donde, []);
  assert.deepEqual(consultaDe().donde, []);
  assert.deepEqual(consultaDe({}).donde, []);
  for (const c of CODIGOS_CATEGORIA) assert.deepEqual(consultaDe({ categoria: c }).donde, [['categoria', c]]);
});

test('filtros: pestañas y valores iniciales (Nuevos por omisión)', () => {
  assert.deepEqual(PESTANAS.map((p) => p.id), ['nuevo', 'visto', 'resuelto', 'todos']);
  assert.deepEqual(PESTANAS.map((p) => p.texto), ['Nuevos', 'Vistos', 'Resueltos', 'Todos']);
  assert.deepEqual(FILTROS_INICIALES, { estado: 'nuevo', categoria: 'todas' });
});

test('mensajeVacio: distinto por filtro', () => {
  assert.equal(mensajeVacio({ estado: 'nuevo', categoria: 'todas' }), 'No hay reportes nuevos.');
  assert.equal(mensajeVacio({ estado: 'nuevo', categoria: 'tienda' }), 'No hay reportes nuevos de esa categoría.');
  assert.equal(mensajeVacio({ estado: 'visto', categoria: 'todas' }), 'No hay reportes vistos.');
  assert.equal(mensajeVacio({ estado: 'resuelto', categoria: 'otra' }), 'No hay reportes resueltos de esa categoría.');
  assert.equal(mensajeVacio({ estado: 'todos', categoria: 'todas' }), 'Todavía no hay reportes.');
  assert.equal(mensajeVacio({ estado: 'todos', categoria: 'itaxi' }), 'Todavía no hay reportes de esa categoría.');
});

// ───────── contador ─────────
test('textoDeContador: vacío, número y «99+»', () => {
  assert.equal(textoDeContador(0), '');
  assert.equal(textoDeContador(1), '1');
  assert.equal(textoDeContador(99), '99');
  assert.equal(textoDeContador(100), '99+');
  assert.equal(textoDeContador(5000), '99+');
  for (const x of [-1, 2.5, '3', null, undefined, NaN]) assert.equal(textoDeContador(x), '', String(x));
});

test('textoAccesibleDeContador: singular, plural y «Más de 99»', () => {
  assert.equal(textoAccesibleDeContador(1), '1 reporte nuevo');
  assert.equal(textoAccesibleDeContador(3), '3 reportes nuevos');
  assert.equal(textoAccesibleDeContador(100), 'Más de 99 reportes nuevos');
  assert.equal(textoAccesibleDeContador(0), '');
  assert.equal(textoAccesibleDeContador(null), '');
});

test('debeRecontar: sin cuenta previa o tras 5 minutos; con el reloj atrasado también', () => {
  assert.equal(RECONTAR_CADA_MS, 300000);
  assert.equal(debeRecontar(0, 1000), true);
  assert.equal(debeRecontar(null, 1000), true);
  assert.equal(debeRecontar(1000, 1000 + 299999), false);
  assert.equal(debeRecontar(1000, 1000 + 300000), true);
  assert.equal(debeRecontar(5000, 1000), true);
});
