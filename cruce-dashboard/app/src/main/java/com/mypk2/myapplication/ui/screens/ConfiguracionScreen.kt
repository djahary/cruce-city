package com.mypk2.myapplication.ui.screens
import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.rememberToast
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import com.mypk2.myapplication.ui.theme.cruce
import com.mypk2.myapplication.ui.theme.CruceShapes
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.mypk2.myapplication.ui.theme.ThemeMode
import com.mypk2.myapplication.ui.theme.ThemeSettings

@Composable
fun ConfiguracionScreen() {
    var frase by remember { mutableStateOf("El Pueblo con Futuro") }
    var whatsapp by remember { mutableStateOf("999 888 777") }

    var pushTitulo by remember { mutableStateOf("") }
    var pushCuerpo by remember { mutableStateOf("") }
    var pushLink by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    LaunchedEffect(Unit) {
        runCatching {
            val d = db.collection("appConfig").document("global").get().await()
            if (d.exists()) {
                frase = d.getString("frase") ?: frase
                whatsapp = d.getString("whatsapp") ?: whatsapp
            }
        }
    }

    fun saveConfig() {
        scope.launch {
            runCatching {
                // merge: no se borran del documento los campos que esta pantalla ya no edita (yape, titular).
                db.collection("appConfig").document("global").set(
                    mapOf("frase" to frase, "whatsapp" to whatsapp, "timestamp" to System.currentTimeMillis()),
                    com.google.firebase.firestore.SetOptions.merge()
                ).await()
            }.onSuccess { toast("Ajustes actualizados en Firestore") }
                .onFailure { toast("Error al guardar configuración") }
        }
    }

    fun sendPush() {
        if (pushTitulo.isBlank() || pushCuerpo.isBlank()) { toast("Título y cuerpo son requeridos"); return }
        scope.launch {
            sending = true
            runCatching {
                val users = db.collection("users").get().await()
                val tasks = users.documents.map { u ->
                    db.collection("users").document(u.id).collection("notificaciones").document()
                        .set(mapOf("titulo" to pushTitulo, "descripcion" to pushCuerpo,
                            "link" to pushLink, "tipo" to "global", "leida" to false,
                            "timestamp" to System.currentTimeMillis()))
                }
                tasks.forEach { it.await() }
                db.collection("notificaciones").add(
                    mapOf("titulo" to pushTitulo, "descripcion" to pushCuerpo,
                        "link" to pushLink, "timestamp" to System.currentTimeMillis())
                ).await()
                toast("¡Difusión enviada a ${users.size()} vecinos!")
                pushTitulo = ""; pushCuerpo = ""; pushLink = ""
            }.onFailure { toast("Error al enviar difusión") }
            sending = false
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        PageHeader("Configuración Global", "Ajustes de la aplicación y centro de notificaciones.")

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Ajustes de la Aplicación", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(frase, { frase = it }, label = { Text("Frase del Pueblo (Header Home)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                OutlinedTextField(whatsapp, { whatsapp = it }, label = { Text("Soporte / Ayuda (WhatsApp)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Text("App Version: v1.0.0", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 12.dp))
                Button(onClick = { saveConfig() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Filled.Save, null, Modifier.size(18.dp)); Text(" Guardar Cambios")
                }
            }
        }

        // Apariencia: Claro / Oscuro / Sistema (igual que el panel web). Se guarda en el teléfono.
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Apariencia", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                Text("Elige cómo se ve la app en este teléfono.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ThemeMode.LIGHT to "Claro", ThemeMode.DARK to "Oscuro", ThemeMode.SYSTEM to "Sistema").forEach { (mode, label) ->
                        FilterChip(
                            selected = ThemeSettings.mode == mode,
                            onClick = { ThemeSettings.update(mode) },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Column(Modifier.padding(16.dp)) {
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Icon(Icons.Filled.Campaign, null, tint = MaterialTheme.cruce.warning)
                    Text("  Difusión Masiva (Push)", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                }
                Text("Envía una alerta a todos los usuarios registrados en Cruce City.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 8.dp))
                OutlinedTextField(pushTitulo, { pushTitulo = it }, label = { Text("Título de la notificación") },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pushCuerpo, { pushCuerpo = it }, label = { Text("Cuerpo del mensaje") },
                    minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(pushLink, { pushLink = it }, label = { Text("Link opcional (URL)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Button(onClick = { if (!sending) sendPush() }, enabled = !sending,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.cruce.warning, contentColor = MaterialTheme.cruce.onWarning),
                    modifier = Modifier.padding(top = 12.dp)) {
                    Icon(Icons.Filled.Send, null, Modifier.size(18.dp))
                    Text(if (sending) "  Enviando..." else "  Enviar Alerta Inmediata")
                }
            }
        }
    }
}
