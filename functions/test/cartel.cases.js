// Casos de reglas del CARTEL DE INICIO (decisión 0034). Los consume functions/test/firestore.rules.test.js.
// Formato: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato:  carteles/{id} = { titulo (2–80), desde, hasta (timestamps, hasta > desde), activo (bool), imagenVersion (16 hex) }, nada más;
//            carteles/{id}/imagenes/completa = { version, data } (≤ 300 000), con la MISMA versión que el principal tras el lote.
//            Lectura: cualquier vecino con sesión. Escritura: solo admin. El «máximo 3 activos» lo exige cada panel (las reglas no pueden contar).
const { firestore } = require('firebase/compat/app');

const H1 = '0123456789abcdef';
const H2 = 'fedcba9876543210';
const T = (n) => 'x'.repeat(n);
const TS = (ms) => firestore.Timestamp.fromMillis(ms);
const DESDE = TS(1893456000000); // 2030-01-01
const HASTA = TS(1893542400000); // 2030-01-02
const G = 'Cartel de Inicio';
const IMG = (version = H1, data = 'AAAA', o = {}) => ({ version, data, ...o });
const CARTEL = { titulo: 'Conoce a Romeo', desde: DESDE, hasta: HASTA, activo: true, imagenVersion: H1 };
const sinKey = (o, k) => { const c = { ...o }; delete c[k]; return c; };

const P = 'carteles/c1';
const IMGP = `${P}/imagenes/completa`;
const EXISTE = { [P]: CARTEL, [IMGP]: IMG(H1) }; // un cartel ya publicado con su imagen
const crea = (c = CARTEL, i = IMG(c.imagenVersion)) => [[P, c], [IMGP, i]]; // lote de «crear»

const casos = [
  // ---- El admin crea, edita y borra ----
  [G, 'El admin crea un cartel con su imagen en el mismo lote', 'admin', 'tx', P, crea(), 'ok'],
  [G, 'El admin crea un cartel apagado (activo = false)', 'admin', 'tx', P, crea({ ...CARTEL, activo: false }), 'ok'],
  [G, 'El admin con sesión de Google también crea (el claim manda, no el proveedor)', 'adminGoogle', 'tx', P, crea(), 'ok'],
  [G, 'El admin edita solo el título (la imagen no se toca)', 'admin', 'update', P, { titulo: 'Otro título' }, 'ok', EXISTE],
  [G, 'El admin apaga el cartel (solo activo)', 'admin', 'update', P, { activo: false }, 'ok', EXISTE],
  [G, 'El admin cambia las fechas', 'admin', 'update', P, { desde: TS(1893459600000), hasta: TS(1893700000000) }, 'ok', EXISTE],
  [G, 'El admin cambia la imagen: versión nueva + imagen nueva en el lote', 'admin', 'tx', P, [[P, { imagenVersion: H2 }, 'update'], [IMGP, IMG(H2, 'BBBB')]], 'ok', EXISTE],
  [G, 'El admin reemplaza solo el subdocumento de la imagen si el principal ya tiene esa versión', 'admin', 'set', IMGP, IMG(H1, 'CCCC'), 'ok', EXISTE],
  [G, 'El admin borra el cartel y su imagen en el mismo lote', 'admin', 'tx', P, [[P, null, 'delete'], [IMGP, null, 'delete']], 'ok', EXISTE],
  [G, 'El admin borra solo la imagen', 'admin', 'delete', IMGP, null, 'ok', EXISTE],

  // ---- Lo que NO vale (forma) ----
  [G, 'Cartel con un campo extra NO', 'admin', 'tx', P, crea({ ...CARTEL, orden: 1 }), 'no'],
  [G, 'Cartel con el campo «imagenUrl» (las imágenes no van por dirección web) NO', 'admin', 'tx', P, crea({ ...CARTEL, imagenUrl: 'https://ejemplo.pe/a.jpg' }), 'no'],
  [G, 'Cartel sin título NO', 'admin', 'tx', P, crea(sinKey(CARTEL, 'titulo')), 'no'],
  [G, 'Cartel sin desde NO', 'admin', 'tx', P, crea(sinKey(CARTEL, 'desde')), 'no'],
  [G, 'Cartel sin hasta NO', 'admin', 'tx', P, crea(sinKey(CARTEL, 'hasta')), 'no'],
  [G, 'Cartel sin activo NO', 'admin', 'tx', P, crea(sinKey(CARTEL, 'activo')), 'no'],
  [G, 'Cartel sin imagenVersion NO', 'admin', 'tx', P, crea(sinKey(CARTEL, 'imagenVersion'), IMG()), 'no'],
  [G, 'hasta IGUAL a desde NO', 'admin', 'tx', P, crea({ ...CARTEL, hasta: DESDE }), 'no'],
  [G, 'hasta ANTES que desde NO', 'admin', 'tx', P, crea({ ...CARTEL, hasta: TS(1893369600000) }), 'no'],
  [G, 'Un update que deja hasta <= desde NO', 'admin', 'update', P, { hasta: DESDE }, 'no', EXISTE],
  [G, 'hasta un milisegundo después de desde vale', 'admin', 'tx', P, crea({ ...CARTEL, hasta: TS(1893456000001) }), 'ok'],
  [G, 'desde como número (no timestamp) NO', 'admin', 'tx', P, crea({ ...CARTEL, desde: 1893456000000 }), 'no'],
  [G, 'hasta como texto NO', 'admin', 'tx', P, crea({ ...CARTEL, hasta: '2030-01-02' }), 'no'],
  [G, 'activo como texto NO', 'admin', 'tx', P, crea({ ...CARTEL, activo: 'si' }), 'no'],
  [G, 'activo como número NO', 'admin', 'tx', P, crea({ ...CARTEL, activo: 1 }), 'no'],
  [G, 'Título de 1 carácter NO', 'admin', 'tx', P, crea({ ...CARTEL, titulo: T(1) }), 'no'],
  [G, 'Título de 2 caracteres vale', 'admin', 'tx', P, crea({ ...CARTEL, titulo: T(2) }), 'ok'],
  [G, 'Título de 80 caracteres vale', 'admin', 'tx', P, crea({ ...CARTEL, titulo: T(80) }), 'ok'],
  [G, 'Título de 81 caracteres NO', 'admin', 'tx', P, crea({ ...CARTEL, titulo: T(81) }), 'no'],
  [G, 'Título que no es texto NO', 'admin', 'tx', P, crea({ ...CARTEL, titulo: 12345 }), 'no'],
  ...[['15 caracteres', H1.slice(0, 15)], ['17 caracteres', H1 + '0'], ['con mayúsculas', H1.toUpperCase()], ['con una letra que no es hex', '0123456789abcdeg'], ['vacía', '']].map(([n, v]) => (
    [G, `imagenVersion ${n} NO`, 'admin', 'tx', P, crea({ ...CARTEL, imagenVersion: v }, IMG(v)), 'no'])),
  [G, 'imagenVersion que no es texto NO', 'admin', 'tx', P, crea({ ...CARTEL, imagenVersion: 1234567890123456 }, IMG(H1)), 'no'],

  // ---- La imagen ----
  [G, 'Crear el cartel SIN su imagen en el lote NO', 'admin', 'set', P, CARTEL, 'no'],
  [G, 'Crear el cartel con una imagen de OTRA versión NO', 'admin', 'tx', P, crea(CARTEL, IMG(H2)), 'no'],
  [G, 'Cambiar imagenVersion sin reescribir la imagen NO (quedaría la imagen vieja con versión nueva)', 'admin', 'update', P, { imagenVersion: H2 }, 'no', EXISTE],
  [G, 'La imagen SOLA, sin que el principal tenga esa versión, NO', 'admin', 'set', IMGP, IMG(H2), 'no', EXISTE],
  [G, 'Imagen de 300 000 caracteres (el tope) vale', 'admin', 'tx', P, crea(CARTEL, IMG(H1, T(300000))), 'ok'],
  [G, 'Imagen de 300 001 caracteres NO', 'admin', 'tx', P, crea(CARTEL, IMG(H1, T(300001))), 'no'],
  [G, 'Imagen sin contenido (data vacío) NO', 'admin', 'tx', P, crea(CARTEL, IMG(H1, '')), 'no'],
  [G, 'Imagen con un campo de más NO', 'admin', 'tx', P, crea(CARTEL, IMG(H1, 'AAAA', { extra: 1 })), 'no'],
  [G, 'Imagen sin el campo version NO', 'admin', 'tx', P, crea(CARTEL, sinKey(IMG(), 'version')), 'no'],
  [G, 'data que no es texto NO', 'admin', 'tx', P, crea(CARTEL, IMG(H1, 12345)), 'no'],
  [G, 'Un id de imagen distinto de «completa» NO (mini)', 'admin', 'set', `${P}/imagenes/mini`, IMG(), 'no', EXISTE],
  [G, 'Un id de imagen distinto de «completa» NO («1»)', 'admin', 'set', `${P}/imagenes/1`, IMG(), 'no', EXISTE],
  [G, 'Un id de imagen distinto de «completa» NO (en un lote con el principal)', 'admin', 'tx', P, [[P, CARTEL], [`${P}/imagenes/otra`, IMG()]], 'no'],

  // ---- Los demás NO escriben ----
  [G, 'Un vecino NO crea un cartel', 'alice', 'tx', P, crea(), 'no'],
  [G, 'Un vecino NO edita un cartel', 'alice', 'update', P, { activo: false }, 'no', EXISTE],
  [G, 'Un vecino NO borra un cartel', 'alice', 'delete', P, null, 'no', EXISTE],
  [G, 'Un vecino NO escribe la imagen', 'alice', 'set', IMGP, IMG(), 'no', EXISTE],
  [G, 'Un vecino NO borra la imagen', 'alice', 'delete', IMGP, null, 'no', EXISTE],
  [G, 'Un vecino suspendido NO escribe', 'susp', 'tx', P, crea(), 'no'],
  [G, 'Sin sesión NO crea', 'anon', 'tx', P, crea(), 'no'],
  [G, 'Sin sesión NO edita', 'anon', 'update', P, { activo: false }, 'no', EXISTE],
  [G, 'Sin sesión NO borra', 'anon', 'delete', P, null, 'no', EXISTE],

  // ---- Leer ----
  [G, 'Un vecino con sesión lee un cartel', 'alice', 'get', P, null, 'ok', EXISTE],
  [G, 'Un vecino con sesión lee la imagen', 'alice', 'get', IMGP, null, 'ok', EXISTE],
  [G, 'Un vecino con sesión lista los carteles con la consulta REAL de la app (solo `hasta > ahora`; `activo` se filtra en el teléfono: sin índice compuesto)', 'alice', 'consulta', 'carteles', { w: [['hasta', '>', TS(1893400000000)]] }, 'ok', EXISTE],
  [G, 'Un vecino suspendido también lee (leer el aviso no es una acción de comercio)', 'susp', 'get', P, null, 'ok', EXISTE],
  [G, 'Sin sesión NO lee el cartel', 'anon', 'get', P, null, 'no', EXISTE],
  [G, 'Sin sesión NO lee la imagen', 'anon', 'get', IMGP, null, 'no', EXISTE],
  [G, 'Sin sesión NO lista los carteles', 'anon', 'list', 'carteles', null, 'no', EXISTE],
  [G, 'El admin lee', 'admin', 'get', P, null, 'ok', EXISTE],

  // ---- El popup viejo ya no existe ----
  [G, 'Nadie lee la ruta del popup viejo (store/…/promociones_popup): su regla se retiró', 'alice', 'list', 'store/metadata/promociones_popup', null, 'no'],
  [G, 'El admin tampoco escribe en la ruta del popup viejo', 'admin', 'set', 'store/metadata/promociones_popup/x', { titulo: 'x' }, 'no'],
];

module.exports = { casos };
