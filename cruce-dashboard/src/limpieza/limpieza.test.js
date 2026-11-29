import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import {
  DIA, MARGEN_DIAS, MAX_POR_LOTE, TIPOS, capturaVencida, corteMs, fechaDePago, formatoCantidad, hayVencidos, lotesNecesarios, maxPorLoteDe,
  mensajeDeConteo, mensajeDeLoteRechazado, resumenDeLote, textoDeConfirmacion, tipoDe, totalVencido, trocear,
} from './plazos.js';
import { resumenDe, validarEntrada } from '../auditoria/entrada.js';

const AHORA = Date.UTC(2026, 10, 29, 12, 0, 0);

test('los 8 tipos del contrato, con sus plazos aprobados (0028 y 0029)', () => {
  const dias = Object.fromEntries(TIPOS.map((t) => [t.id, t.dias]));
  assert.deepEqual(dias, { constancias: 1826, pagos: 1826, capturas: 90, choferes: 30, vendedores: 30, pedidos: 365, reportes: 180, auditoria: 730 });
  assert.equal(new Set(TIPOS.map((t) => t.id)).size, 8);
  for (const t of TIPOS) { assert.ok(t.titulo && t.plazo && t.ruta && t.resumen && t.unidad, t.id); assert.equal(tipoDe(t.id), t); }
  assert.equal(tipoDe('inventado'), null);
});

test('corteMs: plazo + un día de margen, para no chocar con un reloj adelantado', () => {
  const pedidos = tipoDe('pedidos');
  assert.equal(corteMs(pedidos, AHORA), AHORA - (365 + MARGEN_DIAS) * DIA);
  assert.equal(corteMs(pedidos, AHORA, 0), AHORA - 365 * DIA);
  assert.equal(corteMs(tipoDe('capturas'), AHORA, 0), AHORA - 90 * DIA);
  assert.ok(corteMs(tipoDe('constancias'), AHORA) < corteMs(tipoDe('pagos'), AHORA) + 1);
});

test('trocear: lotes de n, el último más corto; casos borde', () => {
  assert.deepEqual(trocear([1, 2, 3, 4, 5], 2), [[1, 2], [3, 4], [5]]);
  assert.deepEqual(trocear([], 400), []);
  assert.equal(trocear(Array.from({ length: 401 }, (_, i) => i), MAX_POR_LOTE).length, 2);
  assert.equal(trocear(Array.from({ length: 400 }, (_, i) => i), MAX_POR_LOTE).length, 1);
  assert.deepEqual(trocear([1, 2], 0), [[1], [2]]);
  assert.deepEqual(trocear([1, 2], 'x'), [[1], [2]]);
});

test('lotes de a lo sumo 400 por contrato; los de choferes y vendedores, más chicos', () => {
  for (const t of TIPOS) assert.ok(maxPorLoteDe(t) <= 400 && maxPorLoteDe(t) >= 1, t.id);
  assert.equal(maxPorLoteDe(tipoDe('pedidos')), 400);
  assert.ok(maxPorLoteDe(tipoDe('choferes')) < 400);
  assert.equal(maxPorLoteDe({ maxPorLote: 9999 }), 400);
  assert.equal(lotesNecesarios(tipoDe('pedidos'), 0), 0);
  assert.equal(lotesNecesarios(tipoDe('pedidos'), 400), 1);
  assert.equal(lotesNecesarios(tipoDe('pedidos'), 401), 2);
  assert.equal(lotesNecesarios(tipoDe('pedidos'), 1250), 4);
});

test('fechaDePago y capturaVencida: resueltoEn manda; en los aprobados anteriores, aprobadoEn; la captura vence a los 90 días (+1 de margen)', () => {
  const viejo = AHORA - 100 * DIA;
  assert.equal(fechaDePago({ resueltoEn: 5, aprobadoEn: 9 }), 5);
  assert.equal(fechaDePago({ aprobadoEn: 9 }), 9);
  assert.equal(fechaDePago({}), null);
  assert.equal(capturaVencida({ estado: 'Aprobado', captura: 'QUJD', resueltoEn: viejo }, AHORA), true);
  assert.equal(capturaVencida({ estado: 'Rechazado', captura: 'QUJD', resueltoEn: viejo }, AHORA), true);
  assert.equal(capturaVencida({ estado: 'Aprobado', captura: 'QUJD', aprobadoEn: viejo }, AHORA), true, 'aprobado anterior, solo con aprobadoEn');
  assert.equal(capturaVencida({ estado: 'Pendiente', captura: 'QUJD', resueltoEn: viejo }, AHORA), false, 'un pago Pendiente no se limpia');
  assert.equal(capturaVencida({ estado: 'Aprobado', resueltoEn: viejo }, AHORA), false, 'sin captura no hay nada que quitar');
  assert.equal(capturaVencida({ estado: 'Aprobado', captura: 'QUJD', resueltoEn: AHORA - 89 * DIA }, AHORA), false, 'vigente');
  assert.equal(capturaVencida({ estado: 'Aprobado', captura: 'QUJD', resueltoEn: AHORA - 90 * DIA }, AHORA), false, 'justo en el plazo: todavía no (margen de un día)');
  assert.equal(capturaVencida({ estado: 'Aprobado', captura: 'QUJD', resueltoEn: AHORA - 92 * DIA }, AHORA), true);
});

test('el resumen de cada lote es «tipo: N borrados», válido para la entrada de auditoría y sin datos personales', () => {
  for (const t of TIPOS) {
    const resumen = resumenDeLote(t, 400);
    assert.equal(resumen, `${t.resumen}: 400 borrados`);
    assert.equal(resumenDe('limpieza_vencidos', { tipo: t.resumen, borrados: 400 }), resumen);
    // la entrada de un lote: uidAfectado VACÍO (contrato) y ruta = la colección
    const e = validarEntrada({ accion: 'limpieza_vencidos', ruta: t.ruta, uidAfectado: '', resumen });
    assert.equal(e.ok, true, `${t.id}: la entrada es válida`);
  }
});

test('textoDeConfirmacion: lleva la cantidad, los lotes y avisa que no se puede deshacer', () => {
  const t = textoDeConfirmacion(tipoDe('pedidos'), 1250);
  assert.match(t, /1\D?250 pedidos/);
  assert.match(t, /4 lotes/);
  assert.match(t, /No se puede deshacer/);
  assert.match(textoDeConfirmacion(tipoDe('pedidos'), 1), /1 lote\b/);
  assert.match(textoDeConfirmacion(tipoDe('capturas'), 3), /Se quitarán las capturas de 3 capturas/);
  for (const x of TIPOS) assert.ok(!/firebase/i.test(textoDeConfirmacion(x, 5)), x.id);
});

test('hayVencidos y totalVencido ignoran lo que no se pudo contar', () => {
  assert.equal(hayVencidos([{ id: 'a', cantidad: 0 }, { id: 'b', cantidad: null }]), false);
  assert.equal(hayVencidos([{ id: 'a', cantidad: 0 }, { id: 'b', cantidad: 3 }]), true);
  assert.equal(hayVencidos([]), false);
  assert.equal(totalVencido([{ cantidad: 2 }, { cantidad: null }, { cantidad: 5 }]), 7);
});

test('formatoCantidad: separador de miles y sin NaN', () => {
  assert.match(formatoCantidad(1250), /^1\D?250$/);
  assert.equal(formatoCantidad(7), '7');
  assert.equal(formatoCantidad(undefined), '0');
});

test('mensajes en español simple, sin códigos técnicos ni «Firebase»', () => {
  const textos = [
    mensajeDeConteo({ code: 'permission-denied' }), mensajeDeConteo({ code: 'failed-precondition' }), mensajeDeConteo({ code: 'unavailable' }), mensajeDeConteo({}),
    mensajeDeLoteRechazado({ code: 'permission-denied' }, 0), mensajeDeLoteRechazado({ code: 'permission-denied' }, 800), mensajeDeLoteRechazado({ code: 'unavailable' }, 0), mensajeDeLoteRechazado({}, 400),
  ];
  for (const m of textos) { assert.ok(m.length > 20); assert.ok(!/permission-denied|firebase|firestore|exception/i.test(m), m); }
  assert.match(mensajeDeLoteRechazado({ code: 'permission-denied' }, 0), /No se borró nada de este lote y no se siguió con los demás/);
  assert.match(mensajeDeLoteRechazado({ code: 'permission-denied' }, 800), /ya se habían borrado 800/);
  assert.doesNotMatch(mensajeDeLoteRechazado({ code: 'permission-denied' }, 0), /ya se habían borrado/);
  assert.match(mensajeDeConteo({ code: 'failed-precondition' }), /índice/);
});

// ───────── paridad con las reglas candidatas (solo lectura; se omite visiblemente si no están) ─────────
const CANDIDATA = fileURLToPath(new URL('../../../sdd/specs/026-registro-con-google/firestore.rules.candidata', import.meta.url));
test('los plazos del panel son los que comparan las reglas candidatas (paso B)', { skip: existsSync(CANDIDATA) ? false : 'no está firestore.rules.candidata en este equipo; no verificado' }, () => {
  const r = readFileSync(CANDIDATA, 'utf8');
  const dura = (d) => new RegExp(`duration\\.value\\(${d}, 'd'\\)`);
  for (const d of [1826, 180, 730, 90, 30]) assert.match(r, dura(d), `las reglas usan ${d} días`);
  assert.match(r, /31536000000/, 'pedidos: 365 días en milisegundos');
  const dias = (id) => tipoDe(id).dias;
  assert.equal(dias('constancias') * DIA, 1826 * DIA); assert.equal(dias('pagos'), 1826); assert.equal(dias('capturas'), 90); assert.equal(dias('choferes'), 30);
  assert.equal(dias('pedidos') * DIA, 31536000000); assert.equal(dias('reportes'), 180); assert.equal(dias('auditoria'), 730);
  // los campos de fecha y las acciones que usa el panel existen en las reglas
  for (const c of ["'bajaEn'", "'resueltoEn'", "'timestamp'", "'actualizadoEn'", "'en'"]) assert.ok(r.includes(c), `las reglas leen ${c}`);
  assert.match(r, /auditado\(\['limpieza_vencidos'\], ''\)/, 'la limpieza exige la entrada limpieza_vencidos con uidAfectado vacío');
  assert.match(r, /'rechazado', 'baja'/, 'las solicitudes vencen en Rechazado o Baja');
});
