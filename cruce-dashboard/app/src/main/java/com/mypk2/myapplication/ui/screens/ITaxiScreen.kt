package com.mypk2.myapplication.ui.screens
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mypk2.myapplication.data.ChoferActivo
import com.mypk2.myapplication.data.SolicitudChofer
import com.mypk2.myapplication.data.Viaje
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import androidx.compose.material3.AlertDialog
import com.mypk2.myapplication.data.membresia.MembresiaOperaciones
import com.mypk2.myapplication.data.membresia.RolMembresia
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.data.ChoferesActivos
import com.mypk2.myapplication.data.DocumentosChofer
import com.mypk2.myapplication.data.PrivadoRepo
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.privado.PrivadoOperaciones
import com.mypk2.myapplication.data.solicitudes.EstadoSolicitud
import com.mypk2.myapplication.ui.screens.solicitudes.RevisionSolicitud
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.RemoteImage
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.components.rememberToast
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import com.mypk2.myapplication.ui.components.BentoGrid
import com.mypk2.myapplication.ui.components.BentoTile
import com.mypk2.myapplication.ui.components.TileTone
import com.mypk2.myapplication.ui.components.TileVariant
import com.mypk2.myapplication.ui.theme.cruce
import com.mypk2.myapplication.ui.theme.CruceShapes

private val ACTIVE_STATES = setOf("Solicitado", "ContraofertaPasajero", "ContraofertaChofer", "Aceptado", "EnCamino", "En Viaje")

@Composable
fun ITaxiScreen() {
    var tab by remember { mutableStateOf(0) }
    val choferes = remember { mutableStateListOf<ChoferActivo>() }
    val viajes = remember { mutableStateListOf<Viaje>() }
    val historial = remember { mutableStateListOf<Viaje>() }
    val solicitudes = remember { mutableStateListOf<SolicitudChofer>() }
    var tripMode by remember { mutableStateOf(0) } // 0 activos, 1 historial
    var selected by remember { mutableStateOf<SolicitudChofer?>(null) }
    var rechazando by remember { mutableStateOf<SolicitudChofer?>(null) } // pide confirmación antes de rechazar
    var aprobando by remember { mutableStateOf<SolicitudChofer?>(null) } // pide confirmación (nombra al vecino) antes de aprobar
    var avisoAprobacion by remember { mutableStateOf<String?>(null) } // resultado de aprobar, con lo que pasó con el regalo
    var ocupado by remember { mutableStateOf(false) } // una transacción en curso (la revisión no deja repetirla)
    var errorRevision by remember { mutableStateOf<String?>(null) } // por qué no se pudo aprobar o rechazar (el servidor no cambió nada)
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    DisposableEffect(Unit) {
        val r1 = db.collection("choferes_activos").addSnapshotListener { snap, _ ->
            if (snap != null) {
                choferes.clear()
                // Sin uid repetido: la LazyColumn usa el uid como clave y una repetida cierra la app (ChoferesActivos.unicos).
                choferes.addAll(ChoferesActivos.unicos(snap.documents.map { ChoferActivo.from(it) }.filter { it.online }))
            }
        }
        val r2 = db.collection("viajes").addSnapshotListener { snap, _ ->
            if (snap != null) {
                val list = snap.documents.map { Viaje.from(it) }
                viajes.clear(); viajes.addAll(list.filter { it.estado in ACTIVE_STATES })
                historial.clear(); historial.addAll(list.filter { it.estado == "Finalizado" || it.estado == "Cancelado" })
            }
        }
        // Spec 027: solo las `Pendiente` (las aprobadas y rechazadas se conservan y no deben volver a la lista).
        val r3 = db.collection("solicitudes_chofer").whereIn("estado", EstadoSolicitud.VARIANTES_PENDIENTE).addSnapshotListener { snap, _ ->
            if (snap != null) {
                solicitudes.clear()
                solicitudes.addAll(snap.documents.map { SolicitudChofer.from(it) }.filter { EstadoSolicitud.esPendiente(it.estado) })
            }
        }
        onDispose { r1.remove(); r2.remove(); r3.remove() }
    }

    /** Aprobar = UNA transacción (rol + solicitud `Aprobado` + marca de verificación en persona + entrada de auditoría). El regalo (023) va después. */
    fun aprobar(id: String, quien: String) {
        scope.launch {
            ocupado = true; errorRevision = null
            when (val r = PrivadoOperaciones.aprobarSolicitud("chofer", id, id, mapOf("esChofer" to true, "choferStatus" to "Aprobado"))) {
                is ResultadoAccion.Fallo -> errorRevision = r.mensaje
                is ResultadoAccion.Hecho -> {
                    selected = null
                    // El rol ya quedó aprobado: si el regalo falla no se revierte nada, solo se dice (spec 023).
                    avisoAprobacion = "$quien ya es chofer. " + when (val g = MembresiaOperaciones.darRegaloDeBienvenida(id, RolMembresia.TAXI)) {
                        is MembresiaOperaciones.Resultado.Hecho -> MembresiaOperaciones.textoRegalo(g.valor)
                        is MembresiaOperaciones.Resultado.Fallo ->
                            "El regalo de bienvenida no se pudo dar: ${g.mensaje} Puedes darlo con «Ajustar días» en Membresías."
                    }
                }
            }
            ocupado = false
        }
    }
    fun rechazar(id: String) {
        scope.launch {
            ocupado = true; errorRevision = null
            when (val r = PrivadoOperaciones.rechazarSolicitudChofer(id)) {
                is ResultadoAccion.Fallo -> errorRevision = r.mensaje
                is ResultadoAccion.Hecho -> { toast("Solicitud rechazada"); selected = null }
            }
            ocupado = false
        }
    }

    val avgPrice = if (viajes.isNotEmpty())
        viajes.sumOf { if (it.precioFinal > 0) it.precioFinal else it.precioPropuestoPasajero } / viajes.size
    else 0.0

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        PageHeader("Gestión iTaxi", "Choferes y viajes en tiempo real, y aprobación de choferes.")
        // Resumen en Bento: cuatro tarjetas de dato (spec 016).
        BentoGrid(
            listOf(
                { m -> BentoTile(TileVariant.Dato, "Choferes en línea", m, description = "Ahora mismo",
                    icon = Icons.Filled.People, tone = TileTone.Success, value = choferes.size.toString(),
                    contentDescription = "Choferes en línea: ${choferes.size}") },
                { m -> BentoTile(TileVariant.Dato, "Viajes activos", m, description = "En curso",
                    icon = Icons.Filled.DirectionsCar, tone = TileTone.Info, value = viajes.size.toString(),
                    contentDescription = "Viajes activos: ${viajes.size}") },
                { m -> BentoTile(TileVariant.Dato, "Solicitudes", m, description = "Choferes por aprobar",
                    icon = Icons.Filled.People, tone = TileTone.Warning, value = solicitudes.size.toString(),
                    contentDescription = "Solicitudes de chofer por aprobar: ${solicitudes.size}") },
                { m -> BentoTile(TileVariant.Dato, "Tarifa promedio", m, description = "De los viajes activos",
                    icon = Icons.Filled.TrendingUp, tone = TileTone.Primary, value = "S/ ${"%.2f".format(avgPrice)}",
                    contentDescription = "Tarifa promedio: ${"%.2f".format(avgPrice)} soles") },
            ),
            modifier = Modifier.padding(bottom = 14.dp)
        )

        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == 0, { tab = 0 }, { Text("En vivo") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
            FilterChip(tab == 1, { tab = 1 }, { Text("Aprobación (${solicitudes.size})") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
        }

        if (tab == 0) {
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(tripMode == 0, { tripMode = 0 }, { Text("Activos (${viajes.size})", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.cruce.warning, selectedLabelColor = MaterialTheme.colorScheme.onPrimary))
                FilterChip(tripMode == 1, { tripMode = 1 }, { Text("Historial (${historial.size})", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.cruce.warning, selectedLabelColor = MaterialTheme.colorScheme.onPrimary))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text("Choferes activos (${choferes.size})", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                }
                if (choferes.isEmpty()) item { Text("Ningún chofer en línea.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                items(choferes, key = { it.uid }) { c ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.cruce.warning))
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(c.nombre, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Text("Placa: ${c.placa}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                            if (c.latitude != null && c.longitude != null) {
                                Icon(Icons.Filled.LocationOn, null, tint = MaterialTheme.cruce.warning, modifier = Modifier.size(18.dp))
                                Text("${"%.4f".format(c.latitude)}, ${"%.4f".format(c.longitude)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                item {
                    Text(if (tripMode == 0) "Viajes activos" else "Historial de viajes",
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp))
                }
                val lista = if (tripMode == 0) viajes else historial
                if (lista.isEmpty()) item { EmptyState(if (tripMode == 0) "No hay viajes activos." else "No hay viajes en el historial.") }
                items(lista, key = { it.id }) { v -> ViajeCard(v) }
            }
        } else {
            if (solicitudes.isEmpty()) EmptyState("No hay solicitudes de registro pendientes.")
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(solicitudes, key = { it.id }) { s ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.nombre, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Text("Placa: ${s.placa}  ·  ${s.modelo}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                            }
                            Button(onClick = { selected = s }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                                Text("Revisar")
                            }
                        }
                    }
                }
            }
        }
    }

    aprobando?.let { s ->
        val quien = s.nombre.ifBlank { "este vecino" }
        ConfirmarDialog(
            titulo = "¿Aprobar a $quien como chofer?",
            mensaje = "Podrá activarse en iTaxi y recibir viajes. Si el cobro de la membresía está activo, recibirá sus días gratis de bienvenida.",
            textoConfirmar = "Aprobar",
            peligro = false,
            onConfirmar = { aprobar(s.id, quien); aprobando = null },
            onCancelar = { aprobando = null }
        )
    }

    avisoAprobacion?.let { texto ->
        AlertDialog(
            onDismissRequest = { avisoAprobacion = null },
            title = { Text("Solicitud aprobada") },
            text = { Text(texto, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { PrimaryButton("Entendido", onClick = { avisoAprobacion = null }) }
        )
    }

    rechazando?.let { s ->
        ConfirmarDialog(
            titulo = "¿Rechazar la solicitud de ${s.nombre.ifBlank { "este chofer" }}?",
            mensaje = "Su solicitud queda como rechazada y no podrá manejar en iTaxi.",
            textoConfirmar = "Rechazar",
            onConfirmar = { rechazar(s.id); rechazando = null },
            onCancelar = { rechazando = null }
        )
    }

    selected?.let { s ->
        // DNI y fotos de documentos están en solicitudes_chofer/{uid}/documentos/identidad (spec 010; solo dueño y admin).
        var docs by remember(s.id) { mutableStateOf<DocumentosChofer?>(null) }
        var docsEstado by remember(s.id) { mutableStateOf(0) } // 0 cargando, 1 listo, 2 no existe, 3 error
        LaunchedEffect(s.id) {
            runCatching { PrivadoRepo.documentosChofer(s.id) }
                .onSuccess { docs = it; docsEstado = if (it == null) 2 else 1 }
                .onFailure { docsEstado = 3 }
        }
        // Spec 027: la revisión es compartida con Tienda › Solicitudes (dirección, mapa, casilla de la visita en persona, aprobar y rechazar).
        RevisionSolicitud(
            tipo = "chofer", solicitudId = s.id, nombre = s.nombre,
            ocupado = ocupado, error = errorRevision,
            onAprobar = { aprobando = s }, onRechazar = { rechazando = s },
            onCerrar = { selected = null; errorRevision = null }
        ) {
            Text(
                when (docsEstado) {
                    0 -> "DNI: cargando…"
                    1 -> "DNI: ${docs?.dni.orEmpty()}"
                    2 -> "Esta solicitud no tiene documentos personales guardados."
                    else -> "No se pudieron cargar los documentos. Inténtalo de nuevo."
                },
                color = if (docsEstado == 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp)
            )
            Text("Placa: ${s.placa}  ·  ${s.modelo}  ·  ${s.color}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RemoteImage(docs?.fotoDni.orEmpty(), Modifier.weight(1f).height(90.dp), contentDescription = "Foto del DNI")
                RemoteImage(s.fotoVehiculo, Modifier.weight(1f).height(90.dp), contentDescription = "Foto del vehículo")
                RemoteImage(docs?.fotoLicencia.orEmpty(), Modifier.weight(1f).height(90.dp), contentDescription = "Foto de la licencia")
            }
        }
    }
}

@Composable
private fun ViajeCard(v: Viaje) {
    val precio = if (v.precioFinal > 0) v.precioFinal else v.precioPropuestoPasajero
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(v.pasajeroNombre, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text("S/ ${"%.2f".format(precio)}", color = MaterialTheme.cruce.success, fontWeight = FontWeight.SemiBold)
            }
            Text("Chofer: ${v.choferNombre.ifBlank { "Buscando chofer..." }}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            Text("📍 ${v.origenNombre} ➔ ${v.destinoNombre}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(vertical = 4.dp))
            StatusBadge(v.estado)
        }
    }
}
