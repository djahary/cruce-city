package com.mypk2.myapplication.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.auditoria.AccionAuditoria
import com.mypk2.myapplication.data.auditoria.EntradaLeida
import com.mypk2.myapplication.data.auditoria.LecturaAuditoria
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.screens.auditoria.AuditoriaEstado
import com.mypk2.myapplication.ui.screens.membresia.CargandoMembresias
import com.mypk2.myapplication.ui.screens.membresia.ErrorMembresias

/** Color de la insignia de un grupo de acciones; el nombre del grupo siempre va escrito (nunca solo color). */
private fun grupoAInsignia(grupo: String): BadgeColor = when (grupo) {
    "Solicitudes", "Reportes" -> BadgeColor.BLUE
    "Pagos", "Versiones" -> BadgeColor.GREEN
    "Cuentas" -> BadgeColor.ORANGE
    "Membresías" -> BadgeColor.YELLOW
    else -> BadgeColor.GRAY
}

/**
 * **Historial de acciones** (spec 030, plan-admin-movil.md §5): lo que hicieron los administradores, la más reciente arriba, de 20 en 20.
 * Filtros **Administrador** y **Tipo de acción** (combinables) en `FlowRow` (sin scroll horizontal). **Solo lectura**: no hay editar ni
 * borrar (las reglas tampoco lo permiten) ni botón de limpieza. Sin tiempo real: se lee al abrir, al filtrar y con **Actualizar**.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuditoriaScreen() {
    val scope = rememberCoroutineScope()
    val estado = remember { AuditoriaEstado(scope) }
    LaunchedEffect(Unit) { estado.cargar() }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { PageHeader("Historial de acciones", "Lo que hicieron los administradores. Solo se puede mirar.") }
                SecondaryButton("Actualizar", { estado.cargar() }, icon = Icons.Rounded.Refresh)
            }
        }
        item {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var verAdmin by remember { mutableStateOf(false) }
                Box {
                    SecondaryButton(
                        "Administrador: ${estado.filtros.admin?.let { estado.nombreDe(it) } ?: "Todos"}",
                        { verAdmin = true }, icon = Icons.Rounded.ArrowDropDown
                    )
                    DropdownMenu(expanded = verAdmin, onDismissRequest = { verAdmin = false }) {
                        DropdownMenuItem(text = { Text("Todos") }, onClick = { verAdmin = false; estado.cambiarFiltros(estado.filtros.copy(admin = null)) })
                        estado.administradores.forEach { uid ->
                            DropdownMenuItem(text = { Text(estado.nombreDe(uid)) }, onClick = { verAdmin = false; estado.cambiarFiltros(estado.filtros.copy(admin = uid)) })
                        }
                    }
                }
                var verAccion by remember { mutableStateOf(false) }
                Box {
                    SecondaryButton(
                        "Tipo de acción: ${estado.filtros.accion?.etiqueta ?: "Todas"}",
                        { verAccion = true }, icon = Icons.Rounded.ArrowDropDown
                    )
                    DropdownMenu(expanded = verAccion, onDismissRequest = { verAccion = false }) {
                        DropdownMenuItem(text = { Text("Todas") }, onClick = { verAccion = false; estado.cambiarFiltros(estado.filtros.copy(accion = null)) })
                        AccionAuditoria.porGrupo().forEach { (grupo, acciones) ->
                            DropdownMenuItem(
                                text = { Text(grupo, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                onClick = {}, enabled = false
                            )
                            acciones.forEach { a ->
                                DropdownMenuItem(text = { Text(a.etiqueta) }, onClick = { verAccion = false; estado.cambiarFiltros(estado.filtros.copy(accion = a)) })
                            }
                        }
                    }
                }
            }
        }
        cuerpoDelHistorial(estado)
    }
}

private fun LazyListScope.cuerpoDelHistorial(estado: AuditoriaEstado) {
    when {
        estado.estado == EstadoCarga.Error ->
            item { ErrorMembresias(estado.mensajeError ?: "No se pudo leer el historial", onReintentar = { estado.cargar() }) }
        estado.estado == EstadoCarga.Cargando -> item { CargandoMembresias("Cargando el historial…") }
        estado.lista.isEmpty() -> item {
            EmptyState(
                if (estado.filtros.admin == null && estado.filtros.accion == null) "Todavía no hay acciones registradas."
                else "No hay acciones con ese filtro. Prueba con otro administrador o tipo de acción."
            )
        }
        else -> {
            items(estado.lista.size, key = { estado.lista[it].id }) { i -> TarjetaAuditoria(estado.lista[i], estado.nombreDe(estado.lista[i].adminUid)) }
            if (estado.hayMas) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        estado.errorMas?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                        SecondaryButton(if (estado.cargandoMas) "Cargando…" else "Cargar más", { estado.masResultados() }, enabled = !estado.cargandoMas)
                    }
                }
            }
        }
    }
}

/** Una entrada: fecha y hora de Lima, la acción (con insignia de grupo), quién la hizo, sobre qué y el resumen. */
@Composable
private fun TarjetaAuditoria(e: EntradaLeida, admin: String) {
    val fecha = if (e.en > 0) Vigencia.fechaHoraLima(e.en) else "Sin fecha"
    val etiqueta = AccionAuditoria.etiquetaDe(e.accion)
    val sobre = LecturaAuditoria.rutaEnLenguajeSimple(e.ruta)
    CruceCard(Modifier.fillMaxWidth().semantics { contentDescription = "$etiqueta. $fecha. Por $admin. $sobre. ${e.resumen}" }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Text(etiqueta, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f).padding(end = 8.dp))
                StatusBadge(AccionAuditoria.grupoDe(e.accion), grupoAInsignia(AccionAuditoria.grupoDe(e.accion)))
            }
            Text(fecha, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Por: $admin", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text("Sobre: $sobre", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (e.resumen.isNotBlank()) Text(e.resumen, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
