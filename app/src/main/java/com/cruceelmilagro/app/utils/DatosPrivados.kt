package com.cruceelmilagro.app.utils

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * Datos personales del propio usuario (spec 010): viven en `users/{uid}/privado/datos` (`dni`, `telefono`), legibles solo por
 * el dueño y el admin. El perfil público `users/{uid}` ya no los tiene. Para contactar a otra persona se usa el teléfono
 * copiado dentro de la operación (pedido o viaje), nunca el perfil del otro.
 */
fun FirebaseFirestore.datosPrivados(uid: String): DocumentReference =
    collection("users").document(uid).collection("privado").document("datos")

/** Teléfono propio (para copiarlo en un pedido o un viaje). Vacío si no hay o no se pudo leer. */
suspend fun FirebaseFirestore.miTelefono(uid: String): String =
    try {
        datosPrivados(uid).get().await().getString("telefono").orEmpty()
    } catch (e: Exception) {
        ""
    }

/**
 * Campo de teléfono propio que se copia al crear o actualizar un pedido (spec 010, opción A): cada parte escribe SOLO el suyo
 * (`telefonoVendedor` el vendedor, `telefonoComprador` el comprador). Vacío si no hay teléfono.
 */
suspend fun FirebaseFirestore.telefonoEnPedido(uid: String, esVendedor: Boolean): Map<String, String> {
    val tel = miTelefono(uid)
    if (tel.isBlank()) return emptyMap()
    return mapOf((if (esVendedor) "telefonoVendedor" else "telefonoComprador") to tel)
}
