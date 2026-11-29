#!/usr/bin/env node
/**
 * Mide cuántos DOCUMENTOS lee cada operación por culpa de las reglas (`get()` / `exists()`), spec 023 T1.8 (plan §6).
 *
 * Cómo: el emulador de Firestore expone la cobertura de las reglas (`:ruleCoverage`): cuántas veces se evaluó cada expresión.
 * Se toma una foto antes y otra después de UNA operación, se buscan las llamadas `get(...)`/`exists(...)` que se evaluaron en
 * esa operación y se cuentan los documentos DISTINTOS (Firestore cobra una sola vez el mismo documento dentro de una misma
 * evaluación de reglas). Se compara con las reglas anteriores a la 023 (`git show 18251d4:firestore.rules`) para ver cuántas
 * lecturas AÑADE la membresía.
 *
 * Usa los mismos casos reales que las pruebas (`test/membresia.cases.js`), contra la instancia de PRUEBAS ya viva (8959/9959):
 *   npm run emuladores:pruebas     (una vez)
 *   npm run medir:lecturas         (genera el informe en la consola; con --md imprime la tabla en Markdown)
 *
 * Límites (no verificado): es el emulador; un proyecto real puede diferir (spec 023 T1.8, 🔒). No mide las lecturas del cliente.
 */
const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');
const { initializeTestEnvironment } = require('@firebase/rules-unit-testing');

const FS_HOST = '127.0.0.1:8959';
const PROJECT = 'demo-crucecity';
const RAIZ = path.join(__dirname, '..', '..');
const COMMIT_ANTERIOR = '18251d4'; // última versión de las reglas SIN la membresía: padre de acbcf20 (spec 023 T1)
const COBERTURA = `http://${FS_HOST}/emulator/v1/projects/${PROJECT}:ruleCoverage`;

require('@firebase/rules-unit-testing'); // carga firebase/compat (los casos usan serverTimestamp)
const casosMembresia = [...require('../test/membresia.cases').casos, ...require('../test/reportes.cases').casos, ...require('../test/registro.cases').casos, ...require('../test/direccion.cases').casos, ...require('../test/viaje.cases').casos, ...require('../test/imagenes.cases').casos, ...require('../test/baja.cases').casos, ...require('../test/auditoria.cases').casos];
const { auditoriaAuto } = require('../test/auditoria.cases');
const buscar = (nombre, grupo = '') => {
  const c = casosMembresia.find((x) => x[1].startsWith(nombre) && x[0].includes(grupo));
  if (!c) throw new Error(`No hay un caso que empiece por «${nombre}» en membresia.cases.js`);
  return c;
};

// Operaciones: las mismas que arma el archivo de pruebas.
const { firestore } = require('firebase/compat/app');
const OPS = {
  get: (db, p) => db.doc(p).get(),
  list: (db, p) => db.collection(p).get(),
  query: (db, p, d) => db.collection(p).where(d[0], '==', d[1]).get(),
  set: (db, p, d) => db.doc(p).set(d),
  merge: (db, p, d) => db.doc(p).set(d, { merge: true }),
  update: (db, p, d) => db.doc(p).update(d),
  rango: (db, p, d) => db.collection(p).where(d[0], '>', d[1]).get(),
  // Consulta con varias cláusulas (la de los choferes con whereIn, spec 029): d = { w: [[campo, op, valor], ...] }
  consulta: (db, p, d) => d.w.reduce((q, [campo, op, valor]) => q.where(campo, op, valor), db.collection(p)).get(),
  delete: (db, p) => db.doc(p).delete(),
  // Cada entrada puede llevar un tercer valor: 'update' (t.update) o 'delete' (t.delete); sin él, t.set (como en el archivo de pruebas)
  tx: (db, p, d) => db.runTransaction(async (t) => {
    for (const [ruta, datos, modo] of d) {
      if (modo === 'delete') t.delete(db.doc(ruta));
      else if (modo === 'update') t.update(db.doc(ruta), datos);
      else t.set(db.doc(ruta), datos);
    }
  }),
};
let env;
// Spec 026: los vecinos entran con Google (correo verificado); el admin, con correo y contraseña
const dbFor = (who) =>
  who === 'anon' ? env.unauthenticatedContext().firestore()
    : who === 'admin' ? env.authenticatedContext('admin1', { admin: true, auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'password' } }).firestore()
      : env.authenticatedContext(who, { auth_time: Math.floor(Date.now() / 1000), firebase: { sign_in_provider: 'google.com' }, email: `${who}@example.com`, email_verified: true }).firestore();

// ---- Cobertura: foto y conteo de get()/exists() ----
async function foto() {
  const j = await (await fetch(COBERTURA)).json();
  return { contenido: j.rules.files[0].content, raiz: j.report };
}

// ¿el texto es exactamente UNA llamada get(...)/exists(...)? (descarta `get(x).data`, `a.get('k', 1)`, etc.)
function esLlamada(t) {
  const m = /^(get|exists)\(/.exec(t);
  if (!m) return false;
  let nivel = 0;
  for (let i = m[1].length; i < t.length; i++) {
    if (t[i] === '(') nivel++;
    else if (t[i] === ')') { nivel--; if (nivel === 0) return i === t.length - 1; }
  }
  return false;
}

function llamadas(f) {
  const out = new Map(); // clave `offset` -> { texto, funcion, veces }
  const funcionEn = (off) => {
    const antes = f.contenido.slice(0, off);
    const ms = [...antes.matchAll(/function (\w+)\(/g)];
    const ult = ms[ms.length - 1];
    if (!ult) return 'regla';
    // ¿ya se cerró esa función? (una llave de cierre en columna 4 después de su `function`)
    const resto = antes.slice(ult.index);
    return /\n    \}/.test(resto) ? 'regla' : ult[1];
  };
  // OJO: el emulador da `endOffset` 3 caracteres corto en las llamadas, así que solo se fía de `currentOffset` y el texto de
  // la llamada se lee de las reglas con paréntesis balanceados. Varios nodos empiezan en el mismo sitio (`get(x).data...`):
  // se toma el de menor extensión, que es la llamada misma.
  const llamadaEn = (a) => {
    const m = /^(get|exists)(After)?\(/.exec(f.contenido.slice(a, a + 13));
    if (!m) return null;
    let nivel = 0;
    for (let i = a + m[0].length - 1; i < f.contenido.length; i++) {
      const c = f.contenido[i];
      if (c === '(') nivel++;
      else if (c === ')') { nivel--; if (nivel === 0) return f.contenido.slice(a, i + 1); }
    }
    return null;
  };
  const span = new Map();
  const recorre = (n) => {
    const { currentOffset: a, endOffset: b } = n.sourcePosition;
    const texto = llamadaEn(a);
    if (texto && (!span.has(a) || b - a < span.get(a))) {
      span.set(a, b - a);
      const veces = (n.values || []).reduce((s, v) => s + v.count, 0);
      out.set(a, { texto, funcion: funcionEn(a), veces });
    }
    for (const h of n.children || []) recorre(h);
  };
  for (const k of Object.keys(f.raiz)) recorre(f.raiz[k]);
  return out;
}

// Documento que lee una llamada, en lenguaje de persona.
function documento(texto) {
  // `getAfter`/`existsAfter` miran el documento tal como queda tras la escritura: se anotan aparte («tras la escritura»)
  const despues = /^(getAfter|existsAfter)\(/.test(texto) ? ' (tras la escritura)' : '';
  if (/\blim\b/.test(texto)) return 'reportes_app_limite/{quien opera}' + despues; // spec 025: variable `lim` de reporteAppValido
  if (/\badj\b/.test(texto)) return 'reportes_app/{id}/adjuntos/captura' + despues;
  if (/\brep\b/.test(texto)) return 'reportes_app/{id}' + despues;
  if (/reportes_app\/\$\(reporteId\)/.test(texto)) return 'reportes_app/{id} (el padre de la captura)';
  if (/cfgPath\(\)/.test(texto)) return 'appConfig/membresia';
  // Specs 022, 028, 029 y 030
  if (/auditEntradaPath\(/.test(texto)) return 'auditoria/{admin}_{n}' + despues;
  if (/^(get|exists)(After)?\(c\)/.test(texto)) return 'auditoria_contador/{admin}' + despues;
  if (/consentimientoPath\(/.test(texto)) return 'consentimientos/{uid}' + despues;
  if (/choferes_activos\//.test(texto)) return 'choferes_activos/{preferido}' + despues;
  if (/docPath\('productos'/.test(texto)) return 'productos/{id}' + despues;
  if (/docPath\('publicaciones'/.test(texto)) return 'publicaciones/{id}' + despues;
  if (/docPath\('solicitudes_vendedor'/.test(texto)) return 'solicitudes_vendedor/{id}' + despues;
  if (/docPath\(col, id\)/.test(texto)) return '{col}/{id} (el documento principal de la imagen)' + despues;
  if (/\bmini\b/.test(texto)) return '{col}/{id}/imagenes/mini' + despues;
  if (/^(get|exists)\(p\)/.test(texto)) return 'users/{uid}/privado/datos' + despues;
  if (/^(get|exists)(After)?\(docPath\(/.test(texto)) return 'documento padre' + despues;
  // Spec 026 (registro con Google) y 027 (dirección): documentos nuevos
  if (/dniPath\(/.test(texto)) return 'dnis/{dni}' + despues;
  if (/\bdp\b|datosPath\(/.test(texto)) return 'users/{uid}/privado/datos' + despues;
  if (/documentos\/direccion|\bruta\b/.test(texto)) return 'solicitud…/documentos/direccion' + despues;
  const u = /userPath\(([^)]*)\)/.exec(texto);
  if (u) return u[1] === 'request.auth.uid' ? 'users/{quien opera}' : `users/{${u[1]}}`;
  return texto;
}

function diferencia(antes, despues) {
  const docs = new Map(); // documento -> { evaluaciones, funciones:Set }
  for (const [off, d] of despues) {
    const a = antes.get(off);
    const n = d.veces - (a ? a.veces : 0);
    if (n <= 0) continue;
    const doc = documento(d.texto);
    const e = docs.get(doc) || { evaluaciones: 0, funciones: new Set() };
    e.evaluaciones += n;
    e.funciones.add(d.funcion);
    docs.set(doc, e);
  }
  return docs;
}

async function cargarReglas(contenido) {
  if (env) await env.cleanup();
  const [host, port] = FS_HOST.split(':');
  env = await initializeTestEnvironment({ projectId: PROJECT, firestore: { rules: contenido, host, port: Number(port) } });
}

// ---- Escenarios (cada uno es un caso real de la membresía + el viaje de la semilla) ----
const ESCENARIOS = [
  ['Chofer actualiza su posición (set completo con venceEl: lo que hacía ChoferLocationService antes)', 'Chofer vigente actualiza su posición incluyendo venceEl'],
  // Código ACTUAL de Android (2026-11-25): update() con los 8 campos y, solo si el documento no existe (NOT_FOUND), set()
  ['Chofer actualiza su posición (update con los 8 campos: ChoferLocationService actual)', null, { op: 'update', campos: true }],
  ['Chofer 1.ª posición: update() sobre un documento que NO existe (NOT_FOUND) y luego set()', null, { primera: true }],
  ['Chofer actualiza su posición (update parcial)', 'Chofer actualiza su posición con update parcial'],
  ['Chofer vigente se activa (crea su choferes_activos)', 'Chofer vigente se activa'],
  ['Pasajero lista choferes (consulta con filtro de vigencia)', 'Pasajero lista choferes vigentes'],
  ['Pasajero lee un chofer', 'El chofer lee su propio documento'],
  ['Vecino lista productos (con filtro de vigencia)', 'Vecino lista productos CON el filtro'],
  ['Vecino lee un producto', 'Vecino lee el producto de un vendedor vigente'],
  ['Vendedor crea un producto', 'Vendedor vigente crea producto con su vencimiento copiado'],
  ['Vendedor edita el precio de su producto', 'Vendedor edita el precio de su producto'],
  ['Vecino suma una vista a un producto', 'Cualquier vecino sigue sumando una vista'],
  ['Chofer lee un viaje', 'Chofer vigente lee viajes'],
  ['Chofer lista viajes', 'Chofer vigente lista viajes'],
  ['Chofer toma un viaje', 'Chofer vigente toma un viaje'],
  ['Vendedor crea su pago de membresía', 'Vendedor crea su pago Pendiente'],
  ['Vecino lee la configuración de membresía', 'Vecino lee la configuración'],
  ['Admin aprueba un pago', 'El admin aprueba con recibo completo'],
  // Reportes de problemas de la app (spec 025)
  ['Vecino envía un reporte (reporte + límite en una transacción)', 'Vecino envía su primer reporte'],
  ['Vecino envía un reporte con captura', 'Reporte con captura'],
  ['Vecino envía otro reporte pasados 10 minutos (n = 2 de la ventana)', 'Segundo reporte pasados 30 minutos'],
  ['«Mis reportes»: el vecino lista los suyos', '«Mis reportes»: el vecino lista los suyos'],
  ['El vecino abre la captura de su reporte', 'El dueño lee su captura'],
  ['Admin avanza el estado de un reporte', 'Admin: nuevo → visto'],
  ['Admin lista todos los reportes', 'El admin lista todos'],
  // Registro con Google (spec 026) y dirección de las solicitudes (spec 027)
  ['Registro con Google (lote de 3: DNI, perfil y datos privados)', 'Vecino nuevo con Google se registra'],
  ['El dueño cambia su teléfono', 'El dueño cambia su teléfono (formato válido)'],
  ['Admin «Corregir teléfono»', 'El admin corrige el teléfono de un vecino'],
  ['Admin «Liberar DNI»', '«LIBERAR DNI»: el admin (correo y contraseña)'],
  ['Chofer envía su solicitud con la dirección', 'Chofer: solicitud + dirección en un lote'],
  ['Admin aprueba al chofer verificando la dirección (misma transacción)', 'Chofer: aprobar + marca en la misma transacción'],
  ['Vecino escribe un reporte (control de active())', 'Cuenta de Google con perfil SÍ escribe un reporte (control)'],
  // Viaje dirigido (spec 029)
  ['029 · Pasajero crea un viaje dirigido a un chofer activo', 'Dirigido a un chofer activo'],
  ['029 · El chofer preferido lee el viaje dirigido a él', 'El chofer preferido lee el viaje dirigido a él'],
  ['029 · Consulta del chofer con whereIn(["", miUid])', 'Consulta del chofer con whereIn'],
  ['029 · El preferido acepta el viaje', 'El preferido acepta el viaje dirigido a él'],
  ['029 · El chofer actualiza su posición (sin campos de foto)', 'La posición con los 8 campos de hoy vale'],
  // Imágenes (spec 022)
  ['022 · Sube la foto de perfil (avatar + perfil + versión en un lote)', 'Sube miniatura + completa y la versión en un lote', 'Imágenes · users'],
  ['022 · Vecino lee el avatar de otro', 'Un vecino con sesión lee la miniatura', 'Imágenes · users'],
  ['022 · Vendedor sube la imagen de su producto (mini + 1 + versión)', 'Sube miniatura + completa y la versión en un lote', 'Imágenes · productos'],
  ['022 · Vecino lee la miniatura de un producto', 'Un vecino con sesión lee la miniatura', 'Imágenes · productos'],
  ['022 · Autor sube la imagen de su publicación', 'Sube miniatura + completa y la versión en un lote', 'Imágenes · publicaciones'],
  ['022 · Admin sube la imagen de una noticia', 'Sube miniatura + completa y la versión en un lote', 'Imágenes · noticias'],
  // Baja de cuenta (spec 028)
  ['028 · El vecino se marca en baja', 'El vecino se marca en baja', 'Baja de cuenta · marca'],
  ['028 · Con la marca, borra un reporte suyo', 'Con la marca, borra su reporte de problemas', 'Baja de cuenta · borrados'],
  ['028 · Con la marca, borra un pago pendiente', 'Con la marca, borra un pago pendiente', 'Baja de cuenta · borrados'],
  ['028 · Con la marca, anonimiza un pago aprobado', 'Con la marca, anonimiza un pago aprobado', 'Baja de cuenta · pagos'],
  ['028 · LOTE FINAL (perfil + datos + DNI + constancia)', 'Perfil + datos privados + DNI + constancia en un lote (con la marca)', 'Baja de cuenta · lote final'],
  ['028 · El admin completa una baja atascada', 'El admin completa una baja atascada', 'Baja de cuenta · lote final'],
  // Registro de acciones de los admins (spec 030): el panel escribe el contador y la entrada en el mismo lote
  ['030 · El admin crea su primera entrada (contador + entrada)', 'El admin crea su primera entrada', 'Auditoría · crear'],
  ['030 · La segunda entrada (contador existente)', 'La segunda entrada (n = 2)', 'Auditoría · contador'],
  ['030 · Admin suspende a un vecino (acción + entrada)', 'Suspender una cuenta: con su entrada', 'Auditoría · acciones'],
  ['030 · Admin borra una publicación (acción + entrada)', 'Borrar una publicación: con su entrada', 'Auditoría · acciones'],
  ['030 · Admin publica una versión (acción + entrada)', 'Publicar una versión de la app: con su entrada', 'Auditoría · acciones'],
];
// Control: operaciones que NO tocan la membresía (deben dar lo mismo antes y después).
const CONTROL = [
  ['(control) Vecino lee una noticia', 'alice', 'get', 'noticias/n1', null, { 'noticias/n1': { titulo: 'x' }, 'users/alice': { uid: 'alice' } }],
  ['(control) Vecino crea un comentario de noticia', 'alice', 'set', 'noticias/n1/comentarios/c9', { uidAutor: 'alice', contenido: 'hola' }, { 'noticias/n1': { titulo: 'x' }, 'users/alice': { uid: 'alice' } }],
];

async function medir(etiqueta, reglas) {
  await cargarReglas(reglas);
  const filas = [];
  const base = { 'viajes/alice': { idViaje: 'alice', uidPasajero: 'alice', uidChofer: '', estado: 'Solicitado' }, 'users/alice': { uid: 'alice', nombre: 'Alice' }, 'users/bob': { uid: 'bob', nombre: 'Bob' },
    'users/alice/privado/datos': { dni: '11111111', telefono: '911111111', correo: 'alice@example.com', avisoVersion: 1, avisoEn: new Date(1700000000000) }, 'dnis/11111111': { uid: 'alice', creadoEn: new Date(1700000000000) },
    // specs 022, 028, 029 y 030: los mismos de la semilla del arnés de pruebas
    'users/carl': { uid: 'carl', nombre: 'Carl' }, 'users/drv': { uid: 'drv', nombre: 'Chofer', esChofer: true }, 'users/seller': { uid: 'seller', nombre: 'Vendedor', esVendedor: true },
    'choferes_activos/drv': { uid: 'drv' }, 'productos/prod1': { uidVendedor: 'seller', nombre: 'Prod' }, 'noticias/n1': { titulo: 'Noticia' }, 'reportes/rep1': { reportedBy: 'bob', reportedUser: 'carl' },
    'publicaciones/post1': { uidAutor: 'alice', contenido: 'hola', likes: 0, likedBy: [], commentCount: 0, shareCount: 0, reportes: 0, destacado: false },
    'users/bob/privado/datos': { dni: '22222222', telefono: '922222222', correo: 'bob@example.com', avisoVersion: 1, avisoEn: new Date(1700000000000) }, 'dnis/22222222': { uid: 'bob', creadoEn: new Date(1700000000000) } };
  const lista = [
    ...ESCENARIOS.flatMap(([titulo, nombre, inline]) => {
      if (inline && typeof inline === 'object') {
        const base0 = buscar('Chofer vigente actualiza su posición incluyendo venceEl'); // mismo chofer y mismo venceEl que el documento sembrado
        const venceEl = base0[5].venceEl;
        const ocho = { venceEl, uid: 'chofVig', nombre: 'Chofer', placa: 'ABC-123', latitude: 1, longitude: 2, online: true, updatedAt: 1 };
        if (inline.campos) return [{ titulo, who: 'chofVig', op: 'update', p: 'choferes_activos/chofVig', data: ocho, datos: { ...base, ...base0[7] } }];
        // primera vez: el documento no existe; Android intenta update() (NOT_FOUND, sin cobro de reglas que importe) y luego set()
        const sinDoc = { ...base0[7] }; delete sinDoc['choferes_activos/chofVig2'];
        return [
          { titulo: titulo + ' · paso 1: update()', who: 'chofVig2', op: 'update', p: 'choferes_activos/chofVig2', data: { ...ocho, uid: 'chofVig2' }, datos: { ...base, ...sinDoc } },
          { titulo: titulo + ' · paso 2: set()', who: 'chofVig2', op: 'set', p: 'choferes_activos/chofVig2', data: { ...ocho, uid: 'chofVig2' }, datos: { ...base, ...sinDoc } },
        ];
      }
      const c = buscar(nombre, inline || '');
      const datos = { ...base, ...(c[7] || {}) };
      // Spec 030: las acciones del admin llevan su entrada de auditoría en el mismo lote (como las escribirán los paneles)
      const [op, data] = c[0].startsWith('Auditoría') ? [c[3], c[5]] : auditoriaAuto(c[2], c[3], c[4], c[5], datos, firestore.FieldValue.serverTimestamp());
      return [{ titulo, who: c[2], op, p: c[4], data, datos }];
    }),
    ...CONTROL.map(([titulo, who, op, p, data, datos]) => ({ titulo, who, op, p, data, datos })),
  ];
  for (const e of lista) {
    await env.clearFirestore();
    await env.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      for (const [pp, dd] of Object.entries(e.datos)) await db.doc(pp).set(dd);
    });
    if (process.argv.includes('--detalle') && /^(set|update|merge|get)$/.test(e.op) && !e.p.includes('//')) {
      await env.withSecurityRulesDisabled(async (ctx) => { const sn = await ctx.firestore().doc(e.p).get(); console.error(`   [${etiqueta}] ${e.p} existe antes: ${sn.exists}${sn.exists ? ' ' + JSON.stringify(sn.data().venceEl && sn.data().venceEl.toDate ? sn.data().venceEl.toDate() : null) : ''} ; dato enviado venceEl: ${e.data && e.data.venceEl ? e.data.venceEl.toISOString() : '-'}`); });
    }
    const antes = llamadas(await foto());
    let resultado = 'permitida';
    try { await OPS[e.op](dbFor(e.who), e.p, e.data); } catch { resultado = 'denegada'; }
    const despues = llamadas(await foto());
    filas.push({ titulo: e.titulo, resultado, docs: diferencia(antes, despues) });
  }
  return { etiqueta, filas };
}

(async () => {
  try { await fetch(COBERTURA); } catch { console.error('✘ No hay instancia de pruebas en 8959. Levántala una vez con: npm run emuladores:pruebas'); process.exit(2); }
  const actuales = fs.readFileSync(process.env.REGLAS || path.join(RAIZ, 'firestore.rules'), 'utf8'); // REGLAS=<archivo> mide otras reglas (p. ej. la candidata)
  // BASE=<archivo> compara contra otras reglas (p. ej. la candidata anterior a la 022/028/029/030); por defecto, las anteriores a la 023
  const anteriores = process.env.BASE ? fs.readFileSync(process.env.BASE, 'utf8') : execFileSync('git', ['show', `${COMMIT_ANTERIOR}:firestore.rules`], { cwd: RAIZ, encoding: 'utf8' });
  const ahora = await medir('reglas actuales', actuales);
  const antes = await medir(process.env.BASE ? `reglas base (${path.basename(process.env.BASE)})` : `reglas anteriores a la 023 (${COMMIT_ANTERIOR})`, anteriores);
  await env.cleanup();

  const detalle = process.argv.includes('--detalle'); // muestra qué función de las reglas lee cada documento
  const fmt = (m) => (m.size === 0 ? '0' : `${m.size} (${[...m.entries()].map(([k, v]) => (detalle ? `${k} ← ${[...v.funciones].join('+')} ×${v.evaluaciones}` : k)).join(', ')})`);
  const md = process.argv.includes('--md');
  if (md) console.log('| Operación | Resultado | Antes de la 023 | Ahora | Añade la 023 |\n|---|---|---|---|---|');
  let ok = true;
  let avisoSet = 0;
  ahora.filas.forEach((f, i) => {
    const a = antes.filas[i];
    const extra = f.docs.size - a.docs.size;
    if (f.titulo.startsWith('(control)') && extra !== 0) ok = false;
    if (f.titulo.startsWith('Chofer actualiza su posición (update') && extra !== 0) ok = false;
    if (f.titulo.startsWith('Chofer actualiza su posición (set') && extra !== 0) avisoSet = extra;
    const signo = extra > 0 ? `+${extra}` : `${extra}`;
    if (md) console.log(`| ${f.titulo} | ${f.resultado} | ${fmt(a.docs)} | ${fmt(f.docs)} | **${signo}** |`);
    else console.log(`${f.titulo}\n   ${f.resultado}${a.resultado !== f.resultado ? ` (antes: ${a.resultado})` : ''} · antes: ${fmt(a.docs)} · ahora: ${fmt(f.docs)} · añade la 023: ${signo}`);
  });
  console.log(ok ? '\n✔ La posición del chofer con `update()` y los controles no añaden lecturas.' : '\n✘ La posición del chofer con `update()` o un control añaden lecturas: revisar.');
  if (avisoSet) console.log(`AVISO: la posición con \`set()\` (ChoferLocationService) añade ${avisoSet} lectura por posición: el emulador evalúa también la regla de crear. Con \`update()\` no (ver la bitácora, spec 023 T1.8).`);
  process.exit(ok ? 0 : 1);
})().catch((e) => { console.error(e); process.exit(1); });
