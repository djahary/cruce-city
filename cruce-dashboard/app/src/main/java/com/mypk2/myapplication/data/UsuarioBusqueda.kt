package com.mypk2.myapplication.data

/** Búsqueda de Vecinos (spec 010): el nombre sale del perfil público; el celular y el DNI, de `privado/datos`. */
object UsuarioBusqueda {
    fun coincide(u: Usuario, privado: DatosPrivados?, consulta: String): Boolean {
        val q = consulta.trim()
        if (q.isEmpty()) return true
        return u.nombre.contains(q, ignoreCase = true) ||
            (privado?.telefono?.contains(q) == true) ||
            (privado?.dni?.contains(q) == true)
    }
}
