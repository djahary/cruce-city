package com.mypk2.myapplication.data.usuarios

/**
 * Spec 028 · cómo se nombra una cuenta a partir de su `uid`. Módulo PURO.
 * Si el perfil ya no existe (la baja se completó) NO se muestra el uid pelado ni un nombre guardado en otro documento: se dice
 * «Cuenta eliminada». Solo se puede afirmar que fue eliminada cuando la lista de perfiles que se miró está COMPLETA (todos los vecinos);
 * con una lista parcial (p. ej. solo las cuentas con rol) un `uid` ausente no prueba nada y se muestra «Vecino».
 */
object NombreDeCuenta {
    const val ELIMINADA = "Cuenta eliminada"
    const val GENERICO = "Vecino"
    const val SIN_NOMBRE = "Vecino sin nombre"

    /**
     * @param nombres `uid → nombre` de los perfiles leídos.
     * @param listaCompleta `true` si `nombres` trae a TODOS los vecinos (entonces un `uid` ausente = cuenta eliminada).
     */
    fun de(uid: String?, nombres: Map<String, String>, listaCompleta: Boolean): String {
        if (uid.isNullOrEmpty()) return GENERICO
        if (!nombres.containsKey(uid)) return if (listaCompleta) ELIMINADA else GENERICO
        return nombres[uid].orEmpty().ifBlank { SIN_NOMBRE }
    }
}
