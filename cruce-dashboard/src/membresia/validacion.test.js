import test from 'node:test';
import assert from 'node:assert/strict';
import { sinTelefono, validarOperacion, validarCodigo, validarMotivo, validarConfig, validarAjuste, TOPE_IMAGEN } from './validacion.js';
import { medianocheLima } from './vigencia.js';

const formOk = (extra = {}) => ({
  habilitada: false, cobroDesde: '2026-12-01', precioTienda: '10', precioTaxi: '8,50', duracionDias: '30', graciaDias: '0', diasGratisNuevas: '7',
  beneficiario: 'Cruce City', instrucciones: 'Paga con Yape y escribe el número de operación.', qrYape: 'AAAA', ...extra,
});

test('sinTelefono: 9 o más dígitos seguidos (ignorando espacios y guiones) son un teléfono', () => {
  assert.equal(sinTelefono('Paga al QR'), true);
  assert.equal(sinTelefono('Operación de 8 dígitos'), true);
  assert.equal(sinTelefono('12345678'), true, '8 dígitos no es teléfono');
  assert.equal(sinTelefono('987654321'), false);
  assert.equal(sinTelefono('987 654 321'), false);
  assert.equal(sinTelefono('987-654-321'), false);
  assert.equal(sinTelefono('llama al 9 8765 4321'), false);
  assert.equal(sinTelefono(''), true);
  assert.equal(sinTelefono(null), true);
});

test('operación: exactamente 8 dígitos como texto', () => {
  assert.equal(validarOperacion('10000001'), true);
  assert.equal(validarOperacion('00000001'), true);
  for (const malo of ['1234567', '123456789', '1234567a', '1234 567', '12345-67', '', ' 12345678', 12345678, null]) assert.equal(validarOperacion(malo), false, String(malo));
});

test('código CC-XXXXX', () => {
  assert.equal(validarCodigo('CC-7K3M9'), true);
  for (const malo of ['cc-7k3m9', 'CC-7K3M', 'CC-7K3M9X', 'CC7K3M9', 'CC-7K3M!', '', null]) assert.equal(validarCodigo(malo), false, String(malo));
});

test('motivo: 3 a 200 letras, sin teléfono', () => {
  assert.equal(validarMotivo('ok').ok, false);
  assert.equal(validarMotivo('   ').ok, false);
  assert.equal(validarMotivo(' sí ').ok, false, '2 letras tras recortar');
  assert.deepEqual(validarMotivo('  Pago duplicado  '), { ok: true, valor: 'Pago duplicado' });
  assert.equal(validarMotivo('a'.repeat(200)).ok, true);
  assert.equal(validarMotivo('a'.repeat(201)).ok, false);
  assert.equal(validarMotivo('Llámame al 987654321').ok, false);
});

test('configuración válida: tipos y valores del contrato', () => {
  const r = validarConfig(formOk());
  assert.equal(r.ok, true);
  assert.deepEqual(r.config, {
    habilitada: false, cobroDesde: medianocheLima('2026-12-01'), precioTienda: 10, precioTaxi: 8.5, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7,
  });
  assert.deepEqual(r.cobro, { qrYape: 'AAAA', beneficiario: 'Cruce City', instrucciones: 'Paga con Yape y escribe el número de operación.' });
  assert.equal(Number.isInteger(r.config.duracionDias), true);
});

test('configuración: límites de cada campo', () => {
  const malo = (extra) => validarConfig(formOk(extra));
  assert.ok(malo({ cobroDesde: '' }).errores.cobroDesde);
  assert.ok(malo({ cobroDesde: '2026-02-31' }).errores.cobroDesde);
  assert.ok(malo({ precioTienda: '' }).errores.precioTienda);
  assert.ok(malo({ precioTienda: 'diez' }).errores.precioTienda);
  assert.ok(malo({ precioTienda: '-1' }).errores.precioTienda);
  assert.ok(malo({ precioTienda: '10.999' }).errores.precioTienda, 'máximo 2 decimales');
  assert.ok(malo({ precioTaxi: '10000' }).errores.precioTaxi);
  assert.equal(malo({ precioTienda: '0' }).ok, true, 'gratis es válido');
  assert.equal(malo({ precioTienda: '9999.99' }).ok, true);
  assert.ok(malo({ duracionDias: '0' }).errores.duracionDias);
  assert.ok(malo({ duracionDias: '366' }).errores.duracionDias);
  assert.ok(malo({ duracionDias: '30.5' }).errores.duracionDias);
  assert.equal(malo({ duracionDias: '365' }).ok, true);
  assert.ok(malo({ graciaDias: '31' }).errores.graciaDias);
  assert.ok(malo({ graciaDias: '-1' }).errores.graciaDias);
  assert.ok(malo({ diasGratisNuevas: '91' }).errores.diasGratisNuevas);
  assert.equal(malo({ diasGratisNuevas: '0' }).ok, true);
  assert.ok(malo({ beneficiario: 'A' }).errores.beneficiario);
  assert.ok(malo({ beneficiario: 'a'.repeat(81) }).errores.beneficiario);
});

test('configuración: sin números de teléfono en beneficiario ni instrucciones', () => {
  assert.ok(validarConfig(formOk({ beneficiario: 'Cruce City 987654321' })).errores.beneficiario);
  assert.ok(validarConfig(formOk({ instrucciones: 'Yapea al 987 654 321' })).errores.instrucciones);
  assert.equal(validarConfig(formOk({ instrucciones: '' })).ok, true, 'las instrucciones son opcionales');
  assert.ok(validarConfig(formOk({ instrucciones: 'a'.repeat(501) })).errores.instrucciones);
});

test('configuración: el QR respeta el tope y es obligatorio para encender el cobro', () => {
  assert.equal(validarConfig(formOk({ qrYape: 'a'.repeat(TOPE_IMAGEN) })).ok, true, 'límite exacto');
  assert.ok(validarConfig(formOk({ qrYape: 'a'.repeat(TOPE_IMAGEN + 1) })).errores.qrYape, 'límite + 1');
  assert.equal(validarConfig(formOk({ habilitada: false, qrYape: '' })).ok, true, 'apagado: se puede guardar sin QR');
  assert.ok(validarConfig(formOk({ habilitada: true, qrYape: '' })).errores.qrYape, 'encendido: exige QR');
  assert.equal(validarConfig(formOk({ habilitada: true })).config.habilitada, true);
});

test('ajuste manual: días enteros distintos de 0 entre −365 y 365, y motivo', () => {
  assert.deepEqual(validarAjuste({ dias: '5', motivo: 'Cortesía' }), { ok: true, errores: {}, dias: 5, motivo: 'Cortesía' });
  assert.equal(validarAjuste({ dias: '-3', motivo: 'Corrección' }).dias, -3);
  assert.equal(validarAjuste({ dias: '365', motivo: 'Año' }).ok, true);
  assert.equal(validarAjuste({ dias: '-365', motivo: 'Año' }).ok, true);
  for (const malo of ['', '0', '366', '-366', '1.5', 'cinco', '5 días', '+']) assert.ok(validarAjuste({ dias: malo, motivo: 'Motivo' }).errores.dias, `días ${malo}`);
  assert.ok(validarAjuste({ dias: '5', motivo: 'no' }).errores.motivo);
  assert.ok(validarAjuste({ dias: '5', motivo: '' }).errores.motivo);
  const dos = validarAjuste({ dias: '0', motivo: '' });
  assert.deepEqual(Object.keys(dos.errores).sort(), ['dias', 'motivo']);
});
