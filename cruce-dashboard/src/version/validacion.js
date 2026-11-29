// Spec 024 · validación de lo que el administrador publica en `appConfig/version`. Módulo PURO (sin Firebase, sin React, sin DOM):
// lo usan la pantalla Versiones y el script `sdd/tools/publicar-version/`, así las reglas viven en un solo sitio.
//
// Dos capas, a propósito:
//   · `validarVersion(datos)` = EXACTAMENTE lo que aceptan las reglas (`versionValida()` en firestore.rules; contrato en
//     sdd/specs/024-actualizacion-propia/spec.md «Contrato de campos»). Si dice «sí», Firestore no responde `permission-denied`.
//     Una prueba (`validacion.test.js`) recorre los casos de `functions/test/version.cases.js` y exige el mismo veredicto.
//   · `validarPublicacion(datos, opciones)` = lo anterior MÁS las exigencias del panel (código AAMMDDNN, mayor que el publicado,
//     enlace que no sea una página, notas sin teléfonos ni correos). Es más estricta que las reglas, nunca más permisiva.
import { sinTelefono } from '../membresia/validacion.js';
import { esAAMMDDNN } from './codigo.js';

export const CAMPOS = ['versionCode', 'versionName', 'apkUrl', 'sha256', 'minimaVersionCode', 'notas', 'tamanoBytes'];

export const LIMITES = {
  versionCode: { min: 1, max: 2100000000 },
  versionName: { min: 1, max: 30 },
  apkUrl: { max: 500 },
  sha256: { largo: 64 },
  minimaVersionCode: { min: 0 },
  notas: { max: 2000 },
  tamanoBytes: { min: 1, max: 2147483648 },
};

/** Mismas expresiones que las reglas (`matches` exige coincidencia completa; aquí `^…$`). */
const RE_URL = /^https:\/\/[^ ]+$/;
const RE_SHA = /^[0-9a-f]{64}$/;

/** Las reglas cuentan caracteres (no unidades UTF-16): `[...s].length`. */
const largo = (s) => [...s].length;
const esEntero = (v) => typeof v === 'number' && Number.isInteger(v);
const esTexto = (v) => typeof v === 'string';
const nombre = (c) => ({ versionCode: 'El código de versión', versionName: 'El nombre de la versión', apkUrl: 'El enlace de descarga', sha256: 'La huella SHA-256', minimaVersionCode: 'La versión mínima', notas: 'Las notas', tamanoBytes: 'El peso del archivo' })[c];

/** Huella escrita a mano o copiada de `apksigner`/`sha256sum` → 64 hexadecimales en minúsculas (quita espacios y «:»). */
export const normalizarSha = (texto) => String(texto ?? '').replace(/[\s:]/g, '').toLowerCase();

/**
 * Los 7 campos del contrato tal como se escribirían en Firestore → `{ ok, errores }`.
 * `errores` es un objeto `campo → mensaje` (`_forma` si no es un objeto, `_extra` si sobran campos).
 * Veredicto idéntico a `versionValida()` de las reglas.
 */
export const validarVersion = (datos) => {
  const errores = {};
  if (datos === null || typeof datos !== 'object' || Array.isArray(datos)) {
    return { ok: false, errores: { _forma: 'Los datos de la versión no tienen el formato esperado.' } };
  }
  const claves = Object.keys(datos).filter((k) => datos[k] !== undefined);
  const sobran = claves.filter((k) => !CAMPOS.includes(k));
  if (sobran.length) errores._extra = `Sobran campos que no son del contrato: ${sobran.join(', ')}.`;
  for (const c of CAMPOS) if (!claves.includes(c)) errores[c] = `Falta ${nombre(c).toLowerCase()}.`;

  const d = datos;
  const ponerSi = (c, mensaje) => { if (!errores[c] && mensaje) errores[c] = mensaje; };

  if (claves.includes('versionCode')) {
    const v = d.versionCode;
    ponerSi('versionCode', !esEntero(v) ? 'El código de versión debe ser un número entero.'
      : v < LIMITES.versionCode.min ? 'El código de versión debe ser 1 o más.'
        : v > LIMITES.versionCode.max ? `El código de versión no puede pasar de ${LIMITES.versionCode.max.toLocaleString('es-PE')}.` : '');
  }
  if (claves.includes('versionName')) {
    const v = d.versionName;
    ponerSi('versionName', !esTexto(v) ? 'El nombre de la versión debe ser un texto.'
      : largo(v) < LIMITES.versionName.min ? 'Escribe el nombre de la versión (por ejemplo 1.2).'
        : largo(v) > LIMITES.versionName.max ? `El nombre de la versión no puede pasar de ${LIMITES.versionName.max} caracteres.` : '');
  }
  if (claves.includes('apkUrl')) {
    const v = d.apkUrl;
    ponerSi('apkUrl', !esTexto(v) ? 'El enlace de descarga debe ser un texto.'
      : largo(v) > LIMITES.apkUrl.max ? `El enlace no puede pasar de ${LIMITES.apkUrl.max} caracteres.`
        : !RE_URL.test(v) ? 'El enlace debe empezar con https:// y no llevar espacios.' : '');
  }
  if (claves.includes('sha256')) {
    const v = d.sha256;
    ponerSi('sha256', !esTexto(v) ? 'La huella debe ser un texto.'
      : !RE_SHA.test(v) ? 'La huella SHA-256 debe tener exactamente 64 letras y números (0-9, a-f en minúsculas), sin dos puntos.' : '');
  }
  if (claves.includes('minimaVersionCode')) {
    const v = d.minimaVersionCode;
    ponerSi('minimaVersionCode', !esEntero(v) ? 'La versión mínima debe ser un número entero.'
      : v < LIMITES.minimaVersionCode.min ? 'La versión mínima no puede ser negativa.'
        : esEntero(d.versionCode) && v > d.versionCode ? 'La versión mínima no puede ser mayor que la versión que publicas (bloquearía a todos sin nada que instalar).' : '');
  }
  if (claves.includes('notas')) {
    const v = d.notas;
    ponerSi('notas', !esTexto(v) ? 'Las notas deben ser un texto (pueden ir vacías).'
      : largo(v) > LIMITES.notas.max ? `Las notas no pueden pasar de ${LIMITES.notas.max} caracteres.` : '');
  }
  if (claves.includes('tamanoBytes')) {
    const v = d.tamanoBytes;
    ponerSi('tamanoBytes', !esEntero(v) ? 'El peso del archivo debe ser un número entero de bytes.'
      : v < LIMITES.tamanoBytes.min ? 'El peso del archivo debe ser de al menos 1 byte.'
        : v > LIMITES.tamanoBytes.max ? 'El peso del archivo no puede pasar de 2 GiB (el tope de GitHub Releases).' : '');
  }
  return { ok: Object.keys(errores).length === 0, errores };
};

/**
 * Notas: lo lee cualquiera, también sin iniciar sesión. Error si llevan un teléfono (9 o más dígitos seguidos, ignorando espacios y guiones)
 * o un correo; aviso si nombran a la JASS (la app no tiene nada de la JASS: constitución §1).
 */
export const validarNotas = (texto) => {
  const t = String(texto ?? '');
  const errores = [];
  const avisos = [];
  if (!sinTelefono(t)) errores.push('Las notas no pueden llevar números de teléfono: las puede leer cualquiera, incluso sin cuenta.');
  if (/[^\s@]+@[^\s@]+\.[^\s@]+/.test(t)) errores.push('Las notas no pueden llevar correos electrónicos: las puede leer cualquiera, incluso sin cuenta.');
  if (/\bjass\b/i.test(t)) avisos.push('Las notas nombran a la JASS: la app es de la comunidad y no tiene nada de la JASS. Revisa el texto.');
  return { ok: errores.length === 0, errores, avisos };
};

/** Un enlace de descarga de GitHub Releases: `https://github.com/<dueño>/<repositorio>/releases/download/<etiqueta>/<archivo>`. */
export const esEnlaceDeReleases = (url) => /^https:\/\/github\.com\/[^/\s]+\/[^/\s]+\/releases\/download\/[^/\s]+\/[^/\s]+$/.test(String(url ?? ''));

/**
 * Enlace de descarga, más estricto que las reglas: https, sin ningún espacio en blanco, ≤ 500, y que NO sea una página
 * (termina en `.html`/`.htm`: la descarga entregaría una página y no el APK). Aviso si no parece de GitHub Releases.
 */
export const validarUrl = (url) => {
  const u = String(url ?? '');
  const errores = [];
  const avisos = [];
  if (!/^https:\/\//.test(u) || u.length <= 'https://'.length) errores.push('El enlace debe empezar con https:// (con http:// los teléfonos no lo aceptan).');
  else if (/\s/.test(u)) errores.push('El enlace no puede llevar espacios ni saltos de línea.');
  if (largo(u) > LIMITES.apkUrl.max) errores.push(`El enlace no puede pasar de ${LIMITES.apkUrl.max} caracteres.`);
  const ruta = u.replace(/[?#].*$/, '');
  if (/\.html?$/i.test(ruta)) errores.push('Ese enlace lleva a una página, no al archivo .apk. Usa el enlace directo de descarga del Release.');
  if (errores.length === 0 && !esEnlaceDeReleases(u)) avisos.push('No parece un enlace directo de GitHub Releases (…/releases/download/…). Comprueba que descargue el archivo .apk.');
  return { ok: errores.length === 0, errores, avisos };
};

/** Nombre con forma `1.2` o `1.2.3`; si no, aviso (no error: las reglas aceptan cualquier texto de 1 a 30). */
export const avisoDeNombre = (nombreVersion) => (/^\d+\.\d+(\.\d+)?$/.test(String(nombreVersion ?? '')) ? '' : 'El nombre suele tener la forma 1.2 o 1.2.3.');

/**
 * Validación completa para publicar desde el panel o el script: contrato (reglas) + exigencias del panel.
 * `publicado` = el documento que hay ahora (o `null`). `mismoCodigo: true` permite repetir el código publicado (corregir la versión actual).
 * Devuelve `{ ok, errores, avisos }` con `errores` como `campo → mensaje`.
 */
export const validarPublicacion = (datos, { publicado = null, mismoCodigo = false } = {}) => {
  const { errores } = validarVersion(datos);
  const avisos = [];
  const e = { ...errores };
  const poner = (c, m) => { if (!e[c]) e[c] = m; };
  const esObjeto = datos !== null && typeof datos === 'object' && !Array.isArray(datos);
  if (esObjeto) {
    if (esEntero(datos.versionCode) && !e.versionCode) {
      if (!esAAMMDDNN(datos.versionCode)) poner('versionCode', 'El código debe tener la forma AAMMDDNN: año, mes, día y número del día (por ejemplo 26112501).');
      else if (publicado && esEntero(publicado.versionCode)) {
        if (datos.versionCode < publicado.versionCode) poner('versionCode', `El código debe ser mayor que el publicado (${publicado.versionCode}): Android no baja de versión.`);
        else if (datos.versionCode === publicado.versionCode && !mismoCodigo) poner('versionCode', `Ya hay una versión publicada con el código ${publicado.versionCode}. Usa uno mayor, o «corregir la versión actual».`);
      }
    }
    if (esTexto(datos.apkUrl) && !e.apkUrl) {
      const r = validarUrl(datos.apkUrl);
      if (!r.ok) poner('apkUrl', r.errores[0]);
      avisos.push(...r.avisos);
    }
    if (esTexto(datos.notas) && !e.notas) {
      const r = validarNotas(datos.notas);
      if (!r.ok) poner('notas', r.errores[0]);
      avisos.push(...r.avisos);
    }
    if (esTexto(datos.versionName) && !e.versionName) {
      const a = avisoDeNombre(datos.versionName);
      if (a) avisos.push(a);
    }
  }
  return { ok: Object.keys(e).length === 0, errores: e, avisos };
};
