package com.mypk2.myapplication.ui.screens
import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.Publicacion
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.LoadingBox
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.MiniaturaDe
import com.mypk2.myapplication.data.auditoria.AuditoriaRepo
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.ui.components.StatCard
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.components.rememberToast
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import com.mypk2.myapplication.ui.theme.cruce
import com.mypk2.myapplication.ui.theme.CruceShapes

@Composable
fun ComunidadScreen() {
    val posts = remember { mutableStateListOf<Publicacion>() }
    val usersMap = remember { mutableStateMapOf<String, String>() }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<Publicacion?>(null) }
    var confirmDelete by remember { mutableStateOf<Publicacion?>(null) }
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    DisposableEffect(Unit) {
        val regUsers = db.collection("users").addSnapshotListener { snap, _ ->
            if (snap != null) {
                usersMap.clear()
                snap.documents.forEach { usersMap[it.id] = it.getString("nombre") ?: "Vecino" }
            }
        }
        val regPosts = db.collection("publicaciones").addSnapshotListener { snap, e ->
            if (e != null) { loading = false; return@addSnapshotListener }
            if (snap != null) {
                val list = snap.documents.map { Publicacion.from(it) }
                    .sortedByDescending { it.fecha?.toDate()?.time ?: 0L }
                posts.clear(); posts.addAll(list); loading = false
            }
        }
        onDispose { regUsers.remove(); regPosts.remove() }
    }

    fun autorName(p: Publicacion) = if (p.esAnonimo) "Anónimo" else (usersMap[p.uidAutor] ?: "Vecino")

    fun toggleDestacado(p: Publicacion) {
        scope.launch {
            runCatching { db.collection("publicaciones").document(p.id).update("destacado", !p.destacado).await() }
                .onSuccess { toast("Estado destacado actualizado") }
                .onFailure { toast("Error al actualizar destacado") }
        }
    }
    fun delete(p: Publicacion) {
        scope.launch {
            // Spec 030 + 022: UNA transacción borra la publicación, sus `imagenes/*` y deja la entrada `contenido_borrado` (el vecino afectado
            // sale del propio documento; el resumen no lleva el texto de la publicación).
            when (val r = AuditoriaRepo.borrarDocumentoAuditado("publicaciones", p.id, campoUid = "uidAutor", que = "publicación", tipoImagenes = "publicaciones")) {
                is ResultadoAccion.Hecho -> { toast("Post eliminado por moderación"); selected = null }
                is ResultadoAccion.Fallo -> toast(r.mensaje)
            }
        }
    }

    val quejas = posts.count { it.tipo == "Queja" }
    val sugerencias = posts.count { it.tipo == "Sugerencia" }
    val reclamos = posts.count { it.tipo == "Reclamo" }
    val reportados = posts.count { it.reportes > 0 }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        PageHeader("Moderación de Comunidad", "Supervisa el muro de los vecinos en tiempo real.")
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Quejas", quejas.toString(), Icons.Filled.Warning, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.error.copy(alpha = 0.12f), Modifier.weight(1f))
            StatCard("Sugerencias", sugerencias.toString(), Icons.Filled.Star, MaterialTheme.cruce.success, MaterialTheme.cruce.success.copy(alpha = 0.12f), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Reclamos", reclamos.toString(), Icons.Filled.Warning, MaterialTheme.cruce.warning, MaterialTheme.cruce.warning.copy(alpha = 0.12f), Modifier.weight(1f))
            StatCard("Reportados", reportados.toString(), Icons.Filled.Warning, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.error.copy(alpha = 0.12f), Modifier.weight(1f))
        }

        when {
            loading -> LoadingBox("Cargando publicaciones desde Firestore...")
            posts.isEmpty() -> EmptyState("No hay publicaciones en el muro comunitario.")
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(posts, key = { it.id }) { p ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = CruceShapes.card
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(autorName(p), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                StatusBadge(p.tipo)
                            }
                            Text(p.contenido.take(90), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 6.dp))
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically) {
                                if (p.reportes > 0) {
                                    Text("⚠ ${p.reportes}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(end = 8.dp))
                                }
                                IconButton(onClick = { toggleDestacado(p) }) {
                                    Icon(Icons.Filled.Star, "Destacar",
                                        tint = if (p.destacado) MaterialTheme.cruce.accent else MaterialTheme.colorScheme.outline)
                                }
                                IconButton(onClick = { selected = p }) {
                                    Icon(Icons.Filled.Visibility, "Ver", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { confirmDelete = p }) {
                                    Icon(Icons.Filled.Delete, "Eliminar", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selected?.let { p ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("Detalle de Publicación") },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBadge(p.tipo)
                        if (p.destacado) StatusBadge("Destacado", com.mypk2.myapplication.ui.components.BadgeColor.YELLOW)
                    }
                    Text("Por: ${autorName(p)}", fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 12.dp))
                    Text(p.contenido, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                    if (p.imagenUrl.isNotBlank() || p.imagenesVersion.isNotBlank()) {
                        // Spec 022: la miniatura (`imagenes/mini`, 1 lectura al abrir y con caché); no hay fotos completas en el panel.
                        MiniaturaDe("publicaciones", p.id, p.imagenesVersion, p.imagenUrl, Modifier.fillMaxWidth().height(180.dp).padding(top = 12.dp),
                            descripcion = "Foto de la publicación")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = p; selected = null }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cerrar") } }
        )
    }

    confirmDelete?.let { p ->
        val extracto = p.contenido.trim().let { if (it.length > 100) it.take(100) + "…" else it }
        ConfirmarDialog(
            titulo = "¿Eliminar la publicación de ${autorName(p)}?",
            mensaje = (if (extracto.isNotBlank()) "«$extracto»\n\n" else "") + "Desaparece del muro para todos los vecinos. No se puede deshacer.",
            onConfirmar = { delete(p); confirmDelete = null },
            onCancelar = { confirmDelete = null }
        )
    }
}
