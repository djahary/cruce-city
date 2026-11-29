import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { ESTADO_BAJA, camposDePagoResuelto, camposDeSolicitud, planDeBajaDeRol, resuelveSolicitud } from './resolucion.js';

const MARCA = { servidor: true }; // en el panel es `serverTimestamp()`; aquí solo importa que se copie tal cual

test('resuelveSolicitud: Rechazado o Baja, sin importar mayúsculas (como las reglas)', () => {
  for (const e of ['Rechazado', 'rechazado', 'RECHAZADO', 'Baja', 'baja']) assert.equal(resuelveSolicitud(e), true, e);
  for (const e of ['Aprobado', 'Pendiente', 'pendiente', '', null, undefined]) assert.equal(resuelveSolicitud(e), false, String(e));
});

test('camposDeSolicitud: Rechazado y Baja llevan resueltoEn; Aprobado no', () => {
  assert.deepEqual(camposDeSolicitud('Rechazado', MARCA), { estado: 'Rechazado', resueltoEn: MARCA });
  assert.deepEqual(camposDeSolicitud(ESTADO_BAJA, MARCA), { estado: 'Baja', resueltoEn: MARCA });
  assert.deepEqual(camposDeSolicitud('Aprobado', MARCA), { estado: 'Aprobado' });
});

test('camposDePagoResuelto: Aprobado y Rechazado llevan resueltoEn y conservan sus campos; otro estado no vale', () => {
  const aprobado = camposDePagoResuelto({ estado: 'Aprobado', reciboNumero: 7 }, MARCA);
  assert.deepEqual(aprobado, { estado: 'Aprobado', reciboNumero: 7, resueltoEn: MARCA });
  assert.deepEqual(camposDePagoResuelto({ estado: 'Rechazado', motivo: 'no se lee' }, MARCA), { estado: 'Rechazado', motivo: 'no se lee', resueltoEn: MARCA });
  assert.throws(() => camposDePagoResuelto({ estado: 'Pendiente' }, MARCA), /Aprobado o Rechazado/);
  assert.throws(() => camposDePagoResuelto({}, MARCA), /Aprobado o Rechazado/);
});

test('planDeBajaDeRol: el perfil pierde el rol y la solicitud viva pasa a Baja con resueltoEn', () => {
  assert.deepEqual(planDeBajaDeRol('esChofer', { estado: 'Aprobado' }, MARCA), { perfil: { esChofer: false }, solicitud: { estado: 'Baja', resueltoEn: MARCA } });
  assert.deepEqual(planDeBajaDeRol('esVendedor', { estado: 'Pendiente' }, MARCA).solicitud, { estado: 'Baja', resueltoEn: MARCA });
});

test('planDeBajaDeRol: sin solicitud, o ya rechazada o en baja, no se toca (conserva su fecha original)', () => {
  assert.equal(planDeBajaDeRol('esChofer', null, MARCA).solicitud, null);
  assert.equal(planDeBajaDeRol('esVendedor', { estado: 'Rechazado' }, MARCA).solicitud, null);
  assert.equal(planDeBajaDeRol('esVendedor', { estado: 'baja' }, MARCA).solicitud, null);
  assert.deepEqual(planDeBajaDeRol('esVendedor', null, MARCA).perfil, { esVendedor: false });
  assert.throws(() => planDeBajaDeRol('esAdmin', null, MARCA), /Rol desconocido/);
});

// ───────── paridad con las reglas candidatas (solo lectura; se omite visiblemente si no están) ─────────
const CANDIDATA = fileURLToPath(new URL('../../../sdd/specs/026-registro-con-google/firestore.rules.candidata', import.meta.url));
test('lo que escribe el panel cabe en lo que aceptan las reglas candidatas (spec 031)', { skip: existsSync(CANDIDATA) ? false : 'no está firestore.rules.candidata en este equipo; no verificado' }, () => {
  const reglas = readFileSync(CANDIDATA, 'utf8');
  // pago: todos los campos que escribe aprobarPago y rechazarPago están en la lista `hasOnly` de la actualización del admin
  const m = /request\.resource\.data\.diff\(resource\.data\)\.affectedKeys\(\)\.hasOnly\(\s*\[([^\]]*'resueltoEn'[^\]]*)\]/.exec(reglas);
  assert.ok(m, 'la regla del pago acepta resueltoEn');
  const permitidos = [...m[1].matchAll(/'([A-Za-z]+)'/g)].map((x) => x[1]);
  const aprobado = Object.keys(camposDePagoResuelto({ estado: 'Aprobado', reciboNumero: 1, periodoDesde: 1, periodoHasta: 1, aprobadoEn: 1, aprobadoPor: 'a', beneficiario: 'b' }, MARCA));
  const rechazado = Object.keys(camposDePagoResuelto({ estado: 'Rechazado', motivo: 'x' }, MARCA));
  for (const k of [...aprobado, ...rechazado]) assert.ok(permitidos.includes(k), `el pago escribe ${k} y la regla lo permite`);
  // solicitudes: la regla cuenta los plazos de los estados `rechazado` y `baja` (sin mayúsculas) y compara resueltoEn con la hora del servidor
  assert.match(reglas, /get\('estado', ''\)\.lower\(\) in \['rechazado', 'baja'\]/);
  assert.match(reglas, /request\.resource\.data\.get\('resueltoEn', null\) == request\.time/);
  assert.match(reglas, /'rol_cambiado'\]/, 'la solicitud acepta la entrada rol_cambiado para dar de baja un rol');
});
