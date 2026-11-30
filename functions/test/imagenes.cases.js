// Casos de reglas de las IMÁGENES FUERA DEL DOCUMENTO PRINCIPAL (spec 022, decisiones 0024 y 0025). Los consume functions/test/firestore.rules.test.js.
// Formato: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
// Contrato: sdd/specs/022-miniaturas-y-salida-de-datos/plan-seguridad.md
//   {col}/{id}/imagenes/{imgId} = {version, data}; version = 16 hex igual a la del principal TRAS el lote; miniatura: avatar <= 40 000 y mini <= 60 000 (decisión 0032; antes 15 000),
//   completa (perfil | 1..3) <= 300 000; el principal solo cambia de versión si el mismo lote deja escrita su miniatura con esa versión.
const { firestore } = require('firebase/compat/app');

const DEL = firestore.FieldValue.delete();
const H1 = '0123456789abcdef';
const H2 = 'fedcba9876543210';
const T = (n) => 'x'.repeat(n);
const IMG = (version = H1, data = 'AAAA', o = {}) => ({ version, data, ...o });
const sinKey = (o, k) => { const c = { ...o }; delete c[k]; return c; };
const G = 'Imágenes';

// Documentos principales tal como están en la semilla del arnés
const BASE = {
  users: { id: 'alice', doc: { uid: 'alice', nombre: 'Alice', esVendedor: false, esChofer: false, bio: '' } },
  productos: { id: 'prod1', doc: { uidVendedor: 'seller', nombre: 'Prod' } },
  publicaciones: { id: 'post1', doc: { uidAutor: 'alice', contenido: 'hola', likes: 0, likedBy: [], commentCount: 0, shareCount: 0, reportes: 0, destacado: false } },
  noticias: { id: 'n1', doc: { titulo: 'Noticia' } },
  promociones: { id: 'pr1', doc: { titulo: 'P' } },
  publicidad: { id: 'ad1', doc: { uidVendedor: 'seller', activo: true } },
  obras: { id: 'o1', doc: { titulo: 'Obra' } },
};
// [colección, campo de versión, id de la miniatura, ids completas, quién escribe, otro vecino que NO puede]
const PADRES = [
  ['users', 'fotoVersion', 'avatar', ['perfil'], 'alice', 'bob'],
  ['productos', 'imagenesVersion', 'mini', ['1', '2', '3'], 'seller', 'seller2'],
  ['publicaciones', 'imagenesVersion', 'mini', ['1', '2', '3'], 'alice', 'bob'],
  ['noticias', 'imagenesVersion', 'mini', ['1'], 'admin', 'alice'],
  ['promociones', 'imagenesVersion', 'mini', ['1'], 'admin', 'alice'],
  ['publicidad', 'imagenesVersion', 'mini', ['1'], 'admin', 'seller'],
  ['obras', 'imagenesVersion', 'mini', ['1'], 'admin', 'alice'],
];
const OTRO_VEND = { 'users/seller2': { uid: 'seller2', nombre: 'Otro vendedor', esVendedor: true } };

const casos = [];
for (const [col, campo, mini, fulls, dueno, otro] of PADRES) {
  const { id, doc } = BASE[col];
  const padre = `${col}/${id}`;
  const sub = (i) => `${padre}/imagenes/${i}`;
  const par = (v, n = 0) => (col === 'users' ? { [campo]: v } : { [campo]: v, numImagenes: n });
  const quita = col === 'users' ? { [campo]: DEL } : { [campo]: DEL, numImagenes: DEL };
  const conV = (v = H1, extra = {}) => ({ [padre]: { ...doc, ...par(v, fulls.length) }, ...extra });
  const conMini = (v = H1, n = 0) => ({ [padre]: { ...doc, ...par(v, n) }, [sub(mini)]: IMG(v) });
  const g = `${G} · ${col}`;
  const TOPE = col === 'users' ? 40000 : 60000; // tope de la miniatura de esta colección (decisión 0032)
  const solo = col === 'noticias' || col === 'promociones' || col === 'publicidad' || col === 'obras'; // las escribe solo el admin
  const ex = col === 'productos' ? OTRO_VEND : {};
  const full = fulls[0];
  const subir = (v = H1, extraFull = true) => [
    [padre, par(v, extraFull ? 1 : 0), 'update'],
    [sub(mini), IMG(v), undefined],
    ...(extraFull ? [[sub(full), IMG(v), undefined]] : []),
  ];

  casos.push(
    // ---- Subir ----
    [g, 'Sube miniatura + completa y la versión en un lote', dueno, 'tx', padre, subir(), 'ok', ex],
    [g, 'Sube solo la miniatura con su versión', dueno, 'tx', padre, subir(H1, false), 'ok', ex],
    [g, 'Sube las imágenes COMPLETAS que admite el documento', dueno, 'tx', padre, [[padre, par(H1, fulls.length), 'update'], [sub(mini), IMG()], ...fulls.map((i) => [sub(i), IMG()])], 'ok', ex],
    [g, 'Poner la versión SIN la miniatura NO', dueno, 'update', padre, par(H1), 'no', ex],
    [g, 'Poner la versión con la completa pero SIN la miniatura NO', dueno, 'tx', padre, [[padre, par(H1), 'update'], [sub(full), IMG()]], 'no', ex],
    [g, 'La miniatura con OTRA versión que la del principal NO', dueno, 'tx', padre, [[padre, par(H1), 'update'], [sub(mini), IMG(H2)]], 'no', ex],
    [g, 'La completa con OTRA versión que la del principal NO', dueno, 'tx', padre, [[padre, par(H1), 'update'], [sub(mini), IMG(H1)], [sub(full), IMG(H2)]], 'no', ex],
    [g, 'La miniatura SOLA, sin que el principal tenga esa versión, NO', dueno, 'set', sub(mini), IMG(), 'no', ex],
    [g, 'La miniatura sola vale si el principal ya tiene esa versión (reemplazo de la imagen)', dueno, 'set', sub(mini), IMG(), 'ok', { ...conV(), ...ex }],
    [g, 'La miniatura sola con versión distinta de la del principal NO', dueno, 'set', sub(mini), IMG(H2), 'no', { ...conV(), ...ex }],
    // ---- Formato de la versión ----
    ...[['15 caracteres', H1.slice(0, 15)], ['17 caracteres', H1 + '0'], ['con mayúsculas', H1.toUpperCase()], ['con una letra que no es hex', '0123456789abcdeg'], ['vacía', '']].map(([n, v]) => (
      [g, `Versión ${n} NO`, dueno, 'tx', padre, [[padre, par(v), 'update'], [sub(mini), IMG(v)]], 'no', ex])),
    [g, 'Versión que no es texto NO', dueno, 'tx', padre, [[padre, par(1234567890123456), 'update'], [sub(mini), IMG(1234567890123456)]], 'no', ex],
    // ---- Topes ----
    [g, `Miniatura de ${TOPE} caracteres (el tope) vale`, dueno, 'set', sub(mini), IMG(H1, T(TOPE)), 'ok', { ...conV(), ...ex }],
    [g, `Miniatura de ${TOPE + 1} caracteres (tope + 1) NO`, dueno, 'set', sub(mini), IMG(H1, T(TOPE + 1)), 'no', { ...conV(), ...ex }],
    [g, 'Miniatura de 15 001 caracteres vale ahora (el tope viejo ya no rige)', dueno, 'set', sub(mini), IMG(H1, T(15001)), 'ok', { ...conV(), ...ex }],
    [g, 'La miniatura viaja en un lote con el principal en el tope', dueno, 'tx', padre, [[padre, par(H1, 0), 'update'], [sub(mini), IMG(H1, T(TOPE))]], 'ok', ex],
    [g, 'La miniatura en un lote con el principal en tope + 1 NO (se rechaza TODO el lote)', dueno, 'tx', padre, [[padre, par(H1, 0), 'update'], [sub(mini), IMG(H1, T(TOPE + 1))]], 'no', ex],
    [g, 'Imagen completa de 300 000 caracteres vale', dueno, 'set', sub(full), IMG(H1, T(300000)), 'ok', { ...conMini(H1, fulls.length), ...ex }],
    [g, 'Imagen completa de 300 001 caracteres NO', dueno, 'set', sub(full), IMG(H1, T(300001)), 'no', { ...conMini(H1, fulls.length), ...ex }],
    [g, 'Imagen sin contenido (data vacío) NO', dueno, 'set', sub(mini), IMG(H1, ''), 'no', { ...conV(), ...ex }],
    // ---- Forma del subdocumento ----
    [g, 'Un campo de más en la imagen NO', dueno, 'set', sub(mini), IMG(H1, 'AAAA', { extra: 1 }), 'no', { ...conV(), ...ex }],
    [g, 'Sin el campo version NO', dueno, 'set', sub(mini), sinKey(IMG(), 'version'), 'no', { ...conV(), ...ex }],
    [g, 'Sin el campo data NO', dueno, 'set', sub(mini), sinKey(IMG(), 'data'), 'no', { ...conV(), ...ex }],
    [g, 'data que no es texto NO', dueno, 'set', sub(mini), IMG(H1, 12345), 'no', { ...conV(), ...ex }],
    // ---- Ids admitidos ----
    [g, 'Un id que el documento no admite NO', dueno, 'set', sub('zzz'), IMG(), 'no', { ...conV(), ...ex }],
    [g, 'El id «4» NO (el tope es el de cada documento)', dueno, 'set', sub('4'), IMG(), 'no', { ...conV(), ...ex }],
    // ---- Quién ----
    [g, 'Otra persona NO escribe la imagen ajena', otro, 'set', sub(mini), IMG(), 'no', { ...conV(), ...ex }],
    [g, 'Sin sesión NO escribe', 'anon', 'set', sub(mini), IMG(), 'no', { ...conV(), ...ex }],
    // ---- Leer ----
    [g, 'Un vecino con sesión lee la miniatura', 'carl', 'get', sub(mini), null, 'ok', { ...conMini(), ...ex }],
    [g, 'Sin sesión NO lee la miniatura', 'anon', 'get', sub(mini), null, 'no', { ...conMini(), ...ex }],
    // ---- Cambiar y quitar ----
    [g, 'Cambia la imagen: versión nueva + miniatura nueva en el lote', dueno, 'tx', padre, [[padre, par(H2), 'update'], [sub(mini), IMG(H2, 'BBBB')]], 'ok', { ...conMini(), ...ex }],
    [g, 'Cambiar la versión sin reescribir la miniatura NO (quedaría la imagen vieja con versión nueva)', dueno, 'update', padre, par(H2), 'no', { ...conMini(), ...ex }],
    [g, 'Quitar la versión (sin imagen) vale', dueno, 'update', padre, quita, 'ok', { ...conMini(), ...ex }],
    [g, 'Editar otro campo con la versión puesta no pide imágenes', dueno, 'update', padre, col === 'users' ? { bio: 'hola' } : col === 'productos' ? { nombre: 'Otro' } : col === 'publicaciones' ? { contenido: 'otro' } : { titulo: 'Otro' }, 'ok', { ...conV(), ...ex }],
    [g, 'Borra la imagen', dueno, 'delete', sub(mini), null, 'ok', { ...conMini(), ...ex }],
    [g, 'Otra persona NO borra la imagen ajena', otro, 'delete', sub(mini), null, 'no', { ...conMini(), ...ex }],
  );
  if (!solo) {
    casos.push(
      [g, 'El admin sube una imagen de un documento ajeno', 'admin', 'tx', padre, subir(), 'ok', ex],
      [g, 'El admin borra una imagen (con su entrada de auditoría)', 'admin', 'delete', sub(mini), null, 'ok', { ...conMini(), ...ex }],
    );
  } else {
    casos.push([g, 'Otro vecino NO sube versión ni imágenes', otro, 'tx', padre, subir(), 'no', ex]);
  }
}

// ---- users: sin fotoPerfil (base64) en el perfil público ----
casos.push(
  [`${G} · users`, 'El perfil NO admite fotoPerfil al editar', 'alice', 'update', 'users/alice', { fotoPerfil: 'AAAA' }, 'no'],
  [`${G} · users`, 'Un perfil viejo con fotoPerfil sigue editando su bio (el campo queda igual)', 'alice', 'update', 'users/alice', { bio: 'hola' }, 'ok', { 'users/alice': { ...BASE.users.doc, fotoPerfil: 'AAAA' } }],
  [`${G} · users`, 'Un perfil viejo NO cambia su fotoPerfil', 'alice', 'update', 'users/alice', { fotoPerfil: 'BBBB' }, 'no', { 'users/alice': { ...BASE.users.doc, fotoPerfil: 'AAAA' } }],
  [`${G} · users`, 'Un perfil viejo puede quitarse el fotoPerfil', 'alice', 'update', 'users/alice', { fotoPerfil: DEL }, 'ok', { 'users/alice': { ...BASE.users.doc, fotoPerfil: 'AAAA' } }],
  [`${G} · users`, 'El admin tampoco escribe fotoPerfil en un perfil', 'admin', 'update', 'users/alice', { fotoPerfil: 'AAAA' }, 'no'],
  [`${G} · users`, 'El avatar lo escribe alguien con sesión de correo y contraseña? NO', 'pwd', 'tx', 'users/pwd', [['users/pwd', { fotoVersion: H1 }, 'update'], ['users/pwd/imagenes/avatar', IMG()]], 'no'],
  [`${G} · users`, 'Un vecino suspendido NO sube su avatar', 'susp', 'tx', 'users/susp', [['users/susp', { fotoVersion: H1 }, 'update'], ['users/susp/imagenes/avatar', IMG()]], 'no'],
  [`${G} · users`, 'El avatar no puede pesar como una completa (perfil sí)', 'alice', 'set', 'users/alice/imagenes/perfil', IMG(H1, T(100000)), 'ok', { 'users/alice': { ...BASE.users.doc, fotoVersion: H1 } }],
  [`${G} · users`, 'El perfil público tampoco admite una versión sin avatar al registrarse (no hay avatar en el lote)', 'nuevo1', 'set', 'users/nuevo1', { uid: 'nuevo1', nombre: 'Nuevo', fotoVersion: H1 }, 'no'],
);

// ---- Casos que aíslan cada comprobación (el subdocumento o el principal por separado) ----
casos.push(
  [`${G} · users`, 'El admin crea un perfil con fotoVersion SIN avatar NO', 'admin', 'set', 'users/nuevoX', { uid: 'nuevoX', nombre: 'Nuevo X', fotoVersion: H1 }, 'no'],
  [`${G} · users`, 'El admin crea un perfil con fotoVersion + avatar de OTRA versión NO', 'admin', 'tx', 'users/nuevoX', [['users/nuevoX', { uid: 'nuevoX', nombre: 'Nuevo X', fotoVersion: H1 }], ['users/nuevoX/imagenes/avatar', IMG(H2)]], 'no'],
  [`${G} · users`, 'El admin crea un perfil con fotoVersion que no es hex NO', 'admin', 'tx', 'users/nuevoX', [['users/nuevoX', { uid: 'nuevoX', nombre: 'Nuevo X', fotoVersion: 'zzzzzzzzzzzzzzzz' }], ['users/nuevoX/imagenes/avatar', IMG('zzzzzzzzzzzzzzzz')]], 'no'],
  [`${G} · users`, 'El admin crea un perfil con fotoVersion + avatar de la misma versión vale', 'admin', 'tx', 'users/nuevoX', [['users/nuevoX', { uid: 'nuevoX', nombre: 'Nuevo X', fotoVersion: H1 }], ['users/nuevoX/imagenes/avatar', IMG()]], 'ok'],
  [`${G} · users`, 'El admin NO crea un perfil con fotoPerfil (base64)', 'admin', 'set', 'users/nuevoX', { uid: 'nuevoX', nombre: 'Nuevo X', fotoPerfil: 'AAAA' }, 'no'],
  [`${G} · users`, 'Un vecino suspendido NO escribe su avatar (aunque el perfil ya tenga la versión)', 'susp', 'set', 'users/susp/imagenes/avatar', IMG(), 'no', { 'users/susp': { uid: 'susp', nombre: 'Susp', suspendido: true, fotoVersion: H1 } }],
  [`${G} · users`, 'Una cuenta de correo y contraseña NO escribe su avatar (aunque el perfil ya tenga la versión)', 'pwd', 'set', 'users/pwd/imagenes/avatar', IMG(), 'no', { 'users/pwd': { uid: 'pwd', nombre: 'Cuenta', fotoVersion: H1 } }],
  [`${G} · productos`, 'Un vecino dueño del producto pero SIN rol de vendedor NO sube imágenes', 'alice', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1, numImagenes: 0 }, 'update'], ['productos/prod1/imagenes/mini', IMG()]], 'no', { 'productos/prod1': { uidVendedor: 'alice', nombre: 'Prod de Alice' } }],
  // Una miniatura HUÉRFANA (quedó de un producto borrado con el mismo id) no sirve si su versión no es la del producto nuevo
  [`${G} · productos`, 'Crear un producto cuya versión no coincide con la miniatura huérfana que ya existe NO', 'seller', 'set', 'productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenesVersion: H1, numImagenes: 0 }, 'no', { 'productos/nuevo/imagenes/mini': IMG(H2) }],
  [`${G} · productos`, 'Crear un producto con una versión que no es hex aunque exista una miniatura huérfana con esa misma versión NO', 'seller', 'set', 'productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenesVersion: 'zzzzzzzzzzzzzzzz', numImagenes: 0 }, 'no', { 'productos/nuevo/imagenes/mini': { version: 'zzzzzzzzzzzzzzzz', data: 'AAAA' } }],
  [`${G} · productos`, 'Crear un producto cuya versión SÍ coincide con la miniatura huérfana vale', 'seller', 'set', 'productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenesVersion: H1, numImagenes: 0 }, 'ok', { 'productos/nuevo/imagenes/mini': IMG(H1) }],
  [`${G} · productos`, 'Crear un producto con la miniatura de OTRA versión NO', 'seller', 'tx', 'productos/nuevo',
    [['productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenesVersion: H1, numImagenes: 0 }], ['productos/nuevo/imagenes/mini', IMG(H2)]], 'no'],
  [`${G} · productos`, 'Crear un producto con una versión que no es hex NO', 'seller', 'tx', 'productos/nuevo',
    [['productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenesVersion: 'zzzzzzzzzzzzzzzz', numImagenes: 0 }], ['productos/nuevo/imagenes/mini', IMG('zzzzzzzzzzzzzzzz')]], 'no'],
  [`${G} · publicaciones`, 'Crear una publicación con la miniatura de OTRA versión NO', 'carl', 'tx', 'publicaciones/nueva',
    [['publicaciones/nueva', { uidAutor: 'carl', contenido: 'hola', imagenesVersion: H1, numImagenes: 0 }], ['publicaciones/nueva/imagenes/mini', IMG(H2)]], 'no'],
  [`${G} · publicaciones`, 'Crear una publicación con imagen (principal + miniatura) vale', 'carl', 'tx', 'publicaciones/nueva',
    [['publicaciones/nueva', { uidAutor: 'carl', contenido: 'hola', imagenesVersion: H1, numImagenes: 0 }], ['publicaciones/nueva/imagenes/mini', IMG()]], 'ok'],
);

// ---- productos: sin la lista `imagenes` (base64) en el principal; lectura como el producto ----
const VENC = {
  'appConfig/membresia': { habilitada: true, cobroDesde: new Date(Date.now() - 5 * 86400000), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 },
  'productos/prod1': { uidVendedor: 'seller', nombre: 'Prod', imagenesVersion: H1, vendedorVenceEl: new Date(Date.now() - 86400000) },
  'productos/prod1/imagenes/mini': IMG(),
};
casos.push(
  [`${G} · productos`, 'El producto NO admite la lista `imagenes` al editar', 'seller', 'update', 'productos/prod1', { imagenes: ['AAAA'] }, 'no'],
  [`${G} · productos`, 'El producto NO admite la lista `imagenes` al crear', 'seller', 'set', 'productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenes: ['AAAA'] }, 'no'],
  [`${G} · productos`, 'Crear un producto con imagen: principal + miniatura en el lote', 'seller', 'tx', 'productos/nuevo',
    [['productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenesVersion: H1, numImagenes: 1 }], ['productos/nuevo/imagenes/mini', IMG()], ['productos/nuevo/imagenes/1', IMG()]], 'ok'],
  [`${G} · productos`, 'Crear un producto con versión pero sin miniatura NO', 'seller', 'set', 'productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenesVersion: H1, numImagenes: 0 }, 'no'],
  [`${G} · productos`, 'Un producto viejo con `imagenes` sigue sumando vistas (campo sin cambios)', 'carl', 'update', 'productos/prod1', { vistas: 1 }, 'ok', { 'productos/prod1': { uidVendedor: 'seller', nombre: 'Prod', imagenes: ['AAAA'] } }],
  [`${G} · productos`, 'Un producto viejo con `imagenes` puede quitárselas', 'seller', 'update', 'productos/prod1', { imagenes: DEL }, 'ok', { 'productos/prod1': { uidVendedor: 'seller', nombre: 'Prod', imagenes: ['AAAA'] } }],
  [`${G} · productos`, 'Vendedor vencido: el vecino NO lee la miniatura (misma condición que el producto)', 'carl', 'get', 'productos/prod1/imagenes/mini', null, 'no', VENC],
  [`${G} · productos`, 'Vendedor vencido: el dueño sí lee su miniatura', 'seller', 'get', 'productos/prod1/imagenes/mini', null, 'ok', VENC],
  [`${G} · productos`, 'Vendedor vencido: el admin sí lee la miniatura', 'admin', 'get', 'productos/prod1/imagenes/mini', null, 'ok', VENC],
  [`${G} · productos`, 'Un vecino sin rol de vendedor NO sube imágenes de un producto', 'alice', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1, numImagenes: 0 }, 'update'], ['productos/prod1/imagenes/mini', IMG()]], 'no'],
  [`${G} · productos`, 'El vendedor borra el producto y sus imágenes en el mismo lote', 'seller', 'tx', 'productos/prod1', [['productos/prod1/imagenes/mini', null, 'delete'], ['productos/prod1', null, 'delete']], 'ok',
    { 'productos/prod1': { uidVendedor: 'seller', nombre: 'Prod', imagenesVersion: H1, numImagenes: 0 }, 'productos/prod1/imagenes/mini': IMG() }],
);

// ---- Campos viejos con la imagen en base64: solo vacío o una URL https ----
const URLOK = 'https://ejemplo.pe/foto.jpg';
const campos = [
  ['noticias', 'imagenUrl', 'admin', 'noticias/n2', { titulo: 'N' }],
  ['obras', 'imageUrl', 'admin', 'obras/o2', { titulo: 'O' }], // adenda 0026, punto 16: el nombre que escriben los tres clientes
  ['promociones', 'imagen', 'admin', 'promociones/pr2', { titulo: 'P' }],
  ['publicidad', 'imagen', 'admin', 'publicidad/ad2', { uidVendedor: 'seller', activo: true }],
  ['publicaciones', 'imagenUrl', 'carl', 'publicaciones/nueva', { uidAutor: 'carl', contenido: 'hola' }],
];
for (const [col, campo, quien, ruta, base] of campos) {
  const g = `${G} · ${col}`;
  casos.push(
    [g, `«${campo}» con una URL https vale`, quien, 'set', ruta, { ...base, [campo]: URLOK }, 'ok'],
    [g, `«${campo}» vacío vale`, quien, 'set', ruta, { ...base, [campo]: '' }, 'ok'],
    [g, `«${campo}» con la imagen en base64 NO`, quien, 'set', ruta, { ...base, [campo]: T(5000) }, 'no'],
    [g, `«${campo}» con una URL que no es https NO`, quien, 'set', ruta, { ...base, [campo]: 'http://ejemplo.pe/foto.jpg' }, 'no'],
    [g, `«${campo}» con una URL de 501 caracteres NO`, quien, 'set', ruta, { ...base, [campo]: 'https://' + T(493) }, 'no'],
    [g, `«${campo}» con una URL de 500 caracteres vale`, quien, 'set', ruta, { ...base, [campo]: 'https://' + T(492) }, 'ok'],
    [g, `«${campo}» que no es texto NO`, quien, 'set', ruta, { ...base, [campo]: 123 }, 'no'],
  );
}
// Documentos viejos con el base64 puesto: se pueden seguir editando sin tocar ese campo (y los contadores siguen sumando)
casos.push(
  [`${G} · publicaciones`, 'Una publicación vieja con base64: un vecino sigue dándole «me gusta»', 'carl', 'update', 'publicaciones/post1', { likes: 1, likedBy: ['carl'] }, 'ok', { 'publicaciones/post1': { ...BASE.publicaciones.doc, imagenUrl: T(5000) } }],
  [`${G} · publicaciones`, 'Una publicación vieja con base64: el autor edita el texto sin tocar la imagen', 'alice', 'update', 'publicaciones/post1', { contenido: 'nuevo' }, 'ok', { 'publicaciones/post1': { ...BASE.publicaciones.doc, imagenUrl: T(5000) } }],
  [`${G} · publicaciones`, 'Una publicación vieja con base64: el autor NO cambia a otro base64', 'alice', 'update', 'publicaciones/post1', { imagenUrl: T(6000) }, 'no', { 'publicaciones/post1': { ...BASE.publicaciones.doc, imagenUrl: T(5000) } }],
  [`${G} · noticias`, 'Una noticia vieja con base64: el admin edita el título', 'admin', 'update', 'noticias/n1', { titulo: 'Nuevo' }, 'ok', { 'noticias/n1': { titulo: 'Noticia', imagenUrl: T(5000) } }],
);

// ---- numImagenes (decisión 0026, punto 6): cuántas completas tiene el documento; el lote deja escritas 1..n y no escribe n+1 ----
for (const [col, campo, mini, fulls, dueno, otro] of PADRES) {
  if (col === 'users') continue;
  const { id, doc } = BASE[col];
  const padre = col + '/' + id;
  const sub = (i) => padre + '/imagenes/' + i;
  const max = fulls.length;
  const g = G + ' · numImagenes · ' + col;
  const ex = col === 'productos' ? OTRO_VEND : {};
  const par = (v, n) => ({ imagenesVersion: v, numImagenes: n });
  const seed = (n, ids = []) => ({ [padre]: { ...doc, ...par(H1, n) }, [sub('mini')]: IMG(), ...Object.fromEntries(ids.map((i) => [sub(i), IMG()])), ...ex });
  casos.push(
    [g, 'n = 0: solo la miniatura vale', dueno, 'tx', padre, [[padre, par(H1, 0), 'update'], [sub('mini'), IMG()]], 'ok', ex],
    [g, 'n = ' + max + ' (el tope) con todas las completas vale', dueno, 'tx', padre, [[padre, par(H1, max), 'update'], [sub('mini'), IMG()], ...fulls.map((i) => [sub(i), IMG()])], 'ok', ex],
    [g, 'n = ' + (max + 1) + ' (más que el tope) NO', dueno, 'tx', padre, [[padre, par(H1, max + 1), 'update'], [sub('mini'), IMG()], ...fulls.map((i) => [sub(i), IMG()])], 'no', ex],
    [g, 'n negativo NO', dueno, 'tx', padre, [[padre, par(H1, -1), 'update'], [sub('mini'), IMG()]], 'no', ex],
    [g, 'n que no es entero (1.5) NO', dueno, 'tx', padre, [[padre, par(H1, 1.5), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()]], 'no', ex],
    [g, 'n que no es número (texto) NO', dueno, 'tx', padre, [[padre, par(H1, '1'), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()]], 'no', ex],
    [g, 'n = 1 pero el lote no escribe la imagen 1 NO', dueno, 'tx', padre, [[padre, par(H1, 1), 'update'], [sub('mini'), IMG()]], 'no', ex],
    [g, 'n = 0 pero el lote escribe la imagen 1 NO (sobra una)', dueno, 'tx', padre, [[padre, par(H1, 0), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()]], 'no', ex],
    [g, 'La versión SIN numImagenes NO (van las dos o ninguna)', dueno, 'tx', padre, [[padre, { imagenesVersion: H1 }, 'update'], [sub('mini'), IMG()]], 'no', ex],
    [g, 'numImagenes SIN versión NO', dueno, 'update', padre, { numImagenes: 0 }, 'no', ex],
    [g, 'Quitar solo la versión (numImagenes se queda) NO', dueno, 'update', padre, { imagenesVersion: DEL }, 'no', seed(0)],
    [g, 'Quitar solo numImagenes (la versión se queda) NO', dueno, 'update', padre, { numImagenes: DEL }, 'no', seed(0)],
    [g, 'Quitar las dos vale', dueno, 'update', padre, { imagenesVersion: DEL, numImagenes: DEL }, 'ok', seed(0)],
    [g, 'La imagen 1 SOLA no se escribe si el principal declara n = 0', dueno, 'set', sub('1'), IMG(), 'no', seed(0)],
    [g, 'La imagen 1 SOLA se escribe si el principal declara n = 1', dueno, 'set', sub('1'), IMG(), 'ok', seed(1, ['1'])],
    [g, 'Editar otro campo con n puesto no revisa las imágenes', dueno, 'update', padre, col === 'productos' ? { nombre: 'Otro' } : col === 'publicaciones' ? { contenido: 'otro' } : { titulo: 'Otro' }, 'ok', seed(1, ['1'])],
  );
  // Crear un documento nuevo con imagen: la pareja versión + numImagenes se exige también al crear
  const NUEVO = {
    productos: ['productos/nuevoZ', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0) }],
    publicaciones: ['publicaciones/nuevoZ', { uidAutor: 'alice', contenido: 'x' }],
    noticias: ['noticias/nuevoZ', { titulo: 'N' }],
    promociones: ['promociones/nuevoZ', { titulo: 'P' }],
    publicidad: ['publicidad/nuevoZ', { uidVendedor: 'seller', activo: true }],
    obras: ['obras/nuevoZ', { titulo: 'O' }],
  }[col];
  const [rn, dn] = NUEVO;
  const sn = (i) => rn + '/imagenes/' + i;
  casos.push(
    [g, 'Crear con imagen: versión + numImagenes + miniatura vale', dueno, 'tx', rn, [[rn, { ...dn, ...par(H1, 0) }], [sn('mini'), IMG()]], 'ok', ex],
    [g, 'Crear con la versión SIN numImagenes NO', dueno, 'tx', rn, [[rn, { ...dn, imagenesVersion: H1 }], [sn('mini'), IMG()]], 'no', ex],
    [g, 'Crear con numImagenes SIN versión NO', dueno, 'set', rn, { ...dn, numImagenes: 0 }, 'no', ex],
    [g, 'Crear con numImagenes fuera de rango NO', dueno, 'tx', rn, [[rn, { ...dn, ...par(H1, max + 1) }], [sn('mini'), IMG()], ...fulls.map((i) => [sn(i), IMG()])], 'no', ex],
    [g, 'Crear con numImagenes = 1 pero sin la imagen 1 NO', dueno, 'tx', rn, [[rn, { ...dn, ...par(H1, 1) }], [sn('mini'), IMG()]], 'no', ex],
    [g, 'Crear con numImagenes = 0 y la imagen 1 escrita NO', dueno, 'tx', rn, [[rn, { ...dn, ...par(H1, 0) }], [sn('mini'), IMG()], [sn('1'), IMG()]], 'no', ex],
  );
  if (max === 1) {
    casos.push([g, 'La imagen 2 no existe en este documento (aunque el principal diga n = 3)', dueno, 'set', sub('2'), IMG(), 'no', seed(3, ['1'])]);
  }
  if (max > 1) {
    casos.push(
      [g, 'n = 2 pero falta la imagen 2 (solo la 1) NO', dueno, 'tx', padre, [[padre, par(H1, 2), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()]], 'no', ex],
      [g, 'n = 3 pero falta la imagen 3 (solo 1 y 2) NO', dueno, 'tx', padre, [[padre, par(H1, 3), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()], [sub('2'), IMG()]], 'no', ex],
      [g, 'n = 3 con las tres imágenes vale', dueno, 'tx', padre, [[padre, par(H1, 3), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()], [sub('2'), IMG()], [sub('3'), IMG()]], 'ok', ex],
    );
  }
  if (max > 1) {
    casos.push(
      [g, 'n = 1 pero el lote también escribe la imagen 2 NO (n + 1)', dueno, 'tx', padre, [[padre, par(H1, 1), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()], [sub('2'), IMG()]], 'no', ex],
      [g, 'n = 2 con las imágenes 1 y 2 vale', dueno, 'tx', padre, [[padre, par(H1, 2), 'update'], [sub('mini'), IMG()], [sub('1'), IMG()], [sub('2'), IMG()]], 'ok', ex],
      [g, 'n = 2 pero falta la imagen 1 (solo la 2) NO', dueno, 'tx', padre, [[padre, par(H1, 2), 'update'], [sub('mini'), IMG()], [sub('2'), IMG()]], 'no', ex],
      [g, 'Bajar de 2 a 1: actualizar n y borrar la imagen 2 en el lote vale', dueno, 'tx', padre, [[padre, { numImagenes: 1 }, 'update'], [sub('2'), null, 'delete']], 'ok', seed(2, ['1', '2'])],
      [g, 'Bajar de 2 a 1 SIN borrar la imagen 2 NO', dueno, 'update', padre, { numImagenes: 1 }, 'no', seed(2, ['1', '2'])],
    );
  }
}

casos.push(
  [G + ' · obras', 'El admin borra una obra', 'admin', 'delete', 'obras/o1', null, 'ok'],
  [G + ' · obras', 'Un vecino NO borra una obra', 'alice', 'delete', 'obras/o1', null, 'no'],
  [G + ' · obras', 'Un vecino NO edita una obra', 'alice', 'update', 'obras/o1', { titulo: 'x' }, 'no'],
  [G + ' · obras', 'Un vecino lee una obra', 'alice', 'get', 'obras/o1', null, 'ok'],
);

// ---- users: imágenes 'portada' (portadaVersion) y 'chofer' (choferVersion), fuera del perfil público (decisión 0026, punto 5) ----
for (const [id, campo, viejo] of [['portada', 'portadaVersion', 'fotoPortada'], ['chofer', 'choferVersion', 'fotoChofer']]) {
  const g = G + ' · users · ' + id;
  const otraId = id === 'portada' ? 'chofer' : 'portada';
  const otroCampo = id === 'portada' ? 'choferVersion' : 'portadaVersion';
  const ruta = 'users/alice/imagenes/' + id;
  const conV = { 'users/alice': { ...BASE.users.doc, [campo]: H1 } };
  casos.push(
    [g, 'Sube la imagen y su versión en un lote', 'alice', 'tx', 'users/alice', [['users/alice', { [campo]: H1 }, 'update'], [ruta, IMG(H1, T(100000))]], 'ok'],
    [g, 'La versión SIN la imagen NO', 'alice', 'update', 'users/alice', { [campo]: H1 }, 'no'],
    [g, 'La imagen SOLA, sin la versión en el perfil, NO', 'alice', 'set', ruta, IMG(), 'no'],
    [g, 'La imagen con OTRA versión que la del perfil NO', 'alice', 'tx', 'users/alice', [['users/alice', { [campo]: H1 }, 'update'], [ruta, IMG(H2)]], 'no'],
    [g, 'La imagen no se apoya en la versión de OTRA imagen (' + otroCampo + ')', 'alice', 'tx', 'users/alice', [['users/alice', { [otroCampo]: H1 }, 'update'], [ruta, IMG(H1)]], 'no'],
    [g, 'La imagen no se apoya en fotoVersion', 'alice', 'tx', 'users/alice', [['users/alice', { fotoVersion: H1 }, 'update'], [ruta, IMG(H1)]], 'no'],
    [g, 'La versión con formato inválido NO', 'alice', 'tx', 'users/alice', [['users/alice', { [campo]: 'xyz' }, 'update'], [ruta, IMG('xyz')]], 'no'],
    [g, 'Imagen de 300 000 caracteres vale', 'alice', 'set', ruta, IMG(H1, T(300000)), 'ok', conV],
    [g, 'Imagen de 300 001 caracteres NO', 'alice', 'set', ruta, IMG(H1, T(300001)), 'no', conV],
    [g, 'Forma: un campo de más NO', 'alice', 'set', ruta, IMG(H1, 'AAAA', { extra: 1 }), 'no', conV],
    [g, 'Otra persona NO la escribe', 'bob', 'set', ruta, IMG(), 'no', conV],
    [g, 'Una cuenta de correo y contraseña NO la escribe', 'pwd', 'set', 'users/pwd/imagenes/' + id, IMG(), 'no', { 'users/pwd': { uid: 'pwd', nombre: 'Cuenta', [campo]: H1 } }],
    [g, 'El admin la sube', 'admin', 'tx', 'users/alice', [['users/alice', { [campo]: H1 }, 'update'], [ruta, IMG()]], 'ok'],
    [g, 'Cualquier sesión la lee', 'carl', 'get', ruta, null, 'ok', { ...conV, [ruta]: IMG() }],
    [g, 'Sin sesión NO la lee', 'anon', 'get', ruta, null, 'no', { ...conV, [ruta]: IMG() }],
    [g, 'El dueño la borra', 'alice', 'delete', ruta, null, 'ok', { ...conV, [ruta]: IMG() }],
    [g, 'Otra persona NO la borra', 'bob', 'delete', ruta, null, 'no', { ...conV, [ruta]: IMG() }],
    [g, 'Quitar la versión vale', 'alice', 'update', 'users/alice', { [campo]: DEL }, 'ok', { ...conV, [ruta]: IMG() }],
    [g, 'El perfil NO admite el campo viejo «' + viejo + '» (base64) al editar', 'alice', 'update', 'users/alice', { [viejo]: 'AAAA' }, 'no'],
    [g, 'El admin tampoco escribe «' + viejo + '»', 'admin', 'update', 'users/alice', { [viejo]: 'AAAA' }, 'no'],
    [g, 'El perfil NO admite «' + viejo + '» al crearlo (admin)', 'admin', 'set', 'users/nuevoY', { uid: 'nuevoY', nombre: 'Nuevo Y', [viejo]: 'AAAA' }, 'no'],
    [g, 'Un perfil viejo con «' + viejo + '» sigue editando su bio', 'alice', 'update', 'users/alice', { bio: 'hola' }, 'ok', { 'users/alice': { ...BASE.users.doc, [viejo]: 'AAAA' } }],
    [g, 'Un perfil viejo NO cambia «' + viejo + '»', 'alice', 'update', 'users/alice', { [viejo]: 'BBBB' }, 'no', { 'users/alice': { ...BASE.users.doc, [viejo]: 'AAAA' } }],
    [g, 'Un perfil viejo puede quitarse «' + viejo + '»', 'alice', 'update', 'users/alice', { [viejo]: DEL }, 'ok', { 'users/alice': { ...BASE.users.doc, [viejo]: 'AAAA' } }],
    [g, 'El admin crea un perfil con la versión y la imagen en el lote', 'admin', 'tx', 'users/nuevoY', [['users/nuevoY', { uid: 'nuevoY', nombre: 'Nuevo Y', [campo]: H1 }], ['users/nuevoY/imagenes/' + id, IMG()]], 'ok'],
    [g, 'El admin crea un perfil con la versión SIN la imagen NO', 'admin', 'set', 'users/nuevoY', { uid: 'nuevoY', nombre: 'Nuevo Y', [campo]: H1 }, 'no'],
    [g, 'No se admite el id «' + otraId + 'X» (id inventado)', 'alice', 'set', 'users/alice/imagenes/' + id + 'X', IMG(), 'no', conV],
  );
}

module.exports = { casos, H1, H2 };
