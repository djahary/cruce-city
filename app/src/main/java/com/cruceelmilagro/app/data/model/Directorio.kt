package com.cruceelmilagro.app.data.model

data class Autoridad(
    val cargo: String = "",
    val nombreApellido: String = "",
    // Decisión 0033: celular OPCIONAL (no toda autoridad da su número); sin él, la app no muestra nada. 9 dígitos que empiezan con 9, como el de los líderes.
    val celular: String = ""
) {
    /** Hay un celular que se pueda marcar: texto de 9 dígitos que empieza con 9 (lo demás se ignora, como si no existiera). */
    fun tieneCelular(): Boolean = celularValido(celular)

    companion object {
        private val FORMATO = Regex("^9\\d{8}$")
        fun celularValido(c: String?): Boolean = c != null && FORMATO.matches(c.trim())
    }
}

data class LiderCalle(
    val calle: String = "",
    val nombreApellido: String = "",
    val celular: String = ""
)
