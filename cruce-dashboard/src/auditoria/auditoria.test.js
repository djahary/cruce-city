import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { ACCIONES, CODIGOS_ACCION, etiquetaDeAccion, grupoDeAccion, accionesPorGrupo } from './acciones.js';
import {
  LIMITES, idDeEntrada, siguienteN, contadorDe, sinDatosPersonales, validarEntrada, entradaDe, sanearResumen, resumenDe,
} from './entrada.js';
import { PAGINA_AUDITORIA, entradaDeAuditoria, filtrosDe, rutaEnLenguajeSimple, nombreDeAdmin, administradoresDe } from './lectura.js';

const BASE = { accion: 'pago_aprobado', ruta: 'membresia_pagos/10000001', uidAfectado: 'ana', resumen: 'aprobado' };

// ───────── acciones ─────────
test('la lista cerrada tiene las 22 acciones del contrato, sin repetir, con etiqueta y grupo', () => {
  assert.equal(ACCIONES.length, 22);
  assert.equal(new Set(CODIGOS_ACCION).size, 22);
  for (const a of ACCIONES) { assert.match(a.etiqueta, /[A-Za-zÁ-ú]/); assert.ok(a.grupo.length > 0); assert.match(a.codigo, /^[a-z_]+$/); }
  assert.ok(CODIGOS_ACCION.includes('rol_cambiado'), 'los roles a mano sí se auditan');
  assert.ok(CODIGOS_ACCION.includes('baja_completada'));
  assert.ok(!CODIGOS_ACCION.includes('reporte_visto'), 'el «visto» no se audita');
});

test('etiquetas y grupos: código desconocido → «Acción desconocida» / «Otras»', () => {
  assert.equal(etiquetaDeAccion('dni_liberado'), 'DNI liberado');
  assert.equal(etiquetaDeAccion('borrada'), 'Acción desconocida');
  assert.equal(etiquetaDeAccion(undefined), 'Acción desconocida');
  assert.equal(grupoDeAccion('pago_aprobado'), 'Pagos');
  assert.equal(grupoDeAccion('x'), 'Otras');
});

test('accionesPorGrupo: todas las acciones, agrupadas', () => {
  const g = accionesPorGrupo();
  assert.equal(g.reduce((n, x) => n + x.acciones.length, 0), 22);
  assert.deepEqual(g.map((x) => x.grupo)[0], 'Solicitudes');
  assert.equal(g.find((x) => x.grupo === 'Cuentas').acciones.length, 7);
});

// ───────── entrada ─────────
test('id de la entrada y siguiente n', () => {
  assert.equal(idDeEntrada('admin1', 7), 'admin1_7');
  assert.equal(siguienteN(null), 1);
  assert.equal(siguienteN(undefined), 1);
  assert.equal(siguienteN({ n: 4 }), 5);
  assert.equal(siguienteN({ n: 'x' }), 1);
  assert.equal(siguienteN({ n: -3 }), 1);
});

test('contadorDe: exactamente n y ultimoEn', () => {
  const marca = { servidor: true };
  const c = contadorDe(3, marca);
  assert.deepEqual(Object.keys(c).sort(), ['n', 'ultimoEn']);
  assert.equal(c.ultimoEn, marca);
});

test('entradaDe: exactamente los 6 campos del contrato, con el campo de fecha `en`', () => {
  const marca = { servidor: true };
  const e = entradaDe(BASE, 'admin1', marca);
  assert.deepEqual(Object.keys(e).sort(), ['accion', 'adminUid', 'en', 'resumen', 'ruta', 'uidAfectado']);
  assert.equal(e.en, marca);
  assert.equal(e.adminUid, 'admin1');
  assert.equal('creadoEn' in e, false);
});

test('entradaDe: rechaza acción fuera de la lista, ruta vacía o larga, resumen largo o con teléfono/correo, y administrador vacío', () => {
  assert.throws(() => entradaDe({ ...BASE, accion: 'otra' }, 'a', 1), /lista del registro/);
  assert.throws(() => entradaDe({ ...BASE, ruta: '' }, 'a', 1), /ruta/);
  assert.throws(() => entradaDe({ ...BASE, ruta: 'x'.repeat(201) }, 'a', 1), /ruta/);
  assert.throws(() => entradaDe({ ...BASE, uidAfectado: 'u'.repeat(129) }, 'a', 1), /vecino/);
  assert.throws(() => entradaDe({ ...BASE, resumen: 'r'.repeat(201) }, 'a', 1), /resumen/);
  assert.throws(() => entradaDe({ ...BASE, resumen: 'llamó al 987654321' }, 'a', 1), /teléfonos/);
  assert.throws(() => entradaDe({ ...BASE, resumen: 'escribió a x@y.com' }, 'a', 1), /correos/);
  assert.throws(() => entradaDe(BASE, '', 1), /administrador/);
  assert.equal(entradaDe({ ...BASE, uidAfectado: '', ruta: 'x'.repeat(200), resumen: '' }, 'a', 1).uidAfectado, '', 'límites: vacío y 200 valen');
});

test('límites del contrato', () => {
  assert.deepEqual(LIMITES, { ruta: { min: 1, max: 200 }, uidAfectado: { max: 128 }, resumen: { max: 200 } });
});

test('sinDatosPersonales: 9 dígitos (con espacios o guiones) o una arroba lo impiden; 8 dígitos no', () => {
  assert.equal(sinDatosPersonales('aprobado'), true);
  assert.equal(sinDatosPersonales('operación 12345678'), true);
  assert.equal(sinDatosPersonales('987 654 321'), false);
  assert.equal(sinDatosPersonales('987-654-321'), false);
  assert.equal(sinDatosPersonales('a@b'), false);
  assert.equal(sinDatosPersonales(null), true);
});

test('sanearResumen: quita arrobas y números largos y recorta', () => {
  assert.equal(sanearResumen('hola a@b.com'), 'hola a b.com');
  assert.ok(!/\d{9}/.test(sanearResumen('tel 987 654 321 fin')));
  assert.equal([...sanearResumen('x'.repeat(500))].length, 200);
  assert.equal(sanearResumen(null), '');
});

test('resumenDe: cada acción de la lista da un resumen válido y SIN datos personales (con datos de prueba peligrosos)', () => {
  const peligrosos = { dias: 30, rol: 'esVendedor', valor: true, versionCode: 26112601, que: 'publicación de 987654321 y a@b.com', telefono: '987654321', dni: '12345678', direccion: 'Jr. Los Pinos 123', motivo: 'llámame al 987654321' };
  for (const a of CODIGOS_ACCION) {
    const r = resumenDe(a, peligrosos);
    assert.ok(r.length > 0 && r.length <= 200, a);
    assert.equal(sinDatosPersonales(r), true, `${a}: ${r}`);
    assert.doesNotMatch(r, /987|12345678|Pinos|llámame/, a);
    assert.equal(validarEntrada({ ...BASE, accion: a, resumen: r }).ok, true, a);
  }
  assert.equal(resumenDe('membresia_ajustada', { dias: -5 }), '-5 día(s)');
  assert.equal(resumenDe('membresia_ajustada', { dias: 30 }), '+30 día(s)');
  assert.equal(resumenDe('rol_cambiado', { rol: 'esChofer', valor: false }), 'chofer: quitado');
  assert.equal(resumenDe('version_publicada', { versionCode: 26112601 }), 'versión 26112601');
  assert.equal(resumenDe('inventada'), '');
});

// ───────── lectura ─────────
test('entradaDeAuditoria: lee `en`, tolerante con datos incompletos', () => {
  const e = entradaDeAuditoria('a_1', { ...BASE, adminUid: 'a', en: { toMillis: () => 1700000000000 } });
  assert.equal(e.en, 1700000000000);
  assert.equal(e.id, 'a_1');
  const v = entradaDeAuditoria('a_2', null);
  assert.deepEqual(v, { id: 'a_2', adminUid: '', accion: '', ruta: '', uidAfectado: '', resumen: '', en: 0 });
  assert.equal(entradaDeAuditoria('a_3', { accion: 5 }).accion, '');
});

test('filtrosDe: cada combinación pide el índice que dice el contrato (siempre `en` descendente)', () => {
  assert.deepEqual(filtrosDe(), { donde: [], orden: ['en', 'desc'], indice: null });
  assert.deepEqual(filtrosDe({ admin: 'a1' }).donde, [['adminUid', 'a1']]);
  assert.equal(filtrosDe({ admin: 'a1' }).indice, 'adminUid + en');
  assert.equal(filtrosDe({ accion: 'dni_liberado' }).indice, 'accion + en');
  const ambos = filtrosDe({ admin: 'a1', accion: 'dni_liberado' });
  assert.deepEqual(ambos.donde, [['adminUid', 'a1'], ['accion', 'dni_liberado']]);
  assert.equal(ambos.indice, 'adminUid + accion + en');
  assert.deepEqual(filtrosDe({ admin: 'todos', accion: 'inventada' }).donde, [], 'una acción que no es de la lista se ignora');
  assert.equal(PAGINA_AUDITORIA, 20);
});

test('rutaEnLenguajeSimple: nombre simple, id corto y el DNI nunca', () => {
  assert.equal(rutaEnLenguajeSimple('solicitudes_chofer/abcdefghijklmnop'), 'Solicitud de chofer (abcdefgh…)');
  assert.equal(rutaEnLenguajeSimple('membresia_pagos/10000001'), 'Pago de membresía (10000001)');
  assert.equal(rutaEnLenguajeSimple('dnis/12345678'), 'DNI');
  assert.equal(rutaEnLenguajeSimple('appConfig/version'), 'Configuración (version)');
  assert.equal(rutaEnLenguajeSimple('cosa_rara/x'), 'cosa_rara (x)');
  assert.equal(rutaEnLenguajeSimple(''), 'Documento');
  assert.equal(rutaEnLenguajeSimple(null), 'Documento');
});

test('nombreDeAdmin y administradoresDe', () => {
  assert.equal(nombreDeAdmin('adminuid1234567', { adminuid1234567: 'Rosa' }), 'Rosa');
  assert.equal(nombreDeAdmin('adminuid1234567', {}), 'adminuid…');
  assert.equal(nombreDeAdmin('corto', {}), 'corto');
  assert.equal(nombreDeAdmin('', {}), 'desconocido');
  assert.deepEqual(administradoresDe([{ adminUid: 'a' }, { adminUid: 'b' }, { adminUid: 'a' }, { adminUid: '' }]), ['a', 'b']);
});

// ───────── paridad con las reglas candidatas (solo lectura; se omite visiblemente si no están) ─────────
const CANDIDATA = fileURLToPath(new URL('../../../sdd/specs/026-registro-con-google/firestore.rules.candidata', import.meta.url));
test('la lista de acciones y los límites coinciden con las reglas candidatas', { skip: existsSync(CANDIDATA) ? false : 'no está firestore.rules.candidata en este equipo; no verificado' }, () => {
  const reglas = readFileSync(CANDIDATA, 'utf8');
  const m = /function accionesAuditoria\(\) \{\s*return \[([^\]]+)\]/.exec(reglas);
  assert.ok(m, 'no encontré accionesAuditoria() en las reglas');
  const enReglas = [...m[1].matchAll(/'([a-z_]+)'/g)].map((x) => x[1]);
  assert.deepEqual([...enReglas].sort(), [...CODIGOS_ACCION].sort());
  assert.match(reglas, /\.data\.get\('en', null\) == request\.time/);
  assert.match(reglas, /d\.keys\(\)\.hasOnly\(\['adminUid', 'accion', 'ruta', 'uidAfectado', 'resumen', 'en'\]\)/);
  assert.match(reglas, /d\.ruta\.size\(\) >= 1 && d\.ruta\.size\(\) <= 200/);
  assert.match(reglas, /d\.uidAfectado\.size\(\) <= 128/);
  assert.match(reglas, /d\.resumen\.size\(\) <= 200/);
});
