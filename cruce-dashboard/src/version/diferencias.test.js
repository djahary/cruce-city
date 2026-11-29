import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import {
  etiquetaDeAccion, ETIQUETAS_ACCION, tipoDe, describirTipo, resumenDeCambios, avisoDeCorreccion, consecuenciasObligatoria, FRASE_DE_ALCANCE,
} from './diferencias.js';
import { leerStringsAndroid, formatearTexto, textosVistaPrevia, CLAVES_VISTA_PREVIA } from './textos.js';

const SHA_A = 'a'.repeat(64);
const SHA_B = 'b'.repeat(64);
const PUB = { versionCode: 26112501, versionName: '1.1', apkUrl: 'https://github.com/x/y/releases/download/v1.1/c.apk', sha256: SHA_A, minimaVersionCode: 0, notas: 'Vieja', tamanoBytes: 7202699 };
const NUEVA = { versionCode: 26112601, versionName: '1.2', apkUrl: 'https://github.com/x/y/releases/download/v1.2/c.apk', sha256: SHA_B, minimaVersionCode: 26112601, notas: '', tamanoBytes: 7300000 };

test('acciones del historial: las cuatro de Seguridad, en español y con respaldo', () => {
  assert.deepEqual(Object.keys(ETIQUETAS_ACCION), ['publicada', 'obligatoria', 'obligacion_quitada', 'corregida']);
  assert.equal(etiquetaDeAccion('publicada'), 'Publicada');
  assert.equal(etiquetaDeAccion('obligacion_quitada'), 'Obligación quitada');
  assert.equal(etiquetaDeAccion('borrada'), 'Desconocida');
});

test('tipoDe y describirTipo', () => {
  assert.equal(tipoDe({ minimaVersionCode: 0 }), 'opcional');
  assert.equal(tipoDe({ minimaVersionCode: 26112501 }), 'obligatoria');
  assert.equal(tipoDe(null), 'opcional');
  assert.equal(describirTipo({ minimaVersionCode: 0 }), 'Opcional');
  assert.equal(describirTipo({ minimaVersionCode: 26112501 }), 'Obligatoria para versiones anteriores a 26112501');
});

test('resumenDeCambios: la primera publicación no tiene «antes»', () => {
  const filas = resumenDeCambios(null, NUEVA);
  assert.equal(filas.length, 7);
  assert.ok(filas.every((f) => f.antes === '—' && f.cambia));
  assert.equal(filas.find((f) => f.campo === 'tamanoBytes').despues, '7 MB', '7 300 000 B = 6,96 MB, que sube a 7');
});

test('resumenDeCambios: solo cambia lo que cambió', () => {
  const filas = resumenDeCambios(PUB, { ...PUB, notas: 'Nueva' });
  assert.deepEqual(filas.filter((f) => f.cambia).map((f) => f.campo), ['notas']);
});

test('resumenDeCambios: versión nueva y obligatoria; huella corta; peso legible', () => {
  const filas = Object.fromEntries(resumenDeCambios(PUB, NUEVA).map((f) => [f.campo, f]));
  assert.equal(filas.versionCode.antes, '26112501');
  assert.equal(filas.versionCode.despues, '26112601');
  assert.equal(filas.tamanoBytes.antes, '6,9 MB');
  assert.equal(filas.tamanoBytes.despues, '7 MB');
  assert.equal(filas.sha256.despues, `${'b'.repeat(12)}…`);
  assert.equal(filas.minimaVersionCode.antes, 'Opcional');
  assert.equal(filas.minimaVersionCode.despues, 'Obligatoria para versiones anteriores a 26112601');
  assert.equal(filas.notas.despues, '(sin notas)');
});

test('resumenDeCambios: notas largas se acortan', () => {
  const f = resumenDeCambios(PUB, { ...NUEVA, notas: 'x'.repeat(100) }).find((x) => x.campo === 'notas');
  assert.equal(f.despues.length, 61);
});

test('avisoDeCorreccion: solo si es el mismo código y cambian enlace o huella', () => {
  assert.equal(avisoDeCorreccion(PUB, { ...PUB, notas: 'otra' }), '');
  assert.equal(avisoDeCorreccion(null, PUB), '');
  assert.equal(avisoDeCorreccion(PUB, NUEVA), '', 'otro código: no es una corrección');
  assert.match(avisoDeCorreccion(PUB, { ...PUB, sha256: SHA_B }), /rechazarán/);
  assert.match(avisoDeCorreccion(PUB, { ...PUB, apkUrl: 'https://otro.com/a.apk' }), /rechazarán/);
});

test('consecuenciasObligatoria: seis frases con el código y sin bloquear la salida', () => {
  const c = consecuenciasObligatoria(26112601);
  assert.equal(c.length, 6);
  assert.match(c[0], /anterior a 26112601/);
  assert.match(c[0], /No hay botón «Más tarde»/);
  assert.match(c[1], /aunque no tengan internet/);
  assert.match(c[4], /Quitar la obligación/);
  assert.match(c[4], /sin internet siguen bloqueados/);
  for (const frase of c) assert.doesNotMatch(frase, /undefined|NaN/);
});

test('frase de alcance', () => {
  assert.match(FRASE_DE_ALCANCE, /24 horas/);
});

// ─────────── Textos de Android ───────────
const XML = `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- <string name="actualizacion_comentada">no</string> -->
    <string name="app_name">Cruce City</string>
    <string name="actualizacion_titulo_opcional">Hay una versión nueva</string>
    <string name="actualizacion_titulo_obligatoria" translatable="true">Actualización necesaria</string>
    <string name="actualizacion_version_tamano">Versión %1$s · %2$s</string>
    <string name="actualizacion_aviso_obligatoria">Esta actualización es necesaria para seguir usando la app.</string>
    <string name="actualizacion_boton_actualizar">Actualizar ahora</string>
    <string name="actualizacion_con_escapes">No funciona\\'s &amp; \\"más\\"\\nlínea</string>
    <string name="actualizacion_cdata"><![CDATA[<b>Hola</b>]]></string>
</resources>`;

test('leerStringsAndroid: solo el prefijo, sin comentarios, con escapes', () => {
  const m = leerStringsAndroid(XML);
  assert.equal(m.app_name, undefined);
  assert.equal(m.actualizacion_comentada, undefined);
  assert.equal(m.actualizacion_titulo_opcional, 'Hay una versión nueva');
  assert.equal(m.actualizacion_titulo_obligatoria, 'Actualización necesaria');
  assert.equal(m.actualizacion_con_escapes, 'No funciona\'s & "más"\nlínea');
  assert.equal(m.actualizacion_cdata, '<b>Hola</b>');
  assert.equal(leerStringsAndroid(XML, 'app_').app_name, 'Cruce City');
  assert.deepEqual(leerStringsAndroid(''), {});
  assert.deepEqual(leerStringsAndroid(null), {});
});

test('formatearTexto: %1$s, %2$s y %s', () => {
  assert.equal(formatearTexto('Versión %1$s · %2$s', '1.2', '6,9 MB'), 'Versión 1.2 · 6,9 MB');
  assert.equal(formatearTexto('%s y %s', 'a', 'b'), 'a y b');
  assert.equal(formatearTexto('%2$s %1$s', 'a', 'b'), 'b a');
  assert.equal(formatearTexto('sin marcas'), 'sin marcas');
  assert.equal(formatearTexto('%1$d %% · %2$s', 42, '6,9 MB'), '42 % · 6,9 MB');
});

test('textosVistaPrevia: devuelve lo que hay y nombra lo que falta', () => {
  const { textos, faltan } = textosVistaPrevia(leerStringsAndroid(XML));
  assert.equal(textos.tituloOpcional, 'Hay una versión nueva');
  assert.equal(textos.botonActualizar, 'Actualizar ahora');
  assert.deepEqual(faltan, ['actualizacion_boton_mas_tarde', 'actualizacion_boton_como_instalar', 'actualizacion_boton_cerrar_sesion']);
  assert.deepEqual(textosVistaPrevia({}).faltan.length, Object.keys(CLAVES_VISTA_PREVIA).length);
});

// El archivo real de Android (solo lectura). Android está moviendo los textos con prefijo `actualizacion_` (decisión 0017 §6):
// hasta que termine, la prueba se omite y se ve en el informe. Cuando existan, exige que estén todos los que usa la maqueta.
const RUTA = fileURLToPath(new URL('../../../app/src/main/res/values/strings.xml', import.meta.url));
const real = existsSync(RUTA) ? leerStringsAndroid(readFileSync(RUTA, 'utf8')) : {};
test('strings.xml de Android: la maqueta tiene todos los textos que necesita', { skip: Object.keys(real).length ? false : 'Android aún no movió los textos a strings.xml (prefijo actualizacion_); no verificado' }, () => {
  const { faltan } = textosVistaPrevia(real);
  assert.deepEqual(faltan, [], 'faltan recursos: ajusta CLAVES_VISTA_PREVIA a la lista de plan.md de Android');
});
