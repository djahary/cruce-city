package com.mypk2.myapplication.data.imagenes

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.mypk2.myapplication.data.SolicitudPublicidad
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.FalloAccion
import com.mypk2.myapplication.data.auditoria.Pedido
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.membresia.MembresiaOperaciones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Spec 022 · lo que el panel móvil lee y escribe de las imágenes fuera del documento principal (subdocumentos `…/imagenes/{id}`).
 * El móvil NO sube fotos (decisión 0027, punto 5): aquí hay (1) PUBLICAR un anuncio, que reparte la foto de la solicitud en `mini` y `1`,
 * (2) EDITAR sin perder la foto subida y quitando los campos viejos con base64, y (3) leer SOLO `mini` para las listas.
 * Todo lo que escribe es UNA transacción (todo o nada, sin cola sin conexión). Ninguna lista lee `imagenes/1…3`.
 */
object ImagenesRepo {
    private const val ESPERA_MS = 20_000L

    private fun imagenDanada() = FalloAccion("imagen", "La imagen de la solicitud está dañada. No se publicó nada.")

    /**
     * Publica un anuncio aprobado en UNA transacción: el principal (sin base64: `imagen` solo si la solicitud trae un enlace `https://`),
     * `imagenes/mini` (generada aquí), `imagenes/1` (la completa de la solicitud, sin prefijo, ≤ 300 000), `imagenesVersion` = [VersionImagen]
     * (la MISMA en el principal y en cada subdocumento), `numImagenes: 1`, `vendedorVenceEl` (023) y la solicitud en `publicado`.
     * Una imagen rota o demasiado grande da un error en español y **no se escribe nada**. Devuelve el id del anuncio.
     */
    suspend fun publicarAnuncio(r: SolicitudPublicidad, ahora: Long = System.currentTimeMillis()): ResultadoAccion<String> = AuditoriaRepo.paso {
        val dias = if (r.duracionDias > 0) r.duracionDias else 7
        val refAnuncio = db.collection("publicidad").document()
        val esUrl = ContratoImagenes.esUrlRemota(r.imagen)
        val completa = if (esUrl) "" else ContratoImagenes.quitarPrefijo(r.imagen)

        // Preparación fuera de la transacción (decodificar y comprimir pesa): si algo falla, no se tocó nada.
        val plan: PlanImagenes.Plan? = if (completa.isEmpty()) null else withContext(Dispatchers.Default) {
            if (!ContratoImagenes.esBase64(completa)) throw imagenDanada()
            if (completa.length > ContratoImagenes.TOPE_COMPLETA) {
                throw FalloAccion(
                    "imagen",
                    "La imagen de la solicitud pesa demasiado (${completa.length} caracteres; el máximo es ${ContratoImagenes.TOPE_COMPLETA}). No se publicó nada."
                )
            }
            val bitmap = Miniatura.decodificar(completa) ?: throw imagenDanada()
            val mini = when (val m = Miniatura.generar(bitmap)) {
                is Miniatura.Resultado.Lista -> m.base64
                is Miniatura.Resultado.Fallo -> throw FalloAccion("imagen", m.mensaje)
            }
            val p = PlanImagenes.planDeEscritura("publicidad", mini, listOf(completa))
            if (!p.ok) throw FalloAccion("imagen", p.errores.first() + " No se publicó nada.")
            p
        }

        // Spec 023: sin `vendedorVenceEl` el anuncio desaparece de las listas cuando el cobro está encendido (perfil leído ahora).
        val venceEl = MembresiaOperaciones.vencimientoCopiadoDe("anuncio", "", r.uidVendedor)
        val principal = mutableMapOf<String, Any>(
            "tipo" to r.tipo, "rutaTipo" to r.rutaTipo, "rutaValor" to r.rutaValor, "titulo" to r.titulo,
            "nombreTienda" to r.nombreTienda.ifBlank { r.nombreNegocio },
            "activo" to true, "prioridad" to 1, "duracionDias" to dias, "fechaExpiracion" to ahora + dias * 86_400_000L,
            "uidVendedor" to r.uidVendedor, "solicitudId" to r.id, "timestamp" to ahora, "vendedorVenceEl" to venceEl,
        )
        if (esUrl) principal["imagen"] = r.imagen
        if (plan != null) principal.putAll(plan.principal())

        AuditoriaRepo.ejecutarConAuditoria(auditar = false) { tx ->
            val solicitud = tx.get(db.collection("solicitudes_publicidad").document(r.id))
            if (!solicitud.exists() || solicitud.getString("estado").orEmpty().lowercase() != "aprobado") {
                return@ejecutarConAuditoria Pedido.Nada("ya-publicada", "Esta solicitud ya no está aprobada (¿ya se publicó?). Actualiza la lista; no se publicó nada.")
            }
            tx.set(refAnuncio, principal)
            plan?.subdocumentos?.forEach { s -> tx.set(refAnuncio.collection("imagenes").document(s.id), s.campos()) }
            tx.update(solicitud.reference, "estado", "publicado")
            Pedido.Escribir(null, refAnuncio.id)
        }
    }

    /**
     * Edita un documento que YA existe con `update` y SOLO los campos cambiados (nunca reemplaza el documento: no pierde `imagenesVersion`,
     * `numImagenes` ni la lista de avances). Si el documento es viejo y trae la foto en base64 dentro del principal, la quita en la misma
     * escritura (las reglas del paso B no la dejan guardar de nuevo). Una transacción: lee, decide y escribe.
     */
    suspend fun actualizarSinPerder(coleccion: String, id: String, tipo: String, cambios: Map<String, Any?>): ResultadoAccion<Unit> = AuditoriaRepo.paso {
        AuditoriaRepo.ejecutarConAuditoria(auditar = false) { tx ->
            val ref = db.collection(coleccion).document(id)
            val actual = tx.get(ref)
            if (!actual.exists()) return@ejecutarConAuditoria Pedido.Nada("no-existe", "Este documento ya no existe. Actualiza la lista; no se cambió nada.")
            val quitar = PlanImagenes.camposViejos(tipo, actual.data.orEmpty()).filter { it !in cambios }
            val campos = HashMap<String, Any?>(cambios)
            for (c in quitar) campos[c] = FieldValue.delete()
            if (campos.isNotEmpty()) tx.update(ref, campos) // sin cambios no se escribe nada
            Pedido.Escribir(null, Unit)
        }
    }

    // ---------- Lectura de la miniatura (solo `mini`) ----------
    /**
     * La miniatura `…/imagenes/mini` de un documento (1 `get`), o `null` si no existe, está mal formada o su versión no es la esperada
     * (el principal cambió de foto: se vuelve a pedir en la próxima lista). Es la ÚNICA lectura de imágenes de las listas.
     */
    suspend fun leerMini(coleccion: String, id: String, versionEsperada: String): LecturaImagenes.ImagenLeida? {
        val s = withTimeout(ESPERA_MS) {
            db.collection(coleccion).document(id).collection("imagenes").document("mini").get(Source.DEFAULT).await()
        }
        val img = if (s.exists()) LecturaImagenes.imagenDe(s.data) else null
        return img?.takeIf { it.version == versionEsperada }
    }
}
