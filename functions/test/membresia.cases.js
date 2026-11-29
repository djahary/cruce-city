// Casos de reglas de la MEMBRESÍA de tienda y taxi (spec 023). Los consume functions/test/firestore.rules.test.js.
// Formato de cada caso: [grupo, descripción, quién, operación, ruta, datos, 'ok' | 'no', datosExtra]
//   datosExtra = documentos que se siembran ANTES del caso (ruta -> datos); sirve para fijar la configuración y el estado.
// Prototipo previo y razones del diseño: sdd/specs/023-membresia/prototipo/ y sdd/specs/023-membresia/plan.md.
// Los límites de las consultas de lista llevan un MARGEN de reloj: el filtro debe ser >= la hora del servidor.
const { firestore } = require('firebase/compat/app');

const DIA = 86400000;
const AHORA = Date.now();
const f = (dias) => new Date(AHORA + dias * DIA); // fecha relativa a "ahora"
const EPOCH = new Date(0);
const LEJANO = new Date(Date.UTC(9999, 11, 31)); // sentinela de promociones no ligadas a una tienda
const MARGEN = 10 * 60 * 1000; // margen de reloj de los clientes: 10 minutos
const SV = firestore.FieldValue.serverTimestamp();
const TOPE = 300000;
const T = (n) => 'x'.repeat(n);

// ---- configuraciones ----
const ACTIVA = { habilitada: true, cobroDesde: f(-5), precioTienda: 10, precioTaxi: 8, duracionDias: 30, graciaDias: 0, diasGratisNuevas: 7 };
const GRATIS = { ...ACTIVA, cobroDesde: f(20) }; // mes gratis: el cobro empieza en 20 días
const GRATIS5 = { ...ACTIVA, cobroDesde: f(5) }; // el mes gratis termina en 5 días
const APAGADA = { ...ACTIVA, habilitada: false };
const GRACIA = { ...ACTIVA, graciaDias: 2 };

// ---- usuarios y datos de partida de la membresía ----
const USUARIOS = {
  vendVig: { uid: 'vendVig', esVendedor: true, venceTienda: f(10) },
  vendVenc: { uid: 'vendVenc', esVendedor: true, venceTienda: f(-1) },
  vendNunca: { uid: 'vendNunca', esVendedor: true },
  chofVig: { uid: 'chofVig', esChofer: true, venceTaxi: f(10) },
  chofVig2: { uid: 'chofVig2', esChofer: true, venceTaxi: f(10) },
  chofSync: { uid: 'chofSync', esChofer: true, venceTaxi: f(10) },
  chofVenc: { uid: 'chofVenc', esChofer: true, venceTaxi: f(-1) },
  chofVenc2: { uid: 'chofVenc2', esChofer: true, venceTaxi: f(-1) },
  ambos: { uid: 'ambos', esVendedor: true, esChofer: true, venceTienda: f(10), venceTaxi: f(-1) },
  porVencer3: { uid: 'porVencer3', esVendedor: true, venceTienda: f(2) },
  porVencer7: { uid: 'porVencer7', esVendedor: true, esChofer: true, venceTienda: f(6), venceTaxi: f(20) },
  nuevo: { uid: 'nuevo', esVendedor: true },
};
const DATOS = {
  'productos/pVig': { uidVendedor: 'vendVig', vendedorVenceEl: f(10) },
  'productos/pVenc': { uidVendedor: 'vendVenc', vendedorVenceEl: f(-1) },
  'productos/pDesfasado': { uidVendedor: 'vendVig', vendedorVenceEl: f(-3) }, // quedó con un valor viejo (lote del admin incompleto)
  'productos/pDesfasadoV': { uidVendedor: 'vendVenc', vendedorVenceEl: f(-5) },
  'choferes_activos/chofVig': { uid: 'chofVig', venceEl: f(10) },
  'choferes_activos/chofVenc': { uid: 'chofVenc', venceEl: f(-1) },
  'choferes_activos/chofSync': { uid: 'chofSync', venceEl: f(-2) },
  'promociones/prVig': { vendedorVenceEl: f(10), activa: true },
  'promociones/prVenc': { vendedorVenceEl: f(-1), activa: true },
  'promociones/prGlobal': { vendedorVenceEl: LEJANO, activa: true },
  'publicidad/adVig': { uidVendedor: 'vendVig', vendedorVenceEl: f(10), activo: true },
  'publicidad/adVenc': { uidVendedor: 'vendVenc', vendedorVenceEl: f(-1), activo: true },
  'membresia_pagos/11112222': { uid: 'vendVig', rol: 'tienda', estado: 'Pendiente', monto: 10, captura: 'AAAA' },
  'membresia_pagos/55550000': { uid: 'vendVig', rol: 'tienda', estado: 'Rechazado', monto: 10, captura: 'AAAA', motivo: 'ilegible' },
  'membresia_pagos/66660000': { uid: 'vendVig', rol: 'tienda', estado: 'Aprobado', monto: 10, captura: 'AAAA', reciboNumero: 1 },
  'membresia_cobro/actual': { qrYape: 'AAAA', beneficiario: 'Cruce City' },
  'membresia_ajustes/a1': { uid: 'vendVig', rol: 'tienda', tipo: 'manual', dias: 5, motivo: 'regalo' },
};
// Escenario = configuración (o ninguna) + usuarios + datos + lo que añada el caso.
const esc = (cfg, extra = {}) => ({
  ...(cfg ? { 'appConfig/membresia': cfg } : {}),
  ...Object.fromEntries(Object.entries(USUARIOS).map(([k, v]) => [`users/${k}`, v])),
  ...DATOS,
  ...extra,
});
const A = esc(ACTIVA);

// ---- cargas útiles reales de los clientes ----
const pago = (o = {}) => ({ uid: 'vendVig', nombre: 'Vendedor Vigente', rol: 'tienda', codigo: 'CC-7K3M9', monto: 10, operacion: '12345678', captura: 'AAAA', estado: 'Pendiente', creadoEn: SV, ...o });
const pagoSin = (campo) => { const d = pago(); delete d[campo]; return d; };
const regalo = (o = {}) => ({ uid: 'nuevo', rol: 'tienda', tipo: 'regalo', dias: 7, motivo: 'Regalo de bienvenida', venceAnterior: EPOCH, venceNuevo: f(7), adminUid: 'admin1', fecha: SV, ...o });
const aviso = (o = {}) => ({ titulo: 'Tu membresía vence pronto', descripcion: 'Renueva ahora.', timestamp: AHORA, tipo: 'membresia', leida: false, ...o });
const COBRO = 'membresia_cobro/actual';

const G = 'Membresía';
const casos = [
  // ===== Productos =====
  [`${G} · productos`, 'Vecino lista productos CON el filtro de vigencia (margen de reloj)', 'alice', 'rango', 'productos', ['vendedorVenceEl', new Date(AHORA + MARGEN)], 'ok', A],
  [`${G} · productos`, 'Vecino lista productos SIN filtro (incluiría vencidos)', 'alice', 'list', 'productos', null, 'no', A],
  [`${G} · productos`, 'Vecino lee el producto de un vendedor vigente', 'alice', 'get', 'productos/pVig', null, 'ok', A],
  [`${G} · productos`, 'Vecino NO lee el producto de un vendedor vencido', 'alice', 'get', 'productos/pVenc', null, 'no', A],
  [`${G} · productos`, 'Sin sesión NO lee productos', 'anon', 'get', 'productos/pVig', null, 'no', A],
  [`${G} · productos`, 'El vendedor vencido ve sus propios productos (lista por uid)', 'vendVenc', 'query', 'productos', ['uidVendedor', 'vendVenc'], 'ok', A],
  [`${G} · productos`, 'El vendedor vencido lee su producto', 'vendVenc', 'get', 'productos/pVenc', null, 'ok', A],
  [`${G} · productos`, 'El admin lista todo sin filtro', 'admin', 'list', 'productos', null, 'ok', A],
  [`${G} · productos`, 'Vendedor vigente crea producto con su vencimiento copiado', 'vendVig', 'set', 'productos/nuevo', { uidVendedor: 'vendVig', vendedorVenceEl: f(10), nombre: 'x' }, 'ok', A],
  [`${G} · productos`, 'Vendedor crea producto con un vencimiento inventado (futuro)', 'vendVig', 'set', 'productos/n2', { uidVendedor: 'vendVig', vendedorVenceEl: f(999) }, 'no', A],
  [`${G} · productos`, 'Vendedor crea producto SIN el campo vendedorVenceEl', 'vendVig', 'set', 'productos/n4', { uidVendedor: 'vendVig', nombre: 'x' }, 'no', A],
  [`${G} · productos`, 'Vendedor que nunca pagó crea producto con vencimiento 1970 (nace vencido)', 'vendNunca', 'set', 'productos/n3', { uidVendedor: 'vendNunca', vendedorVenceEl: EPOCH }, 'ok', A],
  [`${G} · productos`, 'Vendedor NO alarga el vencimiento de su producto', 'vendVenc', 'update', 'productos/pVenc', { vendedorVenceEl: f(99) }, 'no', A],
  [`${G} · productos`, 'Vendedor edita el precio de su producto sin tocar el vencimiento', 'vendVig', 'update', 'productos/pVig', { precio: 5 }, 'ok', A],
  [`${G} · productos`, 'Cualquier vecino sigue sumando una vista a un producto', 'alice', 'merge', 'productos/pVig', { vistas: 3 }, 'ok', A],
  [`${G} · productos`, 'Reloj del teléfono ATRASADO 1 h sin margen: la lista se rechaza', 'alice', 'rango', 'productos', ['vendedorVenceEl', new Date(AHORA - 3600000)], 'no', A],
  [`${G} · productos`, 'Reloj atrasado 1 h CON margen de 2 h: la lista funciona', 'alice', 'rango', 'productos', ['vendedorVenceEl', new Date(AHORA - 3600000 + 7200000)], 'ok', A],
  // ===== Perfil =====
  [`${G} · perfil`, 'El usuario NO se pone un vencimiento de tienda', 'vendVenc', 'update', 'users/vendVenc', { venceTienda: f(99) }, 'no', A],
  [`${G} · perfil`, 'El usuario NO se pone un vencimiento de taxi', 'chofVenc', 'update', 'users/chofVenc', { venceTaxi: f(99) }, 'no', A],
  [`${G} · perfil`, 'El usuario NO crea su perfil con un vencimiento', 'newbie', 'set', 'users/newbie', { uid: 'newbie', nombre: 'Nuevo', venceTaxi: f(99) }, 'no', A],
  [`${G} · perfil`, 'El usuario edita otro campo de su perfil', 'chofVenc', 'update', 'users/chofVenc', { bio: 'x' }, 'ok', A],
  [`${G} · perfil`, 'El admin fija el vencimiento (aprobar un pago)', 'admin', 'update', 'users/vendVenc', { venceTienda: f(30) }, 'ok', A],
  // ===== Taxi =====
  [`${G} · taxi`, 'Chofer vigente se activa (crea su choferes_activos con su vencimiento)', 'chofVig2', 'set', 'choferes_activos/chofVig2', { uid: 'chofVig2', venceEl: f(10), online: true }, 'ok', A],
  [`${G} · taxi`, 'Chofer VENCIDO no se activa', 'chofVenc2', 'set', 'choferes_activos/chofVenc2', { uid: 'chofVenc2', venceEl: f(-1), online: true }, 'no', A],
  [`${G} · taxi`, 'Chofer vencido se activa con un vencimiento inventado', 'chofVenc2', 'set', 'choferes_activos/chofVenc2', { uid: 'chofVenc2', venceEl: f(99) }, 'no', A],
  [`${G} · taxi`, 'Chofer se activa SIN el campo venceEl', 'chofVig2', 'set', 'choferes_activos/chofVig2', { uid: 'chofVig2', online: true }, 'no', A],
  [`${G} · taxi`, 'Un usuario sin rol de chofer no se activa (aun con el mes gratis)', 'vendVig', 'set', 'choferes_activos/vendVig', { uid: 'vendVig', venceEl: EPOCH }, 'no', esc(GRATIS)],
  [`${G} · taxi`, 'Chofer vigente actualiza su posición incluyendo venceEl', 'chofVig', 'set', 'choferes_activos/chofVig', { uid: 'chofVig', latitude: 1, longitude: 2, venceEl: f(10) }, 'ok', A],
  [`${G} · taxi`, 'Chofer actualiza su posición con update parcial', 'chofVig', 'update', 'choferes_activos/chofVig', { latitude: 3 }, 'ok', A],
  [`${G} · taxi`, 'Chofer NO alarga su venceEl al actualizar', 'chofVenc', 'update', 'choferes_activos/chofVenc', { venceEl: f(99) }, 'no', A],
  [`${G} · taxi`, 'Pasajero lista choferes vigentes (con filtro y margen)', 'alice', 'rango', 'choferes_activos', ['venceEl', new Date(AHORA + MARGEN)], 'ok', A],
  [`${G} · taxi`, 'Pasajero lista choferes SIN filtro', 'alice', 'list', 'choferes_activos', null, 'no', A],
  [`${G} · taxi`, 'Pasajero NO lee al chofer vencido', 'alice', 'get', 'choferes_activos/chofVenc', null, 'no', A],
  [`${G} · taxi`, 'El chofer lee su propio documento aunque esté vencido', 'chofVenc', 'get', 'choferes_activos/chofVenc', null, 'ok', A],
  [`${G} · taxi`, 'Chofer vigente lee viajes', 'chofVig', 'get', 'viajes/alice', null, 'ok', A],
  [`${G} · taxi`, 'Chofer vigente lista viajes (con el whereIn de la 029)', 'chofVig', 'consulta', 'viajes', { w: [['choferPreferido', 'in', ['', 'chofVig']]] }, 'ok', A],
  [`${G} · taxi`, 'Chofer VENCIDO no lee viajes (no recibe solicitudes)', 'chofVenc', 'get', 'viajes/alice', null, 'no', A],
  [`${G} · taxi`, 'Chofer VENCIDO no lista viajes', 'chofVenc', 'consulta', 'viajes', { w: [['choferPreferido', 'in', ['', 'chofVenc']]] }, 'no', A],
  [`${G} · taxi`, 'Chofer vencido NO toma un viaje', 'chofVenc', 'update', 'viajes/alice', { estado: 'Aceptado', uidChofer: 'chofVenc' }, 'no', A],
  [`${G} · taxi`, 'Chofer vigente toma un viaje', 'chofVig', 'update', 'viajes/alice', { estado: 'Aceptado', uidChofer: 'chofVig' }, 'ok', A],
  [`${G} · taxi`, 'Con los dos roles: vendedor vigente + chofer vencido puede crear productos', 'ambos', 'set', 'productos/ab', { uidVendedor: 'ambos', vendedorVenceEl: f(10) }, 'ok', A],
  [`${G} · taxi`, 'Con los dos roles: pero NO puede activarse como chofer', 'ambos', 'set', 'choferes_activos/ambos', { uid: 'ambos', venceEl: f(-1) }, 'no', A],
  // ===== Mes gratis, interruptor, sin configuración =====
  [`${G} · mes gratis`, 'Antes de cobroDesde el vecino lista productos SIN filtro', 'alice', 'list', 'productos', null, 'ok', esc(GRATIS)],
  [`${G} · mes gratis`, 'Antes de cobroDesde el vendedor vencido sigue visible', 'alice', 'get', 'productos/pVenc', null, 'ok', esc(GRATIS)],
  [`${G} · mes gratis`, 'Antes de cobroDesde el chofer vencido se activa', 'chofVenc2', 'set', 'choferes_activos/chofVenc2', { uid: 'chofVenc2', venceEl: f(-1) }, 'ok', esc(GRATIS)],
  [`${G} · mes gratis`, 'Antes de cobroDesde el chofer vencido lee viajes', 'chofVenc', 'get', 'viajes/alice', null, 'ok', esc(GRATIS)],
  [`${G} · mes gratis`, 'Sin sesión sigue sin leer productos aunque haya mes gratis', 'anon', 'list', 'productos', null, 'no', esc(GRATIS)],
  [`${G} · interruptor`, 'Con el interruptor apagado nadie queda suspendido (productos sin filtro)', 'alice', 'list', 'productos', null, 'ok', esc(APAGADA)],
  [`${G} · interruptor`, 'Con el interruptor apagado el chofer vencido lee viajes', 'chofVenc', 'get', 'viajes/alice', null, 'ok', esc(APAGADA)],
  [`${G} · interruptor`, 'Sin documento de configuración nadie queda suspendido', 'alice', 'list', 'productos', null, 'ok', esc(null)],
  // ===== Gracia =====
  [`${G} · gracia`, 'Con 2 días de gracia, el vendedor vencido hace 1 día sigue visible', 'alice', 'get', 'productos/pVenc', null, 'ok', esc(GRACIA)],
  [`${G} · gracia`, 'Con gracia, la lista con filtro (ahora - gracia + margen) funciona', 'alice', 'rango', 'productos', ['vendedorVenceEl', new Date(AHORA - 2 * DIA + MARGEN)], 'ok', esc(GRACIA)],
  [`${G} · gracia`, 'Con gracia, la lista con filtro (ahora + margen) también funciona', 'alice', 'rango', 'productos', ['vendedorVenceEl', new Date(AHORA + MARGEN)], 'ok', esc(GRACIA)],
  [`${G} · gracia`, 'Con 2 días de gracia, un filtro de hace 5 días se rechaza', 'alice', 'rango', 'productos', ['vendedorVenceEl', new Date(AHORA - 5 * DIA)], 'no', esc(GRACIA)],
  [`${G} · gracia`, 'Con gracia, el chofer vencido hace 1 día se activa', 'chofVenc2', 'set', 'choferes_activos/chofVenc2', { uid: 'chofVenc2', venceEl: f(-1) }, 'ok', esc(GRACIA)],
  // ===== Pagos =====
  [`${G} · pagos`, 'Vendedor crea su pago Pendiente (id = número de operación)', 'vendVig', 'set', 'membresia_pagos/12345678', pago(), 'ok', A],
  [`${G} · pagos`, 'El mismo número de operación NO se reutiliza (el documento ya existe)', 'vendVig', 'set', 'membresia_pagos/11112222', pago({ operacion: '11112222' }), 'no', A],
  [`${G} · pagos`, 'Otro usuario tampoco reutiliza ese número de operación', 'chofVig', 'set', 'membresia_pagos/11112222', pago({ uid: 'chofVig', rol: 'taxi', monto: 8, operacion: '11112222' }), 'no', A],
  [`${G} · pagos`, 'Chofer crea su pago de taxi con el precio de taxi', 'chofVig', 'set', 'membresia_pagos/22223333', pago({ uid: 'chofVig', rol: 'taxi', monto: 8, operacion: '22223333' }), 'ok', A],
  [`${G} · pagos`, 'Pago con monto distinto al precio configurado', 'vendVig', 'set', 'membresia_pagos/33334444', pago({ monto: 1, operacion: '33334444' }), 'no', A],
  [`${G} · pagos`, 'Pago de tienda con el precio de taxi', 'vendVig', 'set', 'membresia_pagos/33334445', pago({ monto: 8, operacion: '33334445' }), 'no', A],
  [`${G} · pagos`, 'Vecino sin rol de tienda no paga membresía de tienda', 'alice', 'set', 'membresia_pagos/44445555', pago({ uid: 'alice', operacion: '44445555' }), 'no', A],
  [`${G} · pagos`, 'Vendedor sin rol de chofer no paga membresía de taxi', 'vendVig', 'set', 'membresia_pagos/44445556', pago({ rol: 'taxi', monto: 8, operacion: '44445556' }), 'no', A],
  [`${G} · pagos`, 'Pago a nombre de otro usuario', 'vendVig', 'set', 'membresia_pagos/55556666', pago({ uid: 'chofVig', operacion: '55556666' }), 'no', A],
  [`${G} · pagos`, 'Pago que nace Aprobado', 'vendVig', 'set', 'membresia_pagos/66667777', pago({ estado: 'Aprobado', operacion: '66667777' }), 'no', A],
  [`${G} · pagos`, 'Pago con `operacion` distinta del id del documento', 'vendVig', 'set', 'membresia_pagos/77778888', pago({ operacion: '99990000' }), 'no', A],
  [`${G} · pagos`, 'Captura de más de 300 000 caracteres', 'vendVig', 'set', 'membresia_pagos/88889999', pago({ captura: T(TOPE + 1), operacion: '88889999' }), 'no', A],
  [`${G} · pagos`, 'Captura en el tope exacto (300 000)', 'vendVig', 'set', 'membresia_pagos/88889998', pago({ captura: T(TOPE), operacion: '88889998' }), 'ok', A],
  [`${G} · pagos`, 'Pago con un campo extra (aprobadoPor)', 'vendVig', 'set', 'membresia_pagos/99990000', pago({ aprobadoPor: 'yo', operacion: '99990000' }), 'no', A],
  [`${G} · pagos`, 'Pago con fecha de creación del cliente (no del servidor)', 'vendVig', 'set', 'membresia_pagos/10101010', pago({ creadoEn: EPOCH, operacion: '10101010' }), 'no', A],
  [`${G} · pagos`, 'Código de referencia con formato inválido', 'vendVig', 'set', 'membresia_pagos/20202020', pago({ codigo: 'xx', operacion: '20202020' }), 'no', A],
  [`${G} · pagos`, 'Sin sesión no crea pagos', 'anon', 'set', 'membresia_pagos/30303030', pago({ operacion: '30303030' }), 'no', A],
  [`${G} · pagos`, 'Sin configuración de membresía no se crean pagos', 'vendVig', 'set', 'membresia_pagos/12345678', pago(), 'no', esc(null)],
  [`${G} · pagos`, 'El dueño lee su pago', 'vendVig', 'get', 'membresia_pagos/11112222', null, 'ok', A],
  [`${G} · pagos`, 'Otro usuario NO lee el pago ajeno', 'chofVig', 'get', 'membresia_pagos/11112222', null, 'no', A],
  [`${G} · pagos`, 'El admin lee los pagos', 'admin', 'list', 'membresia_pagos', null, 'ok', A],
  [`${G} · pagos`, 'El dueño NO se aprueba su pago', 'vendVig', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado' }, 'no', A],
  [`${G} · pagos`, 'El dueño NO edita su pago pendiente (monto)', 'vendVig', 'update', 'membresia_pagos/11112222', { monto: 1 }, 'no', A],
  [`${G} · pagos`, 'El admin aprueba con recibo completo', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 123, beneficiario: 'Cruce City', aprobadoEn: SV, periodoDesde: f(0), periodoHasta: f(30), aprobadoPor: 'admin1', resueltoEn: SV }, 'ok', A],
  [`${G} · pagos`, 'El admin rechaza con motivo', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Rechazado', motivo: 'No llegó el yapeo', resueltoEn: SV }, 'ok', A],
  [`${G} · pagos`, 'El admin NO cambia el monto de un pago', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 1, monto: 99 }, 'no', A],
  [`${G} · pagos`, 'Un pago ya Aprobado no vuelve a cambiar de estado', 'admin', 'update', 'membresia_pagos/66660000', { estado: 'Rechazado', motivo: 'x' }, 'no', A],
  [`${G} · pagos`, 'El admin SÍ borra un pago (retención y «Eliminar mi cuenta», decisión 0023); el vecino no', 'admin', 'delete', 'membresia_pagos/11112222', null, 'ok', A],
  [`${G} · pagos`, 'El dueño NO borra su propio pago', 'vendVig', 'delete', 'membresia_pagos/11112222', null, 'no', A],
  [`${G} · pagos`, 'Otro usuario NO borra un pago ajeno', 'chofVig', 'delete', 'membresia_pagos/11112222', null, 'no', A],
  [`${G} · pagos`, 'Sin sesión NO borra pagos', 'anon', 'delete', 'membresia_pagos/11112222', null, 'no', A],
  // ===== Recibo (entero que se muestra R-000123) y sin SUNAT =====
  [`${G} · recibo`, 'Aprobar SIN número de recibo', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado' }, 'no', A],
  [`${G} · recibo`, 'Aprobar con reciboNumero 0', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 0 }, 'no', A],
  [`${G} · recibo`, 'Aprobar con reciboNumero que no es entero (texto R-000123)', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 'R-000123' }, 'no', A],
  [`${G} · recibo`, 'Aprobar con reciboNumero decimal', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 1.5 }, 'no', A],
  [`${G} · recibo`, 'Pago sin nombre del pagador', 'vendVig', 'set', 'membresia_pagos/80808080', { ...pagoSin('nombre'), operacion: '80808080' }, 'no', A],
  [`${G} · recibo`, 'Pago con nombre de 1 carácter', 'vendVig', 'set', 'membresia_pagos/90909090', pago({ operacion: '90909090', nombre: 'A' }), 'no', A],
  [`${G} · sin SUNAT`, 'El pago NO admite un campo de comprobante SUNAT al crearse', 'vendVig', 'set', 'membresia_pagos/70707070', pago({ operacion: '70707070', numeroComprobante: 'F001-123' }), 'no', A],
  [`${G} · sin SUNAT`, 'El admin NO añade un campo de comprobante SUNAT al aprobar', 'admin', 'update', 'membresia_pagos/11112222', { estado: 'Aprobado', reciboNumero: 2, comprobanteSunat: 'B001-1' }, 'no', A],
  // ===== Número de operación de Yape: exactamente 8 dígitos, como texto =====
  [`${G} · operación`, 'Operación de 8 dígitos válida', 'vendVig', 'set', 'membresia_pagos/31313131', pago({ operacion: '31313131' }), 'ok', A],
  [`${G} · operación`, 'Operación con ceros a la izquierda (texto): 00012345', 'vendVig', 'set', 'membresia_pagos/00012345', pago({ operacion: '00012345' }), 'ok', A],
  [`${G} · operación`, 'Operación de 7 dígitos', 'vendVig', 'set', 'membresia_pagos/1234567', pago({ operacion: '1234567' }), 'no', A],
  [`${G} · operación`, 'Operación de 9 dígitos', 'vendVig', 'set', 'membresia_pagos/123456789', pago({ operacion: '123456789' }), 'no', A],
  [`${G} · operación`, 'Operación con letras (8 caracteres)', 'vendVig', 'set', 'membresia_pagos/1234567a', pago({ operacion: '1234567a' }), 'no', A],
  [`${G} · operación`, 'Operación con espacio (8 caracteres)', 'vendVig', 'set', 'membresia_pagos/1234 678', pago({ operacion: '1234 678' }), 'no', A],
  [`${G} · operación`, 'Operación con guion (8 caracteres)', 'vendVig', 'set', 'membresia_pagos/1234-678', pago({ operacion: '1234-678' }), 'no', A],
  [`${G} · operación`, 'Operación guardada como NÚMERO en el campo (se perderían los ceros)', 'vendVig', 'set', 'membresia_pagos/00054321', pago({ operacion: 54321 }), 'no', A],
  [`${G} · operación`, 'Operación vacía', 'vendVig', 'set', 'membresia_pagos/x', pago({ operacion: '' }), 'no', A],
  // ===== Configuración =====
  [`${G} · configuración`, 'Vecino lee la configuración', 'alice', 'get', 'appConfig/membresia', null, 'ok', A],
  [`${G} · configuración`, 'Sin sesión no lee la configuración', 'anon', 'get', 'appConfig/membresia', null, 'no', A],
  [`${G} · configuración`, 'Vendedor NO cambia los precios', 'vendVig', 'update', 'appConfig/membresia', { precioTienda: 0 }, 'no', A],
  [`${G} · configuración`, 'Vendedor NO cambia diasGratisNuevas', 'vendVig', 'update', 'appConfig/membresia', { diasGratisNuevas: 999 }, 'no', A],
  [`${G} · configuración`, 'Admin cambia los precios', 'admin', 'update', 'appConfig/membresia', { precioTienda: 12 }, 'ok', A],
  // ===== Autocorrección (el dueño sincroniza con su perfil) =====
  [`${G} · autocorrección`, 'El vendedor sincroniza un producto desfasado con el vencimiento de su perfil', 'vendVig', 'update', 'productos/pDesfasado', { vendedorVenceEl: f(10) }, 'ok', A],
  [`${G} · autocorrección`, 'El vendedor vencido sincroniza con su perfil (el valor real, aunque siga vencido)', 'vendVenc', 'update', 'productos/pDesfasadoV', { vendedorVenceEl: f(-1) }, 'ok', A],
  [`${G} · autocorrección`, 'El vendedor NO pone un vencimiento distinto del de su perfil', 'vendVenc', 'update', 'productos/pDesfasadoV', { vendedorVenceEl: f(30) }, 'no', A],
  [`${G} · autocorrección`, 'El chofer activo sincroniza su venceEl con el de su perfil', 'chofSync', 'update', 'choferes_activos/chofSync', { venceEl: f(10) }, 'ok', A],
  [`${G} · autocorrección`, 'El chofer NO pone un venceEl distinto del de su perfil', 'chofSync', 'update', 'choferes_activos/chofSync', { venceEl: f(30) }, 'no', A],
  // ===== Reenvío tras rechazo =====
  [`${G} · reenvío`, 'El dueño reenvía su pago RECHAZADO con otra captura (vuelve a Pendiente)', 'vendVig', 'update', 'membresia_pagos/55550000', { estado: 'Pendiente', captura: 'BBBB', creadoEn: SV }, 'ok', A],
  [`${G} · reenvío`, 'El dueño NO reenvía un pago ya APROBADO', 'vendVig', 'update', 'membresia_pagos/66660000', { estado: 'Pendiente', captura: 'BBBB', creadoEn: SV }, 'no', A],
  [`${G} · reenvío`, 'El dueño NO reenvía un pago aún PENDIENTE', 'vendVig', 'update', 'membresia_pagos/11112222', { estado: 'Pendiente', captura: 'BBBB', creadoEn: SV }, 'no', A],
  [`${G} · reenvío`, 'Otro usuario NO reenvía el pago rechazado de alguien más', 'chofVig', 'update', 'membresia_pagos/55550000', { estado: 'Pendiente', captura: 'BBBB', creadoEn: SV }, 'no', A],
  [`${G} · reenvío`, 'El reenvío NO cambia el monto', 'vendVig', 'update', 'membresia_pagos/55550000', { estado: 'Pendiente', captura: 'BBBB', creadoEn: SV, monto: 1 }, 'no', A],
  [`${G} · reenvío`, 'El reenvío NO se salta a Aprobado', 'vendVig', 'update', 'membresia_pagos/55550000', { estado: 'Aprobado', captura: 'BBBB', creadoEn: SV }, 'no', A],
  [`${G} · reenvío`, 'El reenvío con captura sobre el tope se rechaza', 'vendVig', 'update', 'membresia_pagos/55550000', { estado: 'Pendiente', captura: T(TOPE + 1), creadoEn: SV }, 'no', A],
  // ===== Promociones y publicidad =====
  [`${G} · promociones`, 'Vecino lista promociones CON filtro (incluye las globales)', 'alice', 'rango', 'promociones', ['vendedorVenceEl', new Date(AHORA + MARGEN)], 'ok', A],
  [`${G} · promociones`, 'Vecino lista promociones SIN filtro', 'alice', 'list', 'promociones', null, 'no', A],
  [`${G} · promociones`, 'Vecino NO lee la promoción de un vendedor vencido', 'alice', 'get', 'promociones/prVenc', null, 'no', A],
  [`${G} · promociones`, 'Vecino lee una promoción global (9999-12-31)', 'alice', 'get', 'promociones/prGlobal', null, 'ok', A],
  [`${G} · promociones`, 'Vecino NO escribe promociones', 'alice', 'set', 'promociones/x', { vendedorVenceEl: LEJANO }, 'no', A],
  [`${G} · publicidad`, 'Vecino lista anuncios CON filtro de vigencia', 'alice', 'rango', 'publicidad', ['vendedorVenceEl', new Date(AHORA + MARGEN)], 'ok', A],
  [`${G} · publicidad`, 'Vecino lista anuncios SIN filtro', 'alice', 'list', 'publicidad', null, 'no', A],
  [`${G} · publicidad`, 'Vecino NO lee el anuncio de un vendedor vencido', 'alice', 'get', 'publicidad/adVenc', null, 'no', A],
  [`${G} · publicidad`, 'El vendedor vencido ve sus propios anuncios', 'vendVenc', 'query', 'publicidad', ['uidVendedor', 'vendVenc'], 'ok', A],
  [`${G} · publicidad`, 'Vecino NO escribe anuncios', 'alice', 'set', 'publicidad/x', { uidVendedor: 'alice', vendedorVenceEl: LEJANO }, 'no', A],
  // ===== Ajustes manuales y regalo de bienvenida =====
  [`${G} · ajustes`, 'El admin registra un ajuste manual con motivo', 'admin', 'set', 'membresia_ajustes/a2', regalo({ uid: 'vendVig', tipo: 'manual', dias: 7, motivo: 'compensación' }), 'ok', A],
  [`${G} · ajustes`, 'Ajuste manual SIN motivo', 'admin', 'set', 'membresia_ajustes/a3', regalo({ uid: 'vendVig', tipo: 'manual', motivo: '' }), 'no', A],
  [`${G} · ajustes`, 'Un usuario NO se registra ajustes', 'vendVig', 'set', 'membresia_ajustes/a4', regalo({ uid: 'vendVig', tipo: 'manual', dias: 99, motivo: 'yo mismo' }), 'no', A],
  [`${G} · ajustes`, 'El dueño lee sus ajustes', 'vendVig', 'get', 'membresia_ajustes/a1', null, 'ok', A],
  [`${G} · ajustes`, 'Otro usuario NO lee los ajustes ajenos', 'chofVig', 'get', 'membresia_ajustes/a1', null, 'no', A],
  [`${G} · ajustes`, 'Nadie edita el historial (ni el admin)', 'admin', 'update', 'membresia_ajustes/a1', { dias: 1 }, 'no', A],
  [`${G} · ajustes`, 'Nadie borra el historial (ni el admin)', 'admin', 'delete', 'membresia_ajustes/a1', null, 'no', A],
  [`${G} · regalo`, 'El admin concede el regalo de bienvenida (id fijo, 7 días)', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_tienda', regalo(), 'ok', A],
  [`${G} · regalo`, 'Aprobar de nuevo NO repite el regalo (el documento ya existe)', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_tienda', regalo(), 'no', esc(ACTIVA, { 'membresia_ajustes/regalo_nuevo_tienda': regalo({ fecha: f(-1) }) })],
  [`${G} · regalo`, 'El regalo del OTRO rol es independiente (taxi)', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_taxi', regalo({ rol: 'taxi' }), 'ok', esc(ACTIVA, { 'membresia_ajustes/regalo_nuevo_tienda': regalo({ fecha: f(-1) }) })],
  [`${G} · regalo`, 'Regalo con días distintos de diasGratisNuevas', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_tienda', regalo({ dias: 90 }), 'no', A],
  [`${G} · regalo`, 'Regalo con id que no corresponde a la cuenta y el rol', 'admin', 'set', 'membresia_ajustes/regalo_otro_tienda', regalo(), 'no', A],
  [`${G} · regalo`, 'Regalo con id libre (para escapar del «una sola vez»)', 'admin', 'set', 'membresia_ajustes/cualquiera', regalo(), 'no', A],
  [`${G} · regalo`, 'Regalo con un rol inválido', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_x', regalo({ rol: 'x' }), 'no', A],
  [`${G} · regalo`, 'Un usuario NO se concede su propio regalo', 'vendVig', 'set', 'membresia_ajustes/regalo_vendVig_tienda', regalo({ uid: 'vendVig' }), 'no', A],
  [`${G} · regalo`, 'Un ajuste manual no necesita id fijo ni límite de días', 'admin', 'set', 'membresia_ajustes/m1', regalo({ tipo: 'manual', dias: -5, motivo: 'corrección' }), 'ok', A],
  [`${G} · regalo`, 'Con el mes gratis activo (antes de cobroDesde) no hay regalo', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_tienda', regalo(), 'no', esc(GRATIS)],
  [`${G} · regalo`, 'Con el interruptor apagado no hay regalo', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_tienda', regalo(), 'no', esc(APAGADA)],
  [`${G} · regalo`, 'El regalo respeta una configuración distinta de diasGratisNuevas (14)', 'admin', 'set', 'membresia_ajustes/regalo_nuevo_tienda', regalo({ dias: 14 }), 'ok', esc({ ...ACTIVA, diasGratisNuevas: 14 })],
  // ===== QR de cobro y contador de recibos =====
  [`${G} · cobro`, 'El vendedor ve el QR de cobro', 'vendVig', 'get', COBRO, null, 'ok', A],
  [`${G} · cobro`, 'El chofer ve el QR de cobro', 'chofVig', 'get', COBRO, null, 'ok', A],
  [`${G} · cobro`, 'Un vecino sin rol NO ve el QR de cobro', 'alice', 'get', COBRO, null, 'no', A],
  [`${G} · cobro`, 'Sin sesión NO ve el QR de cobro', 'anon', 'get', COBRO, null, 'no', A],
  [`${G} · cobro`, 'El admin sube el QR (en el tope exacto)', 'admin', 'set', COBRO, { qrYape: T(TOPE), beneficiario: 'Cruce City' }, 'ok', A],
  [`${G} · cobro`, 'QR de más de 300 000 caracteres', 'admin', 'set', COBRO, { qrYape: T(TOPE + 1) }, 'no', A],
  [`${G} · cobro`, 'El vendedor NO cambia el QR', 'vendVig', 'set', COBRO, { qrYape: 'MIQR' }, 'no', A],
  [`${G} · recibos`, 'El admin incrementa el contador de recibos', 'admin', 'set', 'membresia_admin/recibos', { ultimo: 1 }, 'ok', A],
  [`${G} · recibos`, 'Un vendedor NO lee ni escribe el contador', 'vendVig', 'set', 'membresia_admin/recibos', { ultimo: 0 }, 'no', A],

  // ===== Consultas EXACTAS de las apps (T7.1): igualdad + rango + orden, para los índices compuestos =====
  [`${G} · consultas`, 'Tienda: categoría + vigencia, orden por vencimiento y id, con límite (índice categoria+vendedorVenceEl)', 'alice', 'consulta', 'productos', { w: [['categoria', '==', 'Comida'], ['vendedorVenceEl', '>', new Date(AHORA + MARGEN)]], o: ['vendedorVenceEl', '__name__'], n: 20 }, 'ok', A],
  [`${G} · consultas`, 'Tienda: categoría SIN el filtro de vigencia', 'alice', 'consulta', 'productos', { w: [['categoria', '==', 'Comida']], o: ['__name__'], n: 20 }, 'no', A],
  [`${G} · consultas`, 'Inicio: vigentes por vencimiento con límite 20 (no necesita índice compuesto)', 'alice', 'consulta', 'productos', { w: [['vendedorVenceEl', '>', new Date(AHORA + MARGEN)]], o: ['vendedorVenceEl'], n: 20 }, 'ok', A],
  [`${G} · consultas`, 'Perfil de tienda para un vecino: vendedor + disponible + vigencia (índice uidVendedor+disponible+vendedorVenceEl)', 'alice', 'consulta', 'productos', { w: [['uidVendedor', '==', 'vendVig'], ['disponible', '==', true], ['vendedorVenceEl', '>', new Date(AHORA + MARGEN)]] }, 'ok', A],
  [`${G} · consultas`, 'Perfil de tienda de un vendedor VENCIDO para un vecino, sin filtro de vigencia', 'alice', 'consulta', 'productos', { w: [['uidVendedor', '==', 'vendVenc'], ['disponible', '==', true]] }, 'no', A],
  [`${G} · consultas`, 'El dueño vencido ve su tienda: vendedor + disponible', 'vendVenc', 'consulta', 'productos', { w: [['uidVendedor', '==', 'vendVenc'], ['disponible', '==', true]] }, 'ok', A],
  [`${G} · consultas`, 'Autocorrección: el dueño busca sus productos con vencimiento menor (índice uidVendedor+vendedorVenceEl)', 'vendVig', 'consulta', 'productos', { w: [['uidVendedor', '==', 'vendVig'], ['vendedorVenceEl', '<', new Date(AHORA + 10 * DIA)]] }, 'ok', A],
  [`${G} · consultas`, 'Autocorrección: el dueño busca sus productos con vencimiento mayor', 'vendVig', 'consulta', 'productos', { w: [['uidVendedor', '==', 'vendVig'], ['vendedorVenceEl', '>', new Date(AHORA + 10 * DIA)]] }, 'ok', A],
  [`${G} · consultas`, 'Un vecino NO usa la consulta de autocorrección sobre productos ajenos (vencimiento menor)', 'alice', 'consulta', 'productos', { w: [['uidVendedor', '==', 'vendVenc'], ['vendedorVenceEl', '<', new Date(AHORA + 10 * DIA)]] }, 'no', A],
  [`${G} · consultas`, 'Carrusel: promociones activas + vigencia (índice activa+vendedorVenceEl)', 'alice', 'consulta', 'promociones', { w: [['activa', '==', true], ['vendedorVenceEl', '>', new Date(AHORA + MARGEN)]] }, 'ok', A],
  [`${G} · consultas`, 'Carrusel: promociones activas SIN filtro de vigencia', 'alice', 'consulta', 'promociones', { w: [['activa', '==', true]] }, 'no', A],
  [`${G} · consultas`, 'Anuncios: activos + vigencia (índice activo+vendedorVenceEl)', 'alice', 'consulta', 'publicidad', { w: [['activo', '==', true], ['vendedorVenceEl', '>', new Date(AHORA + MARGEN)]] }, 'ok', A],
  [`${G} · consultas`, 'Anuncios: activos SIN filtro de vigencia', 'alice', 'consulta', 'publicidad', { w: [['activo', '==', true]] }, 'no', A],
  [`${G} · consultas`, 'Pasajero: choferes en línea + vigencia (índice online+venceEl)', 'alice', 'consulta', 'choferes_activos', { w: [['online', '==', true], ['venceEl', '>', new Date(AHORA + MARGEN)]] }, 'ok', A],
  [`${G} · consultas`, 'Pasajero: choferes en línea SIN filtro de vigencia', 'alice', 'consulta', 'choferes_activos', { w: [['online', '==', true]] }, 'no', A],
  [`${G} · consultas`, 'Con el mes gratis, las mismas consultas funcionan sin filtro (choferes en línea)', 'alice', 'consulta', 'choferes_activos', { w: [['online', '==', true]] }, 'ok', esc(GRATIS)],
  [`${G} · consultas`, 'Con el interruptor apagado, promociones activas sin filtro', 'alice', 'consulta', 'promociones', { w: [['activa', '==', true]] }, 'ok', esc(APAGADA)],
  // ===== Avisos de vencimiento a 7 y 3 días =====
  [`${G} · avisos`, 'A 6 días del vencimiento el dueño crea su aviso de 7 días', 'porVencer7', 'set', `users/porVencer7/notificaciones/venc7_tienda_${f(6).getTime()}`, aviso(), 'ok', A],
  [`${G} · avisos`, 'A 2 días del vencimiento crea el aviso de 3 días', 'porVencer3', 'set', `users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`, aviso(), 'ok', A],
  [`${G} · avisos`, 'A 2 días del vencimiento crea también el de 7 días', 'porVencer3', 'set', `users/porVencer3/notificaciones/venc7_tienda_${f(2).getTime()}`, aviso(), 'ok', A],
  [`${G} · avisos`, 'A 6 días NO puede crear el aviso de 3 días (aún no toca)', 'porVencer7', 'set', `users/porVencer7/notificaciones/venc3_tienda_${f(6).getTime()}`, aviso(), 'no', A],
  [`${G} · avisos`, 'Con 10 días por delante no hay aviso de 7 días', 'vendVig', 'set', `users/vendVig/notificaciones/venc7_tienda_${f(10).getTime()}`, aviso(), 'no', A],
  [`${G} · avisos`, 'Ya vencido no hay aviso de 3 días', 'vendVenc', 'set', `users/vendVenc/notificaciones/venc3_tienda_${f(-1).getTime()}`, aviso(), 'no', A],
  [`${G} · avisos`, 'El aviso no se repite (mismo id: ya existe; un reintento lleva otra marca de tiempo)', 'porVencer3', 'set', `users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`, aviso({ timestamp: AHORA + 1000 }), 'no',
    esc(ACTIVA, { [`users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`]: aviso() })],
  [`${G} · avisos`, 'Aviso con una fecha de vencimiento inventada en el id', 'porVencer3', 'set', 'users/porVencer3/notificaciones/venc3_tienda_1234567890123', aviso(), 'no', A],
  [`${G} · avisos`, 'Aviso de membresía con id libre', 'porVencer3', 'set', 'users/porVencer3/notificaciones/hola', aviso(), 'no', A],
  [`${G} · avisos`, 'Nadie crea un aviso de membresía en la bandeja de otro (suplantación)', 'alice', 'set', `users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`, aviso(), 'no', A],
  [`${G} · avisos`, 'El aviso no admite campos extra', 'porVencer3', 'set', `users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`, aviso({ enlace: 'http://x' }), 'no', A],
  [`${G} · avisos`, 'El aviso nace sin leer', 'porVencer3', 'set', `users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`, aviso({ leida: true }), 'no', A],
  [`${G} · avisos`, 'El aviso de taxi usa el vencimiento de taxi (a 20 días no toca)', 'porVencer7', 'set', `users/porVencer7/notificaciones/venc7_taxi_${f(20).getTime()}`, aviso(), 'no', A],
  [`${G} · avisos`, 'El admin crea el aviso de pago aprobado (tipo membresía, id libre)', 'admin', 'set', 'users/vendVig/notificaciones/aprobado_1', aviso({ titulo: 'Pago aprobado' }), 'ok', A],
  [`${G} · avisos`, 'Otros tipos de notificación siguen como hoy (un vecino avisa a otro de un mensaje)', 'alice', 'set', 'users/vendVig/notificaciones/c1', { titulo: 'Mensaje', tipo: 'chat', leida: false }, 'ok', A],
  [`${G} · avisos`, 'El dueño marca leído su aviso', 'porVencer3', 'update', `users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`, { leida: true }, 'ok',
    esc(ACTIVA, { [`users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`]: aviso() })],
  [`${G} · avisos`, 'Mes gratis que termina en 5 días: el aviso «gratis hasta…» de 7 días sí (vence efectivo = cobroDesde)', 'nuevo', 'set', `users/nuevo/notificaciones/venc7_tienda_${f(5).getTime()}`, aviso(), 'ok', esc(GRATIS5)],
  [`${G} · avisos`, 'Mes gratis que termina en 5 días: el de 3 días aún no', 'nuevo', 'set', `users/nuevo/notificaciones/venc3_tienda_${f(5).getTime()}`, aviso(), 'no', esc(GRATIS5)],
  [`${G} · avisos`, 'Mes gratis que termina en 20 días: aún no toca ningún aviso', 'nuevo', 'set', `users/nuevo/notificaciones/venc7_tienda_${f(20).getTime()}`, aviso(), 'no', esc(GRATIS)],
  [`${G} · avisos`, 'Con el interruptor apagado no hay avisos', 'porVencer3', 'set', `users/porVencer3/notificaciones/venc3_tienda_${f(2).getTime()}`, aviso(), 'no', esc(APAGADA)],
  [`${G} · avisos`, 'Un suspendido no crea avisos', 'susp', 'set', `users/susp/notificaciones/venc3_tienda_${f(2).getTime()}`, aviso(), 'no', esc(ACTIVA, { 'users/susp': { uid: 'susp', suspendido: true, esVendedor: true, venceTienda: f(2) } })],
];

module.exports = { casos, MEM_AHORA: AHORA };
