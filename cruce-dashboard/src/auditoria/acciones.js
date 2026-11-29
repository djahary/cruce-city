// Spec 030 · lista CERRADA de acciones de los administradores que dejan una entrada en `auditoria` (contrato de Seguridad:
// sdd/specs/030-registro-de-acciones-de-admins/plan-seguridad.md §3; son 22 desde la spec 031: se añade `limpieza_vencidos`). Módulo PURO.
// Una prueba compara esta lista con la de las reglas candidatas (`accionesAuditoria()`).

export const ACCIONES = [
  { codigo: 'solicitud_chofer_aprobada', etiqueta: 'Solicitud de chofer aprobada', grupo: 'Solicitudes' },
  { codigo: 'solicitud_chofer_rechazada', etiqueta: 'Solicitud de chofer rechazada', grupo: 'Solicitudes' },
  { codigo: 'solicitud_vendedor_aprobada', etiqueta: 'Solicitud de vendedor aprobada', grupo: 'Solicitudes' },
  { codigo: 'solicitud_vendedor_rechazada', etiqueta: 'Solicitud de vendedor rechazada', grupo: 'Solicitudes' },
  { codigo: 'pago_aprobado', etiqueta: 'Pago de membresía aprobado', grupo: 'Pagos' },
  { codigo: 'pago_rechazado', etiqueta: 'Pago de membresía rechazado', grupo: 'Pagos' },
  { codigo: 'pago_borrado', etiqueta: 'Pago borrado', grupo: 'Pagos' },
  { codigo: 'cuenta_suspendida', etiqueta: 'Cuenta suspendida', grupo: 'Cuentas' },
  { codigo: 'cuenta_reactivada', etiqueta: 'Cuenta reactivada', grupo: 'Cuentas' },
  { codigo: 'rol_cambiado', etiqueta: 'Rol cambiado a mano', grupo: 'Cuentas' },
  { codigo: 'telefono_corregido', etiqueta: 'Teléfono corregido', grupo: 'Cuentas' },
  { codigo: 'dni_liberado', etiqueta: 'DNI liberado', grupo: 'Cuentas' },
  { codigo: 'baja_revertida', etiqueta: 'Baja revertida', grupo: 'Cuentas' },
  { codigo: 'baja_completada', etiqueta: 'Baja de cuenta completada', grupo: 'Cuentas' },
  { codigo: 'membresia_ajustada', etiqueta: 'Membresía ajustada', grupo: 'Membresías' },
  { codigo: 'membresia_config_cambiada', etiqueta: 'Configuración de la membresía cambiada', grupo: 'Membresías' },
  { codigo: 'contenido_borrado', etiqueta: 'Contenido borrado', grupo: 'Contenido' },
  { codigo: 'reporte_resuelto', etiqueta: 'Reporte de problema resuelto', grupo: 'Reportes' },
  { codigo: 'version_publicada', etiqueta: 'Versión de la app publicada', grupo: 'Versiones' },
  { codigo: 'auditoria_borrada', etiqueta: 'Entradas del registro borradas', grupo: 'Registro y privacidad' },
  { codigo: 'consentimiento_borrado', etiqueta: 'Constancia de consentimiento borrada', grupo: 'Registro y privacidad' },
  { codigo: 'limpieza_vencidos', etiqueta: 'Limpieza de datos vencidos', grupo: 'Registro y privacidad' },
];

export const CODIGOS_ACCION = ACCIONES.map((a) => a.codigo);

/** Nombre en español de una acción; un código que no es de la lista se muestra como «Acción desconocida». */
export const etiquetaDeAccion = (codigo) => ACCIONES.find((a) => a.codigo === codigo)?.etiqueta ?? 'Acción desconocida';

/** Grupo de una acción (para agrupar el selector y la insignia), o «Otras». */
export const grupoDeAccion = (codigo) => ACCIONES.find((a) => a.codigo === codigo)?.grupo ?? 'Otras';

/** Acciones agrupadas para el selector: `[{ grupo, acciones: [...] }]` en el orden de la lista. */
export const accionesPorGrupo = () => {
  const grupos = [];
  for (const a of ACCIONES) {
    let g = grupos.find((x) => x.grupo === a.grupo);
    if (!g) { g = { grupo: a.grupo, acciones: [] }; grupos.push(g); }
    g.acciones.push(a);
  }
  return grupos;
};
