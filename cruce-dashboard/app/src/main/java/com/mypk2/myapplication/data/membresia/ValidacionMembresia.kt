package com.mypk2.myapplication.data.membresia

/**
 * Validación de lo que escribe el administrador (spec 023). Sin Android: se prueba con JVM. Copia de
 * `cruce-dashboard/src/membresia/validacion.js`; mismas reglas que `firestore.rules`: operación de 8 dígitos como TEXTO,
 * código `CC-XXXXX`, QR y captura ≤ 300 000 caracteres. «Sin números de teléfono en ningún lado»: ningún texto libre puede
 * llevar 9 o más dígitos seguidos.
 */
object ValidacionMembresia {
    const val NOMBRE_MIN = 2
    const val NOMBRE_MAX = 80
    const val INSTRUCCIONES_MAX = 500
    const val MOTIVO_MIN = 3
    const val MOTIVO_MAX = 200
    const val DIAS_MAX = 365
    const val PRECIO_MAX = 9999.99
    const val DURACION_MIN = 1
    const val DURACION_MAX = 365
    const val GRACIA_MAX = 30
    const val DIAS_GRATIS_MAX = 90

    /** Resultado de validar: o trae el valor, o los errores por campo (para mostrarlos junto al campo). */
    data class Resultado<T>(val valor: T?, val errores: Map<String, String>) {
        val ok: Boolean get() = valor != null
    }

    data class ConfigValida(val config: MembresiaConfig, val cobro: MembresiaCobro)
    data class AjusteValido(val dias: Int, val motivo: String)

    /** Campos del formulario de configuración, tal como salen de los campos de texto. */
    data class FormularioConfig(
        val habilitada: Boolean,
        val cobroDesde: String,
        val precioTienda: String,
        val precioTaxi: String,
        val duracionDias: String,
        val graciaDias: String,
        val diasGratisNuevas: String,
        val beneficiario: String,
        val instrucciones: String,
        val qrYape: String,
    )

    private val RE_NO_TELEFONO = Regex("\\d{9,}")
    private val RE_SEPARADORES = Regex("[\\s-]")
    private val RE_OPERACION = Regex("^[0-9]{8}$")
    private val RE_CODIGO = Regex("^CC-[A-Z0-9]{5}$")

    /** `true` si el texto NO contiene un número de teléfono (9 o más dígitos seguidos, ignorando espacios y guiones). */
    fun sinTelefono(texto: String?): Boolean = !RE_NO_TELEFONO.containsMatchIn(texto.orEmpty().replace(RE_SEPARADORES, ""))

    /** Operación de Yape: exactamente 8 dígitos, como texto (conserva los ceros a la izquierda). */
    fun validarOperacion(v: String?): Boolean = v != null && RE_OPERACION.matches(v)

    /** Código de referencia: `CC-` + 5 mayúsculas o dígitos. */
    fun validarCodigo(v: String?): Boolean = v != null && RE_CODIGO.matches(v)

    private fun mayuscula(s: String) = s.replaceFirstChar { it.uppercase() }

    private fun textoEntre(valor: String?, nombre: String, min: Int, max: Int): Resultado<String> {
        val t = valor.orEmpty().trim()
        return when {
            t.isEmpty() -> Resultado(null, mapOf("" to "Escribe $nombre."))
            t.length < min -> Resultado(null, mapOf("" to "${mayuscula(nombre)} debe tener al menos $min letras."))
            t.length > max -> Resultado(null, mapOf("" to "${mayuscula(nombre)} no puede pasar de $max letras."))
            else -> Resultado(t, emptyMap())
        }
    }

    private fun Resultado<*>.mensaje(): String = errores[""].orEmpty()

    /** Motivo de un rechazo o de un ajuste: 3 a 200 caracteres, sin teléfonos. */
    fun validarMotivo(valor: String?): Resultado<String> {
        val r = textoEntre(valor, "el motivo", MOTIVO_MIN, MOTIVO_MAX)
        if (r.ok && !sinTelefono(r.valor)) return Resultado(null, mapOf("" to "No escribas números de teléfono en el motivo."))
        return r
    }

    private val RE_NUMERO = Regex("^\\d+(\\.\\d+)?$")
    private val RE_MUCHOS_DECIMALES = Regex("\\.\\d{3,}$")

    /** Número con hasta 2 decimales; acepta coma. */
    private fun numero(valor: String?, nombre: String, min: Double, max: Double, decimales: Boolean): Resultado<Double> {
        val t = valor.orEmpty().trim().replace(',', '.')
        val n = mayuscula(nombre)
        if (t.isEmpty()) return Resultado(null, mapOf("" to "Escribe $nombre."))
        if (!RE_NUMERO.matches(t)) return Resultado(null, mapOf("" to "$n debe ser un número."))
        val x = t.toDouble()
        if (!decimales && x != Math.floor(x)) return Resultado(null, mapOf("" to "$n debe ser un número entero."))
        if (decimales && RE_MUCHOS_DECIMALES.containsMatchIn(t)) return Resultado(null, mapOf("" to "$n admite hasta 2 decimales."))
        if (x < min) return Resultado(null, mapOf("" to "$n no puede ser menor que ${formato(min)}."))
        if (x > max) return Resultado(null, mapOf("" to "$n no puede pasar de ${formato(max)}."))
        return Resultado(x, emptyMap())
    }

    private fun formato(x: Double): String = if (x == Math.floor(x)) x.toLong().toString() else x.toString()

    /**
     * Formulario de configuración → `appConfig/membresia` + `membresia_cobro/actual`, o los errores por campo
     * (claves: cobroDesde, precioTienda, precioTaxi, duracionDias, graciaDias, diasGratisNuevas, beneficiario, instrucciones, qrYape).
     * `cobroDesde` va como milisegundos (medianoche de Lima); el repositorio lo convierte a `Timestamp`.
     */
    fun validarConfig(f: FormularioConfig): Resultado<ConfigValida> {
        val errores = linkedMapOf<String, String>()
        fun marca(campo: String, r: Resultado<*>) { if (!r.ok) errores[campo] = r.mensaje() }

        val cobroDesde = Vigencia.medianocheLima(f.cobroDesde)
        if (cobroDesde == null) errores["cobroDesde"] = "Elige una fecha de inicio del cobro."
        val pT = numero(f.precioTienda, "el precio de la tienda", 0.0, PRECIO_MAX, true).also { marca("precioTienda", it) }
        val pX = numero(f.precioTaxi, "el precio del taxi", 0.0, PRECIO_MAX, true).also { marca("precioTaxi", it) }
        val dur = numero(f.duracionDias, "la duración", DURACION_MIN.toDouble(), DURACION_MAX.toDouble(), false).also { marca("duracionDias", it) }
        val gra = numero(f.graciaDias, "los días de gracia", 0.0, GRACIA_MAX.toDouble(), false).also { marca("graciaDias", it) }
        val gratis = numero(f.diasGratisNuevas, "los días gratis de las cuentas nuevas", 0.0, DIAS_GRATIS_MAX.toDouble(), false)
            .also { marca("diasGratisNuevas", it) }
        val ben = textoEntre(f.beneficiario, "el nombre del beneficiario", NOMBRE_MIN, NOMBRE_MAX).also { marca("beneficiario", it) }
        if (ben.ok && !sinTelefono(ben.valor)) errores["beneficiario"] = "No escribas números de teléfono. Usa solo el nombre."
        val instr = f.instrucciones.trim()
        if (instr.length > INSTRUCCIONES_MAX) errores["instrucciones"] = "Las instrucciones no pueden pasar de $INSTRUCCIONES_MAX letras."
        else if (!sinTelefono(instr)) errores["instrucciones"] = "No escribas números de teléfono en las instrucciones."

        val qr = sinPrefijoBase64(f.qrYape)
        if (qr.length > TOPE_IMAGEN) errores["qrYape"] = "El QR pesa demasiado. Sube una imagen más pequeña."
        else if (f.habilitada && qr.isEmpty()) errores["qrYape"] = "Sube el QR de Yape antes de encender el cobro."

        if (errores.isNotEmpty()) return Resultado(null, errores)
        return Resultado(
            ConfigValida(
                config = MembresiaConfig(
                    habilitada = f.habilitada,
                    cobroDesde = cobroDesde,
                    precioTienda = pT.valor!!,
                    precioTaxi = pX.valor!!,
                    duracionDias = dur.valor!!.toInt(),
                    graciaDias = gra.valor!!.toInt(),
                    diasGratisNuevas = gratis.valor!!.toInt(),
                ),
                cobro = MembresiaCobro(qr, ben.valor!!, instr),
            ),
            emptyMap(),
        )
    }

    private val RE_DIAS = Regex("^-?\\d+$")

    /** Ajuste manual: días enteros distintos de 0 (−365 a 365) y motivo de 3 a 200 letras. Errores en `dias` y `motivo`. */
    fun validarAjuste(dias: String?, motivo: String?): Resultado<AjusteValido> {
        val errores = linkedMapOf<String, String>()
        val t = dias.orEmpty().trim()
        var n = 0
        if (t.isEmpty()) errores["dias"] = "Escribe cuántos días sumar o restar."
        else if (!RE_DIAS.matches(t)) errores["dias"] = "Los días deben ser un número entero (usa el signo − para restar)."
        else {
            val x = t.toLongOrNull()
            if (x == null || x == 0L) errores["dias"] = if (x == 0L) "Los días no pueden ser 0." else "No puedes ajustar más de $DIAS_MAX días a la vez."
            else if (Math.abs(x) > DIAS_MAX) errores["dias"] = "No puedes ajustar más de $DIAS_MAX días a la vez."
            else n = x.toInt()
        }
        val m = validarMotivo(motivo)
        if (!m.ok) errores["motivo"] = m.mensaje()
        if (errores.isNotEmpty()) return Resultado(null, errores)
        return Resultado(AjusteValido(n, m.valor!!), emptyMap())
    }
}
