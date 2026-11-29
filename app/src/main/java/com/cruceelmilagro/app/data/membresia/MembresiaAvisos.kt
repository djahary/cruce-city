package com.cruceelmilagro.app.data.membresia

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * Avisos de vencimiento a 7 y 3 días SIN servidor (spec 023 T3.2, contrato §9): los crea la propia app en la bandeja del usuario,
 * al abrirse y una vez al día en segundo plano. El id lleva el vencimiento efectivo (`venc7_{rol}_{ms}`), así que cada aviso se
 * crea una sola vez: si ya existe, la escritura falla y significa «ya avisado». Tras renovar cambia el vencimiento y vuelve a avisar.
 */
object MembresiaAvisos {

    /** Lee la configuración y el perfil (2 lecturas) y crea los avisos que toquen. Devuelve los ids creados. */
    suspend fun comprobar(db: FirebaseFirestore, auth: FirebaseAuth, ahoraMs: Long = System.currentTimeMillis()): List<String> {
        val uid = auth.currentUser?.uid ?: return emptyList()
        val cfgDoc = try { db.collection("appConfig").document("membresia").get().await() } catch (e: Exception) { return emptyList() }
        if (!cfgDoc.exists()) return emptyList()
        val config = MembresiaConfig(
            habilitada = cfgDoc.getBoolean("habilitada") == true,
            cobroDesdeMs = cfgDoc.getTimestamp("cobroDesde")?.toDate()?.time ?: 0L,
            precioTienda = cfgDoc.getDouble("precioTienda") ?: 0.0,
            precioTaxi = cfgDoc.getDouble("precioTaxi") ?: 0.0,
            graciaDias = (cfgDoc.getLong("graciaDias") ?: 0L).toInt()
        )
        if (!config.habilitada) return emptyList()
        val perfil = try { db.collection("users").document(uid).get().await() } catch (e: Exception) { return emptyList() }

        val creados = mutableListOf<String>()
        for (rol in RolMembresia.values()) {
            val tieneRol = if (rol == RolMembresia.TIENDA) perfil.getBoolean("esVendedor") == true else perfil.getBoolean("esChofer") == true
            if (!tieneRol) continue
            val venceMs = perfil.getTimestamp(rol.campo)?.toDate()?.time ?: 0L
            val efectivo = MembresiaLogica.efectivoMs(config, venceMs)
            for (dias in MembresiaLogica.avisosPendientes(config, venceMs, ahoraMs)) {
                val id = MembresiaLogica.idAviso(dias, rol, efectivo)
                val dias_ = MembresiaLogica.diasHasta(efectivo, ahoraMs)
                val cuando = when {
                    dias_ <= 0 -> "hoy"
                    dias_ == 1 -> "mañana"
                    else -> "en $dias_ días"
                }
                // Contenido fijo exigido por las reglas: { titulo, descripcion, timestamp, tipo: 'membresia', leida: false }
                val datos = mapOf(
                    "titulo" to "Tu membresía vence $cuando",
                    "descripcion" to "La membresía de ${if (rol == RolMembresia.TIENDA) "tu tienda" else "iTaxi"} vence el " +
                        "${MembresiaLogica.fechaLarga(efectivo)}. Renueva ahora para no perder visibilidad.",
                    "timestamp" to ahoraMs,
                    "tipo" to "membresia",
                    "leida" to false
                )
                try {
                    db.collection("users").document(uid).collection("notificaciones").document(id).set(datos).await()
                    creados += id
                } catch (e: Exception) {
                    // Ya existe (el segundo intento falla por reglas) = ya avisado; o sin red: se reintenta en la próxima comprobación
                }
            }
        }
        return creados
    }

    private const val TRABAJO = "membresia_avisos_diarios"

    /** Programa la comprobación periódica de 24 h (una sola, aunque se llame en cada arranque). */
    fun programarDiaria(context: Context) {
        val peticion = PeriodicWorkRequestBuilder<AvisosMembresiaWorker>(24, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(TRABAJO, ExistingPeriodicWorkPolicy.KEEP, peticion)
    }
}

/** Tarea periódica: crea los avisos de vencimiento aunque la app no se haya abierto ese día. */
class AvisosMembresiaWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        MembresiaAvisos.comprobar(FirebaseFirestore.getInstance(), FirebaseAuth.getInstance())
        return Result.success()
    }
}
