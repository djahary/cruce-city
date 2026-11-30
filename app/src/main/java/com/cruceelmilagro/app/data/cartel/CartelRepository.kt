package com.cruceelmilagro.app.data.cartel

import android.content.Context
import com.cruceelmilagro.app.data.model.Cartel
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Date
import kotlinx.coroutines.tasks.await

/**
 * Lee los carteles de Inicio (decisión 0034). Una sola consulta con un solo campo (`hasta` posterior a ahora: no necesita índice compuesto); el resto
 * (activo, desde, imagen) lo filtra [SeleccionCarteles]. **Sin conexión, sin permiso o con un cartel mal formado: lista vacía, sin error ni hueco.**
 */
class CartelRepository(private val db: FirebaseFirestore) {
    suspend fun vigentes(ahoraMs: Long): List<Cartel> = try {
        db.collection("carteles")
            .whereGreaterThan("hasta", Timestamp(Date(ahoraMs)))
            .get().await()
            .documents.mapNotNull { Cartel.fromDocument(it) }
    } catch (e: Exception) {
        emptyList()
    }
}

/** Qué día se le mostró a este teléfono cada cartel (una vez al día por cartel). Guarda solo ids y días; se limpia lo que ya no existe. */
class CartelesVistos(contexto: Context) {
    private val prefs = contexto.getSharedPreferences("carteles_vistos", Context.MODE_PRIVATE)

    fun mapa(): Map<String, String> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

    fun marcar(carteles: List<Cartel>, dia: String) {
        prefs.edit().apply { carteles.forEach { putString(it.id, dia) } }.apply()
    }
}
