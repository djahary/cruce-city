package com.mypk2.myapplication.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.DatosPrivados
import com.mypk2.myapplication.data.PrivadoRepo
import com.mypk2.myapplication.data.Usuario
import com.mypk2.myapplication.data.UsuarioBusqueda
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.privado.Cuenta
import com.mypk2.myapplication.data.privado.PrivadoOperaciones
import com.mypk2.myapplication.data.usuarios.CuentasRepo
import com.mypk2.myapplication.ui.components.Confirmacion
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.ConfirmarPendiente
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.LoadingBox
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.rememberToast
import com.mypk2.myapplication.ui.screens.usuarios.BajasPendientesLista
import com.mypk2.myapplication.ui.screens.usuarios.CorregirTelefonoDialog
import kotlinx.coroutines.launch
import androidx.compose.material3.MaterialTheme
import com.mypk2.myapplication.ui.theme.cruce
import com.mypk2.myapplication.ui.theme.CruceShapes

/** Resultado de la última acción, que se queda arriba hasta que se lee (solo se escribe tras la confirmación del servidor). */
private data class Resultado(val esError: Boolean, val texto: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsuariosScreen() {
    val usuarios = DataCache.usuarios
    var loading by remember { mutableStateOf(!DataCache.usuariosLoaded) }
    var search by remember { mutableStateOf("") }
    var suspendTarget by remember { mutableStateOf<Usuario?>(null) }
    var confirmar by remember { mutableStateOf<Confirmacion?>(null) }
    var resultado by remember { mutableStateOf<Resultado?>(null) }
    // Spec 026: Corregir teléfono.
    var corregir by remember { mutableStateOf<Usuario?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var errorCorregir by remember { mutableStateOf<String?>(null) }
    // Spec 028: bajas pendientes.
    var bajasAbiertas by remember { mutableStateOf(false) }
    var completarBaja by remember { mutableStateOf<Usuario?>(null) }
    var ocupadoBaja by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    suspend fun cargar() {
        runCatching {
            val snap = db.collection("users").get().await()
            usuarios.clear()
            usuarios.addAll(snap.documents.map { Usuario.from(it) })
            DataCache.usuariosLoaded = true
        }.onFailure { toast("Error al cargar usuarios de Firestore") }
        loading = false
        // DNI y celular ya no están en el perfil público: una sola consulta de grupo (solo admin), spec 010.
        runCatching {
            val privados = PrivadoRepo.cargarPrivados()
            DataCache.privados.clear(); DataCache.privados.putAll(privados)
        }.onFailure { toast("No se pudieron cargar el celular y el DNI") }
    }
    LaunchedEffect(Unit) { cargar() }

    fun updateLocal(u: Usuario, nuevo: Usuario) {
        val idx = usuarios.indexOfFirst { it.id == u.id }
        if (idx >= 0) usuarios[idx] = nuevo
    }

    /** Muestra el resultado de una acción: el éxito dice qué pasó; el fallo trae el motivo y que no se cambió nada. */
    fun decir(r: ResultadoAccion<*>, exito: String, alExito: () -> Unit = {}) {
        when (r) {
            is ResultadoAccion.Hecho -> { resultado = Resultado(false, exito); alExito() }
            is ResultadoAccion.Fallo -> resultado = Resultado(true, r.mensaje)
        }
    }

    // Cada acción es UNA transacción con su entrada de auditoría (spec 030): o queda todo o no queda nada.
    fun toggleRole(u: Usuario, field: String, newVal: Boolean) {
        scope.launch {
            decir(CuentasRepo.cambiarRol(u.id, field, newVal), "Rol actualizado.") {
                updateLocal(u, if (field == "esVendedor") u.copy(esVendedor = newVal) else u.copy(esChofer = newVal))
            }
        }
    }

    fun suspender(u: Usuario, motivo: String) {
        scope.launch {
            decir(CuentasRepo.suspender(u.id, motivo), "Cuenta suspendida.") { updateLocal(u, u.copy(suspendido = true, motivoSuspension = motivo.trim())) }
        }
    }

    fun reactivar(u: Usuario) {
        scope.launch {
            decir(CuentasRepo.reactivar(u.id), "Cuenta reactivada.") { updateLocal(u, u.copy(suspendido = false, motivoSuspension = "")) }
        }
    }

    /**
     * Quitar un rol cambia lo que la persona puede hacer en la app: pide confirmación con su nombre.
     * Dar Vendedor o Chofer es la acción normal y no pregunta.
     * No hay rol de administrador aquí: el admin real es el claim que asigna `set-admin` (decisión 0010 §3).
     */
    fun cambiarRol(u: Usuario, field: String, etiqueta: String, nuevo: Boolean) {
        val quien = u.nombre.ifBlank { "este vecino" }
        when {
            !nuevo -> confirmar = Confirmacion(
                titulo = "¿Quitar el rol «$etiqueta» a $quien?",
                mensaje = "Pierde de inmediato lo que ese rol le permite hacer en la app. Se puede volver a dar desde esta pantalla.",
                textoConfirmar = "Quitar rol"
            ) { toggleRole(u, field, false) }
            else -> toggleRole(u, field, true)
        }
    }

    /** Spec 026: libera la reserva del DNI. Lee `dnis/{dni}` ANTES: si ya está libre no se ofrece; si no, confirma con el nombre. */
    fun liberarDni(u: Usuario, dni: String) {
        scope.launch {
            when (val r = PrivadoOperaciones.reservaDeDni(dni)) {
                is ResultadoAccion.Fallo -> resultado = Resultado(true, r.mensaje)
                is ResultadoAccion.Hecho -> {
                    val uidReserva = r.valor
                    if (uidReserva == null) {
                        resultado = Resultado(false, "Este DNI ya está libre: no hay nada que liberar.")
                    } else {
                        val quien = u.nombre.ifBlank { "este vecino" }
                        val deOtra = uidReserva != u.id
                        confirmar = Confirmacion(
                            titulo = "¿Liberar el DNI de $quien?",
                            mensaje = (if (deOtra) "La reserva de este DNI la tiene OTRA cuenta (no la de $quien). " else "") +
                                "El vecino conserva su cuenta y sus datos; la reserva del DNI se borra y la app se lo volverá a pedir. " +
                                "Úsalo cuando una cuenta falsa ocupó un DNI ajeno (suspéndela antes) o cuando el DNI se escribió mal. " +
                                "Queda registrado quién lo hizo y cuándo, sin el número de DNI.",
                            textoConfirmar = "Liberar DNI"
                        ) {
                            scope.launch { decir(PrivadoOperaciones.liberarDni(dni, uidReserva), "DNI liberado. La reserva se borró; $quien conserva su cuenta.") }
                        }
                    }
                }
            }
        }
    }

    val ahora = System.currentTimeMillis()
    val conBaja = usuarios.filter { it.enBaja > 0 }.sortedByDescending { it.enBaja }
    val filtrados = usuarios.filter { UsuarioBusqueda.coincide(it, DataCache.privados[it.id], search) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        PageHeader("Gestión de Vecinos", "Administra roles, accesos y suspensión de cuentas.")
        resultado?.let { r ->
            Card(
                colors = CardDefaults.cardColors(containerColor = if (r.esError) MaterialTheme.cruce.errorContainer else MaterialTheme.cruce.successContainer),
                elevation = CardDefaults.cardElevation(0.dp), shape = CruceShapes.card, modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.texto, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        color = if (r.esError) MaterialTheme.cruce.onErrorContainer else MaterialTheme.cruce.onSuccessContainer
                    )
                    TextButton(onClick = { resultado = null }) { Text("Entendido") }
                }
            }
        }

        if (bajasAbiertas) {
            // ---------- Spec 028: cuentas con la baja pendiente ----------
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Text("Bajas pendientes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Vecinos que pidieron eliminar su cuenta y cuya app no terminó de borrar sus datos. Si pasó más de 1 hora, puedes completar la baja.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
                BajasPendientesLista(conBaja, ahora, ocupadoBaja) { completarBaja = it }
                SecondaryButton("Volver a los vecinos", onClick = { bajasAbiertas = false }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            }
        } else {
            Text(
                "Los administradores se gestionan con el script set-admin. Si una cuenta falsa ocupó el DNI de otra persona: suspéndela y usa «Liberar DNI» en su ficha.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            if (conBaja.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.cruce.warningContainer),
                    elevation = CardDefaults.cardElevation(0.dp), shape = CruceShapes.card,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        .clickable(role = Role.Button, onClickLabel = "Revisar las bajas pendientes") { bajasAbiertas = true }
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Bajas pendientes: ${conBaja.size}", fontWeight = FontWeight.SemiBold, color = MaterialTheme.cruce.onWarningContainer, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Cuentas que pidieron eliminarse y no terminaron. Toca para revisarlas.",
                            color = MaterialTheme.cruce.onWarningContainer, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Buscar por nombre, celular o DNI...") },
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            )

            when {
                loading -> LoadingBox("Cargando vecinos de Firestore...")
                filtrados.isEmpty() -> EmptyState("No se encontraron vecinos registrados.")
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filtrados, key = { it.id }) { u ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            border = BorderStroke(1.dp, if (u.suspendido) MaterialTheme.colorScheme.error.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant),
                            shape = CruceShapes.card
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(u.nombre.ifBlank { "Vecino sin nombre" },
                                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f))
                                    if (u.suspendido) StatusBadge("Suspendida", BadgeColor.RED)
                                }
                                val priv: DatosPrivados? = DataCache.privados[u.id]
                                // Spec 026: el celular lo escribió el vecino y nadie lo comprobó: se rotula «declarado, no verificado».
                                Text("Cel: ${Cuenta.textoDeTelefono(priv?.telefono)}  ·  DNI: ${priv?.dni?.ifBlank { null } ?: "N/A"}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))

                                if (u.suspendido && u.motivoSuspension.isNotBlank()) {
                                    Box(
                                        Modifier.fillMaxWidth().padding(top = 10.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f))
                                            .padding(10.dp)
                                    ) {
                                        Text("Motivo: ${u.motivoSuspension}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                    }
                                }

                                RoleRow("Es Vendedor", u.esVendedor) { cambiarRol(u, "esVendedor", "Vendedor", it) }
                                RoleRow("Es Chofer", u.esChofer) { cambiarRol(u, "esChofer", "Chofer", it) }

                                // Spec 026: Corregir teléfono y Liberar DNI (solo si hay datos privados / un DNI de 8 dígitos).
                                if (priv != null) {
                                    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SecondaryButton("Corregir celular", onClick = { errorCorregir = null; corregir = u })
                                        if (Cuenta.puedeLiberarDni(priv.dni)) SecondaryButton("Liberar DNI", onClick = { liberarDni(u, priv.dni) })
                                    }
                                }

                                if (u.suspendido) {
                                    Button(
                                        onClick = { reactivar(u) },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.cruce.success, contentColor = MaterialTheme.cruce.onSuccess),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                    ) {
                                        Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp))
                                        Text("  Reactivar cuenta")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { suspendTarget = u },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                                    ) {
                                        Icon(Icons.Filled.Block, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                        Text("  Suspender cuenta", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    ConfirmarPendiente(confirmar) { confirmar = null }

    suspendTarget?.let { u ->
        SuspendDialog(
            usuario = u,
            onDismiss = { suspendTarget = null },
            onConfirm = { motivo -> suspender(u, motivo); suspendTarget = null }
        )
    }

    corregir?.let { u ->
        CorregirTelefonoDialog(
            nombre = u.nombre, telefonoActual = DataCache.privados[u.id]?.telefono.orEmpty(),
            ocupado = ocupado, error = errorCorregir,
            onGuardar = { telefono ->
                scope.launch {
                    ocupado = true; errorCorregir = null
                    when (val r = PrivadoOperaciones.corregirTelefono(u.id, telefono)) {
                        is ResultadoAccion.Fallo -> errorCorregir = r.mensaje
                        is ResultadoAccion.Hecho -> {
                            // Solo `telefono` cambió: se actualiza la copia en memoria sin recargar.
                            DataCache.privados[u.id]?.let { DataCache.privados[u.id] = it.copy(telefono = telefono) }
                            resultado = Resultado(false, "Celular de ${u.nombre.ifBlank { "este vecino" }} corregido (${Cuenta.LEYENDA_TELEFONO}).")
                            corregir = null
                        }
                    }
                    ocupado = false
                }
            },
            onCancelar = { corregir = null }
        )
    }

    completarBaja?.let { u ->
        val quien = u.nombre.ifBlank { "esta cuenta" }
        ConfirmarDialog(
            titulo = "¿Completar la baja de $quien?",
            mensaje = "Se borran su perfil, sus datos privados (celular y DNI) y la reserva de su DNI. Solo queda la constancia de que aceptó el aviso de privacidad " +
                "(sin DNI, celular ni nombre). No se puede deshacer. Lo que el vecino no alcanzó a borrar de su cuenta (publicaciones, pedidos, chats) no se borra desde aquí.",
            textoConfirmar = "Completar baja",
            onConfirmar = {
                completarBaja = null
                scope.launch {
                    ocupadoBaja = u.id
                    when (val r = CuentasRepo.completarBaja(u.id, u.enBaja)) {
                        is ResultadoAccion.Hecho -> {
                            usuarios.removeAll { it.id == u.id }; DataCache.privados.remove(u.id)
                            resultado = Resultado(false, "Baja de $quien completada. Se borraron su perfil, sus datos privados y la reserva de su DNI.")
                        }
                        is ResultadoAccion.Fallo -> {
                            resultado = Resultado(true, r.mensaje)
                            // Si otra persona (o la app del vecino) se adelantó, se refresca la lista para no seguir ofreciendo lo que ya no existe.
                            if (r.codigo == "ya-completada" || r.codigo == "sin-baja" || r.codigo == "cambio") cargar()
                        }
                    }
                    ocupadoBaja = null
                }
            },
            onCancelar = { completarBaja = null }
        )
    }
}

@Composable
private fun SuspendDialog(usuario: Usuario, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var motivo by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Suspender cuenta") },
        text = {
            Column {
                Text(
                    "La cuenta de ${usuario.nombre.ifBlank { "este vecino" }} será suspendida y se le notificará el motivo.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it },
                    label = { Text("Motivo de la suspensión") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (motivo.isNotBlank()) onConfirm(motivo) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("Suspender") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun RoleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.cruce.success)
        )
    }
}
