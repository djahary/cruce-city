#!/usr/bin/env node
/**
 * Genera la copia de PASO A de las reglas (decisión 0026, punto 2) a partir de la candidata completa (PASO B).
 *
 *   B = la candidata (`sdd/specs/026-registro-con-google/firestore.rules.candidata`): EXIGE lo nuevo y prohíbe lo viejo.
 *   A = esta copia: ACEPTA lo nuevo bien formado SIN exigirlo, y lo viejo sigue valiendo. Así Android y los paneles pueden pasar de uno en uno.
 *
 * Qué cambia de B a A (cada sustitución debe aplicarse EXACTAMENTE una vez; si la candidata cambia y una no encaja, el script falla):
 *   030  auditado() ≡ isAdmin(): la entrada de auditoría y su contador se aceptan (sus reglas no cambian) pero no se exigen.
 *   022  se vuelven a aceptar los campos viejos con la imagen en base64 (fotoPerfil, fotoPortada, fotoChofer, `imagenes` de productos, imagenUrl/imagen);
 *        numImagenes es opcional (si va, se valida); un subdocumento no mira numImagenes. La versión y los subdocumentos nuevos siguen validándose.
 *   029  la lectura de viajes de los choferes vuelve a ser la vieja (sin filtro por choferPreferido): las consultas sin whereIn siguen pasando.
 *   028  los comentarios de noticias vuelven a admitir la ausencia de uidAutor.
 *
 * Uso: node scripts/generar-paso-a.js   (escribe sdd/specs/026-registro-con-google/firestore.rules.paso-a.candidata)
 */
const fs = require('node:fs');
const path = require('node:path');

const DIR = path.join(__dirname, '..', '..', 'sdd', 'specs', '026-registro-con-google');
const ENTRADA = path.join(DIR, 'firestore.rules.candidata');
const SALIDA = path.join(DIR, 'firestore.rules.paso-a.candidata');

let s = fs.readFileSync(ENTRADA, 'utf8').replace(/\r\n/g, '\n');

function rep(nombre, a, b) {
  const n = s.split(a).length - 1;
  if (n !== 1) throw new Error(`Sustitución «${nombre}»: el texto aparece ${n} veces (debe ser 1). ¿Cambió la candidata?`);
  s = s.replace(a, () => b);
}
// Reemplaza una función entera (desde `function nombre(` hasta su llave de cierre en columna 4)
function repFuncion(nombre, cuerpo) {
  const ini = s.indexOf(`    function ${nombre}(`);
  if (ini < 0 || s.indexOf(`    function ${nombre}(`, ini + 1) >= 0) throw new Error(`Función «${nombre}» no encontrada o repetida`);
  const fin = s.indexOf('\n    }\n', ini);
  const cab = s.slice(ini, s.indexOf('{', ini) + 1);
  s = s.slice(0, ini) + `${cab}\n${cuerpo}` + s.slice(fin + 1);
}

rep('encabezado', '    // CRUCE CITY — Reglas de Firestore (spec 009, S1)',
  '    // *** PASO A (decisión 0026): ACEPTA lo nuevo sin exigirlo. Generado por functions/scripts/generar-paso-a.js desde la candidata (paso B): NO editar a mano ***\n    // CRUCE CITY — Reglas de Firestore (spec 009, S1)');

// 031 y exigencias del paso B: pasoB() es false en el paso A (no valen la limpieza, la fecha de resolución, la constancia obligatoria ni el cierre de borrados)
repFuncion('pasoB', '      return false;');

// 030
repFuncion('auditado', '      // PASO A: la entrada y su contador se aceptan (ver auditEntradaValida y las reglas de auditoria*) pero no se exigen.\n      return isAdmin();');

// 022
rep('perfilSinPrivados', "return !request.resource.data.keys().hasAny(['dni', 'telefono', 'fcmToken', 'fotoPerfil', 'fotoPortada', 'fotoChofer']);", "return !request.resource.data.keys().hasAny(['dni', 'telefono', 'fcmToken']);");
rep('perfilUpdateSinPrivados', "&& privadoNoCambia('fcmToken') && privadoNoCambia('fotoPerfil')\n        && privadoNoCambia('fotoPortada') && privadoNoCambia('fotoChofer');", "&& privadoNoCambia('fcmToken');");
repFuncion('urlImagenCrea', '      // PASO A: se sigue aceptando la imagen en base64 en estos campos.\n      return true;');
repFuncion('imagenesParCrea', "      let d = request.resource.data;\n      // PASO A: numImagenes es opcional (si va, se valida).\n      return !('numImagenes' in d) || (numForma(max) && completasOk(col, id, max));");
repFuncion('imagenesParEdita', "      let d = request.resource.data;\n      // PASO A: numImagenes es opcional (si va, se valida).\n      return !('numImagenes' in d) || d.numImagenes == resource.data.get('numImagenes', null) || (numForma(max) && completasOk(col, id, max));");
repFuncion('imagenNumOk', '      // PASO A: un subdocumento no mira numImagenes.\n      return true;');
rep('productos crea', "return !('imagenes' in request.resource.data) && versionImagenCrea('imagenesVersion', imgPath('productos', id, 'mini'))", "return versionImagenCrea('imagenesVersion', imgPath('productos', id, 'mini'))");
rep('productos edita', "return privadoNoCambia('imagenes') && versionImagenEdita('imagenesVersion', imgPath('productos', id, 'mini'))", "return versionImagenEdita('imagenesVersion', imgPath('productos', id, 'mini'))");

// 029
rep('viajes lectura', "|| (isChofer() && taxiVigente() && resource.data.choferPreferido in ['', request.auth.uid]);", '|| (isChofer() && taxiVigente()); // PASO A: sin filtro por choferPreferido (lo nuevo se acepta, no se exige)');

// 028
rep('comentarios de noticias', "allow create: if isAdmin() || (active() && request.resource.data.get('uidAutor', '') == request.auth.uid);\n        allow update: if isAdmin();", "allow create: if isAdmin() || active(); // PASO A: uidAutor no se exige todavía\n        allow update: if isAdmin();");

fs.writeFileSync(SALIDA, s.replace(/\n/g, '\r\n'));
console.log('✔ ' + path.relative(path.join(__dirname, '..', '..'), SALIDA) + ' generado (' + s.split('\n').length + ' líneas)');
