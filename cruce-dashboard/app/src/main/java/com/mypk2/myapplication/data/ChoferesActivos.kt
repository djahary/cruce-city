package com.mypk2.myapplication.data

/**
 * Lista de choferes activos SIN uid repetido (prompt 46, adenda: `IllegalArgumentException: Key "…" was already used` en la `LazyColumn` de iTaxi
 * cerró la app admin 3 veces en el teléfono del dueño). La clave de la fila es el `uid`, que viene del campo `uid` del documento (o de su id):
 * si dos documentos de `choferes_activos` traen el mismo `uid`, Compose se cae. Aquí se deja UNO por `uid`.
 */
object ChoferesActivos {
    /**
     * Un chofer por `uid`: gana el que trae posición (latitud y longitud); si empatan, el que llegó después en la lista
     * (los documentos no llevan hora de escritura, así que «el más reciente» es el último del snapshot). El orden de salida es el de la primera aparición.
     */
    fun unicos(lista: List<ChoferActivo>): List<ChoferActivo> {
        val porUid = LinkedHashMap<String, ChoferActivo>()
        for (c in lista) {
            val previo = porUid[c.uid]
            if (previo == null || tienePosicion(c) || !tienePosicion(previo)) porUid[c.uid] = c
        }
        return porUid.values.toList()
    }

    private fun tienePosicion(c: ChoferActivo) = c.latitude != null && c.longitude != null
}
