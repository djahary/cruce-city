package com.mypk2.myapplication.data.auditoria

/**
 * Spec 030 · lista CERRADA de acciones de los administradores que dejan una entrada en `auditoria` (contrato de Seguridad:
 * `sdd/specs/030-registro-de-acciones-de-admins/plan-seguridad.md` §3; son 22 desde la spec 031). Módulo PURO, copia de
 * `cruce-dashboard/src/auditoria/acciones.js`. Una prueba compara esta lista con la de las reglas (`accionesAuditoria()`).
 */
enum class AccionAuditoria(val codigo: String, val etiqueta: String, val grupo: String) {
    SOLICITUD_CHOFER_APROBADA("solicitud_chofer_aprobada", "Solicitud de chofer aprobada", "Solicitudes"),
    SOLICITUD_CHOFER_RECHAZADA("solicitud_chofer_rechazada", "Solicitud de chofer rechazada", "Solicitudes"),
    SOLICITUD_VENDEDOR_APROBADA("solicitud_vendedor_aprobada", "Solicitud de vendedor aprobada", "Solicitudes"),
    SOLICITUD_VENDEDOR_RECHAZADA("solicitud_vendedor_rechazada", "Solicitud de vendedor rechazada", "Solicitudes"),
    PAGO_APROBADO("pago_aprobado", "Pago de membresía aprobado", "Pagos"),
    PAGO_RECHAZADO("pago_rechazado", "Pago de membresía rechazado", "Pagos"),
    PAGO_BORRADO("pago_borrado", "Pago borrado", "Pagos"),
    CUENTA_SUSPENDIDA("cuenta_suspendida", "Cuenta suspendida", "Cuentas"),
    CUENTA_REACTIVADA("cuenta_reactivada", "Cuenta reactivada", "Cuentas"),
    ROL_CAMBIADO("rol_cambiado", "Rol cambiado a mano", "Cuentas"),
    TELEFONO_CORREGIDO("telefono_corregido", "Teléfono corregido", "Cuentas"),
    DNI_LIBERADO("dni_liberado", "DNI liberado", "Cuentas"),
    BAJA_REVERTIDA("baja_revertida", "Baja revertida", "Cuentas"),
    BAJA_COMPLETADA("baja_completada", "Baja de cuenta completada", "Cuentas"),
    MEMBRESIA_AJUSTADA("membresia_ajustada", "Membresía ajustada", "Membresías"),
    MEMBRESIA_CONFIG_CAMBIADA("membresia_config_cambiada", "Configuración de la membresía cambiada", "Membresías"),
    CONTENIDO_BORRADO("contenido_borrado", "Contenido borrado", "Contenido"),
    REPORTE_RESUELTO("reporte_resuelto", "Reporte de problema resuelto", "Reportes"),
    VERSION_PUBLICADA("version_publicada", "Versión de la app publicada", "Versiones"),
    AUDITORIA_BORRADA("auditoria_borrada", "Entradas del registro borradas", "Registro y privacidad"),
    CONSENTIMIENTO_BORRADO("consentimiento_borrado", "Constancia de consentimiento borrada", "Registro y privacidad"),
    /** Spec 031: la 22.ª acción. Un lote de limpieza de datos vencidos (uidAfectado vacío). El móvil NO la ejecuta; solo la muestra en el Historial. */
    LIMPIEZA_VENCIDOS("limpieza_vencidos", "Limpieza de datos vencidos", "Registro y privacidad");

    companion object {
        val codigos: List<String> = entries.map { it.codigo }

        fun deCodigo(codigo: String?): AccionAuditoria? = entries.firstOrNull { it.codigo == codigo }

        /** Nombre en español; un código que no es de la lista se muestra como «Acción desconocida». */
        fun etiquetaDe(codigo: String?): String = deCodigo(codigo)?.etiqueta ?: "Acción desconocida"

        /** Grupo (para agrupar el selector y la insignia), o «Otras». */
        fun grupoDe(codigo: String?): String = deCodigo(codigo)?.grupo ?: "Otras"

        /** Acciones agrupadas para el selector, en el orden de la lista. */
        fun porGrupo(): List<Pair<String, List<AccionAuditoria>>> =
            entries.groupBy { it.grupo }.map { (g, a) -> g to a }
    }
}
