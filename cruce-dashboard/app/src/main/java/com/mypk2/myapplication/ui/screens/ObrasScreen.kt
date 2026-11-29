package com.mypk2.myapplication.ui.screens
import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.Obra
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.notifyAllUsers
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.LoadingBox
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.RemoteImage
import com.mypk2.myapplication.ui.components.MiniaturaDe
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.imagenes.ImagenesRepo
import com.mypk2.myapplication.data.imagenes.UrlImagen
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.components.rememberToast
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.MaterialTheme
import com.mypk2.myapplication.ui.theme.cruce
import com.mypk2.myapplication.ui.theme.CruceShapes

private val ESTADOS = listOf("En Planificación", "En Ejecución", "Finalizado")

private fun shortDate(): String {
    val day = SimpleDateFormat("d", Locale("es")).format(Date())
    val mon = SimpleDateFormat("MMM", Locale("es")).format(Date()).replace(".", "")
    return "$day $mon"
}

@Composable
fun ObrasScreen() {
    val obras = DataCache.obras
    var loading by remember { mutableStateOf(!DataCache.obrasLoaded) }
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Obra?>(null) }
    var updateObra by remember { mutableStateOf<Obra?>(null) }
    var deleteObra by remember { mutableStateOf<Obra?>(null) }

    suspend fun fetch() {
        runCatching {
            val snap = db.collection("obras").get().await()
            obras.clear(); obras.addAll(snap.documents.map { Obra.from(it) })
            DataCache.obrasLoaded = true
        }.onFailure { toast("Error al cargar obras de Firestore") }
        loading = false
    }
    LaunchedEffect(Unit) { fetch() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0), // la barra superior de Navigation ya reserva la barra de estado
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = null; showForm = true },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Nueva Obra") }
            )
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).padding(16.dp)) {
            PageHeader("Plan de Obras", "Registra y actualiza el avance de los proyectos del pueblo.")
            when {
                loading -> LoadingBox("Sincronizando con Firestore...")
                obras.isEmpty() -> EmptyState("No hay proyectos. ¡Crea el primer plan de obra!")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(obras, key = { it.id }) { o ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                // Spec 022: la lista pinta la miniatura (`imagenes/mini`, 1 lectura por fila visible) o, sin foto subida, el enlace.
                                if (o.imagenesVersion.isNotBlank() || o.imageUrl.isNotBlank()) {
                                    MiniaturaDe("obras", o.id, o.imagenesVersion, o.imageUrl, Modifier.fillMaxWidth().height(120.dp).padding(bottom = 10.dp),
                                        descripcion = "Foto de la obra ${o.titulo}")
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(o.titulo, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                    StatusBadge(o.estado)
                                }
                                Text(o.descripcionCorta.ifBlank { o.descripcionCompleta.take(90) },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                                LinearProgressIndicator(
                                    progress = { o.progreso / 100f },
                                    color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.background,
                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                                )
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("${o.progreso}%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Row {
                                        IconButton(onClick = { updateObra = o }) {
                                            Icon(Icons.Filled.PlaylistAdd, "Avance", tint = MaterialTheme.cruce.success)
                                        }
                                        IconButton(onClick = { editing = o; showForm = true }) {
                                            Icon(Icons.Filled.Edit, "Editar", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        IconButton(onClick = { deleteObra = o }) {
                                            Icon(Icons.Filled.Delete, "Eliminar", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        ObraFormDialog(initial = editing, onDismiss = { showForm = false },
            onSave = { titulo, estado, progreso, desc, img ->
                if (titulo.isBlank() || desc.isBlank()) { toast("Título y descripción obligatorios"); return@ObraFormDialog }
                // Spec 022: las reglas rechazan una URL que no sea `https://` sin explicar por qué: se comprueba antes de tocar la base.
                UrlImagen.validar(img)?.let { toast(it); return@ObraFormDialog }
                val actual = editing
                val descCorta = if (desc.length > 90) desc.substring(0, 87) + "..." else desc
                scope.launch {
                    if (actual == null) {
                        // Crear: documento nuevo, `set` completo.
                        runCatching {
                            val ref = db.collection("obras").document()
                            val newItem = mapOf("fecha" to shortDate(), "mensaje" to "Inicio de obra con planificación registrada.")
                            ref.set(
                                mapOf(
                                    "id" to ref.id, "titulo" to titulo.trim(),
                                    "descripcionCompleta" to desc.trim(), "descripcionCorta" to descCorta,
                                    "estado" to estado, "imageUrl" to img.trim(),
                                    "progreso" to progreso, "fechaActualizacion" to "Hoy", "timeline" to listOf(newItem)
                                )
                            ).await()
                            notifyAllUsers("¡Nuevo Proyecto de Obra! 🏗️", titulo.trim(), "obra")
                        }.onSuccess { toast("Proyecto registrado"); showForm = false; fetch() }
                            .onFailure { toast("Error al guardar la obra") }
                    } else {
                        // Editar: `update` con SOLO lo que cambió. Un `set` reemplazaría el documento y borraría `imagenesVersion`, `numImagenes`
                        // y la lista de avances. La línea de tiempo no se toca (salvo que estuviera vacía).
                        val cambios = buildMap<String, Any?> {
                            if (titulo.trim() != actual.titulo) put("titulo", titulo.trim())
                            if (desc.trim() != actual.descripcionCompleta) { put("descripcionCompleta", desc.trim()); put("descripcionCorta", descCorta) }
                            if (estado != actual.estado) put("estado", estado)
                            if (progreso != actual.progreso) put("progreso", progreso)
                            if (img.trim() != UrlImagen.valorInicialDelCampo(actual.imageUrl)) put("imageUrl", img.trim())
                            put("fechaActualizacion", "Hoy")
                            if (actual.timeline.isEmpty()) {
                                put("timeline", listOf(mapOf("fecha" to shortDate(), "mensaje" to "Información del proyecto actualizada.")))
                            }
                        }
                        when (val r = ImagenesRepo.actualizarSinPerder("obras", actual.id, "obras", cambios)) {
                            is ResultadoAccion.Hecho -> { toast("Proyecto actualizado"); showForm = false; fetch() }
                            is ResultadoAccion.Fallo -> toast(r.mensaje)
                        }
                    }
                }
            })
    }

    updateObra?.let { o ->
        TimelineUpdateDialog(obra = o, onDismiss = { updateObra = null },
            onSave = { mensaje, progreso, statusChange ->
                if (mensaje.isBlank()) { toast("El mensaje de avance es obligatorio"); return@TimelineUpdateDialog }
                scope.launch {
                    runCatching {
                        val ref = db.collection("obras").document(o.id)
                        val current = (o.timeline.map { mapOf("fecha" to it.fecha, "mensaje" to it.mensaje) })
                        val newUpdate = mapOf("fecha" to shortDate(), "mensaje" to mensaje.trim())
                        val finalStatus = if (statusChange == "Mantener Estado Actual") o.estado else statusChange
                        val updated = listOf(newUpdate) + current
                        ref.update(mapOf(
                            "progreso" to progreso, "estado" to finalStatus,
                            "fechaActualizacion" to "Hace un momento", "timeline" to updated
                        )).await()
                        notifyAllUsers("¡Actualización de Obra! 🏗️", "Avance en \"${o.titulo}\": ${mensaje.trim()}", "obra")
                    }.onSuccess { toast("Avance añadido con éxito"); updateObra = null; fetch() }
                        .onFailure { toast("Error al registrar avance") }
                }
            })
    }

    deleteObra?.let { o ->
        ConfirmarDialog(
            titulo = "¿Eliminar «${o.titulo.ifBlank { "este proyecto" }}»?",
            mensaje = "El proyecto y su línea de tiempo desaparecen del plan de obras. No se puede deshacer.",
            onConfirmar = {
                scope.launch {
                    // Spec 022: se borran también `imagenes/*` en la misma transacción. No se audita (0026 §11).
                    when (val r = AuditoriaRepo.borrarDocumentoAuditado("obras", o.id, tipoImagenes = "obras", registrar = false)) {
                        is ResultadoAccion.Hecho -> { toast("Proyecto eliminado"); fetch() }
                        is ResultadoAccion.Fallo -> toast(r.mensaje)
                    }
                }; deleteObra = null
            },
            onCancelar = { deleteObra = null })
    }
}

@Composable
private fun ObraFormDialog(
    initial: Obra?,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, String, String) -> Unit
) {
    var titulo by remember { mutableStateOf(initial?.titulo ?: "") }
    var estado by remember { mutableStateOf(initial?.estado ?: "En Planificación") }
    var progreso by remember { mutableStateOf((initial?.progreso ?: 0).toString()) }
    var desc by remember { mutableStateOf(initial?.descripcionCompleta ?: "") }
    // Una foto antigua (base64 dentro del documento) no cabe en un campo de texto ni se puede guardar de nuevo: el campo empieza vacío y se avisa.
    var img by remember { mutableStateOf(UrlImagen.valorInicialDelCampo(initial?.imageUrl)) }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = CruceShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text(if (initial != null) "Editar Proyecto" else "Registrar Nuevo Proyecto",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(titulo, { titulo = it }, label = { Text("Título de la obra") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                Text("Estado", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ESTADOS.forEach {
                        FilterChip(estado == it, { estado = it }, { Text(it, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
                    }
                }
                OutlinedTextField(progreso, { v -> progreso = v.filter { it.isDigit() } },
                    label = { Text("Progreso (%)") }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                OutlinedTextField(desc, { desc = it }, label = { Text("Descripción completa") },
                    minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                OutlinedTextField(img, { img = it }, label = { Text("URL de imagen (https://…)") },
                    isError = UrlImagen.validar(img) != null, supportingText = { UrlImagen.validar(img)?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                if (initial != null && initial.imagenesVersion.isNotBlank()) {
                    Text("Esta obra ya tiene una foto subida desde el panel web: se conserva al guardar y es la que se muestra. El enlace queda de respaldo.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                } else if (UrlImagen.esFotoAntigua(initial?.imageUrl)) {
                    Text("Esta obra trae una foto antigua guardada dentro del documento. Si guardas sin pegar un enlace https://, esa foto se quita.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
                if (UrlImagen.validar(img) == null && img.isNotBlank()) RemoteImage(img, Modifier.fillMaxWidth().height(130.dp).padding(top = 10.dp))
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Button(onClick = { onSave(titulo, estado, progreso.toIntOrNull() ?: 0, desc, img) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.padding(start = 8.dp)) {
                        Text(if (initial != null) "Guardar" else "Registrar")
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineUpdateDialog(
    obra: Obra,
    onDismiss: () -> Unit,
    onSave: (String, Int, String) -> Unit
) {
    var mensaje by remember { mutableStateOf("") }
    var progreso by remember { mutableStateOf(obra.progreso.toString()) }
    var statusChange by remember { mutableStateOf("Mantener Estado Actual") }
    val opciones = listOf("Mantener Estado Actual") + ESTADOS

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = CruceShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("Registrar Avance: ${obra.titulo}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(mensaje, { mensaje = it }, label = { Text("Mensaje de avance") },
                    minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                OutlinedTextField(progreso, { v -> progreso = v.filter { it.isDigit() } },
                    label = { Text("Progreso (0-100%)") }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                Text("Cambiar estado", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                Column {
                    opciones.forEach {
                        FilterChip(statusChange == it, { statusChange = it }, { Text(it, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.cruce.warning, selectedLabelColor = MaterialTheme.colorScheme.onPrimary),
                            modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Button(onClick = { onSave(mensaje, progreso.toIntOrNull() ?: 0, statusChange) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.cruce.warning, contentColor = MaterialTheme.cruce.onWarning),
                        modifier = Modifier.padding(start = 8.dp)) { Text("Guardar y Notificar") }
                }
            }
        }
    }
}