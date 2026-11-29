package com.cruceelmilagro.app.data.auth

/**
 * Lógica pura del ingreso con Google y del perfil inicial (spec 026; contrato en `026/plan-seguridad.md` y en las reglas).
 * Sin Android: se prueba en JVM. Las reglas no explican un rechazo, así que la app valida **antes** con los mismos límites.
 */
object PerfilInicialLogica {
    const val NOMBRE_MIN = 2
    const val NOMBRE_MAX = 80
    const val DNI_DIGITOS = 8

    /** Versión del aviso de privacidad que se acepta (entero; equivale a `v1-2026-11`). */
    const val AVISO_VERSION = 1

    enum class Campo { NOMBRE, DNI, TELEFONO, AVISO }
    enum class Motivo { VACIO, MUY_CORTO, MUY_LARGO, FORMATO, SIN_MARCAR }

    /** Datos ya recortados y listos para escribir; [errores] vacío = se puede enviar. */
    data class Resultado(
        val nombre: String,
        val dni: String,
        val telefono: String,
        val errores: Map<Campo, Motivo>
    ) {
        val valido: Boolean get() = errores.isEmpty()
    }

    private fun esSeparador(c: Char) = c.isWhitespace() || c == '-' || c == '.'

    /** «Ana   María  » → «Ana María» (los espacios repetidos y los de los bordes sobran). */
    fun limpiarNombre(texto: String): String = texto.trim().replace(Regex("\\s+"), " ")

    /** Quita espacios, guiones y puntos (se pega «999 999 999»), y un «+51» inicial del celular. */
    fun limpiarNumero(texto: String, quitarPrefijoPeru: Boolean = false): String {
        var t = texto.trim()
        if (quitarPrefijoPeru && t.startsWith("+51")) t = t.removePrefix("+51")
        return t.filterNot(::esSeparador)
    }

    private fun soloDigitos(t: String) = t.isNotEmpty() && t.all { it in '0'..'9' }

    fun validar(nombre: String, dni: String, telefono: String, avisoMarcado: Boolean): Resultado {
        val n = limpiarNombre(nombre)
        val d = limpiarNumero(dni)
        val t = limpiarNumero(telefono, quitarPrefijoPeru = true)
        val errores = linkedMapOf<Campo, Motivo>()
        val largo = n.codePointCount(0, n.length)
        when {
            n.isEmpty() -> errores[Campo.NOMBRE] = Motivo.VACIO
            largo < NOMBRE_MIN -> errores[Campo.NOMBRE] = Motivo.MUY_CORTO
            largo > NOMBRE_MAX -> errores[Campo.NOMBRE] = Motivo.MUY_LARGO
        }
        when {
            d.isEmpty() -> errores[Campo.DNI] = Motivo.VACIO
            !(d.length == DNI_DIGITOS && soloDigitos(d)) -> errores[Campo.DNI] = Motivo.FORMATO
        }
        when {
            t.isEmpty() -> errores[Campo.TELEFONO] = Motivo.VACIO
            !esTelefonoValido(t) -> errores[Campo.TELEFONO] = Motivo.FORMATO
        }
        if (!avisoMarcado) errores[Campo.AVISO] = Motivo.SIN_MARCAR
        return Resultado(n, d, t, errores)
    }

    /** Celular de Perú declarado: 9 dígitos que empiezan por 9 (`^9[0-9]{8}$`, como las reglas). */
    fun esTelefonoValido(t: String): Boolean = t.length == 9 && t[0] == '9' && soloDigitos(t)

    /** Para `EditarPerfilFragment`: el teléfono de un perfil ya creado se valida igual. Devuelve el número limpio o `null`. */
    fun telefonoONulo(texto: String): String? = limpiarNumero(texto, quitarPrefijoPeru = true).takeIf(::esTelefonoValido)
}

/** Lo que puede salir mal al ingresar con Google (cada uno tiene su texto en `strings.xml`, prefijo `ingreso_`). */
enum class ErrorIngreso {
    /** Cerró el selector: no es un error, se dice sin rojo. */
    CANCELADO,
    SIN_RED,
    /** El teléfono no tiene ninguna cuenta de Google. */
    SIN_CUENTA_GOOGLE,
    /** Falta Google Play Services o está desactualizado. */
    SIN_PLAY_SERVICES,
    /** El `google-services.json` no trae el cliente web (`default_web_client_id`): el botón no se puede usar. */
    SIN_CONFIGURAR,
    /** Fallo de Firebase o del token. */
    FALLO
}

/** ¿Qué hacer con la cuenta que acaba de entrar, según lo que se leyó de `users/{uid}`? */
enum class DecisionPerfil {
    /** Existe: entra a la app (la comprobación de «suspendida» la sigue haciendo `MainActivity`). */
    ENTRAR,
    /** El **servidor** dice que no existe: hay que completar el perfil. */
    COMPLETAR_PERFIL,
    /** La lectura vino de la caché y dice que no existe: no se decide (puede estar desactualizada) hasta que llegue el servidor. */
    ESPERAR;

    companion object {
        fun de(existe: Boolean, vieneDeCache: Boolean): DecisionPerfil = when {
            existe -> ENTRAR
            vieneDeCache -> ESPERAR
            else -> COMPLETAR_PERFIL
        }
    }
}
