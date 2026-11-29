// Spec 030 · lo que se lee del registro, ya interpretado, y los filtros del «Historial de acciones». Módulo PURO.
import { aMs } from '../membresia/vigencia.js';
import { CODIGOS_ACCION } from './acciones.js';

export const PAGINA_AUDITORIA = 20;

const texto = (v) => (typeof v === 'string' ? v : '');

/** `auditoria/{id}` → objeto plano con la hora (`en`) en milisegundos. Tolerante con lo que falte. */
export const entradaDeAuditoria = (id, data) => {
  const d = data ?? {};
  return { id, adminUid: texto(d.adminUid), accion: texto(d.accion), ruta: texto(d.ruta), uidAfectado: texto(d.uidAfectado), resumen: texto(d.resumen), en: aMs(d.en) };
};

/** `{ admin, accion }` (`'todos'` = sin filtro) → `{ donde, orden, indice }`; siempre `en` descendente. */
export const filtrosDe = ({ admin = 'todos', accion = 'todas' } = {}) => {
  const donde = [];
  const campos = [];
  if (typeof admin === 'string' && admin !== '' && admin !== 'todos') { donde.push(['adminUid', admin]); campos.push('adminUid'); }
  if (CODIGOS_ACCION.includes(accion)) { donde.push(['accion', accion]); campos.push('accion'); }
  return { donde, orden: ['en', 'desc'], indice: campos.length ? `${campos.join(' + ')} + en` : null };
};

/** Qué documento tocó la acción, en lenguaje simple, a partir de su `ruta` (sin el id completo). */
export const rutaEnLenguajeSimple = (ruta) => {
  const r = texto(ruta);
  const corto = (id) => (id.length > 10 ? `${id.slice(0, 8)}…` : id);
  const [col, id = ''] = r.split('/');
  const mapa = {
    solicitudes_chofer: 'Solicitud de chofer', solicitudes_vendedor: 'Solicitud de vendedor', membresia_pagos: 'Pago de membresía',
    users: 'Vecino', dnis: 'DNI', publicaciones: 'Publicación', productos: 'Producto', noticias: 'Noticia', reportes_app: 'Reporte de la app',
    reportes: 'Denuncia', appConfig: 'Configuración', membresia_cobro: 'Cobro de la membresía', auditoria: 'Registro', consentimientos: 'Consentimiento',
  };
  const nombre = mapa[col] ?? (col || 'Documento');
  return id && col !== 'dnis' ? `${nombre} (${corto(id)})` : nombre;
};

/** Texto del administrador: su nombre si se pudo leer de `users/{uid}`, si no los 8 primeros caracteres del uid. */
export const nombreDeAdmin = (adminUid, nombres = {}) => (nombres[adminUid] ? nombres[adminUid] : `${texto(adminUid).slice(0, 8) || 'desconocido'}${adminUid && adminUid.length > 8 ? '…' : ''}`);

/** Administradores distintos que aparecen en una lista de entradas (para el selector), en orden de aparición. */
export const administradoresDe = (entradas) => [...new Set(entradas.map((e) => e.adminUid).filter(Boolean))];
