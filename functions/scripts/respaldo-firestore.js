#!/usr/bin/env node
/**
 * Respaldo local de Firestore sin pasar a Blaze (decisión 0030, punto 4; aviso de privacidad, obligación 4.8).
 *
 * El plan Spark no permite la exportación gestionada de Google, así que este script lee TODA la base (colecciones y subcolecciones) con la
 * cuenta de servicio y la guarda como JSON en una carpeta del equipo del dueño, FUERA del repositorio.
 *
 *   respaldar   node scripts/respaldo-firestore.js respaldar  --destino=<carpeta fuera del repo>                             (emulador)
 *               node scripts/respaldo-firestore.js respaldar  --destino=<carpeta fuera del repo> --produccion --confirmo=SI
 *     Por omisión lee las colecciones que NOMBRAN LAS REGLAS con consultas de grupo: ≈ 1 lectura por documento (decisión 0030, punto 12).
 *     Opciones: --colecciones=a,b (solo esas, en cualquier profundidad) y --sin-colecciones=a,b (todas menos esas): reparten el respaldo en
 *     varios días; --reglas=<archivo> (por omisión firestore.rules); --exhaustivo (pregunta a cada documento por sus subcolecciones: ≈ 2,5
 *     lecturas por documento, halla subcolecciones que las reglas no nombran); --fantasmas (exhaustivo + padres que no existen: ≈ 3,6).
 *   comparar    node scripts/respaldo-firestore.js comparar   --desde=<carpeta del respaldo>                             (solo emulador)
 *   restaurar   node scripts/respaldo-firestore.js restaurar  --desde=<carpeta del respaldo> [--vaciar]                   (solo emulador)
 *
 * Reglas de seguridad (se niega si no se cumplen):
 *  - `respaldar` NO escribe dentro del repositorio (ni dentro de una carpeta enlazada hacia él).
 *  - La llave de la cuenta de servicio llega SOLO por la variable de entorno GOOGLE_APPLICATION_CREDENTIALS, debe estar FUERA del repositorio
 *    y no se imprime nunca (ni su ruta ni su contenido). El proyecto sale de la propia llave: este archivo no lo trae.
 *  - Contra producción solo LEE y pide `--produccion --confirmo=SI`.
 *  - `restaurar` y `comparar` solo funcionan contra un emulador local (FIRESTORE_EMULATOR_HOST en localhost). Restaurar en producción
 *    no existe: sería una operación del dueño con su abogado y su contador, no un script.
 *
 * Formato: una carpeta `respaldo-AAAAMMDD-HHMMSS/` con un `.ndjson` por colección de primer nivel (una línea por documento: ruta completa +
 * datos) y `manifiesto.json` (cuántos documentos hay en cada archivo y su SHA-256, para detectar archivos dañados al restaurar).
 * Tipos de Firestore que no existen en JSON (fecha, punto geográfico, referencia, bytes, NaN/Infinity) se guardan como `{"__t": ...}`.
 * Límite conocido: un número decimal sin parte fraccionaria (5.0) vuelve como entero (5): el SDK de Node no distingue entre los dos.
 *
 * No copia Authentication (cuentas y claims de admin): ver README.
 */
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const readline = require('node:readline');

const REPO = path.resolve(__dirname, '..', '..');
const PAGINA = 300;

// ---------------------------------------------------------------------------------------------------------------------------------
// Utilidades puras (las prueba functions/test/respaldo.test.js)
// ---------------------------------------------------------------------------------------------------------------------------------

/** Ruta real de lo que exista más arriba (resuelve enlaces) + el resto sin existir aún. */
function rutaReal(p) {
  let actual = path.resolve(p);
  const resto = [];
  while (!fs.existsSync(actual)) {
    const padre = path.dirname(actual);
    if (padre === actual) break;
    resto.unshift(path.basename(actual));
    actual = padre;
  }
  let real = actual;
  try { real = fs.realpathSync.native(actual); } catch { /* se queda con la ruta resuelta */ }
  return path.join(real, ...resto);
}

/** ¿`hija` está dentro de `base` (o es la misma)? Sin distinguir mayúsculas en Windows. */
function estaDentro(hija, base) {
  const norm = (x) => (process.platform === 'win32' ? x.toLowerCase() : x);
  const rel = path.relative(norm(rutaReal(base)), norm(rutaReal(hija)));
  return rel === '' || (!rel.startsWith('..') && !path.isAbsolute(rel));
}

function esLocal(h) {
  return typeof h === 'string' && /^(localhost|127\.0\.0\.1|\[::1\]|::1)(:\d+)?$/.test(h);
}

function sha256(texto) { return crypto.createHash('sha256').update(texto).digest('hex'); }

/** Ordena las claves para que dos documentos iguales den el mismo texto. */
function canonico(v) {
  if (Array.isArray(v)) return v.map(canonico);
  if (v && typeof v === 'object') {
    const o = {};
    for (const k of Object.keys(v).sort()) o[k] = canonico(v[k]);
    return o;
  }
  return v;
}

/** Valor de Firestore → valor JSON. `F` = admin.firestore (para reconocer Timestamp, GeoPoint y referencias). */
function codificar(v, F) {
  if (v === null || typeof v === 'boolean' || typeof v === 'string') return v;
  if (typeof v === 'number') return Number.isFinite(v) ? v : { __t: 'num', v: String(v) };
  if (v instanceof F.Timestamp) return { __t: 'ts', s: v.seconds, n: v.nanoseconds };
  if (v instanceof F.GeoPoint) return { __t: 'geo', lat: v.latitude, lng: v.longitude };
  if (v instanceof F.DocumentReference) return { __t: 'ref', p: v.path };
  if (v instanceof Uint8Array) return { __t: 'bytes', b64: Buffer.from(v).toString('base64') };
  if (Array.isArray(v)) return v.map((x) => codificar(x, F));
  if (v && typeof v === 'object') {
    const o = {};
    for (const [k, x] of Object.entries(v)) o[k] = codificar(x, F);
    return Object.prototype.hasOwnProperty.call(o, '__t') ? { __t: 'map', v: o } : o;
  }
  throw new Error(`tipo no soportado: ${typeof v}`);
}

/** Valor JSON → valor de Firestore. `db` hace falta para las referencias. */
function decodificar(v, F, db) {
  if (Array.isArray(v)) return v.map((x) => decodificar(x, F, db));
  if (v && typeof v === 'object') {
    switch (v.__t) {
      case 'num': return Number(v.v);
      case 'ts': return new F.Timestamp(v.s, v.n);
      case 'geo': return new F.GeoPoint(v.lat, v.lng);
      case 'ref': return db.doc(v.p);
      case 'bytes': return Buffer.from(v.b64, 'base64');
      case 'map': return Object.fromEntries(Object.entries(v.v).map(([k, x]) => [k, decodificar(x, F, db)]));
      case undefined: return Object.fromEntries(Object.entries(v).map(([k, x]) => [k, decodificar(x, F, db)]));
      default: throw new Error(`marca de tipo desconocida: ${v.__t}`);
    }
  }
  return v;
}

function sello(d = new Date()) {
  const p = (n, l = 2) => String(n).padStart(l, '0');
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}-${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`;
}

/** Nombre de archivo seguro para una colección de primer nivel. */
function archivoDe(coleccion) { return `${coleccion.replace(/[^A-Za-z0-9_.-]/g, '_')}.ndjson`; }

// ---------------------------------------------------------------------------------------------------------------------------------
// Acceso a Firestore
// ---------------------------------------------------------------------------------------------------------------------------------

class Fallo extends Error {}

function parsear(argv) {
  const [orden, ...resto] = argv;
  const o = { orden };
  for (const a of resto) {
    const m = a.match(/^--([a-z-]+)(?:=(.*))?$/);
    if (!m) throw new Fallo(`argumento no entendido: ${a}`);
    o[m[1]] = m[2] === undefined ? true : m[2];
  }
  return o;
}

/** Abre Firestore según el modo y devuelve {admin, db, modo, proyecto}. Lanza Fallo si algo no es seguro. */
function abrir(o, { lecturaDeProduccion }) {
  const admin = require('firebase-admin');
  const host = process.env.FIRESTORE_EMULATOR_HOST;
  if (host) {
    if (!esLocal(host)) throw new Fallo('FIRESTORE_EMULATOR_HOST no apunta a esta computadora: me niego.');
    const proyecto = o.proyecto || process.env.GCLOUD_PROJECT || 'demo-crucecity';
    admin.initializeApp({ projectId: proyecto });
    return { admin, db: admin.firestore(), modo: 'emulador', proyecto, host };
  }
  if (!lecturaDeProduccion) throw new Fallo('Esta orden solo funciona contra un emulador: define FIRESTORE_EMULATOR_HOST (ej. 127.0.0.1:8959).');
  if (!o.produccion || o.confirmo !== 'SI') {
    throw new Fallo('Sin emulador, esto LEE producción. Añade --produccion --confirmo=SI si es lo que quieres (solo lee, no escribe).');
  }
  const ruta = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  if (!ruta) throw new Fallo('Falta la variable de entorno GOOGLE_APPLICATION_CREDENTIALS con la llave de la cuenta de servicio (guardada FUERA del repositorio).');
  if (!fs.existsSync(ruta)) throw new Fallo('GOOGLE_APPLICATION_CREDENTIALS no apunta a un archivo que exista.');
  if (estaDentro(ruta, REPO)) throw new Fallo('La llave de la cuenta de servicio está DENTRO del repositorio: sácala de ahí (y bórrala del historial si se llegó a subir).');
  let llave;
  try { llave = JSON.parse(fs.readFileSync(ruta, 'utf8')); } catch { throw new Fallo('La llave no es un JSON válido.'); }
  if (llave.type !== 'service_account' || !llave.project_id || !llave.private_key) throw new Fallo('El archivo no es una llave de cuenta de servicio.');
  admin.initializeApp({ credential: admin.credential.cert(llave), projectId: llave.project_id });
  return { admin, db: admin.firestore(), modo: 'produccion', proyecto: llave.project_id };
}

/**
 * Qué colecciones nombran las reglas (a cualquier profundidad). Sirve para leer cada una con UNA consulta de grupo en vez de visitar cada
 * documento para preguntarle por sus subcolecciones (decisión 0030, punto 12): así el respaldo cuesta ≈ 1 lectura por documento.
 *  - nombres: colecciones con nombre fijo (también las que están tras un comodín recursivo, p. ej. `/{path=**}/privado/{id}`).
 *  - comodines: colecciones de primer nivel cuyas subcolecciones tienen NOMBRE comodín (p. ej. `store/{docId}/{subcoleccion}/{id}`, que el proyecto tuvo hasta la decisión 0034):
 *    no se pueden pedir por nombre y se recorren documento por documento (ahí son pocos).
 *  - avisos: patrones que no se supieron interpretar (quien respalda debe usar --exhaustivo).
 */
function nombresDeReglas(texto) {
  const limpio = texto.replace(/\/\/[^\n]*/g, '').replace(/'[^'\n]*'/g, "''").replace(/"[^"\n]*"/g, '""');
  const nombres = new Set();
  const comodines = new Set();
  const avisos = [];
  const pila = [];
  const re = /match\s+(\/(?:[^\s{}]|\{[^}]*\})*)\s*\{|\{|\}/g; // el patrón puede llevar comodines entre llaves: /users/{uid}
  let m;
  while ((m = re.exec(limpio))) {
    if (m[0] === '}') { pila.pop(); continue; }
    if (m[0] === '{') { pila.push(null); continue; }
    pila.push(m[1]);
    const completa = pila.filter(Boolean).join('').replace(/^\/databases\/\{[^}]*\}\/documents/, '');
    const segmentos = completa.split('/').filter(Boolean);
    let esColeccion = true;
    const cadena = [];
    let recursivo = false;
    for (const seg of segmentos) {
      if (/^\{[^}]*=\*\*\}$/.test(seg)) { esColeccion = true; recursivo = true; continue; }
      if (esColeccion) {
        if (seg.startsWith('{')) {
          if (cadena.length === 1 && !recursivo) comodines.add(cadena[0]);
          else avisos.push(completa);
          break;
        }
        nombres.add(seg);
        cadena.push(seg);
      }
      esColeccion = !esColeccion;
    }
  }
  for (const c of comodines) nombres.delete(c);
  return { nombres, comodines, avisos };
}

/** Recorre la base DOCUMENTO POR DOCUMENTO (exhaustivo): pregunta a cada uno por sus subcolecciones. Cuesta ≈ 2,5 lecturas por documento (3,6 con fantasmas). */
async function* recorrer({ admin, db }, { fantasmas, cuenta, raices = null }) {
  const FieldPath = admin.firestore.FieldPath;
  async function* hijos(doc) {
    cuenta.listados += 1; // listar las subcolecciones de un documento se factura como una lectura
    for (const sub of await doc.ref.listCollections()) yield* coleccion(sub);
  }
  async function* coleccion(col) {
    if (fantasmas) {
      // También se visitan los documentos que NO existen pero tienen subcolecciones (el popup viejo `store/metadata/promociones_popup` era el caso real: el
      // documento `store/metadata` nunca se creó; se retiró en la 0034). Cuesta lecturas extra: solo con --fantasmas o en las colecciones con subcolección comodín.
      cuenta.consultas += 1;
      const refs = await col.listDocuments();
      cuenta.listados += refs.length;
      for (let i = 0; i < refs.length; i += PAGINA) {
        const docs = await db.getAll(...refs.slice(i, i + PAGINA));
        cuenta.contenido += docs.length;
        for (const doc of docs) {
          if (doc.exists) yield { ruta: doc.ref.path, datos: doc.data() };
          yield* hijos(doc);
        }
      }
      return;
    }
    let ultimo = null;
    for (;;) {
      let q = col.orderBy(FieldPath.documentId()).limit(PAGINA);
      if (ultimo) q = q.startAfter(ultimo);
      cuenta.consultas += 1;
      const { docs } = await q.get();
      cuenta.contenido += docs.length;
      for (const doc of docs) {
        yield { ruta: doc.ref.path, datos: doc.data() };
        yield* hijos(doc);
      }
      if (docs.length < PAGINA) return;
      ultimo = docs[docs.length - 1].id;
    }
  }
  if (raices) { for (const r of raices) yield* coleccion(db.collection(r)); return; }
  cuenta.consultas += 1;
  for (const col of await db.listCollections()) yield* coleccion(col);
}

/** Lee TODOS los documentos cuya colección se llama `nombre` (a cualquier profundidad) con una consulta de grupo, de a PAGINA. 1 lectura por documento. */
async function* grupo({ db }, nombre, cuenta) {
  let ultimo = null;
  for (;;) {
    let q = db.collectionGroup(nombre).limit(PAGINA); // sin orderBy: el orden por omisión es por ruta y no pide índice
    if (ultimo) q = q.startAfter(ultimo);
    cuenta.consultas += 1;
    let docs;
    try {
      ({ docs } = await q.get());
    } catch (e) {
      throw new Fallo(`No pude leer las colecciones llamadas «${nombre}» con una consulta de grupo (${e.message}). Si Google pide un índice, usa --exhaustivo.`);
    }
    cuenta.contenido += docs.length;
    for (const doc of docs) yield { ruta: doc.ref.path, datos: doc.data() };
    if (docs.length < PAGINA) return;
    ultimo = docs[docs.length - 1];
  }
}

/** Decide qué se va a leer. modo: 'conocidas' (por omisión: consultas de grupo según las reglas), 'exhaustivo' o 'fantasmas'. */
async function seleccionar(ctx, o, cuenta) {
  const lista = (v) => (typeof v === 'string' ? v.split(',').map((x) => x.trim()).filter(Boolean) : null);
  const solo = lista(o.colecciones);
  const sin = new Set(lista(o['sin-colecciones']) || []);
  const modo = o.fantasmas ? 'fantasmas' : o.exhaustivo ? 'exhaustivo' : 'conocidas';
  if (modo !== 'conocidas') {
    cuenta.consultas += 1;
    let raices = solo || (await ctx.db.listCollections()).map((c) => c.id);
    raices = raices.filter((r) => !sin.has(r));
    return { modo, seleccion: { raices } };
  }
  const archivoReglas = typeof o.reglas === 'string' ? o.reglas : path.join(REPO, 'firestore.rules');
  if (!fs.existsSync(archivoReglas)) throw new Fallo('No encuentro firestore.rules para saber qué colecciones leer (--reglas=<archivo>), o usa --exhaustivo.');
  const r = nombresDeReglas(fs.readFileSync(archivoReglas, 'utf8'));
  if (r.avisos.length) throw new Fallo(`Las reglas tienen colecciones que no sé interpretar (${r.avisos.join(', ')}): usa --exhaustivo.`);
  cuenta.consultas += 1;
  const raices = (await ctx.db.listCollections()).map((c) => c.id);
  const conocidas = new Set([...r.nombres, ...r.comodines, ...raices]);
  let nombres = new Set([...r.nombres, ...raices.filter((x) => !r.comodines.has(x))]);
  let comodines = new Set(r.comodines);
  if (solo) {
    for (const n of solo) if (!conocidas.has(n)) console.error(`⚠ No conozco ninguna colección llamada «${n}» (¿mal escrita?).`);
    nombres = new Set(solo.filter((n) => !r.comodines.has(n)));
    comodines = new Set(solo.filter((n) => r.comodines.has(n)));
  }
  for (const n of sin) { nombres.delete(n); comodines.delete(n); }
  return { modo, seleccion: { nombres: [...nombres].sort(), comodines: [...comodines].sort() } };
}

/** Recorre lo que dice la selección (la del respaldo, o la misma sobre la base al comparar). */
async function* recorrerSeleccion(ctx, { modo, seleccion }, cuenta) {
  if (modo !== 'conocidas') {
    yield* recorrer(ctx, { fantasmas: modo === 'fantasmas', cuenta, raices: seleccion.raices });
    return;
  }
  for (const n of seleccion.nombres) yield* grupo(ctx, n, cuenta);
  if (seleccion.comodines.length) yield* recorrer(ctx, { fantasmas: true, cuenta, raices: seleccion.comodines });
}

const nuevaCuenta = () => ({ contenido: 0, listados: 0, consultas: 0 });
const lecturas = (c) => c.contenido + c.listados + c.consultas;

// ---------------------------------------------------------------------------------------------------------------------------------
// Órdenes
// ---------------------------------------------------------------------------------------------------------------------------------

async function respaldar(o) {
  if (!o.destino || o.destino === true) throw new Fallo('Falta --destino=<carpeta fuera del repositorio>.');
  if (estaDentro(o.destino, REPO)) throw new Fallo('El destino está DENTRO del repositorio: un respaldo tiene datos personales y no puede quedar donde un git add lo suba. Elige otra carpeta.');
  const ctx = abrir(o, { lecturaDeProduccion: true });
  let carpeta = path.join(path.resolve(o.destino), `respaldo-${sello()}`);
  for (let n = 2; fs.existsSync(carpeta); n++) carpeta = path.join(path.resolve(o.destino), `respaldo-${sello()}-${n}`); // dos respaldos en el mismo segundo no se pisan
  fs.mkdirSync(carpeta, { recursive: true });
  const F = ctx.admin.firestore;
  const cuenta = nuevaCuenta();
  const archivos = {};
  const abiertos = {};
  let total = 0;
  const plan = await seleccionar(ctx, o, cuenta);
  try {
    for await (const { ruta, datos } of recorrerSeleccion(ctx, plan, cuenta)) {
      const raiz = ruta.split('/')[0];
      if (!abiertos[raiz]) {
        const nombre = archivoDe(raiz);
        abiertos[raiz] = { nombre, ws: fs.createWriteStream(path.join(carpeta, nombre), { encoding: 'utf8' }), hash: crypto.createHash('sha256'), documentos: 0, bytes: 0 };
      }
      const a = abiertos[raiz];
      const linea = `${JSON.stringify({ ruta, datos: codificar(datos, F) })}\n`;
      a.hash.update(linea);
      a.bytes += Buffer.byteLength(linea);
      a.documentos += 1;
      total += 1;
      if (!a.ws.write(linea)) await new Promise((r) => a.ws.once('drain', r));
    }
  } finally {
    await Promise.all(Object.values(abiertos).map((a) => new Promise((r) => a.ws.end(r))));
  }
  for (const [raiz, a] of Object.entries(abiertos)) archivos[raiz] = { archivo: a.nombre, documentos: a.documentos, bytes: a.bytes, sha256: a.hash.digest('hex') };
  const manifiesto = {
    version: 2,
    creado: new Date().toISOString(),
    origen: ctx.modo,
    proyecto: ctx.modo === 'emulador' ? ctx.proyecto : undefined, // el de producción no se escribe en el archivo
    modo: plan.modo,
    seleccion: plan.seleccion,
    documentos: total,
    lecturasEstimadas: { contenido: cuenta.contenido, listadosDeSubcolecciones: cuenta.listados, consultas: cuenta.consultas, total: lecturas(cuenta) },
    colecciones: archivos,
  };
  fs.writeFileSync(path.join(carpeta, 'manifiesto.json'), `${JSON.stringify(manifiesto, null, 2)}\n`);
  console.log(`✔ Respaldo (${ctx.modo}): ${total} documentos en ${Object.keys(archivos).length} colecciones`);
  console.log(`  Carpeta: ${carpeta}`);
  console.log(`  Modo: ${plan.modo}${plan.modo === 'conocidas' ? ` · ${plan.seleccion.nombres.length} colecciones por nombre + ${plan.seleccion.comodines.length} con subcolecciones comodín` : ''}`);
  console.log(`  Lecturas facturables estimadas: ${lecturas(cuenta)} (contenido ${cuenta.contenido} + listado de subcolecciones ${cuenta.listados} + consultas ${cuenta.consultas}) = ${(lecturas(cuenta) / Math.max(total, 1)).toFixed(2)} por documento`);
  return { carpeta, manifiesto };
}

function leerManifiesto(desde) {
  if (!desde || desde === true) throw new Fallo('Falta --desde=<carpeta del respaldo>.');
  const f = path.join(path.resolve(desde), 'manifiesto.json');
  if (!fs.existsSync(f)) throw new Fallo('En esa carpeta no hay manifiesto.json: no parece un respaldo.');
  return { manifiesto: JSON.parse(fs.readFileSync(f, 'utf8')), carpeta: path.resolve(desde) };
}

/** Lee todas las líneas de un respaldo, comprobando el SHA-256 de cada archivo contra el manifiesto. */
async function* leerRespaldo({ manifiesto, carpeta }) {
  for (const [raiz, info] of Object.entries(manifiesto.colecciones)) {
    const f = path.join(carpeta, info.archivo);
    if (!fs.existsSync(f)) throw new Fallo(`Falta el archivo ${info.archivo} (colección ${raiz}).`);
    const hash = crypto.createHash('sha256');
    let n = 0;
    const rl = readline.createInterface({ input: fs.createReadStream(f, { encoding: 'utf8' }), crlfDelay: Infinity });
    const pendientes = [];
    for await (const linea of rl) {
      if (linea === '') continue;
      hash.update(`${linea}\n`);
      n += 1;
      pendientes.push(JSON.parse(linea));
      if (pendientes.length >= 200) { yield* pendientes.splice(0); }
    }
    yield* pendientes;
    if (hash.digest('hex') !== info.sha256 || n !== info.documentos) throw new Fallo(`El archivo ${info.archivo} está dañado o cambió (no coincide con el manifiesto). No sigo.`);
  }
}

/** Comprueba todos los archivos del respaldo (SHA-256 y número de documentos) ANTES de escribir nada. */
async function verificarIntegridad(R) {
  let n = 0;
  for await (const _ of leerRespaldo(R)) n += 1; // eslint-disable-line no-unused-vars
  return n;
}

async function vaciarEmulador(ctx) {
  const r = await fetch(`http://${ctx.host}/emulator/v1/projects/${ctx.proyecto}/databases/(default)/documents`, { method: 'DELETE' });
  if (!r.ok) throw new Fallo(`No pude vaciar el emulador (HTTP ${r.status}).`);
}

async function restaurar(o) {
  const ctx = abrir(o, { lecturaDeProduccion: false });
  const R = leerManifiesto(o.desde);
  await verificarIntegridad(R); // un respaldo dañado se rechaza antes de vaciar o escribir nada
  if (o.vaciar) await vaciarEmulador(ctx);
  const F = ctx.admin.firestore;
  const escritor = ctx.db.bulkWriter();
  let n = 0;
  let errores = 0;
  escritor.onWriteError((e) => { errores += 1; console.error(`✘ no se pudo escribir ${e.documentRef.path}: ${e.message}`); return false; });
  for await (const { ruta, datos } of leerRespaldo(R)) {
    escritor.set(ctx.db.doc(ruta), decodificar(datos, F, ctx.db));
    n += 1;
  }
  await escritor.close();
  if (errores) throw new Fallo(`${errores} documentos no se pudieron escribir.`);
  console.log(`✔ Restaurados ${n} documentos en el emulador ${ctx.host} (proyecto ${ctx.proyecto}).`);
  return n;
}

async function comparar(o) {
  const ctx = abrir(o, { lecturaDeProduccion: false });
  const R = leerManifiesto(o.desde);
  const F = ctx.admin.firestore;
  const huellaDe = (datosCodificados) => sha256(JSON.stringify(canonico(datosCodificados)));
  const delRespaldo = new Map();
  for await (const { ruta, datos } of leerRespaldo(R)) delRespaldo.set(ruta, huellaDe(datos));
  const enBase = new Map();
  const cuenta = nuevaCuenta();
  const m = R.manifiesto;
  const plan = m.modo ? { modo: m.modo, seleccion: m.seleccion } : { modo: m.fantasmas ? 'fantasmas' : 'exhaustivo', seleccion: { raices: null } }; // respaldos de la versión 1
  for await (const { ruta, datos } of recorrerSeleccion(ctx, plan, cuenta)) enBase.set(ruta, huellaDe(codificar(datos, F)));
  const faltan = [...delRespaldo.keys()].filter((r) => !enBase.has(r));
  const sobran = [...enBase.keys()].filter((r) => !delRespaldo.has(r));
  const distintos = [...delRespaldo.keys()].filter((r) => enBase.has(r) && enBase.get(r) !== delRespaldo.get(r));
  const ok = faltan.length === 0 && sobran.length === 0 && distintos.length === 0;
  console.log(`${ok ? '✔' : '✘'} Comparación: respaldo ${delRespaldo.size} documentos · base ${enBase.size} · faltan ${faltan.length} · sobran ${sobran.length} · distintos ${distintos.length}`);
  for (const [t, l] of [['falta', faltan], ['sobra', sobran], ['distinto', distintos]]) for (const r of l.slice(0, 10)) console.log(`   ${t}: ${r}`);
  return { ok, faltan, sobran, distintos, total: delRespaldo.size };
}

async function main() {
  const o = parsear(process.argv.slice(2));
  const ordenes = { respaldar, restaurar, comparar };
  if (!ordenes[o.orden]) throw new Fallo('Uso: respaldo-firestore.js respaldar|comparar|restaurar ... (ver el README de scripts/).');
  const r = await ordenes[o.orden](o);
  if (o.orden === 'comparar' && !r.ok) process.exitCode = 1;
}

if (require.main === module) {
  main().then(() => process.exit(process.exitCode || 0)).catch((e) => {
    console.error(e instanceof Fallo ? `✘ ${e.message}` : `✘ Error inesperado: ${e.message}`);
    process.exit(e instanceof Fallo ? 2 : 1);
  });
}

module.exports = { nombresDeReglas, codificar, decodificar, canonico, estaDentro, rutaReal, esLocal, archivoDe, recorrer, nuevaCuenta, lecturas, Fallo, REPO };
