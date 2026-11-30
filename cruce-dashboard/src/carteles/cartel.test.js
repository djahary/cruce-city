// Pruebas puras del Cartel de Inicio (decisión 0034). Se corren con `npm test` (node --test, sin dependencias).
import test from 'node:test';
import assert from 'node:assert/strict';
import {
  MAX_ACTIVOS, TITULO_MAX, atajo, activosHoy, diaDeLima, diasDeCartel, estadoDe, etiquetaDeEstado, fechaCorta, finDelDia, inicioDelDia,
  maximoSimultaneo, ordenarCarteles, sumarDias, validarCartel,
} from './cartel.js';

// 29 nov 2026, 10:00 hora de Lima (15:00 UTC)
const AHORA = Date.parse('2026-11-29T10:00:00-05:00');
const cartel = (desde, hasta, activo = true) => ({ activo, desde: inicioDelDia(desde), hasta: finDelDia(hasta) });

test('día de Lima: a las 23:30 de Lima ya es el día siguiente en UTC, pero sigue siendo el mismo día en Lima', () => {
  assert.equal(diaDeLima(Date.parse('2026-11-29T23:30:00-05:00')), '2026-11-29');
  assert.equal(diaDeLima(Date.parse('2026-11-30T00:00:00-05:00')), '2026-11-30');
  assert.equal(diaDeLima(Date.parse('2026-11-30T03:59:00Z')), '2026-11-29');
});

test('inicio y fin del día en Lima; un día que no existe da NaN', () => {
  assert.equal(inicioDelDia('2026-11-29'), Date.parse('2026-11-29T05:00:00Z'));
  assert.equal(finDelDia('2026-11-29'), Date.parse('2026-11-30T04:59:59.999Z'));
  for (const malo of ['', '2026-13-01', '2026-02-30', '29/11/2026', null, undefined, 20261129]) {
    assert.ok(Number.isNaN(inicioDelDia(malo)), String(malo));
    assert.ok(Number.isNaN(finDelDia(malo)), String(malo));
  }
});

test('sumarDias cruza meses y años', () => {
  assert.equal(sumarDias('2026-11-29', 2), '2026-12-01');
  assert.equal(sumarDias('2026-12-31', 1), '2027-01-01');
  assert.equal(sumarDias('2026-03-01', -1), '2026-02-28');
});

test('atajos: «Hoy, 1 día» = solo hoy; 3 y 7 días cuentan hoy', () => {
  assert.deepEqual(atajo(1, AHORA), { desde: '2026-11-29', hasta: '2026-11-29' });
  assert.deepEqual(atajo(3, AHORA), { desde: '2026-11-29', hasta: '2026-12-01' });
  assert.deepEqual(atajo(7, AHORA), { desde: '2026-11-29', hasta: '2026-12-05' });
});

test('estado según la fecha: apagado, programado, se muestra hoy y terminado', () => {
  assert.equal(estadoDe(cartel('2026-11-29', '2026-11-29'), AHORA), 'hoy');
  assert.equal(estadoDe(cartel('2026-11-25', '2026-12-05'), AHORA), 'hoy');
  assert.equal(estadoDe(cartel('2026-11-30', '2026-12-02'), AHORA), 'programado');
  assert.equal(estadoDe(cartel('2026-11-20', '2026-11-28'), AHORA), 'terminado');
  assert.equal(estadoDe(cartel('2026-11-29', '2026-11-29', false), AHORA), 'apagado');
  assert.equal(estadoDe(cartel('2026-11-30', '2026-12-02', false), AHORA), 'apagado', 'apagado manda sobre programado');
  assert.equal(estadoDe(cartel('2026-11-20', '2026-11-28', false), AHORA), 'apagado', 'apagado manda sobre terminado');
});

test('estado en los bordes: el último día se muestra hasta las 23:59:59; a las 00:00 del día siguiente ya terminó', () => {
  const c = cartel('2026-11-29', '2026-11-29');
  assert.equal(estadoDe(c, Date.parse('2026-11-29T00:00:00-05:00')), 'hoy');
  assert.equal(estadoDe(c, Date.parse('2026-11-29T23:59:59-05:00')), 'hoy');
  assert.equal(estadoDe(c, Date.parse('2026-11-30T00:00:00-05:00')), 'terminado');
  assert.equal(estadoDe(c, Date.parse('2026-11-28T23:59:59-05:00')), 'programado');
});

test('estado: datos rotos o sin fechas no revientan (se tratan como apagado)', () => {
  assert.equal(estadoDe(undefined, AHORA), 'apagado');
  assert.equal(estadoDe({ activo: true }, AHORA), 'apagado');
  assert.equal(estadoDe({ activo: 'si', desde: 1, hasta: 2 }, AHORA), 'apagado');
});

test('estado: acepta marcas de tiempo de Firestore (toMillis)', () => {
  const marca = (ms) => ({ toMillis: () => ms });
  assert.equal(estadoDe({ activo: true, desde: marca(inicioDelDia('2026-11-29')), hasta: marca(finDelDia('2026-11-30')) }, AHORA), 'hoy');
});

test('etiquetas en español sencillo', () => {
  assert.equal(etiquetaDeEstado('hoy'), 'Se muestra hoy');
  assert.equal(etiquetaDeEstado('programado'), 'Programado');
  assert.equal(etiquetaDeEstado('terminado'), 'Terminado');
  assert.equal(etiquetaDeEstado('apagado'), 'Apagado');
  assert.equal(etiquetaDeEstado('otro'), 'Apagado');
});

test('máximo simultáneo: carteles que no se cruzan, que se tocan y que se cruzan', () => {
  const t = (a, b) => ({ desde: inicioDelDia(a), hasta: finDelDia(b) });
  assert.equal(maximoSimultaneo([]), 0);
  assert.equal(maximoSimultaneo([t('2026-11-01', '2026-11-05'), t('2026-11-06', '2026-11-10')]), 1, 'seguidos pero sin cruzarse');
  assert.equal(maximoSimultaneo([t('2026-11-01', '2026-11-05'), t('2026-11-05', '2026-11-10')]), 2, 'comparten el día 5');
  assert.equal(maximoSimultaneo([t('2026-11-01', '2026-11-30'), t('2026-11-05', '2026-11-06'), t('2026-11-20', '2026-11-21')]), 2, 'dos cortos dentro de uno largo, pero no entre sí');
  assert.equal(maximoSimultaneo([t('2026-11-01', '2026-11-30'), t('2026-11-05', '2026-11-25'), t('2026-11-10', '2026-11-15')]), 3);
});

const base = { titulo: ' Conoce a Romeo ', desde: '2026-11-29', hasta: '2026-12-05', activo: true };

test('validar: un cartel correcto se normaliza (título recortado, fechas a hora de Lima)', () => {
  const r = validarCartel(base, []);
  assert.equal(r.ok, true);
  assert.deepEqual(r.valores, { titulo: 'Conoce a Romeo', desde: inicioDelDia('2026-11-29'), hasta: finDelDia('2026-12-05'), activo: true });
  assert.ok(r.valores.hasta > r.valores.desde);
});

test('validar: título de 1 y de 81 caracteres falla; de 2 y de 80 pasa; vacío y solo espacios fallan', () => {
  assert.equal(validarCartel({ ...base, titulo: 'A' }).ok, false);
  assert.equal(validarCartel({ ...base, titulo: 'AB' }).ok, true);
  assert.equal(validarCartel({ ...base, titulo: 'a'.repeat(TITULO_MAX) }).ok, true);
  const largo = validarCartel({ ...base, titulo: 'a'.repeat(TITULO_MAX + 1) });
  assert.equal(largo.ok, false);
  assert.match(largo.errores.titulo, /80/);
  for (const v of ['', '   ', undefined, null]) assert.match(validarCartel({ ...base, titulo: v }).errores.titulo, /Escribe el título/);
  assert.equal(validarCartel({ ...base, titulo: `  ${'a'.repeat(TITULO_MAX)}  ` }).ok, true, 'los espacios de los lados no cuentan');
  assert.equal(validarCartel({ ...base, titulo: 'ñ'.repeat(TITULO_MAX) }).ok, true, 'cuenta letras, no bytes');
});

test('validar: el último día no puede ser antes del primero; el mismo día vale (hasta > desde en milisegundos)', () => {
  const mal = validarCartel({ ...base, desde: '2026-12-05', hasta: '2026-11-29' });
  assert.equal(mal.ok, false);
  assert.match(mal.errores.hasta, /no puede ser antes/);
  const mismo = validarCartel({ ...base, desde: '2026-11-29', hasta: '2026-11-29' });
  assert.equal(mismo.ok, true);
  assert.ok(mismo.valores.hasta > mismo.valores.desde);
});

test('validar: fechas vacías o que no existen', () => {
  const r = validarCartel({ ...base, desde: '', hasta: '2026-02-30' });
  assert.equal(r.ok, false);
  assert.ok(r.errores.desde && r.errores.hasta);
});

test('validar: «activo» debe ser true (un texto no cuenta como encendido)', () => {
  assert.equal(validarCartel({ ...base, activo: 'true' }).valores.activo, false);
  assert.equal(validarCartel({ ...base, activo: false }).ok, true);
});

test('validar: máximo 3 activos que se cruzan; el cuarto se impide con un mensaje claro', () => {
  const otros = [cartel('2026-11-29', '2026-12-05'), cartel('2026-11-30', '2026-12-02'), cartel('2026-12-01', '2026-12-10')];
  // los tres se cruzan el 1 y el 2 de diciembre: ahí ya hay 3, y el nuevo sería el cuarto
  const r = validarCartel({ ...base, desde: '2026-12-01', hasta: '2026-12-02' }, otros);
  assert.equal(r.ok, false);
  assert.match(r.errores.activo, /3 carteles activos a la vez/);
  assert.match(r.errores.activo, /cambia las fechas o apaga otro/);
});

test('validar: con 3 activos pero que NO se cruzan en esas fechas, se puede', () => {
  const otros = [cartel('2026-11-29', '2026-12-05'), cartel('2026-11-30', '2026-12-02'), cartel('2026-12-01', '2026-12-10')];
  assert.equal(validarCartel({ ...base, desde: '2026-12-11', hasta: '2026-12-15' }, otros).ok, true);
  assert.equal(validarCartel({ ...base, desde: '2026-11-20', hasta: '2026-11-28' }, otros).ok, true);
});

test('validar: un cartel APAGADO no cuenta para el máximo, ni al guardar apagado ni los apagados de la lista', () => {
  const otros = [cartel('2026-11-29', '2026-12-05'), cartel('2026-11-29', '2026-12-05'), cartel('2026-11-29', '2026-12-05')];
  assert.equal(validarCartel({ ...base, activo: false }, otros).ok, true, 'guardar apagado siempre se puede');
  assert.equal(validarCartel(base, [...otros.slice(0, 2), cartel('2026-11-29', '2026-12-05', false)]).ok, true, 'el tercero está apagado');
  assert.equal(MAX_ACTIVOS, 3);
});

test('validar: al editar, el propio cartel no se cuenta (la lista de «otros» no lo trae)', () => {
  const otros = [cartel('2026-11-29', '2026-12-05'), cartel('2026-11-29', '2026-12-05')];
  assert.equal(validarCartel(base, otros).ok, true, 'con 2 más, este es el tercero');
});

test('diasDeCartel: de marcas a días de Lima para el formulario', () => {
  assert.deepEqual(diasDeCartel(cartel('2026-11-29', '2026-12-05')), { desde: '2026-11-29', hasta: '2026-12-05' });
  assert.deepEqual(diasDeCartel({}), { desde: '', hasta: '' });
});

test('fechaCorta: español, hora de Lima', () => {
  assert.match(fechaCorta(inicioDelDia('2026-11-29')), /^29 nov\.? 2026$/);
  assert.equal(fechaCorta(Number.NaN), '');
});

test('ordenar: se muestran hoy, programados, terminados y apagados; dentro de cada uno el más reciente primero', () => {
  const a = { id: 'a', ...cartel('2026-11-20', '2026-11-28') }; // terminado
  const b = { id: 'b', ...cartel('2026-11-29', '2026-11-29', false) }; // apagado
  const c = { id: 'c', ...cartel('2026-11-29', '2026-12-05') }; // hoy
  const d = { id: 'd', ...cartel('2026-12-10', '2026-12-12') }; // programado
  const e = { id: 'e', ...cartel('2026-12-01', '2026-12-03') }; // programado, empieza antes
  assert.deepEqual(ordenarCarteles([a, b, c, d, e], AHORA).map((x) => x.id), ['c', 'd', 'e', 'a', 'b']);
  assert.equal(activosHoy([a, b, c, d, e], AHORA), 1);
});
