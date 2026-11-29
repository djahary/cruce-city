package com.mypk2.myapplication.ui.screens
import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.google.firebase.firestore.SetOptions
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.Producto
import com.mypk2.myapplication.data.Promocion
import com.mypk2.myapplication.data.Publicidad
import com.mypk2.myapplication.data.SolicitudPublicidad
import com.mypk2.myapplication.data.SolicitudVendedor
import com.mypk2.myapplication.data.Usuario
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.membresia.MembresiaOperaciones
import com.mypk2.myapplication.data.membresia.RolMembresia
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.data.notifyUser
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.imagenes.ImagenesRepo
import com.mypk2.myapplication.data.imagenes.UrlImagen
import com.mypk2.myapplication.data.privado.PrivadoOperaciones
import com.mypk2.myapplication.data.solicitudes.EstadoSolicitud
import com.mypk2.myapplication.data.usuarios.CuentasRepo
import com.mypk2.myapplication.ui.components.MiniaturaDe
import com.mypk2.myapplication.ui.screens.solicitudes.RevisionSolicitud
import com.mypk2.myapplication.ui.components.Confirmacion
import com.mypk2.myapplication.ui.components.ConfirmarPendiente
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.RemoteImage
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.components.rememberToast
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import com.mypk2.myapplication.ui.theme.cruce
import com.mypk2.myapplication.ui.theme.CruceShapes
import androidx.compose.ui.platform.LocalInspectionMode

@Composable
fun TiendaScreen() {
    var tab by remember { mutableStateOf(0) }
    val solicitudes = DataCache.solicitudes
    val productos = DataCache.productos
    val tiendas = DataCache.tiendas
    val promociones = DataCache.promociones
    val publicidad = DataCache.publicidad
    val adRequests = DataCache.adRequests
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    // Dialog states
    var editTienda by remember { mutableStateOf<Usuario?>(null) }
    var storeName by remember { mutableStateOf("") }
    var showAddPromo by remember { mutableStateOf(false) }
    var editPromo by remember { mutableStateOf<Promocion?>(null) }
    var editAd by remember { mutableStateOf<Publicidad?>(null) }
    var approveAd by remember { mutableStateOf<SolicitudPublicidad?>(null) }
    // Toda acción que no se puede deshacer (eliminar, rechazar, desactivar) pasa por una confirmación con el nombre.
    var confirmar by remember { mutableStateOf<Confirmacion?>(null) }
    // Resultado de aprobar un vendedor (incluye lo que pasó con el regalo de bienvenida): se queda en pantalla hasta que se lea.
    var avisoAprobacion by remember { mutableStateOf<String?>(null) }
    // Spec 027: revisión de una solicitud de vendedor (la misma pantalla que iTaxi › Aprobación).
    var revisando by remember { mutableStateOf<SolicitudVendedor?>(null) }
    var aprobandoV by remember { mutableStateOf<SolicitudVendedor?>(null) }
    var rechazandoV by remember { mutableStateOf<SolicitudVendedor?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var errorRevision by remember { mutableStateOf<String?>(null) }

    suspend fun fetchSolicitudes() {
        runCatching {
            // Spec 027: una solicitud aprobada ya NO se borra (queda `Aprobado`): la lista pide solo las `Pendiente`.
            val s = db.collection("solicitudes_vendedor").whereIn("estado", EstadoSolicitud.VARIANTES_PENDIENTE).get().await()
            solicitudes.clear()
            solicitudes.addAll(s.documents.map { SolicitudVendedor.from(it) }.filter { EstadoSolicitud.esPendiente(it.estado) })
        }
    }
    suspend fun fetchProductos() {
        runCatching {
            val s = db.collection("productos").get().await()
            productos.clear(); productos.addAll(s.documents.map { Producto.from(it) })
        }
    }
    suspend fun fetchTiendas() {
        runCatching {
            val s = db.collection("users").get().await()
            tiendas.clear(); tiendas.addAll(s.documents.map { Usuario.from(it) }.filter { it.esVendedor })
        }
    }
    suspend fun fetchPromos() {
        runCatching {
            val s = db.collection("promociones").get().await()
            promociones.clear(); promociones.addAll(s.documents.map { Promocion.from(it) })
        }
    }
    suspend fun fetchPublicidad() {
        runCatching {
            val s = db.collection("publicidad").get().await()
            publicidad.clear(); publicidad.addAll(s.documents.map { Publicidad.from(it) }.sortedByDescending { it.timestamp })
        }
    }
    suspend fun fetchAdRequests() {
        runCatching {
            val s = db.collection("solicitudes_publicidad").get().await()
            adRequests.clear(); adRequests.addAll(s.documents.map { SolicitudPublicidad.from(it) }.sortedByDescending { it.timestamp })
        }
    }

    val inPreview = LocalInspectionMode.current // en @Preview no hay Firebase
    LaunchedEffect(Unit) {
        if (inPreview) return@LaunchedEffect
        fetchSolicitudes(); fetchProductos(); fetchTiendas(); fetchPromos(); fetchPublicidad(); fetchAdRequests()
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        PageHeader("Tienda", "Solicitudes, productos, tiendas activas y publicidad.")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val tabs = listOf("Solicitudes (${solicitudes.size})", "Productos (${productos.size})",
                "Tiendas (${tiendas.size})", "Promociones", "Publicidad")
            tabs.forEachIndexed { i, t ->
                FilterChip(tab == i, { tab = i }, { Text(t, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
            }
        }

        when (tab) {
            0 -> { // Solicitudes de vendedor
                if (solicitudes.isEmpty()) EmptyState("No hay solicitudes de vendedores.")
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(solicitudes, key = { it.id }) { s ->
                        CardItem {
                            Text(s.nombreNegocio.ifBlank { s.nombre }, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text("${s.nombre}  ·  DNI: ${s.dni}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            if (s.descripcion.isNotBlank())
                                Text(s.descripcion, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                            PrimaryButton("Revisar", onClick = { errorRevision = null; revisando = s }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                        }
                    }
                }
            }
            1 -> { // Productos
                if (productos.isEmpty()) EmptyState("No hay productos registrados en la tienda.")
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(productos, key = { it.id }) { p ->
                        CardItem {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Spec 022 (0026, punto 11): sin miniatura en la lista de productos (no se lee ninguna foto aqui).
                                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(p.nombre, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text("S/ ${"%.2f".format(p.precio)}  ·  ${p.nombreNegocio}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        runCatching { db.collection("productos").document(p.id).update("disponible", !p.disponible).await() }
                                            .onSuccess {
                                                val idx = productos.indexOfFirst { it.id == p.id }
                                                if (idx >= 0) productos[idx] = p.copy(disponible = !p.disponible)
                                                toast("Visibilidad actualizada")
                                            }.onFailure { toast("Error") }
                                    }
                                }) {
                                    Switch(checked = p.disponible, onCheckedChange = null,
                                        colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.cruce.success))
                                }
                                IconButton(onClick = {
                                    confirmar = Confirmacion(
                                        titulo = "¿Eliminar «${p.nombre.ifBlank { "este producto" }}»?",
                                        mensaje = "El producto desaparece de la tienda para todos los vecinos. No se puede deshacer."
                                    ) {
                                        scope.launch {
                                            // Spec 030 + 022: UNA transacción borra el producto, sus `imagenes/*` y deja `contenido_borrado`.
                                            when (val r = AuditoriaRepo.borrarDocumentoAuditado("productos", p.id, campoUid = "uidVendedor", que = "producto", tipoImagenes = "productos")) {
                                                is ResultadoAccion.Hecho -> { toast("Producto eliminado"); fetchProductos() }
                                                is ResultadoAccion.Fallo -> toast(r.mensaje)
                                            }
                                        }
                                    }
                                }) { Icon(Icons.Filled.Delete, "Eliminar ${p.nombre}", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
            2 -> { // Tiendas activas
                if (tiendas.isEmpty()) EmptyState("No hay tiendas activas en este momento.")
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(tiendas, key = { it.id }) { t ->
                        CardItem {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(t.nombreNegocio.ifBlank { "Tienda Local" }, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(t.nombre.ifBlank { "Vecino" }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(onClick = { editTienda = t; storeName = t.nombreNegocio }) {
                                    Icon(Icons.Filled.Edit, "Editar", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = {
                                    val nombreTienda = t.nombreNegocio.ifBlank { "Tienda Local" }
                                    confirmar = Confirmacion(
                                        titulo = "¿Desactivar la tienda «$nombreTienda»?",
                                        mensaje = "${t.nombre.ifBlank { "El vecino" }} deja de ser vendedor. Se puede volver a activar desde Vecinos.",
                                        textoConfirmar = "Desactivar"
                                    ) {
                                        scope.launch {
                                            // Spec 030 + 031: una transacción (perfil + solicitud aprobada en `Baja` + entrada `rol_cambiado`).
                                            when (val r = CuentasRepo.cambiarRol(t.id, "esVendedor", false)) {
                                                is ResultadoAccion.Hecho -> { toast("Tienda desactivada"); fetchTiendas() }
                                                is ResultadoAccion.Fallo -> toast(r.mensaje)
                                            }
                                        }
                                    }
                                }) { Icon(Icons.Filled.Delete, "Desactivar la tienda ${t.nombreNegocio.ifBlank { "Tienda Local" }}", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
            3 -> { // Promociones
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Button(onClick = { showAddPromo = true }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                            Icon(Icons.Filled.Add, null, Modifier.size(16.dp)); Text(" Agregar Promoción")
                        }
                    }
                    if (promociones.isEmpty()) item { EmptyState("No hay promociones publicadas.") }
                    items(promociones, key = { it.id }) { promo ->
                        CardItem {
                            MiniaturaDe("promociones", promo.id, promo.imagenesVersion, promo.imagen, Modifier.fillMaxWidth().height(120.dp),
                                descripcion = "Banner ${promo.targetNombre.ifBlank { "de publicidad" }}")
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(promo.targetNombre.ifBlank { "Publicidad Estática" },
                                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusBadge(promo.tipo.uppercase())
                                        Text("⭐ ${promo.prioridad}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(vigenciaPromo(promo.fechaFin), style = MaterialTheme.typography.labelSmall,
                                        color = if (promo.fechaFin != null && System.currentTimeMillis() > promo.fechaFin!!) MaterialTheme.colorScheme.error else MaterialTheme.cruce.success,
                                        modifier = Modifier.padding(top = 2.dp))
                                }
                                Switch(checked = promo.activa, onCheckedChange = {
                                    scope.launch {
                                        runCatching { db.collection("promociones").document(promo.id).update("activa", !promo.activa).await() }
                                            .onSuccess { toast("Visibilidad actualizada"); fetchPromos() }.onFailure { toast("Error") }
                                    }
                                }, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.cruce.success))
                                IconButton(onClick = { editPromo = promo }) { Icon(Icons.Filled.Edit, "Editar", tint = MaterialTheme.colorScheme.primary) }
                                IconButton(onClick = {
                                    confirmar = Confirmacion(
                                        titulo = "¿Eliminar la promoción «${promo.targetNombre.ifBlank { "Publicidad Estática" }}»?",
                                        mensaje = "Deja de mostrarse en la tienda y no se puede deshacer. Si solo quieres ocultarla, usa el interruptor."
                                    ) {
                                        scope.launch {
                                            // Spec 022: se borran también `imagenes/*` en la misma transacción. No se audita (0026 §11).
                                            when (val r = AuditoriaRepo.borrarDocumentoAuditado("promociones", promo.id, tipoImagenes = "promociones", registrar = false)) {
                                                is ResultadoAccion.Hecho -> { toast("Promoción eliminada"); fetchPromos() }
                                                is ResultadoAccion.Fallo -> toast(r.mensaje)
                                            }
                                        }
                                    }
                                }) { Icon(Icons.Filled.Delete, "Eliminar la promoción ${promo.targetNombre.ifBlank { "Publicidad Estática" }}", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
            else -> { // Publicidad
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text("Solicitudes de Publicidad", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface) }
                    if (adRequests.isEmpty()) item { Text("Sin solicitudes.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                    items(adRequests, key = { "req_" + it.id }) { r ->
                        CardItem {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RemoteImage(r.imagen, Modifier.size(52.dp))
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text(r.nombreTienda.ifBlank { r.nombreNegocio.ifBlank { "Anuncio" } },
                                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(tipoAd(r.tipo), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                    Text("Destino: ${destinoLabel(r.rutaTipo, r.rutaValor)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                                StatusBadge(r.estado)
                            }
                            if (r.estado == "pendiente") {
                                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { approveAd = r }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.cruce.success, contentColor = MaterialTheme.cruce.onSuccess),
                                        modifier = Modifier.weight(1f)) { Text("Aprobar") }
                                    OutlinedButton(onClick = {
                                        confirmar = Confirmacion(
                                            titulo = "¿Rechazar el anuncio de «${r.nombreTienda.ifBlank { r.nombreNegocio.ifBlank { "este vendedor" } }}»?",
                                            mensaje = "Se le avisará al vendedor que su solicitud no fue aprobada. No se puede deshacer.",
                                            textoConfirmar = "Rechazar"
                                        ) {
                                            scope.launch {
                                                runCatching {
                                                    db.collection("solicitudes_publicidad").document(r.id).update("estado", "rechazado").await()
                                                    notifyUser(r.uidVendedor, "Publicidad rechazada", "Tu solicitud no fue aprobada.", "publicidad")
                                                }.onSuccess { toast("Solicitud rechazada"); fetchAdRequests() }.onFailure { toast("Error al rechazar") }
                                            }
                                        }
                                    }, modifier = Modifier.weight(1f)) { Text("Rechazar", color = MaterialTheme.colorScheme.error) }
                                }
                            } else if (r.estado == "aprobado") {
                                Button(onClick = {
                                    scope.launch {
                                        // Spec 022: UNA transacción con el principal (sin base64), `imagenes/mini`, `imagenes/1` y la solicitud en `publicado`.
                                        // Si la imagen está rota o pesa demasiado, se dice y no se escribe nada.
                                        when (val res = ImagenesRepo.publicarAnuncio(r)) {
                                            is ResultadoAccion.Fallo -> toast(res.mensaje)
                                            is ResultadoAccion.Hecho -> {
                                                notifyUser(r.uidVendedor, "¡Tu publicidad está activa! 🎉", "Tu anuncio ya se muestra en la tienda.", "publicidad")
                                                toast("¡Anuncio publicado!"); fetchAdRequests(); fetchPublicidad()
                                            }
                                        }
                                    }
                                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), modifier = Modifier.padding(top = 8.dp)) {
                                    Text("Publicar en tienda")
                                }
                            }
                        }
                    }
                    item { Text("Anuncios Publicados", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp)) }
                    if (publicidad.isEmpty()) item { Text("Sin anuncios activos.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                    items(publicidad, key = { "ad_" + it.id }) { ad ->
                        CardItem {
                            MiniaturaDe("publicidad", ad.id, ad.imagenesVersion, ad.imagen, Modifier.fillMaxWidth().height(120.dp),
                                descripcion = "Anuncio de ${ad.nombreTienda.ifBlank { ad.titulo.ifBlank { "la tienda" } }}")
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(ad.nombreTienda.ifBlank { ad.titulo.ifBlank { "Anuncio" } },
                                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                                    Text("${tipoAd(ad.tipo)}  ·  ⭐ ${ad.prioridad}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                    Text(tiempoRestante(ad), style = MaterialTheme.typography.labelSmall,
                                        color = if (tiempoRestante(ad) == "Expirado") MaterialTheme.colorScheme.error else MaterialTheme.cruce.success)
                                }
                                Switch(checked = ad.activo, onCheckedChange = {
                                    scope.launch {
                                        runCatching {
                                            db.collection("publicidad").document(ad.id).update("activo", !ad.activo).await()
                                            if (ad.solicitudId.isNotBlank()) {
                                                db.collection("solicitudes_publicidad").document(ad.solicitudId)
                                                    .update("estado", if (!ad.activo) "publicado" else "pausado").await()
                                            }
                                        }.onSuccess { fetchPublicidad() }.onFailure { toast("Error") }
                                    }
                                }, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.cruce.success))
                                IconButton(onClick = { editAd = ad }) { Icon(Icons.Filled.Edit, "Editar", tint = MaterialTheme.colorScheme.primary) }
                                IconButton(onClick = {
                                    confirmar = Confirmacion(
                                        titulo = "¿Eliminar el anuncio de «${ad.nombreTienda.ifBlank { ad.titulo.ifBlank { "este anuncio" } }}»?",
                                        mensaje = "Deja de mostrarse en la tienda y no se puede deshacer. Si solo quieres ocultarlo, usa el interruptor."
                                    ) {
                                        scope.launch {
                                            // Spec 022: se borran también `imagenes/*` en la misma transacción. No se audita (0026 §11).
                                            when (val r = AuditoriaRepo.borrarDocumentoAuditado("publicidad", ad.id, tipoImagenes = "publicidad", registrar = false)) {
                                                is ResultadoAccion.Hecho -> { toast("Anuncio eliminado"); fetchPublicidad() }
                                                is ResultadoAccion.Fallo -> toast(r.mensaje)
                                            }
                                        }
                                    }
                                }) { Icon(Icons.Filled.Delete, "Eliminar el anuncio de ${ad.nombreTienda.ifBlank { ad.titulo.ifBlank { "este anuncio" } }}", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
        }
    }

    ConfirmarPendiente(confirmar) { confirmar = null }

    avisoAprobacion?.let { texto ->
        AlertDialog(
            onDismissRequest = { avisoAprobacion = null },
            title = { Text("Solicitud aprobada") },
            text = { Text(texto, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { PrimaryButton("Entendido", onClick = { avisoAprobacion = null }) }
        )
    }

    // ----- Spec 027: revisión de una solicitud de vendedor (dirección, mapa, casilla de la visita en persona, aprobar y rechazar) -----
    revisando?.let { sv ->
        RevisionSolicitud(
            tipo = "vendedor", solicitudId = sv.id, nombre = sv.nombreNegocio.ifBlank { sv.nombre },
            ocupado = ocupado, error = errorRevision,
            onAprobar = { aprobandoV = sv }, onRechazar = { rechazandoV = sv },
            onCerrar = { revisando = null; errorRevision = null }
        ) {
            Text("Solicitante: ${sv.nombre.ifBlank { "sin nombre" }}  ·  DNI: ${sv.dni.ifBlank { "N/A" }}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            if (sv.nombreNegocio.isNotBlank()) Text("Negocio: ${sv.nombreNegocio}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            if (sv.descripcion.isNotBlank()) Text(sv.descripcion, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        }
    }
    aprobandoV?.let { sv ->
        val quien = sv.nombre.ifBlank { sv.nombreNegocio }.ifBlank { "este vecino" }
        com.mypk2.myapplication.ui.components.ConfirmarDialog(
            titulo = "¿Aprobar a «$quien» como vendedor?",
            mensaje = "Podrá publicar productos en la tienda. Si el cobro de la membresía está activo, recibirá sus días gratis de bienvenida.",
            textoConfirmar = "Aprobar", peligro = false,
            onConfirmar = {
                aprobandoV = null
                scope.launch {
                    ocupado = true; errorRevision = null
                    // UNA transacción: rol + solicitud `Aprobado` (se conserva) + marca de verificación en persona + entrada de auditoría.
                    when (val r = PrivadoOperaciones.aprobarSolicitud("vendedor", sv.id, sv.uid, mapOf("esVendedor" to true, "nombreNegocio" to sv.nombreNegocio.ifBlank { "Tienda Local" }))) {
                        is ResultadoAccion.Fallo -> errorRevision = r.mensaje
                        is ResultadoAccion.Hecho -> {
                            revisando = null
                            fetchSolicitudes(); fetchTiendas()
                            // El rol ya quedó aprobado: si el regalo falla no se revierte nada, solo se dice.
                            avisoAprobacion = "«$quien» ya es vendedor. " + when (val g = MembresiaOperaciones.darRegaloDeBienvenida(sv.uid, RolMembresia.TIENDA)) {
                                is MembresiaOperaciones.Resultado.Hecho -> MembresiaOperaciones.textoRegalo(g.valor)
                                is MembresiaOperaciones.Resultado.Fallo ->
                                    "El regalo de bienvenida no se pudo dar: ${g.mensaje} Puedes darlo con «Ajustar días» en Membresías."
                            }
                        }
                    }
                    ocupado = false
                }
            },
            onCancelar = { aprobandoV = null }
        )
    }
    rechazandoV?.let { sv ->
        com.mypk2.myapplication.ui.components.ConfirmarDialog(
            titulo = "¿Rechazar la solicitud de «${sv.nombreNegocio.ifBlank { sv.nombre }.ifBlank { "este vecino" }}»?",
            mensaje = "La solicitud y su dirección se borran y no se pueden recuperar. La persona tendría que volver a pedirla.",
            textoConfirmar = "Rechazar",
            onConfirmar = {
                rechazandoV = null
                scope.launch {
                    ocupado = true; errorRevision = null
                    when (val r = PrivadoOperaciones.rechazarSolicitudVendedor(sv.id)) {
                        is ResultadoAccion.Fallo -> errorRevision = r.mensaje
                        is ResultadoAccion.Hecho -> { toast("Solicitud rechazada"); revisando = null; fetchSolicitudes() }
                    }
                    ocupado = false
                }
            },
            onCancelar = { rechazandoV = null }
        )
    }

    // Dialog editar nombre de tienda
    editTienda?.let { t ->
        AlertDialog(onDismissRequest = { editTienda = null },
            title = { Text("Editar Tienda") },
            text = { OutlinedTextField(storeName, { storeName = it }, label = { Text("Nombre del negocio") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    if (storeName.isBlank()) { toast("El nombre no puede estar vacío"); return@Button }
                    scope.launch {
                        runCatching { db.collection("users").document(t.id).update("nombreNegocio", storeName.trim()).await() }
                            .onSuccess { toast("Nombre actualizado"); editTienda = null; fetchTiendas() }.onFailure { toast("Error") }
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editTienda = null }) { Text("Cancelar") } })
    }

    // Dialog agregar promoción
    if (showAddPromo) {
        AddPromoDialog(onDismiss = { showAddPromo = false }, onSave = { imagen, tipo, prioridad, dur ->
            if (imagen.isBlank()) { toast("Ingresa una imagen (URL)"); return@AddPromoDialog }
            UrlImagen.validar(imagen)?.let { toast(it); return@AddPromoDialog }
            scope.launch {
                runCatching {
                    val ref = db.collection("promociones").document()
                    val fechaFin = if (dur == "ilimitado") null else System.currentTimeMillis() + (dur.toLong()) * 86400000L
                    // Spec 023: un banner sin tienda ni producto de destino queda con 9999-12-31 (siempre visible).
                    val venceEl = MembresiaOperaciones.vencimientoCopiadoDe(tipo, "", "")
                    ref.set(mapOf(
                        "idPromocion" to ref.id, "imagen" to imagen.trim(), "tipo" to tipo,
                        "prioridad" to prioridad, "fechaInicio" to System.currentTimeMillis(),
                        "fechaFin" to fechaFin, "activa" to true, "vendedorVenceEl" to venceEl
                    )).await()
                }.onSuccess { toast("¡Promoción publicada!"); showAddPromo = false; fetchPromos() }
                    .onFailure { toast("Error al publicar promoción") }
            }
        })
    }

    // Dialog editar promoción / banner
    editPromo?.let { promo ->
        EditPromoDialog(promo = promo, onDismiss = { editPromo = null },
            onSave = { prioridad, tipo, targetId, targetNombre, dur, imagen ->
                UrlImagen.validar(imagen)?.let { toast(it); return@EditPromoDialog }
                scope.launch {
                    runCatching {
                        val update = hashMapOf<String, Any?>(
                            "prioridad" to prioridad, "tipo" to tipo,
                            "targetId" to targetId.trim(), "targetNombre" to targetNombre.trim()
                        )
                        if (dur != "keep") update["fechaFin"] =
                            if (dur == "ilimitado") null else System.currentTimeMillis() + dur.toLong() * 86400000L
                        if (imagen.isNotBlank()) update["imagen"] = imagen.trim()
                        // Spec 023: el destino pudo cambiar → se recalcula con el perfil del dueño leído ahora.
                        update["vendedorVenceEl"] = MembresiaOperaciones.vencimientoCopiadoDe(tipo, targetId.trim(), "")
                        update
                    }.onSuccess { update ->
                        // Spec 022: `update` con los campos cambiados (no reemplaza el documento ni pierde la foto subida) y quita la foto vieja en base64.
                        when (val r = ImagenesRepo.actualizarSinPerder("promociones", promo.id, "promociones", update)) {
                            is ResultadoAccion.Hecho -> { toast("Banner actualizado"); editPromo = null; fetchPromos() }
                            is ResultadoAccion.Fallo -> toast(r.mensaje)
                        }
                    }.onFailure { toast("Error al actualizar banner") }
                }
            })
    }

    // Dialog editar anuncio publicado
    editAd?.let { ad ->
        EditAdDialog(ad = ad, onDismiss = { editAd = null },
            onSave = { prioridad, rutaTipo, rutaValor, dur, imagen ->
                UrlImagen.validar(imagen)?.let { toast(it); return@EditAdDialog }
                scope.launch {
                    runCatching {
                        val update = hashMapOf<String, Any?>(
                            "prioridad" to prioridad, "rutaTipo" to rutaTipo, "rutaValor" to rutaValor.trim()
                        )
                        if (imagen.isNotBlank()) update["imagen"] = imagen.trim()
                        if (dur != "keep") {
                            if (dur == "ilimitado") { update["fechaExpiracion"] = 0L; update["duracionDias"] = 0 }
                            else {
                                val dias = dur.toInt()
                                update["duracionDias"] = dias
                                update["fechaExpiracion"] = System.currentTimeMillis() + dias * 86400000L
                            }
                        }
                        // Spec 023: se vuelve a copiar el vencimiento del vendedor del anuncio (perfil leído ahora).
                        update["vendedorVenceEl"] = MembresiaOperaciones.vencimientoCopiadoDe("anuncio", "", ad.uidVendedor)
                        update
                    }.onSuccess { update ->
                        // Spec 022: `update` con los campos cambiados (no reemplaza el documento ni pierde la foto subida).
                        when (val r = ImagenesRepo.actualizarSinPerder("publicidad", ad.id, "publicidad", update)) {
                            is ResultadoAccion.Hecho -> { toast("Anuncio actualizado"); editAd = null; fetchPublicidad() }
                            is ResultadoAccion.Fallo -> toast(r.mensaje)
                        }
                    }.onFailure { toast("Error al actualizar anuncio") }
                }
            })
    }

    // Dialog aprobar publicidad (costo + yape)
    approveAd?.let { r ->
        ApproveAdDialog(initialCosto = r.costo, initialYape = r.yapeNumero, onDismiss = { approveAd = null },
            onConfirm = { costo, yape ->
                scope.launch {
                    runCatching {
                        db.collection("solicitudes_publicidad").document(r.id).update(
                            mapOf("estado" to "aprobado", "costo" to costo, "yapeNumero" to yape.trim())).await()
                        notifyUser(r.uidVendedor, "Publicidad aprobada ✅",
                            "Tu anuncio fue aprobado. Yapea S/ $costo al ${yape.trim()} y sube tu comprobante.", "publicidad")
                    }.onSuccess { toast("Solicitud aprobada. Se envió el Yape al vendedor."); approveAd = null; fetchAdRequests() }
                        .onFailure { toast("Error al aprobar") }
                }
            })
    }
}

private fun tipoAd(t: String) = when (t) {
    "interstitial" -> "Pantalla completa"
    "feed" -> "Producto destacado"
    else -> "Banner"
}

private fun destinoLabel(rutaTipo: String, rutaValor: String) = when (rutaTipo) {
    "url" -> rutaValor.ifBlank { "URL" }
    "producto" -> "Producto: ${rutaValor.ifBlank { "—" }}"
    "tienda" -> "Su tienda"
    else -> "Ninguno"
}

private fun vigenciaPromo(fechaFin: Long?): String {
    if (fechaFin == null || fechaFin == 0L) return "Ilimitado"
    val fecha = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("es")).format(java.util.Date(fechaFin))
    return if (System.currentTimeMillis() > fechaFin) "Expiró: $fecha" else "Expira: $fecha"
}

private fun tiempoRestante(ad: Publicidad): String {
    if (ad.fechaExpiracion == 0L) return "Ilimitado"
    val ms = ad.fechaExpiracion - System.currentTimeMillis()
    if (ms <= 0) return "Expirado"
    val dias = ms / 86400000L
    if (dias >= 1) return "$dias día(s)"
    val horas = ms / 3600000L
    return "$horas hora(s)"
}

@Composable
private fun EditPromoDialog(
    promo: Promocion,
    onDismiss: () -> Unit,
    onSave: (Int, String, String, String, String, String) -> Unit
) {
    var prioridad by remember { mutableStateOf(promo.prioridad.toString()) }
    var tipo by remember { mutableStateOf(promo.tipo) }
    var targetId by remember { mutableStateOf(promo.targetId) }
    var targetNombre by remember { mutableStateOf(promo.targetNombre) }
    var dur by remember { mutableStateOf("keep") }
    var imagen by remember { mutableStateOf("") }
    val tipos = listOf("ninguno", "tienda", "producto")
    val durs = listOf("keep", "ilimitado", "7", "15", "30")

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = CruceShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("Editar Banner", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(prioridad, { v -> prioridad = v.filter { it.isDigit() } },
                    label = { Text("Prioridad") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                Text("Tipo de enlace", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tipos.forEach { FilterChip(tipo == it, { tipo = it }, { Text(it, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer)) }
                }
                OutlinedTextField(targetNombre, { targetNombre = it }, label = { Text("Destino (nombre)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(targetId, { targetId = it }, label = { Text("Destino (ID)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Text("Vigencia (días)", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    durs.forEach { FilterChip(dur == it, { dur = it }, { Text(if (it == "keep") "Mantener" else it, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer)) }
                }
                OutlinedTextField(imagen, { imagen = it }, label = { Text("Nueva imagen (URL, opcional)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Button(onClick = { onSave(prioridad.toIntOrNull() ?: 1, tipo, targetId, targetNombre, dur, imagen) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.padding(start = 8.dp)) { Text("Guardar") }
                }
            }
        }
    }
}

@Composable
private fun EditAdDialog(
    ad: Publicidad,
    onDismiss: () -> Unit,
    onSave: (Int, String, String, String, String) -> Unit
) {
    var prioridad by remember { mutableStateOf(ad.prioridad.toString()) }
    var rutaTipo by remember { mutableStateOf(ad.rutaTipo) }
    var rutaValor by remember { mutableStateOf(ad.rutaValor) }
    var dur by remember { mutableStateOf("keep") }
    var imagen by remember { mutableStateOf("") }
    val tipos = listOf("ninguno", "tienda", "producto", "url")
    val durs = listOf("keep", "ilimitado", "7", "15", "30")

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = CruceShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("Editar Anuncio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(prioridad, { v -> prioridad = v.filter { it.isDigit() } },
                    label = { Text("Prioridad") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                Text("Tipo de enlace", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tipos.forEach { FilterChip(rutaTipo == it, { rutaTipo = it }, { Text(it, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer)) }
                }
                OutlinedTextField(rutaValor, { rutaValor = it }, label = { Text("Destino (valor/ID/URL)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Text("Vigencia (días)", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    durs.forEach { FilterChip(dur == it, { dur = it }, { Text(if (it == "keep") "Mantener" else it, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer)) }
                }
                OutlinedTextField(imagen, { imagen = it }, label = { Text("Nueva imagen (URL, opcional)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Button(onClick = { onSave(prioridad.toIntOrNull() ?: 1, rutaTipo, rutaValor, dur, imagen) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.padding(start = 8.dp)) { Text("Guardar") }
                }
            }
        }
    }
}

@Composable
private fun CardItem(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
        Column(Modifier.fillMaxWidth().padding(14.dp), content = content)
    }
}

@Composable
private fun AddPromoDialog(onDismiss: () -> Unit, onSave: (String, String, Int, String) -> Unit) {
    var imagen by remember { mutableStateOf("") }
    var tipo by remember { mutableStateOf("ninguno") }
    var prioridad by remember { mutableStateOf("1") }
    var dur by remember { mutableStateOf("ilimitado") }
    val tipos = listOf("ninguno", "tienda", "producto")
    val durs = listOf("ilimitado", "7", "15", "30")

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = CruceShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("Nueva Promoción / Banner", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(imagen, { imagen = it }, label = { Text("URL de imagen del banner") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                if (imagen.isNotBlank()) RemoteImage(imagen, Modifier.fillMaxWidth().height(110.dp).padding(top = 8.dp))
                Text("Tipo de enlace", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tipos.forEach { FilterChip(tipo == it, { tipo = it }, { Text(it, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer)) }
                }
                OutlinedTextField(prioridad, { v -> prioridad = v.filter { it.isDigit() } },
                    label = { Text("Prioridad") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Text("Duración (días)", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    durs.forEach { FilterChip(dur == it, { dur = it }, { Text(it, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer)) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Button(onClick = { onSave(imagen, tipo, prioridad.toIntOrNull() ?: 1, dur) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.padding(start = 8.dp)) { Text("Publicar") }
                }
            }
        }
    }
}

@Composable
private fun ApproveAdDialog(initialCosto: Double, initialYape: String, onDismiss: () -> Unit, onConfirm: (Double, String) -> Unit) {
    var costo by remember { mutableStateOf(if (initialCosto > 0) initialCosto.toString() else "") }
    var yape by remember { mutableStateOf(initialYape) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Aprobar Publicidad") },
        text = {
            Column {
                OutlinedTextField(costo, { v -> costo = v.filter { it.isDigit() || it == '.' } },
                    label = { Text("Costo (S/)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(yape, { yape = it }, label = { Text("Número de Yape") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(costo.toDoubleOrNull() ?: 0.0, yape) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.cruce.success, contentColor = MaterialTheme.cruce.onSuccess)) { Text("Aprobar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}
         