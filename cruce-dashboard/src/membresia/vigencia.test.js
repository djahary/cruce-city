import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DIA_MS, SENTINELA_MS, aMs, configDe, libre, cobroActivo, vencimientoEfectivo, estaVigente, estaVencida, estadoDeCuenta,
  vencePronto, periodoDePago, regaloDeBienvenida, ajusteManual, reciboTexto, leerBusqueda, debeReaplicar, vencimientoDeBanner,
  cuentasConRol, clasificarCuentas, medianocheLima, aFechaInputLima, diasRestantes, fechaLima, resumenCobro,
} from './vigencia.js';

const dia = (n) => n * DIA_MS;
// Mediodía de Lima del 24 de noviembre de 2026 (17:00 UTC).
const AHORA = Date.UTC(2026, 10, 24, 17);
const COBRO_PASADO = AHORA - dia(5);
const cfg = (extra = {}) => ({ habilitada: true, cobroDesde: COBRO_PASADO, precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7, ...extra });

test('aMs: Timestamp, Date, número y vacío', () => {
  assert.equal(aMs({ toMillis: () => 123 }), 123);
  assert.equal(aMs(new Date(5000)), 5000);
  assert.equal(aMs(99), 99);
  assert.equal(aMs(null), 0);
  assert.equal(aMs(undefined), 0);
  assert.equal(aMs('x'), 0);
  assert.equal(aMs(NaN), 0);
});

test('configDe: normaliza y respeta los valores por defecto del contrato', () => {
  assert.equal(configDe(null), null);
  const c = configDe({ habilitada: true, cobroDesde: { toMillis: () => 10 }, precioTienda: 10, precioTaxi: 8 });
  assert.deepEqual(c, { habilitada: true, cobroDesde: 10, precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 });
  assert.equal(configDe({ habilitada: 'sí' }).habilitada, false, 'solo true enciende el cobro');
  assert.equal(configDe({}).cobroDesde, null);
});

test('libre: sin configuración, apagado o antes de cobroDesde', () => {
  assert.equal(libre(null, AHORA), true);
  assert.equal(libre(cfg({ habilitada: false }), AHORA), true);
  assert.equal(libre(cfg({ cobroDesde: AHORA + 1 }), AHORA), true, 'cobroDesde en el futuro');
  assert.equal(libre(cfg({ cobroDesde: AHORA }), AHORA), false, 'justo en cobroDesde ya corre el cobro');
  assert.equal(libre(cfg(), AHORA), false);
  assert.equal(libre(cfg({ cobroDesde: null }), AHORA), true, 'sin cobroDesde nunca empieza');
  assert.equal(cobroActivo(cfg(), AHORA), true);
});

test('vigencia: límite exacto y gracia', () => {
  const c = cfg();
  assert.equal(estaVigente(AHORA + 1, c, AHORA), true);
  assert.equal(estaVigente(AHORA, c, AHORA), false, 'venceX = ahora ya no es vigente');
  assert.equal(estaVigente(0, c, AHORA), false, 'sin venceX');
  const g = cfg({ graciaDias: 2 });
  assert.equal(estaVigente(AHORA - dia(2) + 1, g, AHORA), true);
  assert.equal(estaVigente(AHORA - dia(2), g, AHORA), false, 'el borde de la gracia ya no cuenta');
  assert.equal(estaVencida(0, cfg({ habilitada: false }), AHORA), false, 'con el cobro apagado nadie está vencido');
  assert.equal(estaVencida(0, cfg({ cobroDesde: AHORA + dia(3) }), AHORA), false, 'antes de cobroDesde nadie está vencido');
});

test('vencimiento efectivo = max(cobroDesde, venceX)', () => {
  assert.equal(vencimientoEfectivo(0, cfg({ cobroDesde: 500 })), 500);
  assert.equal(vencimientoEfectivo(900, cfg({ cobroDesde: 500 })), 900);
  assert.equal(vencimientoEfectivo(700, null), 700);
});

test('estadoDeCuenta: gratis, vigente, vence hoy, gracia, vencida, sin membresía y cobro apagado', () => {
  const futuro = cfg({ cobroDesde: AHORA + dia(20) });
  const e1 = estadoDeCuenta(0, futuro, AHORA);
  assert.equal(e1.clave, 'gratis');
  assert.match(e1.texto, /^Gratis hasta el 14 de diciembre de 2026$/);
  assert.equal(estadoDeCuenta(AHORA + dia(40), futuro, AHORA).clave, 'vigente');

  const c = cfg();
  assert.equal(estadoDeCuenta(AHORA + dia(10), c, AHORA).texto, 'Vigente hasta el 4 de diciembre de 2026');
  assert.equal(estadoDeCuenta(AHORA + 3600000, c, AHORA).clave, 'vence-hoy');
  assert.equal(estadoDeCuenta(AHORA - dia(1), c, AHORA).texto, 'Vencida el 23 de noviembre de 2026');
  assert.equal(estadoDeCuenta(0, c, AHORA).clave, 'sin-membresia');
  assert.equal(estadoDeCuenta(AHORA - dia(1), cfg({ graciaDias: 3 }), AHORA).clave, 'gracia');

  const apagado = cfg({ habilitada: false });
  assert.equal(estadoDeCuenta(0, apagado, AHORA).clave, 'libre');
  assert.equal(estadoDeCuenta(AHORA + dia(2), apagado, AHORA).clave, 'vigente');
  assert.equal(estadoDeCuenta(0, null, AHORA).clave, 'libre');
});

test('vencePronto: 7 días, incluye el mes gratis, excluye lo ya vencido y lo lejano', () => {
  const c = cfg();
  assert.equal(vencePronto(AHORA + dia(3), c, AHORA), true);
  assert.equal(vencePronto(AHORA + dia(7), c, AHORA), true, 'justo a 7 días entra');
  assert.equal(vencePronto(AHORA + dia(7) + 1, c, AHORA), false);
  assert.equal(vencePronto(AHORA - 1, c, AHORA), false, 'ya vencida');
  assert.equal(vencePronto(0, c, AHORA), false);
  const gratis = cfg({ cobroDesde: AHORA + dia(5) });
  assert.equal(vencePronto(0, gratis, AHORA), true, 'en el mes gratis, el vencimiento efectivo es cobroDesde');
  assert.equal(vencePronto(0, cfg({ cobroDesde: AHORA + dia(20) }), AHORA), false);
});

test('periodoDePago: renovar antes suma al final; vencida cuenta desde hoy; mes gratis cuenta desde cobroDesde', () => {
  const c = cfg();
  const antes = periodoDePago({ venceX: AHORA + dia(10), cfg: c, ahora: AHORA });
  assert.equal(antes.desde, AHORA + dia(10));
  assert.equal(antes.hasta, AHORA + dia(40));
  const vencida = periodoDePago({ venceX: AHORA - dia(9), cfg: c, ahora: AHORA });
  assert.equal(vencida.desde, AHORA);
  assert.equal(vencida.hasta, AHORA + dia(30));
  const nunca = periodoDePago({ venceX: 0, cfg: c, ahora: AHORA });
  assert.equal(nunca.desde, AHORA);
  const gratis = periodoDePago({ venceX: 0, cfg: cfg({ cobroDesde: AHORA + dia(12) }), ahora: AHORA });
  assert.equal(gratis.desde, AHORA + dia(12), 'pagar en el mes gratis no desperdicia días');
  assert.equal(gratis.hasta, AHORA + dia(42));
  assert.equal(periodoDePago({ venceX: 0, cfg: cfg({ duracionDias: 15 }), ahora: AHORA }).hasta, AHORA + dia(15));
});

test('regalo de bienvenida: solo con el cobro activo; suma desde hoy o desde su vencimiento', () => {
  const c = cfg();
  const r = regaloDeBienvenida({ venceX: 0, cfg: c, ahora: AHORA });
  assert.deepEqual(r, { aplica: true, dias: 7, venceAnterior: 0, venceNuevo: AHORA + dia(7) });
  assert.equal(regaloDeBienvenida({ venceX: AHORA + dia(3), cfg: c, ahora: AHORA }).venceNuevo, AHORA + dia(10), 'suma encima de lo que ya tenía');
  assert.equal(regaloDeBienvenida({ venceX: AHORA - dia(3), cfg: c, ahora: AHORA }).venceNuevo, AHORA + dia(7));
  assert.equal(regaloDeBienvenida({ venceX: 0, cfg: cfg({ habilitada: false }), ahora: AHORA }).aplica, false, 'cobro apagado: sin regalo');
  assert.equal(regaloDeBienvenida({ venceX: 0, cfg: cfg({ cobroDesde: AHORA + dia(2) }), ahora: AHORA }).aplica, false, 'antes de cobroDesde: sin regalo');
  assert.equal(regaloDeBienvenida({ venceX: 0, cfg: cfg({ diasGratisNuevas: 0 }), ahora: AHORA }).aplica, false);
  assert.equal(regaloDeBienvenida({ venceX: 0, cfg: null, ahora: AHORA }).aplica, false);
});

test('ajusteManual: suma desde max(cobroDesde, venceX, ahora); resta de venceX con mínimo 0', () => {
  const c = cfg();
  assert.equal(ajusteManual({ venceX: AHORA + dia(10), dias: 5, cfg: c, ahora: AHORA }).venceNuevo, AHORA + dia(15));
  assert.equal(ajusteManual({ venceX: AHORA - dia(4), dias: 5, cfg: c, ahora: AHORA }).venceNuevo, AHORA + dia(5), 'vencida: cuenta desde hoy');
  const gratis = cfg({ cobroDesde: AHORA + dia(12) });
  assert.equal(ajusteManual({ venceX: 0, dias: 5, cfg: gratis, ahora: AHORA }).venceNuevo, AHORA + dia(17), 'se suma encima del mes gratis');
  assert.equal(ajusteManual({ venceX: AHORA + dia(10), dias: -3, cfg: c, ahora: AHORA }).venceNuevo, AHORA + dia(7));
  assert.equal(ajusteManual({ venceX: dia(1), dias: -5, cfg: c, ahora: AHORA }).venceNuevo, 0, 'mínimo 0');
  assert.equal(ajusteManual({ venceX: 0, dias: -2, cfg: c, ahora: AHORA }).venceAnterior, 0);
  assert.equal(ajusteManual({ venceX: 123, dias: 1, cfg: null, ahora: AHORA }).venceAnterior, 123);
});

test('reciboTexto: R- + 6 dígitos; crece pasado el millón; vacío si no es un entero ≥ 1', () => {
  assert.equal(reciboTexto(1), 'R-000001');
  assert.equal(reciboTexto(123), 'R-000123');
  assert.equal(reciboTexto(999999), 'R-999999');
  assert.equal(reciboTexto(1000000), 'R-1000000');
  for (const malo of [0, -1, 1.5, '12', null, undefined, NaN]) assert.equal(reciboTexto(malo), '');
});

test('leerBusqueda: recibo, operación (texto), código y nombre', () => {
  assert.deepEqual(leerBusqueda('R-000123'), { tipo: 'recibo', valor: 123 });
  assert.deepEqual(leerBusqueda('r-123'), { tipo: 'recibo', valor: 123 });
  assert.deepEqual(leerBusqueda('123'), { tipo: 'recibo', valor: 123 });
  assert.deepEqual(leerBusqueda('10000001'), { tipo: 'operacion', valor: '10000001' });
  assert.deepEqual(leerBusqueda('00000001'), { tipo: 'operacion', valor: '00000001' }, 'conserva los ceros a la izquierda');
  assert.deepEqual(leerBusqueda(' cc-7k3m9 '), { tipo: 'codigo', valor: 'CC-7K3M9' });
  assert.deepEqual(leerBusqueda('CC7K3M9'), { tipo: 'codigo', valor: 'CC-7K3M9' });
  assert.deepEqual(leerBusqueda('Elena'), { tipo: 'nombre', valor: 'Elena' });
  assert.deepEqual(leerBusqueda('   '), { tipo: 'vacio', valor: '' });
  assert.deepEqual(leerBusqueda('0'), { tipo: 'nombre', valor: '0' });
  assert.deepEqual(leerBusqueda('123456789'), { tipo: 'nombre', valor: '123456789' }, '9 dígitos no es operación');
  assert.deepEqual(leerBusqueda(undefined), { tipo: 'vacio', valor: '' });
});

test('debeReaplicar: solo el último aprobado, sin llegar al fin del periodo y sin ajustes posteriores', () => {
  const pago = { estado: 'Aprobado', periodoHasta: 5000 };
  assert.equal(debeReaplicar({ pago, esUltimoAprobado: true, venceX: 4000, hayAjustesPosteriores: false }), true);
  assert.equal(debeReaplicar({ pago, esUltimoAprobado: true, venceX: 5000, hayAjustesPosteriores: false }), false, 'ya llegó');
  assert.equal(debeReaplicar({ pago, esUltimoAprobado: true, venceX: 6000, hayAjustesPosteriores: false }), false);
  assert.equal(debeReaplicar({ pago, esUltimoAprobado: false, venceX: 4000, hayAjustesPosteriores: false }), false, 'no es el último');
  assert.equal(debeReaplicar({ pago, esUltimoAprobado: true, venceX: 4000, hayAjustesPosteriores: true }), false, 'no deshace un ajuste');
  assert.equal(debeReaplicar({ pago: { estado: 'Pendiente', periodoHasta: 5000 }, esUltimoAprobado: true, venceX: 0, hayAjustesPosteriores: false }), false);
  assert.equal(debeReaplicar({ pago: null, esUltimoAprobado: true, venceX: 0 }), false);
  assert.equal(debeReaplicar({ pago: { estado: 'Aprobado' }, esUltimoAprobado: true, venceX: 0 }), false, 'sin periodoHasta');
  assert.equal(debeReaplicar({ pago, esUltimoAprobado: true, venceX: undefined, hayAjustesPosteriores: false }), true);
});

test('vencimientoDeBanner: ligado → su vencimiento (también 0); no ligado → 9999-12-31', () => {
  assert.equal(vencimientoDeBanner(1234), 1234);
  assert.equal(vencimientoDeBanner(0), 0);
  assert.equal(vencimientoDeBanner(null), SENTINELA_MS);
  assert.equal(vencimientoDeBanner(undefined), SENTINELA_MS);
  assert.equal(new Date(SENTINELA_MS).toISOString(), '9999-12-31T00:00:00.000Z');
});

test('cuentasConRol y clasificarCuentas: una fila por rol, listas ordenadas', () => {
  const usuarios = [
    { id: 'ana', nombre: 'Ana' },
    { id: 'carlos', nombre: 'Carlos', esVendedor: true, venceTienda: { toMillis: () => AHORA + dia(10) } },
    { id: 'elena', nombre: 'Elena', esVendedor: true, venceTienda: { toMillis: () => AHORA - dia(3) } },
    { id: 'rita', nombre: 'Rita', esVendedor: true, venceTienda: { toMillis: () => AHORA + dia(5) } },
    { id: 'dora', nombre: 'Dora', esVendedor: true, esChofer: true, venceTienda: { toMillis: () => AHORA + dia(10) }, venceTaxi: { toMillis: () => AHORA - dia(1) } },
    { id: 'nora', nombre: 'Nora', esVendedor: true },
    { id: 'sin', esChofer: true },
  ];
  const filas = cuentasConRol(usuarios);
  assert.equal(filas.length, 7, 'ana no tiene rol; dora aparece dos veces');
  assert.equal(filas.filter((f) => f.uid === 'dora').length, 2);
  assert.equal(filas.find((f) => f.uid === 'sin').nombre, 'Vecino sin nombre');
  const { pronto, vencidas } = clasificarCuentas(filas, cfg(), AHORA);
  assert.deepEqual(pronto.map((f) => f.uid), ['rita']);
  assert.deepEqual(vencidas.map((f) => `${f.uid}:${f.rol}`), ['dora:taxi', 'elena:tienda', 'nora:tienda', 'sin:taxi']);
  const apagado = clasificarCuentas(filas, cfg({ habilitada: false }), AHORA);
  assert.equal(apagado.vencidas.length, 0, 'con el cobro apagado no hay vencidas');
});

test('medianocheLima y aFechaInputLima: UTC−5, fechas inexistentes rechazadas, ida y vuelta', () => {
  assert.equal(medianocheLima('2026-12-01'), Date.UTC(2026, 11, 1, 5));
  assert.equal(aFechaInputLima(medianocheLima('2026-12-01')), '2026-12-01');
  assert.equal(aFechaInputLima(medianocheLima('2028-02-29')), '2028-02-29');
  for (const malo of ['2026-02-31', '2026-13-01', '', null, '01/12/2026', '2026-1-1']) assert.equal(medianocheLima(malo), null);
  assert.equal(aFechaInputLima(SENTINELA_MS), '');
  assert.equal(aFechaInputLima(0), '');
});

test('diasRestantes y fechaLima', () => {
  assert.equal(diasRestantes(AHORA + dia(3), AHORA), 3);
  assert.equal(diasRestantes(AHORA + dia(3) - 1, AHORA), 3, 'redondea hacia arriba');
  assert.equal(diasRestantes(AHORA - dia(1), AHORA), -1);
  assert.equal(fechaLima(SENTINELA_MS), 'sin fecha');
  assert.equal(fechaLima(0), 'sin fecha');
  assert.equal(fechaLima(Date.UTC(2026, 11, 25, 4)), '24 de diciembre de 2026', 'las 23:00 de Lima siguen siendo el 24');
});

test('resumenCobro: sin configurar, apagado, por empezar y activo', () => {
  assert.equal(resumenCobro(null, AHORA).clave, 'sin-configurar');
  assert.equal(resumenCobro(cfg({ habilitada: false }), AHORA).clave, 'apagado');
  const pronto = resumenCobro(cfg({ cobroDesde: AHORA + dia(20) }), AHORA);
  assert.equal(pronto.clave, 'pronto');
  assert.match(pronto.texto, /14 de diciembre de 2026/);
  const activo = resumenCobro(cfg(), AHORA);
  assert.equal(activo.clave, 'activo');
  assert.match(activo.texto, /19 de noviembre de 2026/);
});
