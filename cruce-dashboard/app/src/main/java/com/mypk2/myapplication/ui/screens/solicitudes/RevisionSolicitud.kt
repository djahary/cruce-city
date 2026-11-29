package com.mypk2.myapplication.ui.screens.solicitudes

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.privado.Direccion
import com.mypk2.myapplication.data.privado.PrivadoOperaciones
import com.mypk2.myapplication.ui.components.DangerButton
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.TouchMin

/**
 * Spec 027 · pantalla de **revisión** de una solicitud de chofer o de vendedor, compartida por iTaxi › Aprobación y Tienda › Solicitudes.
 *
 * Muestra lo que trae la solicitud (`contenido`), la **Dirección** y la **Referencia** (1 lectura, solo al abrir), **«Abrir en el mapa»** y la
 * casilla **«Dirección verificada en persona»**. **Aprobar** se activa solo con la casilla y con una dirección válida; el motivo por el que no
 * está activo se escribe debajo (nunca solo en color). **Rechazar** siempre se puede (también una solicitud antigua sin dirección).
 *
 * Privacidad: la dirección vive solo en el estado de esta pantalla; no va a `Log`, a `DataCache` ni a ninguna caché, y se descarta al cerrar.
 *
 * @param tipo `chofer` o `vendedor` (decide la colección de la dirección).
 * @param contenido lo propio de cada solicitud (DNI, fotos, negocio…), debajo del nombre.
 */
@Composable
fun RevisionSolicitud(
    tipo: String,
    solicitudId: String,
    nombre: String,
    ocupado: Boolean,
    error: String?,
    onAprobar: () -> Unit,
    onRechazar: () -> Unit,
    onCerrar: () -> Unit,
    contenido: @Composable ColumnScope.() -> Unit = {},
) {
    var fase by remember(solicitudId) { mutableStateOf(Direccion.Fase.CARGANDO) }
    var direccion by remember(solicitudId) { mutableStateOf<Direccion.DireccionSolicitud?>(null) }
    var verificada by remember(solicitudId) { mutableStateOf(false) }
    var intento by remember(solicitudId) { mutableIntStateOf(0) }

    LaunchedEffect(solicitudId, intento) {
        fase = Direccion.Fase.CARGANDO
        when (val r = PrivadoOperaciones.direccionDe(tipo, solicitudId)) {
            is ResultadoAccion.Hecho -> { direccion = r.valor; fase = if (r.valor == null) Direccion.Fase.FALTANTE else Direccion.Fase.LISTO }
            is ResultadoAccion.Fallo -> { direccion = null; fase = Direccion.Fase.ERROR }
        }
    }

    val motivo = Direccion.motivoSinAprobar(fase, direccion, verificada)
    val puedeVerificar = fase == Direccion.Fase.LISTO && direccion?.util() == true

    Dialog(onDismissRequest = { if (!ocupado) onCerrar() }) {
        Card(shape = CruceShapes.card, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text(
                    nombre.ifBlank { if (tipo == "vendedor") "Solicitud de vendedor" else "Solicitud de chofer" },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (tipo == "vendedor") "Solicita ser vendedor en la tienda." else "Solicita ser chofer en iTaxi.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                )
                contenido()

                // ----- Dirección (027) -----
                Text(
                    "Dirección", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 16.dp)
                )
                when (fase) {
                    Direccion.Fase.CARGANDO -> Text("Cargando la dirección…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Direccion.Fase.FALTANTE -> Text(
                        "Falta la dirección: es una solicitud antigua. No se puede aprobar, pero sí rechazar.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium
                    )
                    Direccion.Fase.ERROR -> {
                        Text("No se pudo leer la dirección. Revisa tu internet.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        SecondaryButton("Reintentar", onClick = { intento++ }, modifier = Modifier.padding(top = 8.dp))
                    }
                    Direccion.Fase.LISTO -> {
                        val d = direccion
                        Text(d?.direccion.orEmpty().ifBlank { "Sin texto" }, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Referencia: " + d?.referencia.orEmpty().ifBlank { "sin referencia" },
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                        )
                        if (d != null && d.yaVerificada()) {
                            Text(
                                "Ya tenía una verificación anterior; no cuenta: se vuelve a sellar al aprobar.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (d != null && d.util()) AbrirEnElMapa(d.direccion)
                    }
                }

                // ----- Casilla de la visita en persona -----
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = TouchMin).padding(top = 8.dp)
                        .toggleable(value = verificada, enabled = puedeVerificar && !ocupado, role = Role.Checkbox, onValueChange = { verificada = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = verificada, onCheckedChange = null, enabled = puedeVerificar && !ocupado)
                    Text(
                        "Dirección verificada en persona",
                        color = if (puedeVerificar) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp)
                    )
                }
                if (motivo.isNotEmpty()) {
                    Text(motivo, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 4.dp))
                }
                if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                }
                if (ocupado) Text("Guardando…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)

                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DangerButton("Rechazar", onClick = onRechazar, enabled = !ocupado, modifier = Modifier.weight(1f))
                    PrimaryButton("Aprobar", onClick = onAprobar, enabled = motivo.isEmpty() && !ocupado, modifier = Modifier.weight(1f))
                }
                SecondaryButton("Cerrar", onClick = onCerrar, enabled = !ocupado, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
}

/** «Abrir en el mapa»: abre Google Maps o el navegador con la búsqueda por texto (sin permisos ni coordenadas). */
@Composable
private fun AbrirEnElMapa(direccion: String) {
    val ctx = LocalContext.current
    var aviso by remember(direccion) { mutableStateOf<String?>(null) }
    SecondaryButton(
        "Abrir en el mapa", icon = Icons.Filled.Map, modifier = Modifier.padding(top = 8.dp),
        onClick = {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Direccion.urlDeMapa(direccion))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            aviso = try { ctx.startActivity(intent); null } catch (_: ActivityNotFoundException) { "No hay una aplicación para abrir el mapa." }
        }
    )
    aviso?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
}
