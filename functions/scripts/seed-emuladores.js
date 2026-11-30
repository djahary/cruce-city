#!/usr/bin/env node
/**
 * Siembra datos de PRUEBA en los emuladores de Auth y Firestore (prueba de humo, spec 009).
 *
 * Seguridad: se NIEGA a ejecutarse si no hay emuladores locales definidos
 * (FIRESTORE_EMULATOR_HOST y FIREBASE_AUTH_EMULATOR_HOST apuntando a localhost/127.0.0.1).
 * Nunca toca producción. Lo normal es lanzarlo con `npm run emuladores:seed`.
 *
 * Estructura de privacidad (spec 010): el perfil público `users/{uid}` NO lleva `dni` ni `telefono`; van en `users/{uid}/privado/datos`.
 * Los documentos del chofer van en `solicitudes_chofer/{uid}/documentos/identidad` y el teléfono de cada parte se copia dentro
 * del pedido o del viaje (`telefonoComprador/Vendedor/Pasajero/Chofer`).
 *
 * Membresía (spec 023): `appConfig/membresia` según el escenario (`--escenario=apagada|gratis|activa`, por defecto `apagada` para no
 * romper pruebas que aún no conocen el cobro). `--solo-config` cambia SOLO ese documento (sin tocar el resto). Hay cuentas de ejemplo
 * vigentes, vencidas, que nunca pagaron y con regalo de bienvenida; productos, promociones y anuncios con `vendedorVenceEl`;
 * choferes activos con `venceEl`; pagos Pendiente, Rechazado y Aprobado (recibo `R-000001`); el QR es de PRUEBA y no lleva números.
 *
 * Usuarios (spec 026, decisiones 0020/0021): los VECINOS entran con GOOGLE. Se importan con el proveedor `google.com` y el correo
 * `<uid>@example.com` (sub = `g-<uid>`); para entrar en el emulador de Auth se usa `accounts:signInWithIdp` con un `id_token` falso en JSON
 * (ver sdd/tools/humo/google_auth.js). Cada uno tiene su perfil, `privado/datos` (dni, telefono declarado, correo, aviso) y `dnis/{dni}`.
 *   11111111  Ana (vecina, ana)        22222222  Beto (vecino, beto)
 *   33333333  Carlos (vendedor)        44444444  Diego (chofer)
 *   admin@test.local (claim admin, CORREO Y CONTRASEÑA «Prueba123») — para probar los paneles contra emuladores.
 * Specs 022, 028, 029 y 030 (decisión 0025; reglas en la CANDIDATA): usuarios, productos, noticias, publicaciones, promociones y anuncios con la
 * forma nueva de las imágenes (`fotoVersion`/`imagenesVersion` + `imagenes/*`); un viaje abierto (Beto) y uno DIRIGIDO (Ana → Diego) con
 * `choferPreferido`; comentarios de noticias con `uidAutor`; Fausto con la baja atascada (`enBaja`); `consentimientos/exvecino`; y 3 entradas
 * de `auditoria` de `admin1` con su contador. Los admins escriben las acciones con la entrada de auditoría en el mismo lote.
 * Spec 027: las solicitudes llevan su dirección privada (`documentos/direccion`); Ana tiene una solicitud de vendedor pendiente CON dirección y
 * Beto una solicitud de chofer ANTIGUA SIN dirección («Falta la dirección»).
 */
const admin = require('firebase-admin');
const args = process.argv.slice(2);

const PASS = 'Prueba123';
const PROJECT = process.env.GCLOUD_PROJECT || 'crucecity';

function esLocal(h) {
  return typeof h === 'string' && /^(localhost|127\.0\.0\.1|\[::1\]|::1)(:\d+)?$/.test(h);
}
// Puertos de firebase.json por defecto: así `npm run emuladores:seed` siembra el emulador que ya está vivo (sin emulators:exec,
// que en Windows deja un java.exe huérfano). Solo se rellenan si no vienen definidos; siguen siendo direcciones locales.
process.env.FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8189';
process.env.FIREBASE_AUTH_EMULATOR_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST || '127.0.0.1:9199';
const fsHost = process.env.FIRESTORE_EMULATOR_HOST;
const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST;
if (!esLocal(fsHost) || !esLocal(authHost)) {
  console.error('✘ Abortado: no hay emuladores locales (FIRESTORE_EMULATOR_HOST / FIREBASE_AUTH_EMULATOR_HOST).');
  console.error('  Este script solo siembra emuladores. Usa: npm run emuladores:seed');
  process.exit(1);
}

admin.initializeApp({ projectId: PROJECT });
const db = admin.firestore();
const auth = admin.auth();
const ts = (diasAtras = 0) => admin.firestore.Timestamp.fromMillis(Date.now() - diasAtras * 86400000);
const dias = (n) => admin.firestore.Timestamp.fromMillis(Date.now() + n * 86400000); // n días desde ahora (negativo = pasado)
const LEJANO = admin.firestore.Timestamp.fromDate(new Date(Date.UTC(9999, 11, 31))); // promociones no ligadas a una tienda
const ESCENARIO = (args.find((a) => a.startsWith('--escenario=')) || '--escenario=apagada').split('=')[1];
const SOLO_CONFIG = args.includes('--solo-config');
// Forma de los datos (decisión 0026): `--forma=vieja` (por defecto) = la que aceptan las reglas VIVAS (026/027); `--forma=nueva` = imágenes en subdocumentos con
// versión, viaje dirigido, `uidAutor` en comentarios de noticias, baja atascada, constancia y registro de acciones (reglas de la candidata completa, paso B).
const NUEVA = (args.find((a) => a.startsWith('--forma=')) || '--forma=vieja').split('=')[1] === 'nueva';
if (!['apagada', 'gratis', 'activa'].includes(ESCENARIO)) { console.error('✘ --escenario debe ser apagada, gratis o activa'); process.exit(1); }
const configMembresia = () => ({
  habilitada: ESCENARIO !== 'apagada', cobroDesde: ESCENARIO === 'gratis' ? dias(20) : dias(-5),
  precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7,
});

const USUARIOS = [
  { uid: 'ana', dni: '11111111', nombre: 'Ana Quispe', extra: {} },
  { uid: 'beto', dni: '22222222', nombre: 'Beto Rojas', extra: {} },
  { uid: 'carlos', dni: '33333333', nombre: 'Carlos Vega', extra: { esVendedor: true, nombreNegocio: 'Bodega Carlos', venceTienda: dias(10) } },
  { uid: 'diego', dni: '44444444', nombre: 'Diego Paredes', extra: { esChofer: true, choferStatus: 'Aprobado', venceTaxi: dias(10) } },
  // Membresía (spec 023): cuentas para probar cada estado. Contraseña de todas: Prueba123.
  { uid: 'elena', dni: '55555551', nombre: 'Elena Vencida', extra: { esVendedor: true, nombreNegocio: 'Tienda Elena', venceTienda: dias(-3) } },
  { uid: 'nora', dni: '55555552', nombre: 'Nora Nunca Pagó', extra: { esVendedor: true, nombreNegocio: 'Tienda Nora' } },
  { uid: 'rita', dni: '55555553', nombre: 'Rita Regalo', extra: { esVendedor: true, nombreNegocio: 'Tienda Rita', venceTienda: dias(7) } },
  { uid: 'chema', dni: '66666661', nombre: 'Chema Vencido', extra: { esChofer: true, choferStatus: 'Aprobado', venceTaxi: dias(-2) } },
  { uid: 'dora', dni: '77777771', nombre: 'Dora Dos Roles', extra: { esVendedor: true, esChofer: true, choferStatus: 'Aprobado', nombreNegocio: 'Tienda Dora', venceTienda: dias(10), venceTaxi: dias(-1) } },
  // Spec 028: una BAJA ATASCADA (tiene la marca `enBaja` pero no terminó): el panel la lista y el admin puede «Completar baja».
  ...(NUEVA ? [{ uid: 'fausto', dni: '88888881', nombre: 'Fausto Atascado', extra: { enBaja: dias(-1) } }] : []),
];

const EPOCH = admin.firestore.Timestamp.fromMillis(0);
const venceTiendaDe = (uid) => (USUARIOS.find((u) => u.uid === uid).extra.venceTienda) || EPOCH;
const venceTaxiDe = (uid) => (USUARIOS.find((u) => u.uid === uid).extra.venceTaxi) || EPOCH;

async function main() {
  if (SOLO_CONFIG) {
    await db.doc('appConfig/membresia').set(configMembresia());
    console.log(`✔ appConfig/membresia actualizado (escenario ${ESCENARIO}); nada más se tocó.`);
    return;
  }
  // ---- Auth ----
  const upsert = async (props) => {
    try { return await auth.createUser(props); } catch (e) {
      if (e.code === 'auth/uid-already-exists' || e.code === 'auth/email-already-exists') return auth.updateUser(props.uid, props);
      throw e;
    }
  };
  // Vecinos: proveedor Google (no se puede crear con createUser; importUsers admite `providerData`). Se borra antes un usuario de contraseña
  // de una siembra anterior con el mismo uid para que el proveedor quede en google.com.
  const correoDe = (u) => `${u.uid}@example.com`;
  await auth.deleteUsers(USUARIOS.map((u) => u.uid)).catch(() => {});
  const imp = await auth.importUsers(USUARIOS.map((u) => ({
    uid: u.uid, email: correoDe(u), emailVerified: true, displayName: u.nombre,
    providerData: [{ uid: `g-${u.uid}`, providerId: 'google.com', email: correoDe(u), displayName: u.nombre }],
  })));
  if (imp.failureCount) throw new Error('No se pudieron importar los vecinos: ' + JSON.stringify(imp.errors));
  const adm = await upsert({ uid: 'admin1', email: 'admin@test.local', password: PASS });
  await auth.setCustomUserClaims(adm.uid, { admin: true });

  // ---- Perfiles ----
  const telefonoDe = (u) => `9${u.dni.slice(0, 8)}`.slice(0, 9);
  for (const u of USUARIOS) {
    // Perfil PÚBLICO (set sin merge: reemplaza cualquier `dni`/`telefono` de una siembra anterior).
    await db.doc(`users/${u.uid}`).set({
      uid: u.uid, nombre: u.nombre,
      esVendedor: false, esChofer: false, esAdmin: false, fechaRegistro: ts(30), ...u.extra,
    });
    // Datos personales: solo el dueño y el admin los leen.
    await db.doc(`users/${u.uid}/privado/datos`).set({ dni: u.dni, telefono: telefonoDe(u), correo: correoDe(u), avisoVersion: 1, avisoEn: ts(30) });
    // DNI único (spec 026): un documento por DNI
    await db.doc(`dnis/${u.dni}`).set({ uid: u.uid, creadoEn: ts(30) });
  }
  const tel = Object.fromEntries(USUARIOS.map((u) => [u.uid, telefonoDe(u)]));

  // ---- Inicio: noticias, obras, frase ----
  await db.doc('appConfig/home').set({ frasePueblo: 'Juntos hacemos Cruce el Milagro.', datoDelDia: 'El mercado abre a las 6 a. m.' });
  await db.doc('appConfig/global').set({ frase: 'Hola, vecino' });
  await db.doc('noticias/n1').set({ idNoticia: 'n1', titulo: 'Nueva ruta de mototaxis', contenido: 'Desde el lunes hay una ruta nueva.', ubicacion: 'Cruce el Milagro', imagenUrl: '', fechaPublicacion: ts(1) });
  await db.doc('noticias/n2').set({ idNoticia: 'n2', titulo: 'Campaña de vacunación', contenido: 'El sábado en la posta.', ubicacion: 'Pacasmayo', imagenUrl: '', fechaPublicacion: ts(2) });
  // Spec 028: los comentarios de noticias guardan `uidAutor` (para poder borrarlos al darse de baja)
  await db.doc('noticias/n1/comentarios/c1').set({ ...(NUEVA ? { uidAutor: 'beto' } : {}), nombreUsuario: 'Beto', contenido: 'Buena noticia', anonimo: false, fecha: ts(0) });
  await db.doc('obras/o1').set({ idObra: 'o1', id: 'o1', titulo: 'Asfaltado Av. Principal', descripcion: 'Avance del 40%.', descripcionCorta: 'Avance 40%', descripcionCompleta: 'Se asfalta la avenida.', estado: 'En Ejecución', progreso: 40, fechaActualizacion: 'Hace 2 días', timeline: [], imageUrl: '' });
  await db.doc('obras/o2').set({ idObra: 'o2', id: 'o2', titulo: 'Losa deportiva', descripcion: 'Terminada.', descripcionCorta: 'Terminada', descripcionCompleta: 'Losa lista.', estado: 'Finalizado', progreso: 100, fechaActualizacion: 'Hace 1 semana', timeline: [], imageUrl: '' });
  await db.doc('obras/o3').set({ idObra: 'o3', id: 'o3', titulo: 'Parque infantil', descripcion: 'En estudio.', descripcionCorta: 'En estudio', descripcionCompleta: 'Se evalúa el terreno y el presupuesto.', estado: 'En Planificación', progreso: 0, fechaActualizacion: 'Hace 3 días', timeline: [], imageUrl: '' });

  // ---- Directorio (colecciones que antes no tenían regla) ----
  await db.doc('autoridades/a1').set({ cargo: 'Alcalde', nombreApellido: 'Autoridad Demo Uno' });
  await db.doc('autoridades/a2').set({ cargo: 'Cargo de prueba', nombreApellido: 'Autoridad Demo Dos' });
  await db.doc('lideres/l1').set({ calle: 'Avenida Principal', nombreApellido: 'Líder Demo Uno', celular: '912345678' });
  await db.doc('lideres/l2').set({ calle: 'Jirón Los Olivos', nombreApellido: 'Líder Demo Dos', celular: '987654321' });

  // ---- Tienda ----
  // `vendedorVenceEl` = el venceTienda del vendedor (contrato de la 023): sin él el producto desaparece de las listas con el cobro activo.
  const prod = (id, nombre, precio, cat, uid = 'carlos', negocio = 'Bodega Carlos') => db.doc(`productos/${id}`).set({
    idProducto: id, uidVendedor: uid, vendedorNombre: negocio, nombre, precio, descripcion: `${nombre} fresco`,
    categoria: cat, ...(NUEVA ? {} : { imagenes: [] }), disponible: true, precioOferta: 0, vistas: 0, likes: 0, vendedorVenceEl: venceTiendaDe(uid),
  });
  await prod('p1', 'Arroz 1 kg', 4.5, 'Abarrotes');
  await prod('p2', 'Aceite 1 L', 9.9, 'Abarrotes');
  await prod('p3', 'Gaseosa 2 L', 7, 'Bebidas');
  await prod('e1', 'Pan de la Elena', 0.5, 'Panadería', 'elena', 'Tienda Elena'); // vendedora vencida: no se muestra a los vecinos
  await prod('n1', 'Dulce de la Nora', 2, 'Dulces', 'nora', 'Tienda Nora'); // nunca pagó (vence = 1970)
  await prod('r1', 'Queso de la Rita', 12, 'Lácteos', 'rita', 'Tienda Rita');
  await prod('d1', 'Galletas de la Dora', 3, 'Dulces', 'dora', 'Tienda Dora');
  await db.doc('promociones/pr1').set({ idPromocion: 'pr1', imagen: '', tipo: 'tienda', targetId: 'carlos', targetNombre: 'Bodega Carlos', activa: true, prioridad: 1, vendedorVenceEl: venceTiendaDe('carlos') });
  await db.doc('promociones/pr2').set({ idPromocion: 'pr2', imagen: '', tipo: 'general', titulo: 'Fiesta del pueblo', activa: true, prioridad: 2, vendedorVenceEl: LEJANO }); // no ligada a una tienda
  await db.doc('publicidad/ad1').set({ uidVendedor: 'carlos', activo: true, titulo: 'Ofertas de la semana', vendedorVenceEl: venceTiendaDe('carlos') });
  await db.doc('publicidad/ad2').set({ uidVendedor: 'elena', activo: true, titulo: 'Pan caliente', vendedorVenceEl: venceTiendaDe('elena') }); // vendedora vencida
  await db.doc('store/metadata/promociones_popup/pp1').set({ titulo: 'Bienvenido', activo: false });

  // ---- Comunidad ----
  await db.doc('publicaciones/post1').set({ idPost: 'post1', uidAutor: 'beto', esAnonimo: false, tipo: 'Social', contenido: 'Buenos días, vecinos', imagenUrl: '', fecha: ts(0), likes: 0, likedBy: [], commentCount: 0, shareCount: 0, enableDirectChat: true });
  await db.doc('publicaciones/post2').set({ idPost: 'post2', uidAutor: 'ana', esAnonimo: false, tipo: 'Social', contenido: 'Se perdió un perrito', imagenUrl: '', fecha: ts(1), likes: 1, likedBy: ['beto'], commentCount: 0, shareCount: 0, enableDirectChat: true });
  await db.doc('users/ana/amigos/beto').set({ friendUid: 'beto', timestamp: admin.firestore.Timestamp.now() });
  await db.doc('users/beto/amigos/ana').set({ friendUid: 'ana', timestamp: admin.firestore.Timestamp.now() });

  // ---- Chats (Ana ↔ Beto social; Ana ↔ Carlos tienda) y pedido ----
  const chatSocial = ['ana', 'beto'].sort().join('_') + '_social';
  await db.doc(`chats/${chatSocial}`).set({ participants: ['ana', 'beto'], lastMessage: 'Hola Ana', lastMessageTime: Date.now(), lastMessageSenderId: 'beto', lastMessageSeen: false, isStoreChat: false, buyerUid: 'beto', sellerUid: 'ana', buyerName: 'Beto Rojas', sellerName: 'Ana Quispe' });
  await db.doc(`chats/${chatSocial}/messages/m1`).set({ senderId: 'beto', text: 'Hola Ana', timestamp: Date.now(), type: 'message', messageId: 'm1' });
  const chatTienda = ['ana', 'carlos'].sort().join('_') + '_store';
  await db.doc(`chats/${chatTienda}`).set({ participants: ['ana', 'carlos'], lastMessage: '¿Tienes arroz?', lastMessageTime: Date.now() - 60000, lastMessageSenderId: 'ana', lastMessageSeen: true, isStoreChat: true, buyerUid: 'ana', sellerUid: 'carlos', buyerName: 'Ana Quispe', sellerName: 'Bodega Carlos' });
  await db.doc(`chats/${chatTienda}/messages/m1`).set({ senderId: 'ana', text: '¿Tienes arroz?', timestamp: Date.now() - 60000, type: 'message', messageId: 'm1' });
  await db.doc('pedidos/ped1').set({ idPedido: 'ped1', uidComprador: 'ana', uidVendedor: 'carlos', nombreComprador: 'Ana Quispe', nombreVendedor: 'Bodega Carlos', telefonoComprador: tel.ana, telefonoVendedor: tel.carlos, total: 9, estado: 'pendiente', fecha: '22/11/2026', timestamp: Date.now(), items: [{ nombre: 'Arroz 1 kg', cantidad: 2, precio: 4.5 }] });

  // ---- iTaxi ----
  const FOTO_DEMO = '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'; // JPEG de prueba (~8 000 caracteres)
  await db.doc('solicitudes_chofer/diego').set({ uid: 'diego', nombre: 'Diego Paredes', placa: 'M2-3456', modelo: 'Honda', color: 'Roja', fotoVehiculo: FOTO_DEMO, estado: 'Aprobado', fechaSolicitud: Date.now() });
  await db.doc('solicitudes_chofer/diego/documentos/identidad').set({ dni: '44444444', fotoDni: FOTO_DEMO, fotoLicencia: FOTO_DEMO });
  // Spec 027: dirección privada (solo dueño y admin) y verificación en persona
  await db.doc('solicitudes_chofer/diego/documentos/direccion').set({ direccion: 'Jirón Los Pinos 456, Mz C Lt 8', referencia: 'portón verde', verificadaPor: 'admin1', verificadaEn: ts(20) });
  // Solicitud de vendedor de Ana: PENDIENTE y CON dirección (se aprueba verificándola en el mismo lote)
  await db.doc('solicitudes_vendedor/ana').set({ uid: 'ana', nombre: 'Ana Quispe', negocio: 'Dulces Ana', descripcion: 'Postres caseros', estado: 'PENDIENTE', fechaSolicitud: Date.now() });
  await db.doc('solicitudes_vendedor/ana/documentos/direccion').set({ direccion: 'Av. Principal 120, Lote 3 (bodega)', referencia: 'al costado del mercado' });
  // Solicitud de chofer ANTIGUA de Beto, SIN dirección: el panel dice «Falta la dirección» y las reglas impiden aprobarla
  await db.doc('solicitudes_chofer/beto').set({ uid: 'beto', nombre: 'Beto Rojas', placa: 'M2-9999', modelo: 'Bajaj', color: 'Azul', estado: 'Pendiente', fechaSolicitud: Date.now() });
  // Viaje pedido por Beto, aún sin chofer: lleva solo el teléfono del pasajero (el chofer pone el suyo al aceptar).
  await db.doc('viajes/beto').set({
    idViaje: 'beto', uidPasajero: 'beto', pasajeroNombre: 'Beto Rojas', telefonoPasajero: tel.beto, uidChofer: '', estado: 'Solicitado', ...(NUEVA ? { choferPreferido: '' } : {}),
    origen: new admin.firestore.GeoPoint(-7.4, -79.57), origenNombre: 'Cruce el Milagro',
    destino: new admin.firestore.GeoPoint(-7.41, -79.58), destinoNombre: 'Posta de salud',
    descripcion: 'Portón blanco', precioPropuestoPasajero: 4.5, precioFinal: 0, historialNegociacion: ['Pasajero propuso: S/ 4.50'], timestamp: Date.now(),
  });
  // Spec 029: viaje DIRIGIDO de Ana al chofer Diego (activo): solo Diego lo ve y lo acepta (consulta whereIn("choferPreferido", ["", uid]))
  if (NUEVA) await db.doc('viajes/ana').set({
    idViaje: 'ana', uidPasajero: 'ana', pasajeroNombre: 'Ana Quispe', telefonoPasajero: tel.ana, uidChofer: '', estado: 'Solicitado', choferPreferido: 'diego',
    origen: new admin.firestore.GeoPoint(-7.4, -79.57), origenNombre: 'Cruce el Milagro',
    destino: new admin.firestore.GeoPoint(-7.42, -79.59), destinoNombre: 'Mercado',
    descripcion: 'Viaje dirigido a Diego', precioPropuestoPasajero: 5, precioFinal: 0, historialNegociacion: ['Pasajero propuso: S/ 5.00'], timestamp: Date.now(),
  });
  await db.doc('choferes_activos/diego').set({ uid: 'diego', nombre: 'Diego Paredes', placa: 'M2-3456', latitude: -7.4, longitude: -79.57, online: true, updatedAt: Date.now(), venceEl: venceTaxiDe('diego') });
  // Chofer vencido que quedó activo: no aparece para los pasajeros (su venceEl ya pasó).
  await db.doc('choferes_activos/chema').set({ uid: 'chema', nombre: 'Chema Vencido', placa: 'M2-0001', latitude: -7.41, longitude: -79.58, online: true, updatedAt: Date.now(), venceEl: venceTaxiDe('chema') });
  await db.doc('ratings/r1').set({ uidChofer: 'diego', nombreChofer: 'Diego Paredes', uidPasajero: 'beto', rating: 5, comentario: 'Muy amable', timestamp: admin.firestore.Timestamp.now() });

  // ---- Imágenes fuera del documento principal (spec 022, decisión 0024) ----
  // El principal lleva solo la versión (los 16 primeros caracteres hexadecimales del SHA-256 de la imagen) y cada imagen vive en
  // {col}/{id}/imagenes/{imgId} = {version, data}. Miniaturas: avatar ≤ 40 000 y mini ≤ 60 000 caracteres (decisión 0032; la semilla usa cadenas mucho menores); completas (perfil, 1..3) ≤ 300 000.
  // Todas usan FOTO_DEMO (~8 000 caracteres, de prueba).
  if (NUEVA) {
  const versionDe = (b64) => require('crypto').createHash('sha256').update(b64).digest('hex').slice(0, 16);
  // Versión (decisión 0026, punto 8): 16 hex del SHA-256 de las cadenas base64 unidas con `|` (avatar|perfil, o mini|1|…|n); portada y chofer, cada una la suya.
  // numImagenes (decisión 0026, punto 6): cuántas completas (1..n) hay además de la miniatura; solo en productos, publicaciones, noticias, obras, promociones y anuncios.
  const conImagenes = async (ruta, campo, ids) => {
    const v = versionDe(ids.map(() => FOTO_DEMO).join('|'));
    await db.doc(ruta).update({ [campo]: v, ...(campo === 'imagenesVersion' ? { numImagenes: ids.filter((i) => i !== 'mini').length } : {}) });
    for (const id of ids) await db.doc(`${ruta}/imagenes/${id}`).set({ version: v, data: FOTO_DEMO });
  };
  await conImagenes('users/diego', 'fotoVersion', ['avatar', 'perfil']);
  await conImagenes('users/ana', 'fotoVersion', ['avatar']);
  await conImagenes('users/beto', 'fotoVersion', ['avatar']);
  await conImagenes('users/ana', 'portadaVersion', ['portada']); // foto de portada (Comunidad), fuera del perfil público
  await conImagenes('users/diego', 'choferVersion', ['chofer']); // foto del vehículo en el panel del chofer
  await conImagenes('obras/o1', 'imagenesVersion', ['mini', '1']);
  await conImagenes('productos/p1', 'imagenesVersion', ['mini', '1']);
  await conImagenes('productos/p2', 'imagenesVersion', ['mini']);
  await conImagenes('noticias/n1', 'imagenesVersion', ['mini', '1']);
  await conImagenes('publicaciones/post1', 'imagenesVersion', ['mini']);
  await conImagenes('promociones/pr1', 'imagenesVersion', ['mini', '1']);
  await conImagenes('publicidad/ad1', 'imagenesVersion', ['mini', '1']);

  // ---- Baja de cuenta (spec 028): la constancia del consentimiento de un vecino que ya se fue (sin DNI ni teléfono) ----
  await db.doc('consentimientos/exvecino').set({ avisoVersion: 1, avisoEn: ts(60), bajaEn: ts(5) });

  // ---- Registro de acciones de los administradores (spec 030): 3 entradas de ejemplo de `admin1` y su contador ----
  const entrada = (n, accion, ruta, uidAfectado, resumen, dias) => db.doc(`auditoria/admin1_${n}`).set({ adminUid: 'admin1', accion, ruta, uidAfectado, resumen, en: ts(dias) });
  await entrada(1, 'solicitud_chofer_aprobada', 'solicitudes_chofer/diego', 'diego', 'aprobada con la dirección verificada', 20);
  await entrada(2, 'pago_aprobado', 'membresia_pagos/10000003', 'carlos', 'recibo R-000001', 20);
  await entrada(3, 'membresia_config_cambiada', 'appConfig/membresia', '', 'precios y fecha de cobro', 5);
  await db.doc('auditoria_contador/admin1').set({ n: 3, ultimoEn: ts(5) });
  }

  // ---- Notificaciones del usuario ----
  await db.doc('users/ana/notificaciones/n1').set({ titulo: 'Bienvenida', descripcion: 'Gracias por usar Cruce City', timestamp: Date.now(), tipo: 'comunidad', leida: false });

  // ---- Membresía (spec 023) ----
  await db.doc('appConfig/membresia').set(configMembresia());
  await db.doc('membresia_cobro/actual').set({
    qrYape: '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', // QR de PRUEBA, sin números
    beneficiario: 'Cruce City (prueba)', instrucciones: 'Paga con Yape escaneando el QR, escribe el número de operación de 8 dígitos y adjunta la captura.',
  });
  const pagoBase = { captura: 'AAAA', creadoEn: admin.firestore.Timestamp.now() };
  // Pendiente (el admin lo aprueba o rechaza)
  await db.doc('membresia_pagos/10000001').set({ ...pagoBase, uid: 'elena', nombre: 'Elena Vencida', rol: 'tienda', codigo: 'CC-7K3M9', monto: 10, operacion: '10000001', estado: 'Pendiente' });
  // Rechazado (el dueño puede reenviarlo con otra captura)
  await db.doc('membresia_pagos/10000002').set({ ...pagoBase, uid: 'nora', nombre: 'Nora Nunca Pagó', rol: 'tienda', codigo: 'CC-4P8Q2', monto: 10, operacion: '10000002', estado: 'Rechazado', motivo: 'La captura no se lee', ...(NUEVA ? { resueltoEn: ts(2) } : {}) }); // resueltoEn: spec 031 (paso B)
  // Aprobado con recibo R-000001 (el contador queda en 1)
  await db.doc('membresia_pagos/10000003').set({ ...pagoBase, uid: 'carlos', nombre: 'Carlos Vega', rol: 'tienda', codigo: 'CC-9X2Z6', monto: 10, operacion: '10000003', estado: 'Aprobado',
    reciboNumero: 1, aprobadoEn: admin.firestore.Timestamp.now(), periodoDesde: dias(-20), periodoHasta: dias(10), aprobadoPor: 'admin1', beneficiario: 'Cruce City (prueba)', ...(NUEVA ? { resueltoEn: admin.firestore.Timestamp.now() } : {}) });
  await db.doc('membresia_admin/recibos').set({ ultimo: 1 });
  // Regalo de bienvenida ya concedido a Rita (aprobar de nuevo no lo repite)
  await db.doc('membresia_ajustes/regalo_rita_tienda').set({ uid: 'rita', rol: 'tienda', tipo: 'regalo', dias: 7, motivo: 'Regalo de bienvenida', venceAnterior: admin.firestore.Timestamp.fromMillis(0), venceNuevo: dias(7), adminUid: 'admin1', fecha: admin.firestore.Timestamp.now() });

  console.log('✔ Emuladores sembrados. Usuarios: DNI 11111111 (Ana), 22222222 (Beto), 33333333 (Carlos vendedor), 44444444 (Diego chofer) · 55555551 Elena (vendedora vencida), 55555552 Nora (nunca pagó), 55555553 Rita (regalo), 66666661 Chema (chofer vencido), 77777771 Dora (dos roles) · 88888881 Fausto (baja atascada, spec 028) · membresía: ' + ESCENARIO + ' · contraseña: ' + PASS);
}

main().then(() => process.exit(0)).catch((e) => { console.error('✘', e); process.exit(1); });
