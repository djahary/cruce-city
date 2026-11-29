package com.mypk2.myapplication.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.data.reportes.Categoria
import com.mypk2.myapplication.data.reportes.EstadoReporte
import com.mypk2.myapplication.data.reportes.FiltrosReportes
import com.mypk2.myapplication.data.reportes.PestanaReportes
import com.mypk2.myapplication.data.reportes.ReporteApp
import com.mypk2.myapplication.data.reportes.TextosReportes
import com.mypk2.myapplication.data.reportes.TonoEstado
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.screens.membresia.CargandoMembresias
import com.mypk2.myapplication.ui.screens.membresia.ErrorMembresias
import com.mypk2.myapplication.ui.screens.reportes.DetalleReporte
import com.mypk2.myapplication.ui.screens.reportes.ReportesEstado
import com.mypk2.myapplication.ui.theme.CruceAdminTheme

/** Color de la insignia de un estado de reporte (acento, información, éxito); el estado siempre va escrito. */
fun TonoEstado.aInsignia(): BadgeColor = when (this) {
    TonoEstado.ACENTO -> BadgeColor.ORANGE
    TonoEstado.INFO -> BadgeColor.BLUE
    TonoEstado.EXITO -> BadgeColor.GREEN
    TonoEstado.NEUTRO -> BadgeColor.GRAY
}

/**
 * **Reportes de la app** (spec 025, plan-admin-movil.md): lo que mandan los vecinos desde Perfil › Reportar un problema.
 * Lista lineal de tarjetas, de 20 en 20, con pestañas de estado y filtro de categoría; el detalle ocupa la pantalla completa
 * (la captura pesa y no viaja por argumentos de navegación). Solo el administrador entra; las reglas de Firestore son la barrera real.
 */
@Composable
fun ReportesScreen() {
    val scope = rememberCoroutineScope()
    val estado = remember { ReportesEstado(scope) }
    var abierto by remember { mutableStateOf<ReporteApp?>(null) }

    LaunchedEffect(Unit) { estado.cargar() }

    val reporte = abierto
    if (reporte != null) {
        DetalleReporte(reporte = reporte, estado = estado, onCerrar = { abierto = null })
        return
    }
    ListaReportes(estado = estado, onAbrir = { abierto = it })
}

@Composable
private fun ListaReportes(estado: ReportesEstado, onAbrir: (ReporteApp) -> Unit) {
    // La pestaña se deduce de los filtros (que viven en el estado), así nunca se desincroniza al girar el teléfono.
    val pestana = PestanaReportes.entries.first { it.estado == estado.filtros.estado }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { PageHeader("Reportes de la app", "Lo que mandan los vecinos desde Perfil › Reportar un problema.") }
                SecondaryButton("Actualizar", { estado.cargar() }, icon = Icons.Rounded.Refresh)
            }
        }
        item {
            PestanasYCategoria(
                pestana = pestana,
                categoria = estado.filtros.categoria,
                nuevos = DataCache.reportesNuevos,
                onPestana = { estado.cambiarFiltros(estado.filtros.copy(estado = it.estado)) },
                onCategoria = { estado.cambiarFiltros(estado.filtros.copy(categoria = it)) },
            )
        }
        cuerpoDeLista(estado, onAbrir)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.cuerpoDeLista(estado: ReportesEstado, onAbrir: (ReporteApp) -> Unit) {
    when {
        estado.estado == EstadoCarga.Error ->
            item { ErrorMembresias(estado.mensajeError ?: "No se pudieron cargar los reportes", onReintentar = { estado.cargar() }) }
        estado.estado == EstadoCarga.Cargando -> item { CargandoMembresias("Cargando los reportes…") }
        estado.lista.isEmpty() -> item { EmptyState(estado.filtros.mensajeVacio()) }
        else -> {
            items(estado.lista.size, key = { estado.lista[it].id }) { i -> TarjetaReporte(estado.lista[i], onAbrir) }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PestanasYCategoria(
    pestana: PestanaReportes,
    categoria: Categoria?,
    nuevos: Int,
    onPestana: (PestanaReportes) -> Unit,
    onCategoria: (Categoria?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // FlowRow: con letra al 130 % la fila en scroll horizontal dejaba «Todos» cortado y sin pista de que había más; así pasan a otra línea.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PestanaReportes.entries.forEach { p ->
                val texto = if (p == PestanaReportes.NUEVOS && nuevos > 0) "${p.titulo} (${TextosReportes.contador(nuevos)})" else p.titulo
                FilterChip(
                    selected = pestana == p, onClick = { onPestana(p) },
                    label = { Text(texto, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }
        var abierto by remember { mutableStateOf(false) }
        Box {
            SecondaryButton("Categoría: ${categoria?.etiqueta ?: "Todas"}", { abierto = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.ArrowDropDown)
            DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
                DropdownMenuItem(text = { Text("Todas") }, onClick = { abierto = false; onCategoria(null) })
                Categoria.entries.forEach { c -> DropdownMenuItem(text = { Text(c.etiqueta) }, onClick = { abierto = false; onCategoria(c) }) }
            }
        }
    }
}

/** Una tarjeta de la bandeja. Los **nuevos** van con el nombre en negrita y la insignia (no solo por color). */
@Composable
fun TarjetaReporte(r: ReporteApp, onAbrir: (ReporteApp) -> Unit) {
    val nuevo = r.estado == EstadoReporte.NUEVO.codigo
    val abrir = "Abrir el reporte de ${r.nombre.ifBlank { "un vecino" }}"
    CruceCard(Modifier.fillMaxWidth().semantics { contentDescription = abrir }, onClick = { onAbrir(r) }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    r.nombre.ifBlank { "Vecino sin nombre" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (nuevo) FontWeight.ExtraBold else null,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatusBadge(EstadoReporte.etiquetaDe(r.estado), EstadoReporte.tonoDe(r.estado).aInsignia())
            }
            Text(
                "${Categoria.etiquetaDe(r.categoria)} · ${Vigencia.fechaHoraLima(r.creadoEn)}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(TextosReportes.resumenDe(r.descripcion), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
            Text(
                TextosReportes.lineaDeAparato(r.appVersionName, r.androidSdk, r.modelo) + if (r.tieneCaptura) " · Con captura" else "",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------- Previews (spec 025): sin Firebase, datos de ejemplo solo para dibujar ----------
private fun ejemplo(nombre: String, estado: String, categoria: String, descripcion: String, captura: Boolean = false) = ReporteApp(
    id = nombre, uid = "u", nombre = nombre, categoria = categoria, descripcion = descripcion, appVersionName = "1.1", appVersionCode = 26112501,
    androidSdk = 34, modelo = "Samsung SM-A135M", tieneCaptura = captura, estado = estado, creadoEn = 1_795_000_000_000L, actualizadoEn = 0, actualizadoPor = "",
)

@Composable
private fun ListaDeEjemplo() {
    CruceAdminTheme(darkOverride = isSystemInDarkTheme()) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PageHeader("Reportes de la app", "Lo que mandan los vecinos desde Perfil › Reportar un problema.")
                PestanasYCategoria(PestanaReportes.NUEVOS, null, 3, {}, {})
                TarjetaReporte(ejemplo("Ana Quispe Huamán", "nuevo", "tienda", "No me carga la lista de productos y la app se cierra sola al abrir mi tienda.", true), {})
                TarjetaReporte(ejemplo("Dora Ramírez con un nombre bastante largo", "visto", "itaxi", "No puedo activarme como chofer aunque mi membresía está vigente."), {})
                TarjetaReporte(ejemplo("Rita Regalo", "resuelto", "otra", "Pregunta sobre cómo cambiar mi foto."), {})
            }
        }
    }
}

@Preview(name = "Reportes · lista · claro", widthDp = 360, heightDp = 640)
@Composable private fun ReportesListaClaro() = ListaDeEjemplo()

@Preview(name = "Reportes · lista · oscuro", widthDp = 360, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun ReportesListaOscuro() = ListaDeEjemplo()

@Preview(name = "Reportes · lista · fuente 130 %", widthDp = 360, heightDp = 900, fontScale = 1.3f)
@Composable private fun ReportesListaFuenteGrande() = ListaDeEjemplo()
