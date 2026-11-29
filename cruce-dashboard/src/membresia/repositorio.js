// Spec 023 · acceso a Firestore de la pantalla Membresías (lecturas). Los campos de fecha del contrato son `Timestamp`: aquí se
// convierten a milisegundos al leer. Contrato: sdd/specs/023-membresia/spec.md. Solo el administrador puede leer y escribir esto.
import { camposDePagoResuelto } from '../auditoria/resolucion';
import {
  Timestamp, addDoc, collection, deleteDoc, doc, getCountFromServer, getDoc, getDocs, limit, onSnapshot, orderBy, query, serverTimestamp, startAfter, where,
  writeBatch,
} from 'firebase/firestore';
import { ejecutarConAuditoria } from '../auditoria/repositorio';
import { resumenDe } from '../auditoria/entrada';
import { auth, db } from '../firebase/config';
import {
  SENTINELA_MS, aMs, ajusteManual, configDe, estaVencida, fechaLima, libre, periodoDePago, reciboTexto, regaloDeBienvenida, vencimientoDeBanner,
} from './vigencia';

/** Documento de `membresia_pagos` → objeto plano con fechas en milisegundos. */
export const pagoDe = (snap) => {
  const d = snap.data();
  return {
    id: snap.id,
    uid: d.uid || '',
    nombre: d.nombre || '',
    rol: d.rol || '',
    codigo: d.codigo || '',
    monto: Number(d.monto) || 0,
    operacion: typeof d.operacion === 'string' ? d.operacion : snap.id,
    captura: d.captura || '',
    estado: d.estado || '',
    motivo: d.motivo || '',
    creadoEn: aMs(d.creadoEn),
    reciboNumero: Number.isInteger(d.reciboNumero) ? d.reciboNumero : null,
    aprobadoEn: aMs(d.aprobadoEn),
    periodoDesde: aMs(d.periodoDesde),
    periodoHasta: aMs(d.periodoHasta),
    aprobadoPor: d.aprobadoPor || '',
    beneficiario: d.beneficiario || '',
  };
};

/** appConfig/membresia (normalizada o null si no existe) y membresia_cobro/actual (o null). */
export const leerConfig = async () => {
  const [c, p] = await Promise.all([getDoc(doc(db, 'appConfig', 'membresia')), getDoc(doc(db, 'membresia_cobro', 'actual'))]);
  const cobro = p.exists()
    ? { qrYape: p.data().qrYape || '', beneficiario: p.data().beneficiario || '', instrucciones: p.data().instrucciones || '' }
    : null;
  return { config: c.exists() ? configDe(c.data()) : null, cobro };
};

/** Pagos pendientes en vivo: un pago nuevo de la app aparece sin recargar. Devuelve la función para dejar de escuchar. */
export const escucharPendientes = (alDatos, alError) =>
  onSnapshot(
    query(collection(db, 'membresia_pagos'), where('estado', '==', 'Pendiente')),
    (snap) => alDatos(snap.docs.map(pagoDe).sort((a, b) => a.creadoEn - b.creadoEn)),
    alError,
  );

/** Perfil de quien paga, para mostrar su vencimiento actual y si todavía tiene el rol. */
export const leerPerfilDePago = async (uid, rol) => {
  const snap = await getDoc(doc(db, 'users', uid));
  if (!snap.exists()) return { existe: false, tieneRol: false, venceX: 0 };
  const d = snap.data();
  return {
    existe: true,
    tieneRol: rol === 'tienda' ? d.esVendedor === true : d.esChofer === true,
    venceX: aMs(rol === 'tienda' ? d.venceTienda : d.venceTaxi),
  };
};

/** ¿Cuántos pagos aprobados hay con ese código? (agregación en el servidor: no baja las capturas) */
export const contarAprobadosConCodigo = async (codigo) => {
  const r = await getCountFromServer(query(collection(db, 'membresia_pagos'), where('codigo', '==', codigo), where('estado', '==', 'Aprobado')));
  return r.data().count;
};

/** Cuentas con rol: `users` con esVendedor o esChofer (dos consultas de igualdad, sin índice compuesto), sin repetir. */
export const leerCuentasConRol = async () => {
  const [v, c] = await Promise.all([
    getDocs(query(collection(db, 'users'), where('esVendedor', '==', true))),
    getDocs(query(collection(db, 'users'), where('esChofer', '==', true))),
  ]);
  const porId = new Map();
  for (const s of [...v.docs, ...c.docs]) porId.set(s.id, { id: s.id, ...s.data() });
  return [...porId.values()];
};

// ---------------------------------------------------------------------------------------------------------------------------
// Escrituras. Todas las fechas del contrato van como `Timestamp`; `aprobadoEn` y `fecha` con la hora del servidor.
// ---------------------------------------------------------------------------------------------------------------------------
const ts = (ms) => Timestamp.fromMillis(ms);
const CAMPO_VENCE = { tienda: 'venceTienda', taxi: 'venceTaxi' };
const TROZO = 400; // un lote de Firestore admite 500 escrituras

/** Error con un código estable y un mensaje listo para mostrar. */
export class ErrorMembresia extends Error {
  constructor(codigo, mensaje) { super(mensaje); this.codigo = codigo; }
}

/** Cualquier error → texto en español para el administrador. */
export const mensajeDeError = (e) => {
  if (e instanceof ErrorMembresia) return e.message;
  switch (e?.code) {
    case 'permission-denied': return 'Las reglas de Firestore no permitieron la operación (¿sesión de administrador?).';
    case 'unavailable':
    case 'deadline-exceeded': return 'No hay conexión con el servidor. Revisa tu internet y vuelve a intentar.';
    case 'not-found': return 'Falta un documento que la operación necesita.';
    case 'already-exists': return 'Ese registro ya existe.';
    default: return 'No se pudo completar la operación. Vuelve a intentar.';
  }
};

const comoErrorMembresia = (e) => (e instanceof ErrorMembresia ? e : new ErrorMembresia(e?.code || 'error', mensajeDeError(e)));

const adminUid = () => {
  const uid = auth.currentUser?.uid;
  if (!uid) throw new ErrorMembresia('sin-sesion', 'No hay una sesión de administrador abierta.');
  return uid;
};

/** Confirma varias escrituras en lotes de ≤ 400. Cada elemento: { ref, datos }. Devuelve cuántas hizo. */
const escribirEnLotes = async (escrituras) => {
  for (let i = 0; i < escrituras.length; i += TROZO) {
    const lote = writeBatch(db);
    for (const { ref, datos } of escrituras.slice(i, i + TROZO)) lote.update(ref, datos);
    await lote.commit();
  }
  return escrituras.length;
};

/**
 * Pone `venceMs` como vencimiento copiado en todo lo que depende de la cuenta (valor ABSOLUTO; quien llama decide el valor):
 * tienda → productos y anuncios del vendedor y los banners que apuntan a su tienda o a alguno de sus productos (`vendedorVenceEl`);
 * taxi → `choferes_activos/{uid}`: si la cuenta YA NO es vigente con la configuración de ahora (ajuste negativo o pago anulado) el
 * panel **borra** ese documento (el admin sí puede borrar; las reglas no le dejan actualizarlo) para que el chofer deje de aparecer
 * y de recibir solicitudes de inmediato (decisión 0015 §8); si es vigente, intenta copiar `venceEl` (si las reglas no lo permiten,
 * el chofer se corrige solo en su siguiente posición). Solo escribe lo que difiere. Devuelve los conteos.
 */
export const propagarVencimiento = async (uid, rol, venceMs, ahora = Date.now()) => {
  if (rol === 'taxi') {
    const ref = doc(db, 'choferes_activos', uid);
    const snap = await getDoc(ref);
    if (!snap.exists()) return { chofer: 0 };
    const cfgSnap = await getDoc(doc(db, 'appConfig', 'membresia'));
    if (estaVencida(venceMs, cfgSnap.exists() ? configDe(cfgSnap.data()) : null, ahora)) {
      await deleteDoc(ref);
      return { chofer: 0, choferEliminado: 1 };
    }
    if (aMs(snap.data().venceEl) !== venceMs) {
      try {
        await escribirEnLotes([{ ref, datos: { venceEl: ts(venceMs) } }]);
        return { chofer: 1 };
      } catch (e) {
        // Las reglas (acbcf20) solo dejan actualizar `choferes_activos` a su dueño. El contrato prevé la autocorrección: su app
        // copia `venceEl` del perfil en la siguiente posición. No es un fallo de la aprobación: se informa.
        if (e?.code === 'permission-denied') return { chofer: 0, choferPendiente: true };
        throw e;
      }
    }
    return { chofer: 0 };
  }
  const [productos, anuncios, bannersTienda] = await Promise.all([
    getDocs(query(collection(db, 'productos'), where('uidVendedor', '==', uid))),
    getDocs(query(collection(db, 'publicidad'), where('uidVendedor', '==', uid))),
    getDocs(query(collection(db, 'promociones'), where('targetId', '==', uid))),
  ]);
  const ids = productos.docs.map((d) => d.id);
  const bannersProducto = [];
  for (let i = 0; i < ids.length; i += 30) {
    const snap = await getDocs(query(collection(db, 'promociones'), where('targetId', 'in', ids.slice(i, i + 30))));
    bannersProducto.push(...snap.docs);
  }
  const hacer = (docs) => docs.filter((d) => aMs(d.data().vendedorVenceEl) !== venceMs).map((d) => ({ ref: d.ref, datos: { vendedorVenceEl: ts(venceMs) } }));
  const vistos = new Set();
  const banners = [...bannersTienda.docs, ...bannersProducto].filter((d) => (vistos.has(d.id) ? false : vistos.add(d.id)));
  const [p, a, b] = [hacer(productos.docs), hacer(anuncios.docs), hacer(banners)];
  await escribirEnLotes([...p, ...a, ...b]);
  return { productos: p.length, anuncios: a.length, banners: b.length };
};

/** Aviso en la bandeja del vecino (tipo `membresia`, id libre: solo el administrador puede crearlo). */
export const avisarVecino = (uid, titulo, descripcion) =>
  addDoc(collection(db, 'users', uid, 'notificaciones'), { titulo, descripcion, timestamp: Date.now(), tipo: 'membresia', leida: false });

/**
 * Aprobar, paso 1: UNA transacción relee el pago (debe seguir Pendiente), toma el siguiente número de recibo y calcula el periodo
 * con el vencimiento actual de la cuenta. Dos administradores se serializan. Devuelve { numero, desde, hasta, rol, uid }.
 */
export const aprobarPago = async (pagoId, ahora = Date.now()) => {
  const aprobadoPor = adminUid();
  const pagoRef = doc(db, 'membresia_pagos', pagoId);
  const reciboRef = doc(db, 'membresia_admin', 'recibos');
  try {
    return await ejecutarConAuditoria(async (tx) => { // spec 030: la entrada `pago_aprobado` va en esta misma transacción
      const pago = await tx.get(pagoRef);
      if (!pago.exists() || pago.data().estado !== 'Pendiente') {
        throw new ErrorMembresia('ya-resuelto', 'Este pago ya fue resuelto. Actualiza la lista antes de seguir.');
      }
      const { uid, rol } = pago.data();
      const perfil = await tx.get(doc(db, 'users', uid));
      if (!perfil.exists()) throw new ErrorMembresia('sin-cuenta', 'La cuenta de este vecino ya no existe.');
      const cfgSnap = await tx.get(doc(db, 'appConfig', 'membresia'));
      const cfg = cfgSnap.exists() ? configDe(cfgSnap.data()) : null;
      if (!cfg) throw new ErrorMembresia('sin-config', 'Configura la membresía (pestaña Configuración) antes de aprobar pagos.');
      const cobro = await tx.get(doc(db, 'membresia_cobro', 'actual'));
      const recibos = await tx.get(reciboRef);
      const ultimo = recibos.exists() && Number.isInteger(recibos.data().ultimo) ? recibos.data().ultimo : 0;
      const numero = ultimo + 1;
      const { desde, hasta } = periodoDePago({ venceX: aMs(perfil.data()[CAMPO_VENCE[rol]]), cfg, ahora });
      tx.set(reciboRef, { ultimo: numero });
      // Spec 031: `resueltoEn` (hora del servidor) cuenta los plazos de borrado (captura de Yape 90 días, pago anonimizado 5 años)
      tx.update(pagoRef, camposDePagoResuelto({
        estado: 'Aprobado',
        reciboNumero: numero,
        periodoDesde: ts(desde),
        periodoHasta: ts(hasta),
        aprobadoEn: serverTimestamp(),
        aprobadoPor,
        beneficiario: cobro.exists() ? cobro.data().beneficiario || '' : '',
      }, serverTimestamp()));
      return { valor: { numero, desde, hasta, rol, uid }, entrada: { accion: 'pago_aprobado', ruta: `membresia_pagos/${pagoId}`, uidAfectado: uid, resumen: resumenDe('pago_aprobado') } };
    });
  } catch (e) { throw comoErrorMembresia(e); }
};

/**
 * Aprobar, paso 2 (repetible): copia el vencimiento a lo que depende de la cuenta y, AL FINAL, lo pone en el perfil con `max`
 * (el perfil actúa como marca de «terminado»). Después avisa al vecino. Devuelve { venceMs, copias, avisado }.
 */
export const aplicarPago = async ({ uid, rol, periodoHasta, numero }) => {
  try {
    const perfilRef = doc(db, 'users', uid);
    const perfil = await getDoc(perfilRef);
    if (!perfil.exists()) throw new ErrorMembresia('sin-cuenta', 'La cuenta de este vecino ya no existe.');
    const llevaba = aMs(perfil.data()[CAMPO_VENCE[rol]]);
    const venceMs = Math.max(llevaba, periodoHasta);
    const copias = await propagarVencimiento(uid, rol, venceMs);
    await ejecutarConAuditoria(async (tx) => { // spec 030: cambiar el vencimiento del perfil exige su entrada
      tx.update(perfilRef, { [CAMPO_VENCE[rol]]: ts(venceMs) });
      return { valor: true, entrada: { accion: 'membresia_ajustada', ruta: `users/${uid}`, uidAfectado: uid, resumen: 'vencimiento aplicado al aprobar un pago' } };
    });
    let avisado = true;
    if (llevaba < periodoHasta) {
      try {
        await avisarVecino(uid, 'Tu membresía está activa ✅', `Recibimos tu pago${numero ? ` (recibo ${reciboTexto(numero)})` : ''}. Tu membresía está vigente hasta el ${fechaLima(venceMs)}.`);
      } catch (e) { console.error('No se pudo avisar al vecino:', e); avisado = false; }
    }
    return { venceMs, copias, avisado };
  } catch (e) { throw comoErrorMembresia(e); }
};

/** Rechazar: una transacción comprueba que siga Pendiente y guarda el motivo; después avisa al vecino. */
export const rechazarPago = async (pagoId, motivo) => {
  const pagoRef = doc(db, 'membresia_pagos', pagoId);
  let datos;
  try {
    datos = await ejecutarConAuditoria(async (tx) => { // spec 030: entrada `pago_rechazado` (sin el motivo libre) en la misma transacción
      const pago = await tx.get(pagoRef);
      if (!pago.exists() || pago.data().estado !== 'Pendiente') throw new ErrorMembresia('ya-resuelto', 'Este pago ya fue resuelto. Actualiza la lista antes de seguir.');
      tx.update(pagoRef, camposDePagoResuelto({ estado: 'Rechazado', motivo }, serverTimestamp())); // spec 031: `resueltoEn` del servidor
      return { valor: { uid: pago.data().uid }, entrada: { accion: 'pago_rechazado', ruta: `membresia_pagos/${pagoId}`, uidAfectado: pago.data().uid, resumen: resumenDe('pago_rechazado') } };
    });
  } catch (e) { throw comoErrorMembresia(e); }
  let avisado = true;
  try {
    await avisarVecino(datos.uid, 'Tu pago de membresía no fue aprobado', `Motivo: ${motivo}. Puedes enviar otra captura desde la tarjeta de Membresía.`);
  } catch (e) { console.error('No se pudo avisar al vecino:', e); avisado = false; }
  return { avisado };
};

/** Ajustes manuales de una cuenta (para decidir si «Reaplicar» deshace algo). */
export const leerAjustesDe = async (uid) => {
  const snap = await getDocs(query(collection(db, 'membresia_ajustes'), where('uid', '==', uid)));
  return snap.docs.map((d) => ({ id: d.id, rol: d.data().rol, tipo: d.data().tipo, fecha: aMs(d.data().fecha) }));
};

// ---------------------------------------------------------------------------------------------------------------------------
// Historial, búsqueda y ajustes manuales
// ---------------------------------------------------------------------------------------------------------------------------
export const TAMANO_PAGINA = 20;

/** Un ajuste de `membresia_ajustes` → objeto plano. */
export const ajusteDe = (snap) => {
  const d = snap.data();
  return {
    id: snap.id,
    uid: d.uid || '',
    rol: d.rol || '',
    tipo: d.tipo || '',
    dias: Number(d.dias) || 0,
    motivo: d.motivo || '',
    venceAnterior: aMs(d.venceAnterior),
    venceNuevo: aMs(d.venceNuevo),
    adminUid: d.adminUid || '',
    fecha: aMs(d.fecha),
  };
};

/** Página de pagos, del más reciente al más antiguo (índice de un solo campo). `cursor` es el último documento de la página anterior. */
export const leerHistorialPagos = async (cursor = null) => {
  const base = [collection(db, 'membresia_pagos'), orderBy('creadoEn', 'desc')];
  const snap = await getDocs(query(...base, ...(cursor ? [startAfter(cursor)] : []), limit(TAMANO_PAGINA)));
  return { pagos: snap.docs.map(pagoDe), cursor: snap.docs[snap.docs.length - 1] || null, hayMas: snap.size === TAMANO_PAGINA };
};

/** Página de ajustes (manuales y regalos), del más reciente al más antiguo. */
export const leerHistorialAjustes = async (cursor = null) => {
  const base = [collection(db, 'membresia_ajustes'), orderBy('fecha', 'desc')];
  const snap = await getDocs(query(...base, ...(cursor ? [startAfter(cursor)] : []), limit(TAMANO_PAGINA)));
  return { ajustes: snap.docs.map(ajusteDe), cursor: snap.docs[snap.docs.length - 1] || null, hayMas: snap.size === TAMANO_PAGINA };
};

/** Búsqueda exacta en el servidor: operación (por id), código o número de recibo. Devuelve pagos. */
export const buscarPagos = async ({ tipo, valor }) => {
  if (tipo === 'operacion') {
    const snap = await getDoc(doc(db, 'membresia_pagos', valor));
    return snap.exists() ? [pagoDe(snap)] : [];
  }
  if (tipo === 'codigo') return (await getDocs(query(collection(db, 'membresia_pagos'), where('codigo', '==', valor)))).docs.map(pagoDe);
  if (tipo === 'recibo') return (await getDocs(query(collection(db, 'membresia_pagos'), where('reciboNumero', '==', valor)))).docs.map(pagoDe);
  return [];
};

/** Pagos aprobados de una cuenta y rol (pocos por cuenta): sirve para saber cuál es el último. */
export const leerPagosAprobadosDe = async (uid, rol) => {
  const snap = await getDocs(query(collection(db, 'membresia_pagos'), where('uid', '==', uid), where('estado', '==', 'Aprobado')));
  return snap.docs.map(pagoDe).filter((p) => p.rol === rol);
};

/**
 * Ajuste manual de días (decisión 0015 §6). Relee la cuenta y la configuración, y en UN lote escribe el ajuste (con motivo, hora del
 * servidor y vencimiento anterior y nuevo) y el nuevo `venceX`; después copia el vencimiento a lo que depende de la cuenta.
 * Devuelve { venceAnterior, venceNuevo, copias } o lanza ErrorMembresia ('copias' si el ajuste ya quedó pero la copia falló).
 */
export const ajustarDias = async ({ uid, rol, dias, motivo }, ahora = Date.now()) => {
  const adminId = adminUid();
  let nuevo;
  try {
    const perfilRef = doc(db, 'users', uid);
    const [perfil, cfgSnap] = await Promise.all([getDoc(perfilRef), getDoc(doc(db, 'appConfig', 'membresia'))]);
    if (!perfil.exists()) throw new ErrorMembresia('sin-cuenta', 'La cuenta de este vecino ya no existe.');
    const cfg = cfgSnap.exists() ? configDe(cfgSnap.data()) : null;
    nuevo = ajusteManual({ venceX: aMs(perfil.data()[CAMPO_VENCE[rol]]), dias, cfg, ahora });
    await ejecutarConAuditoria(async (tx) => { // spec 030: ajuste + vencimiento + entrada `membresia_ajustada` en UNA transacción
      tx.set(doc(collection(db, 'membresia_ajustes')), {
        uid, rol, tipo: 'manual', dias, motivo, venceAnterior: ts(nuevo.venceAnterior), venceNuevo: ts(nuevo.venceNuevo), adminUid: adminId, fecha: serverTimestamp(),
      });
      tx.update(perfilRef, { [CAMPO_VENCE[rol]]: ts(nuevo.venceNuevo) });
      return { valor: true, entrada: { accion: 'membresia_ajustada', ruta: `users/${uid}`, uidAfectado: uid, resumen: resumenDe('membresia_ajustada', { dias }) } };
    });
  } catch (e) { throw comoErrorMembresia(e); }
  try {
    const copias = await propagarVencimiento(uid, rol, nuevo.venceNuevo);
    return { ...nuevo, copias };
  } catch {
    throw new ErrorMembresia('copias', 'El ajuste quedó guardado, pero no se pudo copiar el vencimiento a sus productos, anuncios o banners. Usa «Sincronizar membresías» en Configuración.');
  }
};

// ---------------------------------------------------------------------------------------------------------------------------
// Configuración y sincronización
// ---------------------------------------------------------------------------------------------------------------------------

/**
 * Guarda la configuración en UN lote: `appConfig/membresia` (interruptor, fecha de inicio, precios, duración, gracia y días gratis;
 * `cobroDesde` como Timestamp) y `membresia_cobro/actual` (QR sin prefijo, beneficiario e instrucciones; sin teléfonos).
 */
export const guardarConfiguracion = async ({ config, cobro }) => {
  try {
    await ejecutarConAuditoria(async (tx) => { // spec 030: las dos escrituras y la entrada `membresia_config_cambiada` en UNA transacción
      tx.set(doc(db, 'appConfig', 'membresia'), {
        habilitada: config.habilitada,
        cobroDesde: ts(config.cobroDesde),
        precioTienda: config.precioTienda,
        precioTaxi: config.precioTaxi,
        duracionDias: config.duracionDias,
        graciaDias: config.graciaDias,
        diasGratisNuevas: config.diasGratisNuevas,
      });
      tx.set(doc(db, 'membresia_cobro', 'actual'), { qrYape: cobro.qrYape, beneficiario: cobro.beneficiario, instrucciones: cobro.instrucciones });
      return { valor: true, entrada: { accion: 'membresia_config_cambiada', ruta: 'appConfig/membresia', uidAfectado: '', resumen: resumenDe('membresia_config_cambiada') } };
    });
  } catch (e) { throw comoErrorMembresia(e); }
};

/**
 * Qué escrituras haría «Sincronizar membresías» (no escribe nada). Recorre productos, anuncios, banners y choferes activos y
 * compara su vencimiento copiado con el del perfil de su dueño: productos y anuncios → `venceTienda` (anuncio sin vendedor y
 * banner general → 9999-12-31); banner de tienda → la tienda de destino; banner de producto → el dueño del producto; chofer → `venceTaxi`.
 * Devuelve { productos, anuncios, banners, choferes, choferesQuitar, escrituras, choferesEscrituras, choferesBorrar }.
 */
export const planSincronizacion = async () => {
  const [cuentas, productos, anuncios, banners, choferes, cfgSnap] = await Promise.all([
    leerCuentasConRol(),
    getDocs(collection(db, 'productos')),
    getDocs(collection(db, 'publicidad')),
    getDocs(collection(db, 'promociones')),
    getDocs(collection(db, 'choferes_activos')),
    getDoc(doc(db, 'appConfig', 'membresia')),
  ]);
  const cfg = cfgSnap.exists() ? configDe(cfgSnap.data()) : null;
  const ahora = Date.now();
  const tienda = new Map(cuentas.map((u) => [u.id, aMs(u.venceTienda)]));
  const taxi = new Map(cuentas.map((u) => [u.id, aMs(u.venceTaxi)]));
  const dueno = new Map(productos.docs.map((d) => [d.id, d.data().uidVendedor || '']));
  const deTienda = (uid) => vencimientoDeBanner(uid ? tienda.get(uid) ?? 0 : null);
  const cambia = (d, campo, esperado) => aMs(d.data()[campo]) !== esperado;
  const pendiente = (docs, campo, esperado) => docs.filter((d) => cambia(d, campo, esperado(d))).map((d) => ({ ref: d.ref, datos: { [campo]: ts(esperado(d)) } }));

  const p = pendiente(productos.docs, 'vendedorVenceEl', (d) => tienda.get(d.data().uidVendedor) ?? 0);
  const a = pendiente(anuncios.docs, 'vendedorVenceEl', (d) => deTienda(d.data().uidVendedor || ''));
  const b = pendiente(banners.docs, 'vendedorVenceEl', (d) => {
    const x = d.data();
    if (x.tipo === 'tienda') return deTienda(x.targetId || '');
    if (x.tipo === 'producto') return tienda.get(dueno.get(x.targetId)) ?? 0;
    return SENTINELA_MS;
  });
  // Un chofer activo cuya cuenta ya no es vigente se QUITA de los activos (borrar); el resto solo copia `venceEl`.
  const quitar = choferes.docs.filter((d) => estaVencida(taxi.get(d.id) ?? 0, cfg, ahora));
  const c = pendiente(choferes.docs.filter((d) => !quitar.includes(d)), 'venceEl', (d) => taxi.get(d.id) ?? 0);
  return {
    productos: p.length, anuncios: a.length, banners: b.length, choferes: c.length, choferesQuitar: quitar.length,
    escrituras: [...p, ...a, ...b], choferesEscrituras: c, choferesBorrar: quitar.map((d) => d.ref),
  };
};

/**
 * Aplica el plan en lotes de ≤ 400 avisando el avance. Los choferes se intentan aparte: hoy las reglas solo dejan actualizar
 * `choferes_activos` a su dueño, así que se cuentan como «pendientes de autocorrección» en vez de fallar.
 */
export const sincronizarMembresias = async (alAvanzar = () => {}) => {
  try {
    const plan = await planSincronizacion();
    const total = plan.escrituras.length;
    let hechas = 0;
    for (let i = 0; i < total; i += TROZO) {
      hechas += await escribirEnLotes(plan.escrituras.slice(i, i + TROZO));
      alAvanzar(hechas, total);
    }
    let choferesQuitados = 0;
    for (let i = 0; i < plan.choferesBorrar.length; i += TROZO) {
      const lote = writeBatch(db);
      for (const ref of plan.choferesBorrar.slice(i, i + TROZO)) lote.delete(ref);
      await lote.commit();
      choferesQuitados += Math.min(TROZO, plan.choferesBorrar.length - i);
    }
    let choferesPendientes = 0;
    let choferesHechos = 0;
    if (plan.choferesEscrituras.length) {
      try { choferesHechos = await escribirEnLotes(plan.choferesEscrituras); } catch (e) {
        if (e?.code !== 'permission-denied') throw e;
        choferesPendientes = plan.choferesEscrituras.length;
      }
    }
    return { productos: plan.productos, anuncios: plan.anuncios, banners: plan.banners, choferes: choferesHechos, choferesPendientes, choferesQuitados };
  } catch (e) { throw comoErrorMembresia(e); }
};

// ---------------------------------------------------------------------------------------------------------------------------
// Regalo de bienvenida y vencimiento copiado en banners y anuncios (los usan Tienda e iTaxi)
// ---------------------------------------------------------------------------------------------------------------------------

/**
 * Regalo de bienvenida al aprobar una solicitud de vendedor (`rol: 'tienda'`) o de chofer (`rol: 'taxi'`).
 * Solo con el cobro activo y una vez por cuenta y rol (id fijo `regalo_{uid}_{rol}`). Devuelve { estado, ... } con estado:
 * 'concedido' | 'ya-concedido' | 'sin-cobro' | 'sin-dias'. Si el regalo se guardó pero la copia a productos o chofer falló,
 * devuelve `copiasFallaron: true`. Cualquier otro fallo lanza ErrorMembresia (el rol ya quedó aprobado: no se revierte nada).
 */
export const darRegaloDeBienvenida = async (uid, rol, ahora = Date.now()) => {
  const adminId = adminUid();
  try {
    const cfgSnap = await getDoc(doc(db, 'appConfig', 'membresia'));
    const cfg = cfgSnap.exists() ? configDe(cfgSnap.data()) : null;
    if (libre(cfg, ahora)) return { estado: 'sin-cobro' };
    if (!(cfg.diasGratisNuevas > 0)) return { estado: 'sin-dias' };
    const regaloRef = doc(db, 'membresia_ajustes', `regalo_${uid}_${rol}`);
    if ((await getDoc(regaloRef)).exists()) return { estado: 'ya-concedido' };
    const perfilRef = doc(db, 'users', uid);
    const perfil = await getDoc(perfilRef);
    if (!perfil.exists()) throw new ErrorMembresia('sin-cuenta', 'La cuenta de este vecino ya no existe.');
    const r = regaloDeBienvenida({ venceX: aMs(perfil.data()[CAMPO_VENCE[rol]]), cfg, ahora });
    try {
      await ejecutarConAuditoria(async (tx) => { // spec 030: regalo + vencimiento + entrada `membresia_ajustada` en UNA transacción
        tx.set(regaloRef, {
          uid, rol, tipo: 'regalo', dias: r.dias, motivo: 'Regalo de bienvenida', venceAnterior: ts(r.venceAnterior), venceNuevo: ts(r.venceNuevo), adminUid: adminId, fecha: serverTimestamp(),
        });
        tx.update(perfilRef, { [CAMPO_VENCE[rol]]: ts(r.venceNuevo) });
        return { valor: true, entrada: { accion: 'membresia_ajustada', ruta: `users/${uid}`, uidAfectado: uid, resumen: 'regalo de bienvenida' } };
      });
    } catch (e) {
      // Otro administrador se adelantó: el lote falló entero, el regalo no se repite.
      if ((await getDoc(regaloRef)).exists()) return { estado: 'ya-concedido' };
      throw e;
    }
    try {
      await propagarVencimiento(uid, rol, r.venceNuevo);
    } catch (e) {
      console.error('El regalo se guardó pero no se pudo copiar el vencimiento:', e);
      return { estado: 'concedido', dias: r.dias, venceNuevo: r.venceNuevo, copiasFallaron: true };
    }
    return { estado: 'concedido', dias: r.dias, venceNuevo: r.venceNuevo };
  } catch (e) { throw comoErrorMembresia(e); }
};

/** Frase para el aviso de aprobación según lo que pasó con el regalo. */
export const mensajeRegalo = (r) => {
  switch (r.estado) {
    case 'concedido': return `Recibió ${r.dias} día(s) gratis de bienvenida (hasta el ${fechaLima(r.venceNuevo)}).${r.copiasFallaron ? ' Usa «Sincronizar membresías» para copiar el vencimiento.' : ''}`;
    case 'ya-concedido': return 'Ya había recibido su regalo de bienvenida antes: no se repite.';
    case 'sin-dias': return 'Sin regalo de bienvenida: los días gratis de cuentas nuevas están en 0.';
    default: return 'Sin regalo de bienvenida: el cobro de la membresía todavía no corre.';
  }
};

const venceTiendaDe = async (uid) => {
  const snap = await getDoc(doc(db, 'users', uid));
  return snap.exists() ? aMs(snap.data().venceTienda) : 0;
};

/**
 * `vendedorVenceEl` (Timestamp) para un banner o un anuncio que se va a escribir, leyendo los perfiles AHORA (no la lista cargada):
 * anuncio → `venceTienda` de su `uidVendedor` (sin vendedor: 9999-12-31); banner de tienda → la tienda de destino; banner de
 * producto → el dueño del producto (producto inexistente: 0, oculto); cualquier otro banner → 9999-12-31.
 */
export const vencimientoCopiadoDe = async ({ tipo, targetId, uidVendedor }) => {
  let ms = SENTINELA_MS;
  if (tipo === 'anuncio') {
    ms = vencimientoDeBanner(uidVendedor ? await venceTiendaDe(uidVendedor) : null);
  } else if (tipo === 'tienda' && targetId) {
    ms = await venceTiendaDe(targetId);
  } else if (tipo === 'producto' && targetId) {
    const p = await getDoc(doc(db, 'productos', targetId));
    ms = p.exists() && p.data().uidVendedor ? await venceTiendaDe(p.data().uidVendedor) : 0;
  }
  return ts(ms);
};
