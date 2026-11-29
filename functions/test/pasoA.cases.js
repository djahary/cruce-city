// Casos del PASO A (decisión 0026, punto 2): lo VIEJO sigue valiendo y lo nuevo bien formado también. Solo se cargan con PASO=A (contra
// `firestore.rules.paso-a.candidata`; en el paso B muchos de estos casos son «no» a propósito). Formato: [grupo, descripción, quién, operación, ruta, datos,
// 'ok' | 'no', datosExtra]. Los grupos «Auditoría…» no reciben la entrada automática del arnés.
const { firestore } = require('firebase/compat/app');

const DEL = firestore.FieldValue.delete();
const SV = firestore.FieldValue.serverTimestamp();
const H1 = '0123456789abcdef';
const IMG = (v = H1) => ({ version: v, data: 'AAAA' });
const T = (n) => 'x'.repeat(n);
const G = 'Paso A';

// Viaje tal como lo escribe la app VIEJA: sin choferPreferido
const VIEJO = { idViaje: 'alice', uidPasajero: 'alice', uidChofer: '', estado: 'Solicitado' };
const A_VIEJO = { 'viajes/alice': VIEJO };
// Alice escribe un viaje con un chofer preferido (lo nuevo)
const DIRIGIDO = { 'viajes/alice': { ...VIEJO, choferPreferido: 'drv2' } };
const PERFIL = { uid: 'alice', nombre: 'Alice', esVendedor: false, esChofer: false, bio: '' };
const PAGO = { uid: 'bob', nombre: 'Bob', rol: 'tienda', codigo: 'CC-ABCDE', monto: 10, operacion: '11112222', captura: 'AAAA', estado: 'Pendiente', creadoEn: new Date(Date.now() - 86400000) };
const CFG = { habilitada: true, cobroDesde: new Date(Date.now() - 5 * 86400000), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 };
const VERSION = { versionCode: 26112601, versionName: '1.2.3', apkUrl: 'https://ejemplo.pe/app.apk', sha256: 'a'.repeat(64), minimaVersionCode: 0, notas: 'x', tamanoBytes: 1000 };
const ENTRADA = (o = {}) => ({ adminUid: 'admin1', accion: 'cuenta_suspendida', ruta: 'users/alice', uidAfectado: 'alice', resumen: 'ok', en: SV, ...o });

const casos = [
  // ===== 029: la app vieja no cambia =====
  [`${G} · 029 viejo`, 'El chofer lista TODOS los viajes sin filtro (como hoy)', 'drv', 'list', 'viajes', null, 'ok', A_VIEJO],
  [`${G} · 029 viejo`, 'El chofer lee un viaje sin el campo choferPreferido', 'drv', 'get', 'viajes/alice', null, 'ok', A_VIEJO],
  [`${G} · 029 viejo`, 'El chofer toma un viaje sin el campo', 'drv', 'set', 'viajes/alice', { ...VIEJO, uidChofer: 'drv', estado: 'Aceptado' }, 'ok', A_VIEJO],
  [`${G} · 029 viejo`, 'El pasajero crea su viaje sin el campo', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: '', estado: 'Solicitado' }, 'ok'],
  [`${G} · 029 viejo`, 'El pasajero cancela su viaje sin el campo', 'alice', 'update', 'viajes/alice', { estado: 'Cancelado' }, 'ok', A_VIEJO],
  [`${G} · 029 viejo`, 'En el paso A OTRO chofer SÍ lee por id un viaje dirigido a Diego (hallazgo de Android; lo niega el paso B)', 'drv2', 'get', 'viajes/alice', null, 'ok', DIRIGIDO],
  // ===== 029: lo nuevo bien formado también =====
  [`${G} · 029 nuevo`, 'El pasajero dirige el viaje a un chofer activo', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: '', estado: 'Solicitado', choferPreferido: 'drv' }, 'ok'],
  [`${G} · 029 nuevo`, 'Dirigir a un chofer INACTIVO se rechaza también en el paso A (lo nuevo se valida)', 'carl', 'set', 'viajes/carl', { idViaje: 'carl', uidPasajero: 'carl', uidChofer: '', estado: 'Solicitado', choferPreferido: 'drv2' }, 'no'],
  [`${G} · 029 nuevo`, 'La consulta con whereIn también pasa', 'drv', 'consulta', 'viajes', { w: [['choferPreferido', 'in', ['', 'drv']]] }, 'ok', DIRIGIDO],
  [`${G} · 029 nuevo`, 'Un chofer que no es el preferido NO acepta un viaje dirigido (se exige al aceptar, no al leer)', 'drv', 'set', 'viajes/alice', { ...VIEJO, choferPreferido: 'drv2', uidChofer: 'drv', estado: 'Aceptado' }, 'no', DIRIGIDO],
  [`${G} · 029 nuevo`, 'El chofer NO cambia choferPreferido', 'drv2', 'update', 'viajes/alice', { choferPreferido: '' }, 'no', DIRIGIDO],

  // ===== 022: los campos viejos con base64 siguen valiendo =====
  [`${G} · 022 viejo`, 'El perfil acepta fotoPerfil (base64)', 'alice', 'update', 'users/alice', { fotoPerfil: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'El perfil acepta fotoPortada (base64)', 'alice', 'update', 'users/alice', { fotoPortada: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'El perfil acepta fotoChofer (base64)', 'alice', 'update', 'users/alice', { fotoChofer: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'El admin crea un perfil con fotoPerfil', 'admin', 'set', 'users/nuevoX', { uid: 'nuevoX', nombre: 'Nuevo X', fotoPerfil: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'El producto acepta la lista `imagenes` (base64)', 'seller', 'update', 'productos/prod1', { imagenes: [T(5000)] }, 'ok'],
  [`${G} · 022 viejo`, 'Crear un producto con la lista `imagenes`', 'seller', 'set', 'productos/nuevo', { uidVendedor: 'seller', nombre: 'N', vendedorVenceEl: new Date(0), imagenes: [T(5000)] }, 'ok'],
  [`${G} · 022 viejo`, 'Una noticia acepta imagenUrl en base64', 'admin', 'set', 'noticias/n2', { titulo: 'N', imagenUrl: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'Una obra acepta imageUrl en base64', 'admin', 'set', 'obras/o2', { titulo: 'O', imageUrl: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'Un banner acepta imagen en base64', 'admin', 'set', 'promociones/pr2', { titulo: 'P', imagen: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'Un anuncio acepta imagen en base64', 'admin', 'set', 'publicidad/ad2', { uidVendedor: 'seller', imagen: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'Una publicación acepta imagenUrl en base64', 'carl', 'set', 'publicaciones/nueva', { uidAutor: 'carl', contenido: 'hola', imagenUrl: T(5000) }, 'ok'],
  [`${G} · 022 viejo`, 'El perfil viejo puede CAMBIAR su fotoPerfil', 'alice', 'update', 'users/alice', { fotoPerfil: 'BBBB' }, 'ok', { 'users/alice': { ...PERFIL, fotoPerfil: 'AAAA' } }],
  // ===== 022: lo nuevo bien formado también (numImagenes opcional) =====
  [`${G} · 022 nuevo`, 'Versión + miniatura SIN numImagenes (todavía no se exige)', 'seller', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1 }, 'update'], ['productos/prod1/imagenes/mini', IMG()]], 'ok'],
  [`${G} · 022 nuevo`, 'Versión + miniatura + imagen 1 SIN numImagenes (el subdocumento no mira n)', 'seller', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1 }, 'update'], ['productos/prod1/imagenes/mini', IMG()], ['productos/prod1/imagenes/1', IMG()]], 'ok'],
  [`${G} · 022 nuevo`, 'Versión + miniatura + numImagenes correcto', 'seller', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1, numImagenes: 1 }, 'update'], ['productos/prod1/imagenes/mini', IMG()], ['productos/prod1/imagenes/1', IMG()]], 'ok'],
  [`${G} · 022 nuevo`, 'numImagenes fuera de rango se rechaza también en el paso A', 'seller', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1, numImagenes: 4 }, 'update'], ['productos/prod1/imagenes/mini', IMG()]], 'no'],
  [`${G} · 022 nuevo`, 'numImagenes que no coincide con lo escrito se rechaza', 'seller', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1, numImagenes: 2 }, 'update'], ['productos/prod1/imagenes/mini', IMG()], ['productos/prod1/imagenes/1', IMG()]], 'no'],
  [`${G} · 022 nuevo`, 'La versión SIN la miniatura se rechaza también en el paso A', 'seller', 'update', 'productos/prod1', { imagenesVersion: H1 }, 'no'],
  [`${G} · 022 nuevo`, 'La miniatura con otra versión que la del principal se rechaza', 'seller', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1 }, 'update'], ['productos/prod1/imagenes/mini', IMG('fedcba9876543210')]], 'no'],
  [`${G} · 022 nuevo`, 'Una imagen de más de 15 000 caracteres como miniatura se rechaza', 'seller', 'tx', 'productos/prod1', [['productos/prod1', { imagenesVersion: H1 }, 'update'], ['productos/prod1/imagenes/mini', { version: H1, data: T(15001) }]], 'no'],
  [`${G} · 022 nuevo`, 'El avatar y su fotoVersion en un lote', 'alice', 'tx', 'users/alice', [['users/alice', { fotoVersion: H1 }, 'update'], ['users/alice/imagenes/avatar', IMG()]], 'ok'],
  [`${G} · 022 nuevo`, 'La portada y su portadaVersion en un lote', 'alice', 'tx', 'users/alice', [['users/alice', { portadaVersion: H1 }, 'update'], ['users/alice/imagenes/portada', IMG()]], 'ok'],
  [`${G} · 022 nuevo`, 'La imagen del chofer y su choferVersion en un lote', 'alice', 'tx', 'users/alice', [['users/alice', { choferVersion: H1 }, 'update'], ['users/alice/imagenes/chofer', IMG()]], 'ok'],
  [`${G} · 022 nuevo`, 'La obra con imágenes (admin)', 'admin', 'tx', 'obras/o1', [['obras/o1', { imagenesVersion: H1, numImagenes: 1 }, 'update'], ['obras/o1/imagenes/mini', IMG()], ['obras/o1/imagenes/1', IMG()]], 'ok'],
  [`${G} · 022 nuevo`, 'Un vecino NO escribe imágenes de una obra', 'alice', 'set', 'obras/o1/imagenes/mini', IMG(), 'no', { 'obras/o1': { titulo: 'Obra', imagenesVersion: H1 } }],

  // ===== Chats (0029, punto 5): en el paso A el admin sigue leyendo (lo cierra el paso B) =====
  [`${G} · chats`, 'En el paso A el admin sigue leyendo el chat por id (el paso B lo cierra)', 'admin', 'get', 'chats/alice_bob_social', null, 'ok'],
  [`${G} · chats`, 'En el paso A el admin sigue listando los mensajes (el paso B lo cierra)', 'admin', 'list', 'chats/alice_bob_social/messages', null, 'ok'],
  // ===== 031: la limpieza de vencidos NO existe en el paso A =====
  [`${G} · 031`, 'La captura de un pago de hace 200 días NO se puede quitar (la limpieza es del paso B)', 'admin', 'update', 'membresia_pagos/11112222', { captura: DEL }, 'no', { 'membresia_pagos/11112222': { ...PAGO, estado: 'Aprobado', resueltoEn: new Date(Date.now() - 200 * 86400000) } }],
  [`${G} · 031`, 'Completar una baja SIN la constancia pasa en el paso A (el paso B la exige)', 'admin', 'delete', 'users/bob', null, 'ok'],

  // ===== 028 =====
  [`${G} · 028`, 'Un comentario de noticia SIN uidAutor (como hoy)', 'bob', 'set', 'noticias/n1/comentarios/c2', { contenido: 'x' }, 'ok'],
  [`${G} · 028`, 'Un comentario de noticia con uidAutor propio', 'bob', 'set', 'noticias/n1/comentarios/c2', { uidAutor: 'bob', contenido: 'x' }, 'ok'],
  [`${G} · 028`, 'Un comentario de noticia con el uidAutor de otro (en el paso A no se comprueba; en B sí)', 'bob', 'set', 'noticias/n1/comentarios/c2', { uidAutor: 'alice', contenido: 'x' }, 'ok'],
  [`${G} · 028`, 'La marca enBaja se acepta', 'bob', 'update', 'users/bob', { enBaja: SV }, 'ok'],
  [`${G} · 028`, 'Un vecino NO se quita la marca enBaja', 'bob', 'update', 'users/bob', { enBaja: DEL }, 'no', { 'users/bob': { uid: 'bob', nombre: 'Bob', enBaja: new Date(Date.now() - 60000) } }],

  // ===== 030: las acciones del admin SIN entrada siguen valiendo (y con ella también) =====
  [`Auditoría · ${G} viejo`, 'Suspender a un vecino SIN entrada', 'admin', 'update', 'users/alice', { suspendido: true, motivoSuspension: 'x' }, 'ok'],
  [`Auditoría · ${G} viejo`, 'Cambiar el rol SIN entrada', 'admin', 'update', 'users/alice', { esVendedor: true }, 'ok'],
  [`Auditoría · ${G} viejo`, 'Aprobar un pago SIN entrada', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 1, beneficiario: 'Cruce City', aprobadoEn: SV, periodoDesde: new Date(), periodoHasta: new Date(Date.now() + 86400000), aprobadoPor: 'admin1' }, 'ok', { 'membresia_pagos/11112222': PAGO, 'appConfig/membresia': CFG }],
  [`Auditoría · ${G} viejo`, 'Borrar un pago SIN entrada', 'admin', 'delete', 'membresia_pagos/11112222', null, 'ok', { 'membresia_pagos/11112222': PAGO }],
  [`Auditoría · ${G} viejo`, 'Liberar un DNI SIN entrada', 'admin', 'delete', 'dnis/11111111', null, 'ok'],
  [`Auditoría · ${G} viejo`, 'Corregir un teléfono SIN entrada', 'admin', 'update', 'users/alice/privado/datos', { telefono: '999888777' }, 'ok'],
  [`Auditoría · ${G} viejo`, 'Borrar una publicación SIN entrada', 'admin', 'delete', 'publicaciones/post1', null, 'ok'],
  [`Auditoría · ${G} viejo`, 'Cambiar la configuración de la membresía SIN entrada', 'admin', 'update', 'appConfig/membresia', { precioTienda: 12 }, 'ok', { 'appConfig/membresia': CFG }],
  [`Auditoría · ${G} viejo`, 'Publicar una versión SIN entrada', 'admin', 'set', 'appConfig/version', VERSION, 'ok'],
  [`Auditoría · ${G} viejo`, 'Resolver un reporte SIN entrada', 'admin', 'update', 'reportes_app/rp1', { estado: 'resuelto', actualizadoEn: SV, actualizadoPor: 'admin1' }, 'ok',
    { 'reportes_app/rp1': { uid: 'bob', nombre: 'Bob', categoria: 'otra', descripcion: 'Algo falla en la app', appVersionName: '1.0', appVersionCode: 1, androidSdk: 34, modelo: 'X', tieneCaptura: false, estado: 'nuevo', creadoEn: new Date() } }],
  [`Auditoría · ${G} nuevo`, 'Un vecino sigue sin poder suspender (el paso A no abre nada)', 'alice', 'update', 'users/bob', { suspendido: true }, 'no'],
  [`Auditoría · ${G} nuevo`, 'La entrada de auditoría con su contador se ACEPTA', 'admin', 'tx', 'auditoria/admin1_1',
    [['auditoria_contador/admin1', { n: 1, ultimoEn: SV }], ['auditoria/admin1_1', ENTRADA()]], 'ok'],
  [`Auditoría · ${G} nuevo`, 'La acción con su entrada también pasa', 'admin', 'tx', 'users/alice',
    [['users/alice', { suspendido: true, motivoSuspension: 'x' }, 'update'], ['auditoria_contador/admin1', { n: 1, ultimoEn: SV }], ['auditoria/admin1_1', ENTRADA()]], 'ok'],
  [`Auditoría · ${G} nuevo`, 'La entrada mal formada se rechaza también en el paso A (acción inventada)', 'admin', 'tx', 'auditoria/admin1_1',
    [['auditoria_contador/admin1', { n: 1, ultimoEn: SV }], ['auditoria/admin1_1', ENTRADA({ accion: 'hice_algo' })]], 'no'],
  [`Auditoría · ${G} nuevo`, 'Un vecino NO escribe entradas', 'alice', 'tx', 'auditoria/alice_1',
    [['auditoria_contador/alice', { n: 1, ultimoEn: SV }], ['auditoria/alice_1', ENTRADA({ adminUid: 'alice' })]], 'no'],
  [`Auditoría · ${G} nuevo`, 'Nadie cambia una entrada ya escrita', 'admin', 'update', 'auditoria/admin1_1', { resumen: 'cambiado' }, 'no', { 'auditoria/admin1_1': ENTRADA({ en: new Date(Date.now() - 86400000) }) }],
];

module.exports = { casos };
