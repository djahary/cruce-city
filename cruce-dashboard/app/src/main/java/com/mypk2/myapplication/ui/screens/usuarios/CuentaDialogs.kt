package com.mypk2.myapplication.ui.screens.usuarios

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.Usuario
import com.mypk2.myapplication.data.privado.Cuenta
import com.mypk2.myapplication.data.usuarios.Baja
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.theme.CruceShapes

/**
 * Spec 026 · «Corregir teléfono»: el campo, la validación (9 dígitos que empiezan por 9, igual que el Directorio) y una confirmación que
 * nombra al vecino. El teléfono está «declarado, no verificado»: lo escribió el propio vecino. Solo cambia `telefono` (no el DNI ni el perfil).
 * El resultado (éxito o error del servidor) lo muestra quien llama tras la confirmación del servidor.
 */
@Composable
fun CorregirTelefonoDialog(
    nombre: String,
    telefonoActual: String,
    ocupado: Boolean,
    error: String?,
    onGuardar: (String) -> Unit,
    onCancelar: () -> Unit,
) {
    var texto by remember { mutableStateOf("") }
    val validacion = Cuenta.validarTelefonoDeclarado(texto)
    AlertDialog(
        onDismissRequest = { if (!ocupado) onCancelar() },
        title = { Text("Corregir el celular de ${nombre.ifBlank { "este vecino" }}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Celular actual: ${Cuenta.textoDeTelefono(telefonoActual.ifBlank { null })}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = texto, onValueChange = { texto = it }, singleLine = true,
                    label = { Text("Celular nuevo (9 números)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    isError = texto.isNotEmpty() && !validacion.ok,
                    supportingText = { if (texto.isNotEmpty() && !validacion.ok) Text(validacion.error) },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                Text(
                    "Quedará como «${Cuenta.LEYENDA_TELEFONO}»: es el número que el vecino dijo, nadie lo comprobó. Solo cambia el celular; no toca su DNI ni su cuenta.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)
                )
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                if (ocupado) Text("Guardando…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { PrimaryButton("Guardar celular", onClick = { if (validacion.ok) onGuardar(validacion.valor) }, enabled = validacion.ok && !ocupado) },
        dismissButton = { SecondaryButton("Cancelar", onClick = onCancelar, enabled = !ocupado) }
    )
}

/**
 * Spec 028 · lista de **cuentas con la baja pendiente**: el vecino pidió eliminar su cuenta y su app no terminó. Cada fila: nombre, «Baja pedida
 * hace X», la insignia **Atascada** o **En proceso** (con texto, no solo color) y, solo en las atascadas (> 1 h), **Completar baja**.
 */
@Composable
fun BajasPendientesLista(
    cuentas: List<Usuario>,
    ahora: Long,
    ocupadoUid: String?,
    onCompletar: (Usuario) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (cuentas.isEmpty()) {
            Text("No hay bajas pendientes.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        cuentas.forEach { u ->
            val estado = Baja.estadoDeBaja(u.enBaja, ahora)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(0.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape = CruceShapes.card
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            u.nombre.ifBlank { "Cuenta sin nombre" }, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f)
                        )
                        if (estado == Baja.EstadoDeBaja.ATASCADA) StatusBadge("Atascada", BadgeColor.RED) else StatusBadge("En proceso", BadgeColor.YELLOW)
                    }
                    Text(
                        "Baja pedida ${Baja.antiguedadDe(u.enBaja, ahora)}.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp)
                    )
                    if (estado == Baja.EstadoDeBaja.ATASCADA) {
                        PrimaryButton(
                            if (ocupadoUid == u.id) "Completando…" else "Completar baja",
                            onClick = { onCompletar(u) }, enabled = ocupadoUid == null,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                        )
                    } else {
                        Text(
                            "Su app todavía puede estar borrando sus datos. Se podrá completar si pasa más de 1 hora.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
