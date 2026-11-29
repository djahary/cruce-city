package com.cruceelmilagro.app.data.solicitudes

/**
 * Lógica pura de la dirección en las solicitudes de chofer y de vendedor (spec 027; contrato en `027/plan-seguridad.md`) y del estado
 * de la solicitud de vendedor (adenda 0026 punto 13). Sin Android: se prueba en JVM. Las reglas no explican un rechazo, así que la
 * app valida **antes** con los mismos límites.
 */
object DireccionLogica {
    const val DIRECCION_MIN = 10
    const val DIRECCION_MAX = 150
    const val REFERENCIA_MAX = 100

    enum class ResultadoDireccion { OK, VACIA, CORTA, LARGA }
    enum class ResultadoReferencia { OK, LARGA }

    /** «  Jr. Grau   123,  Mz B  » → «Jr. Grau 123, Mz B»: se recortan los bordes y se juntan los espacios repetidos. */
    fun limpiar(texto: String): String = texto.trim().replace(Regex("\\s+"), " ")

    private fun largo(t: String) = t.codePointCount(0, t.length)

    /** 10–150 caracteres (contados como las reglas, por carácter y no por unidad UTF-16). No se busca un teléfono: una dirección lleva números. */
    fun validarDireccion(texto: String): ResultadoDireccion {
        val t = limpiar(texto)
        return when {
            t.isEmpty() -> ResultadoDireccion.VACIA
            largo(t) < DIRECCION_MIN -> ResultadoDireccion.CORTA
            largo(t) > DIRECCION_MAX -> ResultadoDireccion.LARGA
            else -> ResultadoDireccion.OK
        }
    }

    /** Opcional: vacía vale; hasta 100. */
    fun validarReferencia(texto: String): ResultadoReferencia =
        if (largo(limpiar(texto)) > REFERENCIA_MAX) ResultadoReferencia.LARGA else ResultadoReferencia.OK

    /** Lo que se escribe en `documentos/direccion`: **exactamente** estos dos campos (la referencia va aunque esté vacía). */
    fun documento(direccion: String, referencia: String): Map<String, String> =
        mapOf("direccion" to limpiar(direccion), "referencia" to limpiar(referencia))

    /** Estado de la dirección de una solicitud **pendiente**, tal como lo ve el vecino. */
    enum class EstadoDireccion {
        /** Solicitud antigua sin `documentos/direccion` (o con el campo vacío): hay que completarla. */
        FALTA,
        /** Está escrita y aún no la verificó un encargado: el vecino puede corregirla. */
        EN_VERIFICACION,
        /** La verificó un administrador: el vecino ya no la edita. */
        VERIFICADA
    }

    /** [existe]: ¿hay `documentos/direccion`? [direccion]: su texto; [verificadaPor]: lo escribe solo el admin. */
    fun estadoDeLaDireccion(existe: Boolean, direccion: String?, verificadaPor: String?): EstadoDireccion = when {
        !existe || direccion.isNullOrBlank() -> EstadoDireccion.FALTA
        !verificadaPor.isNullOrBlank() -> EstadoDireccion.VERIFICADA
        else -> EstadoDireccion.EN_VERIFICACION
    }
}

/** Qué mostrar en la pantalla de solicitud de vendedor (adenda 0026 punto 13: aprobar ya no borra la solicitud, queda en `Aprobado`). */
object EstadoSolicitudVendedor {
    enum class Pantalla {
        /** No hay solicitud (también tras un rechazo, que sigue borrándola): el formulario. */
        FORMULARIO,
        /** «Tu solicitud está en revisión» (con «Completar la dirección» si falta). */
        EN_REVISION,
        /** El perfil ya es de vendedor autorizado. */
        YA_ES_VENDEDOR,
        /** La solicitud está aprobada pero el perfil aún no trae `esVendedor` (caso transitorio). */
        APROBADA
    }

    /** [estado] sin distinguir mayúsculas (`PENDIENTE`, `Aprobado`…). Un estado desconocido **nunca** devuelve el formulario: no se reenvía encima. */
    fun decidir(existe: Boolean, estado: String?, esVendedor: Boolean): Pantalla = when {
        esVendedor -> Pantalla.YA_ES_VENDEDOR
        !existe -> Pantalla.FORMULARIO
        estado?.trim()?.equals("aprobado", ignoreCase = true) == true -> Pantalla.APROBADA
        else -> Pantalla.EN_REVISION
    }
}
