// Spec 024 · del formulario de la pantalla Versiones (todo texto, como sale de los campos) a los datos del contrato, y de vuelta.
// Módulo PURO con pruebas. Quien valida es `validacion.js`; aquí solo se arma y se carga.
import { normalizarSha, validarPublicacion, CAMPOS } from './validacion.js';
import { minimaParaTipo } from './codigo.js';

export const FORMULARIO_VACIO = { versionCode: '', versionName: '', apkUrl: '', sha256: '', tamanoBytes: '', tipo: 'opcional', minimaAvanzada: '', notas: '' };

/** Texto → entero (acepta espacios, como «7 202 699»); si no es solo dígitos devuelve el texto tal cual para que se señale el error. */
const aEntero = (t) => {
  const s = String(t ?? '').replace(/\s/g, '');
  return /^\d+$/.test(s) ? Number(s) : String(t ?? '').trim();
};

/** Formulario → los 7 campos del contrato. `publicado` = el documento actual (o `null`), para conservar la mínima en una opcional. */
export const armarDatos = (f, publicado = null) => {
  const versionCode = aEntero(f.versionCode);
  const avanzada = String(f.minimaAvanzada ?? '').trim();
  const minimaVersionCode = avanzada !== '' ? aEntero(avanzada)
    : minimaParaTipo(f.tipo === 'obligatoria' ? 'obligatoria' : 'opcional', publicado, Number.isInteger(versionCode) ? versionCode : 0);
  return {
    versionCode,
    versionName: String(f.versionName ?? '').trim(),
    apkUrl: String(f.apkUrl ?? '').trim(),
    sha256: normalizarSha(f.sha256),
    minimaVersionCode,
    notas: String(f.notas ?? '').trim(),
    tamanoBytes: aEntero(f.tamanoBytes),
  };
};

const FALTA = {
  versionCode: 'Escribe el código de versión (por ejemplo 26112501).',
  versionName: 'Escribe el nombre de la versión (por ejemplo 1.2).',
  apkUrl: 'Pega el enlace de descarga del APK.',
  sha256: 'Pega la huella SHA-256 del archivo.',
  tamanoBytes: 'Escribe el peso del archivo en bytes.',
};

/** Formulario → `{ ok, errores (campo → mensaje), avisos, datos }`. */
export const validarFormulario = (f, { publicado = null, mismoCodigo = false } = {}) => {
  const datos = armarDatos(f, publicado);
  const r = validarPublicacion(datos, { publicado, mismoCodigo });
  const errores = { ...r.errores };
  for (const [campo, mensaje] of Object.entries(FALTA)) if (datos[campo] === '') errores[campo] = mensaje;
  return { ok: Object.keys(errores).length === 0, errores, avisos: r.avisos, datos };
};

/** Datos del contrato → formulario (la mínima se reparte entre el tipo y las opciones avanzadas). */
export const formDesdeDatos = (d) => {
  const minima = d.minimaVersionCode;
  const obligatoria = Number.isInteger(minima) && minima > 0 && minima === d.versionCode;
  const texto = (v) => (v === undefined || v === null ? '' : String(v));
  return {
    versionCode: texto(d.versionCode),
    versionName: texto(d.versionName),
    apkUrl: texto(d.apkUrl),
    sha256: texto(d.sha256),
    tamanoBytes: texto(d.tamanoBytes),
    tipo: obligatoria ? 'obligatoria' : 'opcional',
    minimaAvanzada: Number.isInteger(minima) && minima > 0 && !obligatoria ? String(minima) : '',
    notas: texto(d.notas),
  };
};

/**
 * Texto de `datos-panel-<código>.json` (lo que escribe el script `publicar-version`) → `{ ok, form, descartados, faltan, comprobadoEn }`.
 * Se queda solo con los 7 campos del contrato; lo demás (el bloque `_script` y cualquier otra cosa) se descarta. `comprobadoEn` sale de `_script.verificadoEn`.
 */
export const cargarDatosDelScript = (texto) => {
  let json;
  try { json = JSON.parse(String(texto ?? '')); } catch { return { ok: false, error: 'Ese texto no es un JSON válido. Pega el contenido completo de datos-panel-….json.' }; }
  if (json === null || typeof json !== 'object' || Array.isArray(json)) return { ok: false, error: 'Ese archivo no tiene datos de una versión.' };
  const datos = Object.fromEntries(CAMPOS.filter((c) => json[c] !== undefined).map((c) => [c, json[c]]));
  if (Object.keys(datos).length === 0) return { ok: false, error: 'Ese archivo no tiene datos de una versión (faltan los campos del contrato).' };
  const bloque = json._script && typeof json._script === 'object' ? json._script : null;
  return {
    ok: true,
    form: formDesdeDatos(datos),
    descartados: Object.keys(json).filter((k) => k !== '_script' && !CAMPOS.includes(k)),
    faltan: CAMPOS.filter((c) => datos[c] === undefined),
    comprobadoEn: typeof bloque?.verificadoEn === 'string' ? bloque.verificadoEn : null,
  };
};
