// Casos de reglas de `appConfig/version` (spec 024, decisión 0015 §3 y §7). Los consume functions/test/firestore.rules.test.js.
// Formato de cada caso: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato de campos (fuente única): sdd/specs/024-actualizacion-propia/spec.md. El payload de partida tiene la MISMA forma que el que
// escribe el script de humo de Android (sdd/tools/humo/version_local.py) y que lee `VersionLogica.interpretar`, pero con `https://`
// (el `http://` de ese script solo existe en el emulador, que se escribe como propietario y se salta las reglas).
// El documento NO se siembra en SEED: los casos que lo necesitan lo piden con `EX` (así también se prueba la creación desde cero).

const { firestore } = require('firebase/compat/app');
const SV = firestore.FieldValue.serverTimestamp(); // hora del servidor (publicadaEn)

const SHA = 'a'.repeat(64);
const V_OK = {
  versionCode: 26112501,
  versionName: '1.1',
  apkUrl: 'https://github.com/djahary/cruce-city/releases/download/v1.1/cruce-26112501.apk',
  sha256: SHA,
  minimaVersionCode: 0,
  notas: 'Mejoras y correcciones.',
  tamanoBytes: 7202699,
};
const CAMPOS = Object.keys(V_OK);
const sin = (k) => { const o = { ...V_OK }; delete o[k]; return o; };
const con = (cambios) => ({ ...V_OK, ...cambios });
const P = 'appConfig/version';
const EX = { [P]: V_OK }; // documento existente antes del caso
const G = 'appConfig/version: forma';

const casos = [
  // ---- Lectura: pública solo de este documento ----
  ['appConfig/version: lectura', 'Sin sesión lee la versión (get)', 'anon', 'get', P, null, 'ok'],
  ['appConfig/version: lectura', 'Un vecino con sesión también la lee', 'alice', 'get', P, null, 'ok'],
  ['appConfig/version: lectura', 'Sin sesión NO lista appConfig (ni siquiera con la versión dentro)', 'anon', 'list', 'appConfig', null, 'no'],
  ['appConfig/version: lectura', 'Sin sesión NO lee appConfig/home', 'anon', 'get', 'appConfig/home', null, 'no'],
  ['appConfig/version: lectura', 'Sin sesión NO lee appConfig/global', 'anon', 'get', 'appConfig/global', null, 'no'],
  ['appConfig/version: lectura', 'Sin sesión NO lee appConfig/membresia (precios, QR de Yape)', 'anon', 'get', 'appConfig/membresia', null, 'no',
    { 'appConfig/membresia': { habilitada: true, precioTienda: 10, qrYape: 'AAAA' } }],
  ['appConfig/version: lectura', 'Sin sesión NO lee un documento de nombre parecido (versiones)', 'anon', 'get', 'appConfig/versiones', null, 'no',
    { 'appConfig/versiones': { x: 1 } }],
  ['appConfig/version: lectura', 'Sin sesión NO lee un documento anidado bajo version', 'anon', 'get', 'appConfig/version/historial/h1', null, 'no'],
  ['appConfig/version: lectura', 'Un vecino con sesión sigue listando appConfig', 'alice', 'list', 'appConfig', null, 'ok'],
  ['appConfig/version: lectura', 'Un vecino con sesión sigue leyendo appConfig/membresia', 'alice', 'get', 'appConfig/membresia', null, 'ok',
    { 'appConfig/membresia': { habilitada: true } }],
  ['appConfig/version: lectura', 'Un vecino suspendido también la lee (para poder forzar la actualización)', 'susp', 'get', P, null, 'ok'],

  // ---- Escritura: solo el admin ----
  [G + ' (quién escribe)', 'Sin sesión NO crea', 'anon', 'set', P, V_OK, 'no'],
  [G + ' (quién escribe)', 'Sin sesión NO actualiza', 'anon', 'update', P, { notas: 'x' }, 'no'],
  [G + ' (quién escribe)', 'Sin sesión NO borra', 'anon', 'delete', P, null, 'no'],
  [G + ' (quién escribe)', 'Vecino NO reemplaza (aunque la forma sea válida)', 'alice', 'set', P, V_OK, 'no'],
  [G + ' (quién escribe)', 'Vecino NO actualiza', 'alice', 'update', P, { minimaVersionCode: 26112501 }, 'no'],
  [G + ' (quién escribe)', 'Vecino NO borra', 'alice', 'delete', P, null, 'no'],
  [G + ' (quién escribe)', 'Vendedor NO escribe', 'seller', 'set', P, V_OK, 'no'],
  [G + ' (quién escribe)', 'Chofer NO escribe', 'drv', 'set', P, V_OK, 'no'],
  [G + ' (quién escribe)', 'Suspendido NO escribe', 'susp', 'set', P, V_OK, 'no'],
  [G + ' (quién escribe)', 'Admin reemplaza con la forma válida', 'admin', 'set', P, V_OK, 'ok'],
  [G + ' (quién escribe)', 'Admin crea la primera vez (el documento no existe: no se siembra)', 'admin', 'set', P, V_OK, 'ok'],
  [G + ' (quién escribe)', 'Admin actualiza solo las notas (el resultado sigue siendo válido)', 'admin', 'update', P, { notas: 'Nueva nota' }, 'ok'],
  [G + ' (quién escribe)', 'Admin sube la versión mínima para hacerla obligatoria', 'admin', 'update', P, { minimaVersionCode: 26112501 }, 'ok'],
  [G + ' (quién escribe)', 'Admin publica una versión nueva completa', 'admin', 'set', P,
    con({ versionCode: 26112601, versionName: '1.2', sha256: 'b'.repeat(64), minimaVersionCode: 26112501, tamanoBytes: 7300000 }), 'ok'],
  [G + ' (quién escribe)', 'Admin retira el aviso (borra el documento)', 'admin', 'delete', P, null, 'ok'],
  [G + ' (quién escribe)', 'Admin sigue escribiendo otros appConfig sin contrato (home)', 'admin', 'set', 'appConfig/home', { frase: 'Hola' }, 'ok'],
  [G + ' (quién escribe)', 'Admin sigue escribiendo otros appConfig sin contrato (nuevo)', 'admin', 'set', 'appConfig/otro', { cualquier: 'cosa' }, 'ok'],
  [G + ' (quién escribe)', 'appConfig/Version (otra mayúscula) es otro documento: sin contrato (la excepción es solo para «version»)', 'admin', 'set', 'appConfig/Version', V_OK, 'ok'],

  // ---- Forma: campos exactos ----
  ...CAMPOS.map((k) => [G + ' (campos)', `Admin NO guarda sin «${k}»`, 'admin', 'set', P, sin(k), 'no']),
  [G + ' (campos)', 'Admin NO añade un campo que no es del contrato', 'admin', 'set', P, con({ extra: 'x' }), 'no'],
  [G + ' (campos)', 'Admin NO añade un campo con datos personales', 'admin', 'set', P, con({ publicadoPor: 'admin@ejemplo.com' }), 'no'],
  [G + ' (campos)', 'Admin NO borra un campo con merge de null (queda mal formado)', 'admin', 'update', P, { sha256: null }, 'no'],
  [G + ' (campos)', 'Admin NO actualiza añadiendo un campo extra', 'admin', 'update', P, { extra: 1 }, 'no'],

  // ---- Forma: versionCode ----
  [G + ' (versionCode)', 'versionCode = 1 vale', 'admin', 'set', P, con({ versionCode: 1, minimaVersionCode: 0 }), 'ok'],
  [G + ' (versionCode)', 'versionCode = 2 100 000 000 (tope) vale', 'admin', 'set', P, con({ versionCode: 2100000000 }), 'ok'],
  [G + ' (versionCode)', 'versionCode = 0 NO', 'admin', 'set', P, con({ versionCode: 0 }), 'no'],
  [G + ' (versionCode)', 'versionCode negativo NO', 'admin', 'set', P, con({ versionCode: -5, minimaVersionCode: -10 }), 'no'],
  [G + ' (versionCode)', 'versionCode sobre el tope NO', 'admin', 'set', P, con({ versionCode: 2100000001 }), 'no'],
  [G + ' (versionCode)', 'versionCode como texto NO', 'admin', 'set', P, con({ versionCode: '26112501' }), 'no'],
  [G + ' (versionCode)', 'versionCode decimal NO', 'admin', 'set', P, con({ versionCode: 26112501.5 }), 'no'],
  [G + ' (versionCode)', 'versionCode nulo NO', 'admin', 'set', P, con({ versionCode: null }), 'no'],
  [G + ' (versionCode)', 'Admin NO baja el versionCode por debajo de la mínima (update)', 'admin', 'update', P, { versionCode: 5, minimaVersionCode: 10 }, 'no'],

  // ---- Forma: versionName ----
  [G + ' (versionName)', 'versionName de 30 caracteres vale', 'admin', 'set', P, con({ versionName: 'v'.repeat(30) }), 'ok'],
  [G + ' (versionName)', 'versionName vacío NO', 'admin', 'set', P, con({ versionName: '' }), 'no'],
  [G + ' (versionName)', 'versionName de 31 caracteres NO', 'admin', 'set', P, con({ versionName: 'v'.repeat(31) }), 'no'],
  [G + ' (versionName)', 'versionName numérico NO', 'admin', 'set', P, con({ versionName: 1.1 }), 'no'],

  // ---- Forma: apkUrl ----
  [G + ' (apkUrl)', 'apkUrl con http:// NO (solo https)', 'admin', 'set', P, con({ apkUrl: 'http://ejemplo.com/cruce.apk' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl con http://localhost (solo en el emulador, que se escribe como propietario) NO', 'admin', 'set', P, con({ apkUrl: 'http://localhost:8089/cruce-2.apk' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl con ftp:// NO', 'admin', 'set', P, con({ apkUrl: 'ftp://ejemplo.com/cruce.apk' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl con javascript: NO', 'admin', 'set', P, con({ apkUrl: 'javascript:alert(1)' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl con HTTPS en mayúsculas NO (el cliente la normaliza, la regla es estricta)', 'admin', 'set', P, con({ apkUrl: 'HTTPS://ejemplo.com/cruce.apk' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl vacía NO', 'admin', 'set', P, con({ apkUrl: '' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl solo «https://» NO', 'admin', 'set', P, con({ apkUrl: 'https://' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl con un espacio NO', 'admin', 'set', P, con({ apkUrl: 'https://ejemplo.com/cruce city.apk' }), 'no'],
  [G + ' (apkUrl)', 'apkUrl de 500 caracteres vale', 'admin', 'set', P, con({ apkUrl: 'https://' + 'a'.repeat(492) }), 'ok'],
  [G + ' (apkUrl)', 'apkUrl de 501 caracteres NO', 'admin', 'set', P, con({ apkUrl: 'https://' + 'a'.repeat(493) }), 'no'],
  [G + ' (apkUrl)', 'apkUrl que no es texto NO', 'admin', 'set', P, con({ apkUrl: 12345 }), 'no'],

  // ---- Forma: sha256 ----
  [G + ' (sha256)', 'sha256 de 64 hex con todos los dígitos y letras a-f vale', 'admin', 'set', P, con({ sha256: '0123456789abcdef'.repeat(4) }), 'ok'],
  [G + ' (sha256)', 'sha256 en MAYÚSCULAS NO (el contrato manda minúsculas)', 'admin', 'set', P, con({ sha256: 'A'.repeat(64) }), 'no'],
  [G + ' (sha256)', 'sha256 de 63 caracteres NO', 'admin', 'set', P, con({ sha256: 'a'.repeat(63) }), 'no'],
  [G + ' (sha256)', 'sha256 de 65 caracteres NO', 'admin', 'set', P, con({ sha256: 'a'.repeat(65) }), 'no'],
  [G + ' (sha256)', 'sha256 con un carácter no hex (g) NO', 'admin', 'set', P, con({ sha256: 'a'.repeat(63) + 'g' }), 'no'],
  [G + ' (sha256)', 'sha256 con dos puntos (formato de huella de apksigner) NO', 'admin', 'set', P, con({ sha256: 'aa:'.repeat(31) + 'aa' }), 'no'],
  [G + ' (sha256)', 'sha256 con salto de línea al final NO', 'admin', 'set', P, con({ sha256: 'a'.repeat(64) + '\n' }), 'no'],
  [G + ' (sha256)', 'sha256 vacío NO', 'admin', 'set', P, con({ sha256: '' }), 'no'],
  [G + ' (sha256)', 'sha256 numérico NO', 'admin', 'set', P, con({ sha256: 12345 }), 'no'],

  // ---- Forma: minimaVersionCode ----
  [G + ' (minima)', 'minimaVersionCode = 0 vale (sin obligatoria)', 'admin', 'set', P, con({ minimaVersionCode: 0 }), 'ok'],
  [G + ' (minima)', 'minimaVersionCode = versionCode vale (todos deben actualizar)', 'admin', 'set', P, con({ minimaVersionCode: 26112501 }), 'ok'],
  [G + ' (minima)', 'minimaVersionCode > versionCode NO (bloquearía sin nada que instalar)', 'admin', 'set', P, con({ minimaVersionCode: 26112502 }), 'no'],
  [G + ' (minima)', 'minimaVersionCode negativa NO', 'admin', 'set', P, con({ minimaVersionCode: -1 }), 'no'],
  [G + ' (minima)', 'minimaVersionCode como texto NO', 'admin', 'set', P, con({ minimaVersionCode: '0' }), 'no'],
  [G + ' (minima)', 'minimaVersionCode decimal NO', 'admin', 'set', P, con({ minimaVersionCode: 0.5 }), 'no'],
  [G + ' (minima)', 'Admin NO sube la mínima por encima de la versión actual (update)', 'admin', 'update', P, { minimaVersionCode: 26112599 }, 'no'],

  // ---- Forma: notas ----
  [G + ' (notas)', 'notas vacías valen', 'admin', 'set', P, con({ notas: '' }), 'ok'],
  [G + ' (notas)', 'notas de 2000 caracteres valen', 'admin', 'set', P, con({ notas: 'n'.repeat(2000) }), 'ok'],
  [G + ' (notas)', 'notas de 2001 caracteres NO', 'admin', 'set', P, con({ notas: 'n'.repeat(2001) }), 'no'],
  [G + ' (notas)', 'notas con saltos de línea y tildes valen', 'admin', 'set', P, con({ notas: 'Qué hay de nuevo:\n• Más rápido\n• Arreglos' }), 'ok'],
  [G + ' (notas)', 'notas que no son texto NO', 'admin', 'set', P, con({ notas: ['a'] }), 'no'],
  [G + ' (notas)', 'notas nulas NO', 'admin', 'set', P, con({ notas: null }), 'no'],

  // ---- Forma: tamanoBytes ----
  [G + ' (tamano)', 'tamanoBytes = 1 vale', 'admin', 'set', P, con({ tamanoBytes: 1 }), 'ok'],
  [G + ' (tamano)', 'tamanoBytes = 2 GiB (tope de GitHub Releases) vale', 'admin', 'set', P, con({ tamanoBytes: 2147483648 }), 'ok'],
  [G + ' (tamano)', 'tamanoBytes = 0 NO', 'admin', 'set', P, con({ tamanoBytes: 0 }), 'no'],
  [G + ' (tamano)', 'tamanoBytes negativo NO', 'admin', 'set', P, con({ tamanoBytes: -1 }), 'no'],
  [G + ' (tamano)', 'tamanoBytes sobre 2 GiB NO', 'admin', 'set', P, con({ tamanoBytes: 2147483649 }), 'no'],
  [G + ' (tamano)', 'tamanoBytes decimal NO', 'admin', 'set', P, con({ tamanoBytes: 7.5 }), 'no'],
  [G + ' (tamano)', 'tamanoBytes como texto NO', 'admin', 'set', P, con({ tamanoBytes: '7202699' }), 'no'],
];


// ===========================================================================================================================
// Historial `versiones_publicadas` (decisión 0017 §3, plan web §2.6): solo se añade; lectura y creación de admin; sin update/delete;
// debe coincidir con `appConfig/version` tal como queda tras la operación (se prueba con TRANSACCIONES, como las hace el panel).
// Payload real del panel: los 7 campos del contrato + accion + publicadaEn (hora del servidor) + adminUid (uid del admin: 'admin1').
// ===========================================================================================================================
const H = 'versiones_publicadas';
const GH = 'versiones_publicadas';
const ENT = (cambios = {}) => ({ ...V_OK, accion: 'publicada', publicadaEn: SV, adminUid: 'admin1', ...cambios });
const entSin = (k) => { const o = ENT(); delete o[k]; return o; };
const V2 = { ...V_OK, versionCode: 26112601, versionName: '1.2', sha256: 'b'.repeat(64), minimaVersionCode: 26112501, tamanoBytes: 7300000 };
const ENT2 = (cambios = {}) => ({ ...V2, accion: 'obligatoria', publicadaEn: SV, adminUid: 'admin1', ...cambios });
const EXH = { ...EX, [`${H}/h0`]: { ...V_OK, accion: 'publicada', publicadaEn: new Date(1700000000000), adminUid: 'admin1' } }; // una entrada ya hecha
// Publicar = transacción: documento de versión + entrada del historial.
const tx = (version, entrada, id = 'h1') => [[P, version], [`${H}/${id}`, entrada]];

casos.push(
  // ---- Lectura ----
  [GH + ' (lectura)', 'Sin sesión NO lee una entrada', 'anon', 'get', `${H}/h0`, null, 'no', EXH],
  [GH + ' (lectura)', 'Sin sesión NO lista el historial', 'anon', 'list', H, null, 'no', EXH],
  [GH + ' (lectura)', 'Un vecino NO lee una entrada', 'alice', 'get', `${H}/h0`, null, 'no', EXH],
  [GH + ' (lectura)', 'Un vecino NO lista el historial', 'alice', 'list', H, null, 'no', EXH],
  [GH + ' (lectura)', 'Un vendedor NO lista el historial', 'seller', 'list', H, null, 'no', EXH],
  [GH + ' (lectura)', 'El admin lee una entrada', 'admin', 'get', `${H}/h0`, null, 'ok', EXH],
  [GH + ' (lectura)', 'El admin lista el historial', 'admin', 'list', H, null, 'ok', EXH],

  // ---- Crear (publicar = transacción con appConfig/version) ----
  [GH + ' (publicar)', 'Admin publica la primera versión: documento + entrada en una transacción', 'admin', 'tx', P, tx(V_OK, ENT()), 'ok'],
  [GH + ' (publicar)', 'Admin publica una versión nueva sobre la anterior', 'admin', 'tx', P, tx(V2, ENT2({ accion: 'publicada' })), 'ok', EX],
  [GH + ' (publicar)', 'Admin la hace obligatoria (acción «obligatoria»)', 'admin', 'tx', P, tx(con({ minimaVersionCode: 26112501 }), ENT({ minimaVersionCode: 26112501, accion: 'obligatoria' })), 'ok', EX],
  [GH + ' (publicar)', 'Admin quita la obligación (minima 0, acción «obligacion_quitada»)', 'admin', 'tx', P, tx(con({ minimaVersionCode: 0 }), ENT({ minimaVersionCode: 0, accion: 'obligacion_quitada' })), 'ok', { [P]: con({ minimaVersionCode: 26112501 }) }],
  [GH + ' (publicar)', 'Admin corrige las notas de la versión actual (acción «corregida»)', 'admin', 'tx', P, tx(con({ notas: 'Notas corregidas' }), ENT({ notas: 'Notas corregidas', accion: 'corregida' })), 'ok', EX],
  [GH + ' (publicar)', 'La entrada sola vale si ya coincide con lo publicado', 'admin', 'set', `${H}/h1`, ENT(), 'ok', EX],
  [GH + ' (publicar)', 'La entrada sola NO vale si no hay documento publicado', 'admin', 'set', `${H}/h1`, ENT(), 'no'],
  [GH + ' (publicar)', 'Entrada que NO coincide con lo publicado (versionCode)', 'admin', 'set', `${H}/h1`, ENT({ versionCode: 26112599 }), 'no', EX],
  [GH + ' (publicar)', 'Entrada que NO coincide con lo publicado (sha256)', 'admin', 'set', `${H}/h1`, ENT({ sha256: 'c'.repeat(64) }), 'no', EX],
  [GH + ' (publicar)', 'Entrada que NO coincide con lo publicado (apkUrl)', 'admin', 'set', `${H}/h1`, ENT({ apkUrl: 'https://ejemplo.com/otro.apk' }), 'no', EX],
  [GH + ' (publicar)', 'Entrada que NO coincide con lo publicado (minimaVersionCode)', 'admin', 'set', `${H}/h1`, ENT({ minimaVersionCode: 5 }), 'no', EX],
  [GH + ' (publicar)', 'Entrada que NO coincide con lo publicado (notas)', 'admin', 'set', `${H}/h1`, ENT({ notas: 'otra' }), 'no', EX],
  [GH + ' (publicar)', 'Entrada que NO coincide con lo publicado (tamanoBytes)', 'admin', 'set', `${H}/h1`, ENT({ tamanoBytes: 1 }), 'no', EX],
  [GH + ' (publicar)', 'Transacción con la versión inválida (http) y la entrada igual: se rechaza todo', 'admin', 'tx', P, tx(con({ apkUrl: 'http://x.com/a.apk' }), ENT({ apkUrl: 'http://x.com/a.apk' })), 'no', EX],
  [GH + ' (publicar)', 'Transacción con la versión válida pero la entrada de otra versión: se rechaza todo', 'admin', 'tx', P, tx(V2, ENT()), 'no', EX],
  [GH + ' (publicar)', 'Transacción con la entrada válida pero la versión inválida (minima > código): se rechaza todo', 'admin', 'tx', P, tx(con({ minimaVersionCode: 26112599 }), ENT({ minimaVersionCode: 26112599 })), 'no', EX],
  [GH + ' (publicar)', 'Transacción de un vecino (documento + entrada válidos): se rechaza', 'alice', 'tx', P, tx(V_OK, ENT({ adminUid: 'alice' })), 'no'],
  [GH + ' (publicar)', 'Transacción sin sesión: se rechaza', 'anon', 'tx', P, tx(V_OK, ENT()), 'no'],

  // ---- Forma de la entrada ----
  [GH + ' (forma)', 'Sin «accion» NO', 'admin', 'set', `${H}/h1`, entSin('accion'), 'no', EX],
  [GH + ' (forma)', 'Sin «publicadaEn» NO', 'admin', 'set', `${H}/h1`, entSin('publicadaEn'), 'no', EX],
  [GH + ' (forma)', 'Sin «adminUid» NO', 'admin', 'set', `${H}/h1`, entSin('adminUid'), 'no', EX],
  ...CAMPOS.map((k) => [GH + ' (forma)', `Sin el campo del contrato «${k}» NO`, 'admin', 'set', `${H}/h1`, entSin(k), 'no', EX]),
  [GH + ' (forma)', 'Un campo de más NO', 'admin', 'set', `${H}/h1`, ENT({ extra: 'x' }), 'no', EX],
  [GH + ' (forma)', 'Un dato personal (correo del admin) NO', 'admin', 'set', `${H}/h1`, ENT({ adminCorreo: 'admin@ejemplo.com' }), 'no', EX],
  [GH + ' (forma)', 'Acción «Publicada» con mayúscula NO (se guardan códigos)', 'admin', 'set', `${H}/h1`, ENT({ accion: 'Publicada' }), 'no', EX],
  [GH + ' (forma)', 'Acción desconocida NO', 'admin', 'set', `${H}/h1`, ENT({ accion: 'borrada' }), 'no', EX],
  [GH + ' (forma)', 'Acción vacía NO', 'admin', 'set', `${H}/h1`, ENT({ accion: '' }), 'no', EX],
  [GH + ' (forma)', 'Acción que no es texto NO', 'admin', 'set', `${H}/h1`, ENT({ accion: 1 }), 'no', EX],
  [GH + ' (forma)', 'publicadaEn del reloj del cliente (una fecha) NO', 'admin', 'set', `${H}/h1`, ENT({ publicadaEn: new Date() }), 'no', EX],
  [GH + ' (forma)', 'publicadaEn como número NO', 'admin', 'set', `${H}/h1`, ENT({ publicadaEn: 1700000000000 }), 'no', EX],
  [GH + ' (forma)', 'adminUid de otra persona NO', 'admin', 'set', `${H}/h1`, ENT({ adminUid: 'otro-admin' }), 'no', EX],
  [GH + ' (forma)', 'adminUid vacío NO', 'admin', 'set', `${H}/h1`, ENT({ adminUid: '' }), 'no', EX],
  [GH + ' (forma)', 'La entrada repite la validación del contrato: sha256 en mayúsculas NO', 'admin', 'tx', P, tx(con({ sha256: 'A'.repeat(64) }), ENT({ sha256: 'A'.repeat(64) })), 'no', EX],
  [GH + ' (forma)', 'La entrada repite la validación del contrato: versionCode decimal NO', 'admin', 'tx', P, tx(con({ versionCode: 26112501.5 }), ENT({ versionCode: 26112501.5 })), 'no', EX],
  [GH + ' (forma)', 'Otra entrada válida con otro id (acción «corregida»)', 'admin', 'set', `${H}/h2`, ENT({ accion: 'corregida' }), 'ok', EX],

  // ---- Solo se añade ----
  [GH + ' (solo añadir)', 'Nadie reemplaza una entrada existente (ni el admin, aunque sea válida)', 'admin', 'set', `${H}/h0`, ENT(), 'no', EXH],
  [GH + ' (solo añadir)', 'El admin NO actualiza una entrada', 'admin', 'update', `${H}/h0`, { notas: 'editada' }, 'no', EXH],
  [GH + ' (solo añadir)', 'El admin NO borra una entrada', 'admin', 'delete', `${H}/h0`, null, 'no', EXH],
  [GH + ' (solo añadir)', 'Un vecino NO actualiza una entrada', 'alice', 'update', `${H}/h0`, { notas: 'x' }, 'no', EXH],
  [GH + ' (solo añadir)', 'Un vecino NO borra una entrada', 'alice', 'delete', `${H}/h0`, null, 'no', EXH],
  [GH + ' (solo añadir)', 'Un vecino NO crea una entrada (aunque coincida con lo publicado)', 'alice', 'set', `${H}/h1`, ENT({ adminUid: 'alice' }), 'no', EX],
  [GH + ' (solo añadir)', 'Sin sesión NO crea una entrada', 'anon', 'set', `${H}/h1`, ENT(), 'no', EX],
  [GH + ' (solo añadir)', 'Un vendedor NO crea una entrada', 'seller', 'set', `${H}/h1`, ENT({ adminUid: 'seller' }), 'no', EX],
);

// Los casos que leen, actualizan o borran la versión necesitan que exista; los `set` de «Admin crea…» y los de forma parten de cero.
const NECESITA_EXISTENTE = (c) => c[4] === P && (c[3] === 'update' || c[3] === 'delete' || c[3] === 'get' || /reemplaza|publica una versión nueva|actualizacion/i.test(c[1]));
module.exports = { casos: casos.map((c) => (c[7] === undefined && NECESITA_EXISTENTE(c) ? [...c, EX] : c)), V_OK, CAMPOS };
