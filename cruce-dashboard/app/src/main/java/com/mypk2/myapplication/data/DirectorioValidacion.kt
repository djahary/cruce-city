package com.mypk2.myapplication.data

/**
 * Validación del Directorio (spec 018, contrato de `plan-admin-movil.md` §2). Sin Android: se prueba con JVM.
 * Es la MISMA regla que usa el panel web. Decisión 0013: no hay teléfono de emergencia, solo estos campos.
 *
 * | Campo                                  | Regla                                                       |
 * |----------------------------------------|-------------------------------------------------------------|
 * | `cargo`, `calle`, `nombreApellido`     | obligatorio, sin espacios sobrantes, 2–80 caracteres        |
 * | `celular` (líderes)                    | obligatorio, 9 dígitos y empieza por 9 (celular de Perú)    |
 * | `celular` (autoridades, decisión 0033) | OPCIONAL: vacío = sin campo; si se escribe, la misma regla  |
 *
 * Cada `validar…` devuelve `null` si el dato sirve, o un mensaje corto en español sencillo para mostrar junto al campo.
 * Se valida el dato ya normalizado ([normalizarTexto], [normalizarTelefono]): lo mismo que se guarda.
 */
object DirectorioValidacion {
    const val TEXTO_MIN = 2
    const val TEXTO_MAX = 80
    const val CELULAR_LARGO = 9

    /** Quita los espacios de los extremos. Es lo que se guarda. */
    fun normalizarTexto(valor: String): String = valor.trim()

    /** Quita espacios y guiones: "987 654-321" → "987654321". */
    fun normalizarTelefono(valor: String): String = valor.filterNot { it.isWhitespace() || it == '-' }

    /**
     * Valida un texto obligatorio de 2 a 80 caracteres.
     * @param etiqueta cómo se nombra el campo en el mensaje, con artículo: "el cargo", "la calle", "el nombre".
     */
    fun validarNombre(valor: String, etiqueta: String): String? {
        val v = normalizarTexto(valor)
        return when {
            v.isEmpty() -> "Escribe $etiqueta."
            v.length < TEXTO_MIN -> "Escribe al menos $TEXTO_MIN letras."
            v.length > TEXTO_MAX -> "Máximo $TEXTO_MAX caracteres."
            else -> null
        }
    }

    /** Celular opcional de una autoridad (decisión 0033): vacío sirve (no se guarda el campo); si se escribe, mismas reglas que el de un líder. */
    fun validarCelularOpcional(valor: String): String? =
        if (normalizarTelefono(valor).isEmpty()) null else validarCelular(valor)

    /**
     * Datos de una autoridad para ESCRIBIR: `cargo` y `nombreApellido` siempre; `celular` solo si no está vacío
     * (nunca se guarda ""; las reglas exigen 9 dígitos si el campo viene).
     */
    fun datosAutoridad(cargo: String, nombreApellido: String, celular: String): Map<String, String> {
        val tel = normalizarTelefono(celular)
        return buildMap {
            put("cargo", normalizarTexto(cargo))
            put("nombreApellido", normalizarTexto(nombreApellido))
            if (tel.isNotEmpty()) put("celular", tel)
        }
    }

    /** Valida un celular de Perú: 9 dígitos que empiezan por 9 (se ignoran espacios y guiones). */
    fun validarCelular(valor: String): String? {
        val v = normalizarTelefono(valor)
        return when {
            v.isEmpty() -> "Escribe el celular."
            !v.all { it in '0'..'9' } -> "Usa solo números."
            v.length != CELULAR_LARGO -> "El celular tiene $CELULAR_LARGO números."
            v.first() != '9' -> "El celular empieza con 9."
            else -> null
        }
    }
}
