import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import {
  TOPE_MINIATURA, TOPE_COMPLETA, PATRON_VERSION, TIPOS, idsDe, esUrlRemota, quitarPrefijo, esBase64,
} from './contrato.js';
import { cadenaDeVersion, versionDe, versionDeDocumento, versionDePerfil, esVersionValida } from './version.js';
import { planDeEscritura, idsABorrar, camposAQuitar, camposViejos, decidirImagenes } from './plan.js';
import { imagenDe, srcDeImagen, claveDeCache, rutaDeImagen, imagenesDelPrincipal } from './lectura.js';
import { crearCache } from './cache.js';

const MINI = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==';
const COMPLETA = '/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAMCAgMCAgMDAwMEAwMEBQgFBQQEBQoHBwYIDAoMDAsKCwsNDhIQDQ4RDgsLEBYQERMUFRUVDA8XGBYUGBIUFRT/';

// ───────── vectores compartidos con Android y el panel móvil ─────────
const RUTA_VECTORES = fileURLToPath(new URL('../../../sdd/specs/022-miniaturas-y-salida-de-datos/vectores-version.json', import.meta.url));
test('vectores de versión (compartidos con Android): cada caso da su versión', { skip: existsSync(RUTA_VECTORES) ? false : 'no está vectores-version.json en este equipo; no verificado' }, async () => {
  const v = JSON.parse(readFileSync(RUTA_VECTORES, 'utf8'));
  assert.equal(v.casos.length, 3);
  for (const c of v.casos) {
    const cadenas = c.orden.map((id) => c.imagenes[id]);
    assert.equal(cadenaDeVersion(cadenas), c.cadenaUnida, c.nombre);
    assert.equal(await versionDe(cadenas), c.version, c.nombre);
    assert.match(c.version, PATRON_VERSION);
  }
});

test('versión: 16 hex del SHA-256 de las cadenas unidas con «|» (vector fijo calculado con otra herramienta)', async () => {
  // sha256("a|b") = ... los 16 primeros; el valor sale del módulo crypto de Node y se fija aquí
  assert.equal(await versionDe(['abc']), 'ba7816bf8f01cfea', 'SHA-256 de «abc» (vector de la norma FIPS 180)');
  assert.equal(cadenaDeVersion(['a', 'b', 'c']), 'a|b|c');
  assert.equal(await versionDe(['a', 'b']), await versionDe(['a|b']), 'unir con | es lo mismo que una sola cadena con |');
});

test('versión: UTF-8 y orden importan', async () => {
  assert.notEqual(await versionDe(['a', 'b']), await versionDe(['b', 'a']));
  assert.notEqual(await versionDe(['á']), await versionDe(['a']));
  assert.match(await versionDe(['ñandú']), PATRON_VERSION);
});

test('versionDeDocumento y versionDePerfil siguen el orden del contrato', async () => {
  assert.equal(await versionDeDocumento(MINI, [COMPLETA]), await versionDe([MINI, COMPLETA]));
  assert.equal(await versionDeDocumento(MINI), await versionDe([MINI]));
  assert.equal(await versionDePerfil('AV', 'PE'), await versionDe(['AV', 'PE']));
  assert.equal(await versionDePerfil('AV'), await versionDe(['AV']));
});

test('esVersionValida: 16 hex en minúsculas', () => {
  assert.equal(esVersionValida('0123456789abcdef'), true);
  for (const mala of ['0123456789abcde', '0123456789abcdef0', '0123456789ABCDEF', '0123456789abcdeg', '', null, 5]) assert.equal(esVersionValida(mala), false, String(mala));
});

// ───────── contrato ─────────
test('topes del contrato (decisión 0032): 60 000 la miniatura y 300 000 la completa', () => {
  assert.equal(TOPE_MINIATURA, 60000);
  assert.equal(TOPE_COMPLETA, 300000);
});

test('tipos: obras entra como noticias; productos y publicaciones admiten 3', () => {
  assert.equal(TIPOS.obras.max, 1);
  assert.equal(TIPOS.obras.campoUrl, 'imageUrl', 'las obras guardan su URL en imageUrl');
  assert.equal(TIPOS.noticias.max, 1);
  assert.equal(TIPOS.promociones.max, 1);
  assert.equal(TIPOS.publicidad.max, 1);
  assert.equal(TIPOS.productos.max, 3);
  assert.equal(TIPOS.publicaciones.max, 3);
  assert.equal(TIPOS.users, undefined, 'el perfil no lo sube el panel');
});

test('idsDe: mini y 1..max; un tipo desconocido, ninguno', () => {
  assert.deepEqual(idsDe('noticias'), ['mini', '1']);
  assert.deepEqual(idsDe('productos'), ['mini', '1', '2', '3']);
  assert.deepEqual(idsDe('avatar'), []);
  assert.ok(!idsDe('productos').includes('avatar'));
  assert.ok(!idsDe('productos').includes('4'));
  assert.ok(!idsDe('noticias').includes('2'));
});

test('esUrlRemota: https sin espacios, hasta 500', () => {
  assert.equal(esUrlRemota('https://ejemplo.com/a.jpg'), true);
  assert.equal(esUrlRemota('https://' + 'a'.repeat(492)), true);
  for (const mala of ['http://x.com/a.jpg', 'data:image/jpeg;base64,AAAA', 'https://x.com/a b.jpg', 'https://' + 'a'.repeat(493), '', null, 5]) assert.equal(esUrlRemota(mala), false, String(mala));
});

test('quitarPrefijo y esBase64', () => {
  assert.equal(quitarPrefijo('data:image/jpeg;base64,AAAA'), 'AAAA');
  assert.equal(quitarPrefijo('AAAA'), 'AAAA');
  assert.equal(quitarPrefijo(null), '');
  assert.equal(esBase64('AAAA'), true);
  assert.equal(esBase64('AA/+=='), true);
  for (const mala of ['', 'no es base64!', '<b>', null, 5]) assert.equal(esBase64(mala), false, String(mala));
});

// ───────── plan de escritura ─────────
test('planDeEscritura: miniatura y una completa con la MISMA versión en el principal y en cada subdocumento', async () => {
  const p = await planDeEscritura('noticias', { mini: MINI, completas: [COMPLETA] });
  assert.equal(p.ok, true);
  assert.equal(p.principal.numImagenes, 1);
  assert.match(p.principal.imagenesVersion, PATRON_VERSION);
  assert.deepEqual(p.subdocumentos.map((s) => s.id), ['mini', '1']);
  for (const s of p.subdocumentos) {
    assert.deepEqual(Object.keys(s.data).sort(), ['data', 'version']);
    assert.equal(s.data.version, p.principal.imagenesVersion);
  }
  assert.equal(p.subdocumentos[0].data.data, MINI);
  assert.equal(p.principal.imagenesVersion, await versionDe([MINI, COMPLETA]));
});

test('planDeEscritura: producto con tres completas, y solo miniatura (numImagenes 0)', async () => {
  const tres = await planDeEscritura('productos', { mini: MINI, completas: [COMPLETA, COMPLETA, COMPLETA] });
  assert.equal(tres.ok, true);
  assert.deepEqual(tres.subdocumentos.map((s) => s.id), ['mini', '1', '2', '3']);
  assert.equal(tres.principal.numImagenes, 3);
  const cero = await planDeEscritura('productos', { mini: MINI });
  assert.equal(cero.ok, true);
  assert.equal(cero.principal.numImagenes, 0);
  assert.deepEqual(cero.subdocumentos.map((s) => s.id), ['mini']);
});

test('planDeEscritura: topes (60 000 / 60 001 y 300 000 / 300 001) y máximo por tipo', async () => {
  assert.equal((await planDeEscritura('noticias', { mini: 'A'.repeat(60000) })).ok, true);
  assert.equal((await planDeEscritura('noticias', { mini: 'A'.repeat(60001) })).ok, false);
  assert.equal((await planDeEscritura('noticias', { mini: 'A'.repeat(15001) })).ok, true, 'ya no es el tope viejo');
  assert.equal((await planDeEscritura('noticias', { mini: MINI, completas: ['A'.repeat(300000)] })).ok, true);
  assert.equal((await planDeEscritura('noticias', { mini: MINI, completas: ['A'.repeat(300001)] })).ok, false);
  assert.equal((await planDeEscritura('noticias', { mini: MINI, completas: [COMPLETA, COMPLETA] })).ok, false, 'noticias admite 1');
  assert.equal((await planDeEscritura('productos', { mini: MINI, completas: [COMPLETA, COMPLETA, COMPLETA, COMPLETA] })).ok, false, 'productos admite 3');
});

test('planDeEscritura: entradas malas se rechazan con un mensaje en español y sin escribir nada', async () => {
  for (const malo of [{ mini: '' }, { mini: null }, { mini: 'no es base64!' }, { mini: MINI, completas: ['<b>'] }, { mini: 'data:image/jpeg;base64,AAAA' }]) {
    const p = await planDeEscritura('noticias', malo);
    assert.equal(p.ok, false, JSON.stringify(malo).slice(0, 40));
    assert.match(p.errores[0], /[A-Za-zÁ-ú]/);
    assert.equal(p.subdocumentos, undefined);
  }
  assert.equal((await planDeEscritura('perfiles', { mini: MINI })).ok, false);
});

test('planDeEscritura: el mismo contenido da la misma versión y otro contenido otra', async () => {
  const a = await planDeEscritura('obras', { mini: MINI, completas: [COMPLETA] });
  const b = await planDeEscritura('obras', { mini: MINI, completas: [COMPLETA] });
  const c = await planDeEscritura('obras', { mini: MINI, completas: [MINI] });
  assert.equal(a.principal.imagenesVersion, b.principal.imagenesVersion);
  assert.notEqual(a.principal.imagenesVersion, c.principal.imagenesVersion);
});

test('idsABorrar: mini y las completas que había', () => {
  assert.deepEqual(idsABorrar('productos', 2), ['mini', '1', '2']);
  assert.deepEqual(idsABorrar('productos', 0), ['mini']);
  assert.deepEqual(idsABorrar('noticias', 1), ['mini', '1']);
  assert.deepEqual(idsABorrar('noticias', 5), ['mini', '1'], 'nunca más de lo que admite el tipo');
  assert.deepEqual(idsABorrar('noticias', undefined), ['mini']);
  assert.deepEqual(idsABorrar('raro', 2), []);
});

test('camposViejos: base64 en el campo de URL o la lista `imagenes` de productos', () => {
  assert.deepEqual(camposViejos('noticias', { imagenUrl: 'data:image/jpeg;base64,AAAA' }), ['imagenUrl']);
  assert.deepEqual(camposViejos('noticias', { imagenUrl: 'https://x.com/a.jpg' }), []);
  assert.deepEqual(camposViejos('noticias', { imagenUrl: '' }), []);
  assert.deepEqual(camposViejos('promociones', { imagen: 'AAAA' }), ['imagen']);
  assert.deepEqual(camposViejos('productos', { imagenes: ['AAAA'] }), ['imagenes']);
  assert.deepEqual(camposViejos('productos', {}), []);
  assert.deepEqual(camposViejos('raro', { imagen: 'AAAA' }), []);
});

test('camposAQuitar: los dos campos nuevos más los viejos', () => {
  assert.deepEqual(camposAQuitar('promociones', { imagen: 'AAAA' }), ['imagenesVersion', 'numImagenes', 'imagen']);
  assert.deepEqual(camposAQuitar('noticias', { imagenUrl: 'https://x.com/a.jpg' }), ['imagenesVersion', 'numImagenes']);
});

test('decidirImagenes: fotos nuevas escriben; sin tocar se conserva; si no, se quitan y vale la URL https', () => {
  const ex = { version: '0123456789abcdef', numImagenes: 1 };
  assert.deepEqual(decidirImagenes({ existente: ex, fotos: { mini: 'A' }, tocado: true }), { modo: 'escribir', url: '', error: '' });
  assert.equal(decidirImagenes({ existente: ex, tocado: false }).modo, 'conservar');
  assert.equal(decidirImagenes({ existente: null, tocado: false }).modo, 'quitar', 'sin imagen previa no hay nada que conservar');
  assert.deepEqual(decidirImagenes({ existente: ex, url: 'https://x.com/a.jpg', tocado: true }), { modo: 'quitar', url: 'https://x.com/a.jpg', error: '' });
  assert.deepEqual(decidirImagenes({ existente: ex, url: '', tocado: true }), { modo: 'quitar', url: '', error: '' });
  const mala = decidirImagenes({ existente: null, url: 'http://x.com/a.jpg', tocado: true });
  assert.equal(mala.modo, 'quitar');
  assert.match(mala.error, /https:\/\//);
  assert.equal(decidirImagenes({ url: '  https://x.com/b.jpg ', tocado: true }).url, 'https://x.com/b.jpg');
  assert.equal(decidirImagenes().modo, 'quitar');
});

// ───────── lectura ─────────
test('imagenDe: exactamente {version, data}; todo lo demás es null', () => {
  assert.deepEqual(imagenDe({ version: '0123456789abcdef', data: MINI }), { version: '0123456789abcdef', data: MINI });
  for (const mala of [null, undefined, 'x', {}, { version: 'corta', data: MINI }, { version: '0123456789abcdef', data: '' }, { version: '0123456789abcdef', data: 5 }]) assert.equal(imagenDe(mala), null, JSON.stringify(mala));
});

test('srcDeImagen: PNG o JPEG válidos; nunca HTML', () => {
  assert.ok(srcDeImagen({ version: 'x', data: MINI }).startsWith('data:image/png;base64,'));
  assert.ok(srcDeImagen({ version: 'x', data: COMPLETA }).startsWith('data:image/jpeg;base64,'));
  assert.equal(srcDeImagen({ version: 'x', data: '<img src=x onerror=alert(1)>' }), null);
  assert.equal(srcDeImagen(null), null);
});

test('claves y rutas: ruta#version, noticias/n1/imagenes/mini', () => {
  assert.equal(claveDeCache('noticias/n1/imagenes/mini', '0123456789abcdef'), 'noticias/n1/imagenes/mini#0123456789abcdef');
  assert.equal(rutaDeImagen('noticias', 'n1', 'mini'), 'noticias/n1/imagenes/mini');
  assert.notEqual(claveDeCache('a', 'v1'), claveDeCache('a', 'v2'));
});

test('imagenesDelPrincipal: versión y numImagenes, o null si no hay imagen', () => {
  assert.deepEqual(imagenesDelPrincipal({ imagenesVersion: '0123456789abcdef', numImagenes: 2 }), { version: '0123456789abcdef', numImagenes: 2 });
  assert.deepEqual(imagenesDelPrincipal({ imagenesVersion: '0123456789abcdef' }), { version: '0123456789abcdef', numImagenes: 0 });
  assert.equal(imagenesDelPrincipal({}), null);
  assert.equal(imagenesDelPrincipal({ imagenesVersion: 'mala' }), null);
  assert.equal(imagenesDelPrincipal(null), null);
});

// ───────── caché de sesión (solo memoria) ─────────
test('caché: guarda, devuelve, descarta la menos usada y no persiste nada', () => {
  const c = crearCache(2);
  c.set('a', 1); c.set('b', 2);
  assert.equal(c.get('a'), 1, 'a pasa a ser la más reciente');
  c.set('c', 3);
  assert.equal(c.has('b'), false, 'b era la menos usada');
  assert.equal(c.has('a'), true);
  assert.equal(c.tamano, 2);
  assert.equal(c.get('zzz'), undefined);
  c.vaciar();
  assert.equal(c.tamano, 0);
});

// ───────── paridad con las reglas candidatas (solo lectura; se omite visiblemente si no están) ─────────
const CANDIDATA = fileURLToPath(new URL('../../../firestore.rules', import.meta.url)); // el archivo vivo (la candidata de la 026 ya es histórico: decisión 0032)
test('topes, versión y tipos coinciden con firestore.rules', { skip: existsSync(CANDIDATA) ? false : 'no está firestore.rules en este equipo; no verificado' }, () => {
  const reglas = readFileSync(CANDIDATA, 'utf8');
  assert.match(reglas, /d\.data\.size\(\) <= tope/);
  assert.match(reglas, /imgId == 'mini' \? 60000 : 300000/);
  assert.match(reglas, /imagenesVersion/);
  assert.match(reglas, /numImagenes/);
  assert.match(reglas, /d\.keys\(\)\.hasOnly\(\['version', 'data'\]\)/);
  for (const [col, max] of [['noticias', 1], ['obras', 1], ['promociones', 1], ['publicidad', 1]]) {
    assert.match(reglas, new RegExp(`imagenVersionPadre\\('${col}'`), col);
    assert.equal(TIPOS[col].max, max);
  }
  assert.match(reglas, /imgId in \['mini', '1'\]/);
});
