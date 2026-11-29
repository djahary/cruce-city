package com.mypk2.myapplication.ui.screens
import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.google.firebase.Timestamp
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.Noticia
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.notifyAllUsers
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.imagenes.ImagenesRepo
import com.mypk2.myapplication.data.imagenes.UrlImagen
import com.mypk2.myapplication.ui.components.MiniaturaDe
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.LoadingBox
import com.mypk2.myapplication.ui.components.RemoteImage
import com.mypk2.myapplication.ui.components.rememberToast
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import androidx.compose.material3.MaterialTheme
import com.mypk2.myapplication.ui.theme.CruceShapes
import androidx.compose.ui.platform.LocalInspectionMode

@Composable
fun NoticiasScreen(initialTab: Int = 0) {
    var tab by remember { mutableStateOf(initialTab.coerceIn(0, 1)) }
    val noticias = DataCache.noticias
    var loading by remember { mutableStateOf(!DataCache.noticiasLoaded) }
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    // Datos del día
    var homePhrase by remember { mutableStateOf(DataCache.homePhrase) }
    val datos = DataCache.datosEducativos

    // Dialogs
    var editing by remember { mutableStateOf<Noticia?>(null) }
    var showNewsDialog by remember { mutableStateOf(false) }
    var deleteNews by remember { mutableStateOf<Noticia?>(null) }
    var factDialogIndex by remember { mutableStateOf<Int?>(null) } // null=cerrado, -1=nuevo, >=0 editar
    var deleteFactIndex by remember { mutableStateOf<Int?>(null) } // dato educativo que se va a eliminar (pide confirmación)
    var factText by remember { mutableStateOf("") }

    suspend fun fetchNoticias() {
        runCatching {
            val snap = db.collection("noticias").get().await()
            val list = snap.documents.map { Noticia.from(it) }
                .sortedByDescending { it.fechaPublicacion?.seconds ?: 0L }
            noticias.clear(); noticias.addAll(list)
            DataCache.noticiasLoaded = true
        }.onFailure { toast("Error al cargar noticias de Firestore") }
        loading = false
    }
    suspend fun fetchHome() {
        runCatching {
            val d = db.collection("appConfig").document("home").get().await()
            if (d.exists()) {
                homePhrase = d.getString("frasePueblo") ?: homePhrase
                DataCache.homePhrase = homePhrase
                @Suppress("UNCHECKED_CAST")
                val arr = d.get("datosEducativos") as? List<String>
                datos.clear(); if (arr != null) datos.addAll(arr)
                DataCache.homeLoaded = true
            }
        }
    }

    val inPreview = LocalInspectionMode.current // en @Preview no hay Firebase
    LaunchedEffect(Unit) { if (!inPreview) { fetchNoticias(); fetchHome() } }

    fun savePhrase() {
        if (homePhrase.isBlank()) { toast("La frase no puede estar vacía"); return }
        scope.launch {
            runCatching {
                db.collection("appConfig").document("home")
                    .set(mapOf("frasePueblo" to homePhrase.trim()), com.google.firebase.firestore.SetOptions.merge()).await()
                DataCache.homePhrase = homePhrase.trim()
            }.onSuccess { toast("Frase de bienvenida actualizada") }
                .onFailure { toast("Error al guardar la frase") }
        }
    }

    fun saveFact() {
        if (factText.isBlank()) { toast("El texto no puede estar vacío"); return }
        val idx = factDialogIndex ?: return
        scope.launch {
            val updated = datos.toMutableList()
            val isNew = idx < 0
            if (isNew) updated.add(factText.trim()) else updated[idx] = factText.trim()
            runCatching {
                db.collection("appConfig").document("home")
                    .set(mapOf("datosEducativos" to updated), com.google.firebase.firestore.SetOptions.merge()).await()
                datos.clear(); datos.addAll(updated)
                // Un dato del día no es una noticia: no se avisa a los vecinos (decisión 0010 §2).
            }.onSuccess { toast(if (isNew) "Dato agregado" else "Dato actualizado"); factDialogIndex = null }
                .onFailure { toast("Error al guardar el dato") }
        }
    }
    fun deleteFact(index: Int) {
        scope.launch {
            val updated = datos.toMutableList().also { it.removeAt(index) }
            runCatching {
                db.collection("appConfig").document("home")
                    .set(mapOf("datosEducativos" to updated), com.google.firebase.firestore.SetOptions.merge()).await()
                datos.clear(); datos.addAll(updated)
            }.onSuccess { toast("Dato eliminado") }.onFailure { toast("Error al eliminar") }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0), // la barra superior de Navigation ya reserva la barra de estado
        floatingActionButton = {
            if (tab == 0) ExtendedFloatingActionButton(
                onClick = { editing = null; showNewsDialog = true },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Nueva Noticia") }
            )
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).padding(16.dp)) {
            com.mypk2.myapplication.ui.components.PageHeader(
                "Gestión de Inicio", "Configura la frase, datos rotativos y noticias del pueblo."
            )
            Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(tab == 0, { tab = 0 }, { Text("Noticias Locales") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
                FilterChip(tab == 1, { tab = 1 }, { Text("Frase y Datos") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
            }

            if (tab == 0) {
                when {
                    loading -> LoadingBox("Procesando con Firestore...")
                    noticias.isEmpty() -> EmptyState("No hay noticias. ¡Publica la primera noticia local!")
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(noticias, key = { it.id }) { n ->
                            NoticiaCard(n, onEdit = { editing = n; showNewsDialog = true }, onDelete = { deleteNews = n })
                        }
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Frase Principal de la Aplicación", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Text("Aparece en la cabecera de la pantalla de inicio del usuario móvil.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 8.dp))
                                OutlinedTextField(homePhrase, { homePhrase = it }, modifier = Modifier.fillMaxWidth())
                                Button(onClick = { savePhrase() },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.padding(top = 8.dp)) { Text("Guardar Frase") }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Datos Educativos y Curiosidades", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Button(onClick = { factText = ""; factDialogIndex = -1 },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                                Icon(Icons.Filled.Add, null, Modifier.size(16.dp)); Text(" Agregar")
                            }
                        }
                    }
                    if (datos.isEmpty()) item { EmptyState("No hay datos educativos.") }
                    items(datos.size) { i ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                                    Text("${i + 1}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(datos[i], color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                                IconButton(onClick = { factText = datos[i]; factDialogIndex = i }) {
                                    Icon(Icons.Filled.Edit, "Editar", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { deleteFactIndex = i }) { Icon(Icons.Filled.Delete, "Eliminar el dato ${i + 1}", tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewsDialog) {
        NewsFormDialog(
            initial = editing,
            onDismiss = { showNewsDialog = false },
            onSave = { titulo, ubic, contenido, imagen ->
                if (titulo.isBlank() || contenido.isBlank()) { toast("Título y contenido son requeridos"); return@NewsFormDialog }
                // Spec 022: las reglas rechazan una URL que no sea `https://` sin explicar por qué: se comprueba antes de tocar la base.
                UrlImagen.validar(imagen)?.let { toast(it); return@NewsFormDialog }
                val actual = editing
                scope.launch {
                    if (actual == null) {
                        // Crear: documento nuevo (sin imágenes todavía), `set` completo.
                        runCatching {
                            val ref = db.collection("noticias").document()
                            ref.set(
                                mapOf(
                                    "idNoticia" to ref.id, "titulo" to titulo.trim(), "contenido" to contenido.trim(), "ubicacion" to ubic,
                                    "imagenUrl" to imagen.trim(), "fechaPublicacion" to Timestamp.now()
                                )
                            ).await()
                            notifyAllUsers("¡Nueva Noticia Local! 📰", titulo.trim(), "comunidad")
                        }.onSuccess { toast("Noticia publicada"); showNewsDialog = false; fetchNoticias() }
                            .onFailure { toast("Error al guardar la noticia") }
                    } else {
                        // Editar: `update` con SOLO lo que cambió. Un `set` reemplazaría el documento y borraría `imagenesVersion` y `numImagenes`
                        // (la foto subida desde el panel web desaparecería). Una foto antigua en base64 se quita en la misma escritura.
                        val cambios = buildMap<String, Any?> {
                            if (titulo.trim() != actual.titulo) put("titulo", titulo.trim())
                            if (contenido.trim() != actual.contenido) put("contenido", contenido.trim())
                            if (ubic != actual.ubicacion) put("ubicacion", ubic)
                            if (imagen.trim() != UrlImagen.valorInicialDelCampo(actual.imagenUrl)) put("imagenUrl", imagen.trim())
                        }
                        when (val r = ImagenesRepo.actualizarSinPerder("noticias", actual.id, "noticias", cambios)) {
                            is ResultadoAccion.Hecho -> { toast("Noticia actualizada"); showNewsDialog = false; fetchNoticias() }
                            is ResultadoAccion.Fallo -> toast(r.mensaje)
                        }
                    }
                }
            }
        )
    }

    deleteNews?.let { n ->
        ConfirmarDialog(
            titulo = "¿Eliminar «${n.titulo.ifBlank { "esta noticia" }}»?",
            mensaje = "La noticia desaparece de la app para todos los vecinos. No se puede deshacer.",
            onConfirmar = {
                scope.launch {
                    // Spec 022: se borran también `imagenes/*` en la misma transacción (sin subdocumentos huérfanos). No se audita (0026 §11).
                    when (val r = AuditoriaRepo.borrarDocumentoAuditado("noticias", n.id, tipoImagenes = "noticias", registrar = false)) {
                        is ResultadoAccion.Hecho -> { toast("Noticia eliminada"); fetchNoticias() }
                        is ResultadoAccion.Fallo -> toast(r.mensaje)
                    }
                }; deleteNews = null
            },
            onCancelar = { deleteNews = null }
        )
    }

    deleteFactIndex?.let { i ->
        val texto = datos.getOrNull(i)
        if (texto == null) deleteFactIndex = null
        else ConfirmarDialog(
            titulo = "¿Eliminar el dato n.º ${i + 1}?",
            mensaje = "«${if (texto.length > 120) texto.take(120) + "…" else texto}» dejará de mostrarse como dato del día. No se puede deshacer.",
            onConfirmar = { deleteFact(i); deleteFactIndex = null },
            onCancelar = { deleteFactIndex = null }
        )
    }

    factDialogIndex?.let { idx ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { factDialogIndex = null },
            title = { Text(if (idx >= 0) "Editar Dato del Día" else "Nuevo Dato Educativo") },
            text = { OutlinedTextField(factText, { factText = it }, label = { Text("Contenido del dato") },
                modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = { saveFact() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                    Text("Guardar")
                }
            },
            dismissButton = { OutlinedButton(onClick = { factDialogIndex = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun NoticiaCard(n: Noticia, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card) {
        Column(Modifier.fillMaxWidth()) {
            MiniaturaDe(
                "noticias", n.id, n.imagenesVersion, n.imagenUrl,
                Modifier.fillMaxWidth().height(170.dp), descripcion = "Foto de la noticia ${n.titulo}", cornerRadius = 0.dp
            )
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 12.dp, end = 4.dp, bottom = 6.dp),
                verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(end = 8.dp, bottom = 6.dp)) {
                    Text(n.titulo, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                    Text(n.contenido.take(90), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                        modifier = Modifier.padding(top = 4.dp))
                    Text("📍 ${n.ubicacion}  ·  ${formatTs(n.fechaPublicacion)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 6.dp))
                }
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "Editar", tint = MaterialTheme.colorScheme.primary) }
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Eliminar", tint = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewsFormDialog(
    initial: Noticia?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var titulo by remember { mutableStateOf(initial?.titulo ?: "") }
    var ubicacion by remember { mutableStateOf(initial?.ubicacion ?: "Cruce el Milagro") }
    var contenido by remember { mutableStateOf(initial?.contenido ?: "") }
    // Una foto antigua (base64 dentro del documento) no cabe en un campo de texto ni se puede guardar de nuevo: el campo empieza vacío y se avisa.
    var imagen by remember { mutableStateOf(UrlImagen.valorInicialDelCampo(initial?.imagenUrl)) }
    val ubicaciones = listOf("Cruce el Milagro", "Pacasmayo", "San Pedro de Lloc")

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = CruceShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text(if (initial != null) "Editar Noticia" else "Nueva Noticia Local",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(titulo, { titulo = it }, label = { Text("Título") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                Text("Ubicación", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 10.dp))
                // FlowRow: con tres chips en una sola fila, «San Pedro de Lloc» se quedaba sin ancho y se partía letra por letra.
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ubicaciones.forEach {
                        FilterChip(ubicacion == it, { ubicacion = it }, { Text(it, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer))
                    }
                }
                OutlinedTextField(contenido, { contenido = it }, label = { Text("Contenido completo") },
                    minLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                OutlinedTextField(imagen, { imagen = it }, label = { Text("URL de imagen de portada (https://…)") },
                    isError = UrlImagen.validar(imagen) != null, supportingText = { UrlImagen.validar(imagen)?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                if (initial != null && initial.imagenesVersion.isNotBlank()) {
                    Text("Esta noticia ya tiene una foto subida desde el panel web: se conserva al guardar y es la que se muestra. El enlace queda de respaldo.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                } else if (UrlImagen.esFotoAntigua(initial?.imagenUrl)) {
                    Text("Esta noticia trae una foto antigua guardada dentro del documento. Si guardas sin pegar un enlace https://, esa foto se quita.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
                if (UrlImagen.validar(imagen) == null && imagen.isNotBlank()) {
                    RemoteImage(imagen, Modifier.fillMaxWidth().height(140.dp).padding(top = 10.dp))
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Button(onClick = { onSave(titulo, ubicacion, contenido, imagen) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.padding(start = 8.dp)) {
                        Text(if (initial != null) "Guardar" else "Publicar")
                    }
                }
            }
        }
    }
}

private fun formatTs(ts: Timestamp?): String {
    if (ts == null) return "Reciente"
    return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es")).format(ts.toDate())
}
  