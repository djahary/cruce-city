package com.mypk2.myapplication.data

import java.text.Collator
import java.util.Locale

/**
 * Orden en pantalla del Directorio (spec 018): no hay campo `orden` en Firestore, cada cliente ordena.
 * Autoridades por `cargo`; líderes por `calle` y luego `nombreApellido`. Sin distinguir mayúsculas ni tildes.
 */
object DirectorioOrden {
    private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("es-PE")).apply {
        strength = Collator.PRIMARY // ignora mayúsculas y tildes
    }

    fun autoridades(lista: List<Autoridad>): List<Autoridad> =
        lista.sortedWith(
            compareBy<Autoridad, String>(collator) { it.cargo }.thenBy(collator) { it.nombreApellido }
        )

    fun lideres(lista: List<LiderCalle>): List<LiderCalle> =
        lista.sortedWith(
            compareBy<LiderCalle, String>(collator) { it.calle }.thenBy(collator) { it.nombreApellido }
        )
}
