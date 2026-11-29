// Spec 031 · acceso a Firestore de la limpieza de datos vencidos. Los tipos, plazos, cortes y mensajes están en plazos.js (puro).
// Contar: `count()` del servidor (sin leer documentos) donde se puede; donde no, se leen los documentos vencidos (pocos) y se cuentan aquí.
// Borrar: lotes de a lo sumo `maxPorLoteDe(tipo)` documentos + UNA entrada `limpieza_vencidos` en la MISMA transacción (el contador sube una vez).
// Si las reglas rechazan un lote, se detiene todo: no se sigue con los demás.
import { Timestamp, collection, deleteField, doc, getCountFromServer, getDoc, getDocs, limit, query, where } from 'firebase/firestore';
import { db } from '../firebase/config';
import { ejecutarConAuditoria } from '../auditoria/repositorio';
import { resumenDe } from '../auditoria/entrada';
import { MAX_LOTES, TIPOS, capturaVencida, corteMs, maxPorLoteDe, resumenDeLote, tipoDe } from './plazos';
import { aMs } from '../membresia/vigencia';

const ESTADOS_SOLICITUD_CERRADA = ['Rechazado', 'Baja', 'rechazado', 'baja']; // las reglas comparan sin mayúsculas

/** Error de un lote con lo que ya se había hecho. */
export class ErrorLimpieza extends Error {
  constructor(causa, borrados, lotes) { super(causa?.message ?? 'Error de limpieza'); this.causa = causa; this.code = causa?.code ?? ''; this.borrados = borrados; this.lotes = lotes; }
}

const ts = (ms) => Timestamp.fromMillis(ms);

/** La consulta de los documentos vencidos de un tipo (los que se cuentan o se borran) y si se puede contar con `count()` del servidor. */
const consultaDe = (tipo, ahoraMs) => {
  const corte = corteMs(tipo, ahoraMs);
  const col = (ruta) => collection(db, ruta);
  switch (tipo.id) {
    case 'constancias': return query(col('consentimientos'), where('bajaEn', '<', ts(corte)));
    case 'pagos': return query(col('membresia_pagos'), where('resueltoEn', '<', ts(corte)));
    case 'pedidos': return query(col('pedidos'), where('timestamp', '<', corte)); // `timestamp` de los pedidos son milisegundos (los escribe Android)
    case 'reportes': return query(col('reportes_app'), where('estado', '==', 'resuelto'), where('actualizadoEn', '<', ts(corte)));
    case 'auditoria': return query(col('auditoria'), where('en', '<', ts(corte)));
    case 'choferes': return query(col('solicitudes_chofer'), where('estado', 'in', ESTADOS_SOLICITUD_CERRADA), where('resueltoEn', '<', ts(corte)));
    case 'vendedores': return query(col('solicitudes_vendedor'), where('estado', 'in', ESTADOS_SOLICITUD_CERRADA), where('resueltoEn', '<', ts(corte)));
    default: return null;
  }
};

/** Documentos vencidos de «capturas»: los pagos resueltos hace más de 90 días que aún tienen captura (dos consultas de un solo campo, sin índice nuevo). */
const capturasVencidas = async (ahoraMs, tope) => {
  const tipo = tipoDe('capturas');
  const corte = ts(corteMs(tipo, ahoraMs));
  const [a, b] = await Promise.all([
    getDocs(query(collection(db, 'membresia_pagos'), where('resueltoEn', '<', corte), limit(tope))),
    getDocs(query(collection(db, 'membresia_pagos'), where('aprobadoEn', '<', corte), limit(tope))), // aprobados anteriores a `resueltoEn`
  ]);
  const vistos = new Map();
  for (const s of [...a.docs, ...b.docs]) {
    if (vistos.has(s.id)) continue;
    const d = s.data();
    const pago = { estado: d.estado, captura: d.captura, resueltoEn: aMs(d.resueltoEn) || null, aprobadoEn: aMs(d.aprobadoEn) || null };
    if (capturaVencida(pago, ahoraMs)) vistos.set(s.id, s.ref);
  }
  return [...vistos.values()].slice(0, tope).map((ref) => ({ ref, accion: 'quitarCaptura' }));
};

/** Los documentos de una solicitud de chofer o de vendedor que ya pasó su plazo y todavía conserva `documentos/*` (identidad y dirección). */
const solicitudesConDocumentos = async (tipo, ahoraMs, tope) => {
  const snap = await getDocs(query(consultaDe(tipo, ahoraMs), limit(tope * 3)));
  const grupos = [];
  for (const s of snap.docs) {
    if (grupos.length >= tope) break;
    // Las reglas dejan leer cada documento por su nombre (`documentos/identidad`, `documentos/direccion`), no listar la subcolección.
    const nombres = tipo.id === 'vendedores' ? ['direccion'] : ['identidad', 'direccion'];
    const refs = [];
    for (const n of nombres) { const ref = doc(s.ref, 'documentos', n); if ((await getDoc(ref)).exists()) refs.push(ref); }
    if (refs.length) grupos.push({ id: s.id, refs });
  }
  return grupos;
};

/**
 * Los candidatos de UN lote de `tipo`: `[{ ref, accion: 'borrar' | 'quitarCaptura' }]`; para choferes y vendedores, `[{ refs: [...] , ...}]` agrupados por solicitud.
 * `tope` = máximo de elementos (documentos o solicitudes) del lote.
 */
export const candidatosDe = async (tipoId, ahoraMs, tope) => {
  const tipo = tipoDe(tipoId);
  if (!tipo) throw new Error('Tipo de limpieza desconocido.');
  if (tipo.id === 'capturas') return capturasVencidas(ahoraMs, tope);
  if (tipo.id === 'choferes' || tipo.id === 'vendedores') return (await solicitudesConDocumentos(tipo, ahoraMs, tope)).map((g) => ({ refs: g.refs, accion: 'borrar' }));
  const snap = await getDocs(query(consultaDe(tipo, ahoraMs), limit(tope)));
  return snap.docs.map((d) => ({ ref: d.ref, accion: 'borrar' }));
};

/**
 * Cuenta lo vencido de un tipo SIN mostrar ningún dato: `count()` del servidor donde se puede (pagos, constancias, pedidos, reportes, historial);
 * en capturas y documentos hay que leer lo vencido (pocos) porque un campo que falta no se puede contar. Devuelve un número.
 */
export const contarDeTipo = async (tipoId, ahoraMs) => {
  const tipo = tipoDe(tipoId);
  if (!tipo) throw new Error('Tipo de limpieza desconocido.');
  if (tipo.id === 'capturas') return (await capturasVencidas(ahoraMs, 1000)).length;
  if (tipo.id === 'choferes' || tipo.id === 'vendedores') return (await solicitudesConDocumentos(tipo, ahoraMs, 1000)).length;
  const r = await getCountFromServer(consultaDe(tipo, ahoraMs));
  return r.data().count;
};

/** Cuenta todos los tipos: `[{ id, cantidad, error }]` (un tipo que falla no tumba a los demás). `soloLivianos` salta las capturas, que obligan a leer pagos con foto. */
export const contarVencidos = async (ahoraMs = Date.now(), { soloLivianos = false } = {}) => {
  return Promise.all(TIPOS.filter((t) => !(soloLivianos && t.pesada)).map(async (t) => {
    try { return { id: t.id, cantidad: await contarDeTipo(t.id, ahoraMs), error: null }; } catch (e) { console.error(`Error contando «${t.id}»:`, e); return { id: t.id, cantidad: null, error: e }; }
  }));
};

/** Borra UN lote (ya con sus candidatos) en una transacción con su entrada `limpieza_vencidos`. Devuelve cuántos elementos tocó. */
export const borrarLote = async (tipoId, candidatos) => {
  const tipo = tipoDe(tipoId);
  const n = candidatos.length;
  if (!tipo || n === 0) return 0;
  await ejecutarConAuditoria(async (tx) => {
    for (const c of candidatos) {
      if (c.accion === 'quitarCaptura') tx.update(c.ref, { captura: deleteField() });
      else for (const r of c.refs ?? [c.ref]) tx.delete(r);
    }
    // `uidAfectado` va VACÍO: el lote toca datos de muchos vecinos (las reglas lo exigen). `ruta` = la colección limpiada.
    return { valor: n, entrada: { accion: 'limpieza_vencidos', ruta: tipo.ruta, uidAfectado: '', resumen: resumenDe('limpieza_vencidos', { tipo: tipo.resumen, borrados: n }) } };
  });
  return n;
};

/**
 * Borra todo lo vencido de un tipo, en lotes de a lo sumo `maxPorLoteDe(tipo)`; cada lote es una transacción con su entrada.
 * Si un lote falla, **se detiene** y lanza `ErrorLimpieza` con lo que ya se había borrado (los lotes anteriores quedan hechos y anotados).
 * `alAvanzar({ borrados, lotes })` avisa después de cada lote.
 */
export const borrarVencidos = async (tipoId, { ahora = Date.now(), alAvanzar = () => {} } = {}) => {
  const tipo = tipoDe(tipoId);
  if (!tipo) throw new Error('Tipo de limpieza desconocido.');
  let borrados = 0;
  let lotes = 0;
  while (lotes < MAX_LOTES) {
    let candidatos;
    try { candidatos = await candidatosDe(tipoId, ahora, maxPorLoteDe(tipo)); } catch (e) { throw new ErrorLimpieza(e, borrados, lotes); }
    if (candidatos.length === 0) break;
    try { borrados += await borrarLote(tipoId, candidatos); } catch (e) { throw new ErrorLimpieza(e, borrados, lotes); }
    lotes += 1;
    alAvanzar({ borrados, lotes });
  }
  return { borrados, lotes };
};

export { resumenDeLote };
