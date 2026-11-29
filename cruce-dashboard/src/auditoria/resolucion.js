// Spec 031 (contrato de Seguridad: sdd/specs/031-limpieza-de-datos-vencidos/plan-seguridad.md §2; decisión 0029, punto 1.3).
// Módulo PURO: qué campos de «fecha de resolución» escribe el panel. Las reglas cuentan los plazos de borrado desde `resueltoEn`:
//  · pago (`membresia_pagos`) aprobado o rechazado → `resueltoEn` (90 días la captura de Yape, 5 años el pago anonimizado);
//  · solicitud de chofer o de vendedor rechazada, o rol dado de baja (`estado: 'Baja'`) → `resueltoEn` (30 días los documentos y la dirección).
// `marca` es la hora del SERVIDOR (`serverTimestamp()`): las reglas la comparan con `request.time`, nunca con el reloj del panel.
// En el paso A los campos son opcionales; en el paso B son obligatorios.

export const ESTADO_BAJA = 'Baja';
export const ESTADOS_QUE_RESUELVEN = ['rechazado', ESTADO_BAJA.toLowerCase()];

/** ¿Este estado de solicitud la deja «resuelta» (rechazada o dada de baja)? Sin importar mayúsculas, como las reglas. */
export const resuelveSolicitud = (estado) => ESTADOS_QUE_RESUELVEN.includes(String(estado ?? '').toLowerCase());

/** Campos de una solicitud de chofer o de vendedor al pasar a `estado`: con `resueltoEn` si es Rechazado o Baja; con «Aprobado» u otro, solo el estado. */
export const camposDeSolicitud = (estado, marca) => (resuelveSolicitud(estado) ? { estado, resueltoEn: marca } : { estado });

/** Campos de un pago que el administrador resuelve (Aprobado o Rechazado): los suyos más `resueltoEn`. */
export const camposDePagoResuelto = (campos, marca) => {
  if (!['Aprobado', 'Rechazado'].includes(campos?.estado)) throw new Error('Un pago solo se resuelve como Aprobado o Rechazado.');
  return { ...campos, resueltoEn: marca };
};

/** Rol (`esChofer` o `esVendedor`) → colección de su solicitud (el id del documento es el uid del vecino). */
export const COLECCION_DE_SOLICITUD_POR_ROL = { esChofer: 'solicitudes_chofer', esVendedor: 'solicitudes_vendedor' };

/**
 * Dar de baja un rol: qué cambia en el perfil y en su solicitud. `solicitud` = datos actuales de la solicitud (o null si no existe).
 * Si la solicitud no existe o ya está rechazada/en baja, no se toca (conserva su fecha original de resolución).
 * Devuelve `{ perfil: { [rol]: false }, solicitud: { estado: 'Baja', resueltoEn } | null }`.
 */
export const planDeBajaDeRol = (rol, solicitud, marca) => {
  if (!COLECCION_DE_SOLICITUD_POR_ROL[rol]) throw new Error('Rol desconocido.');
  const yaResuelta = !solicitud || resuelveSolicitud(solicitud.estado);
  return { perfil: { [rol]: false }, solicitud: yaResuelta ? null : camposDeSolicitud(ESTADO_BAJA, marca) };
};
