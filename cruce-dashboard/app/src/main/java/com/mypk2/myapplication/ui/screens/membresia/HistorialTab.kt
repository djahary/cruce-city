package com.mypk2.myapplication.ui.screens.membresia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.membresia.AjusteMembresia
import com.mypk2.myapplication.data.membresia.CuentaMembresia
import com.mypk2.myapplication.data.membresia.EstadoPago
import com.mypk2.myapplication.data.membresia.MembresiaOperaciones
import com.mypk2.myapplication.data.membresia.PagoMembresia
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.data.membresia.Vigencia.Busqueda
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import kotlinx.coroutines.launch

/** Las dos listas del historial. */
enum class VistaHistorial(val titulo: String) { PAGOS("Pagos resueltos"), AJUSTES("Ajustes y regalos") }

private fun periodo(p: PagoMembresia): String =
    if (p.periodoDesde > 0 && p.periodoHasta > 0) "${Vigencia.fechaLima(p.periodoDesde)} – ${Vigencia.fechaLima(p.periodoHasta)}" else "—"

private fun colorDeEstado(estado: String): BadgeColor = when (estado) {
    EstadoPago.APROBADO -> BadgeColor.GREEN
    EstadoPago.RECHAZADO -> BadgeColor.RED
    else -> BadgeColor.YELLOW
}

/**
 * Pestaña **Historial**: pagos resueltos y ajustes (manuales y regalos), de 10 en 10 con «Cargar más». Cada pago aprobado tiene
 * **Ver recibo**, y **Reaplicar** si su vencimiento no llegó al fin del periodo (el paso 2 de aprobar quedó a medias).
 */
fun LazyListScope.pestanaHistorial(
    vista: VistaHistorial,
    onVista: (VistaHistorial) -> Unit,
    estado: MembresiasEstado,
    busqueda: Busqueda,
    hayFiltro: Boolean,
    onRecibo: (PagoMembresia) -> Unit,
    onReaplicar: (PagoMembresia) -> Unit,
    onReintentar: () -> Unit,
) {
    item {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VistaHistorial.entries.forEach { v ->
                FilterChip(
                    selected = vista == v, onClick = { onVista(v) },
                    label = { Text(v.titulo, style = MaterialTheme.typography.labelLarge) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        }
    }
    if (vista == VistaHistorial.PAGOS) {
        val p = estado.historialPagos
        val venceDe = estado.cuentas.associate { "${it.uid}|${it.rol.clave}" to it.venceX }
        // Los pendientes viven en su pestaña; aquí solo lo resuelto.
        val visibles = p.lista.filter { it.estado != EstadoPago.PENDIENTE }.filter {
            if (busqueda is Busqueda.Nombre) it.nombre.contains(busqueda.texto, ignoreCase = true) else true
        }
        when {
            p.estado == EstadoCarga.Error -> item { ErrorMembresias("No se pudo leer el historial", onReintentar) }
            p.estado == EstadoCarga.Cargando -> item { CargandoMembresias("Cargando el historial…") }
            visibles.isEmpty() -> item {
                EmptyState(if (hayFiltro) "No se encontró ningún pago con ese nombre." else "Todavía no hay pagos resueltos. Los aprobados y rechazados aparecerán aquí.")
            }
            else -> items(visibles.size, key = { visibles[it].id }) { i ->
                val pago = visibles[i]
                val falta = pago.estado == EstadoPago.APROBADO && (venceDe["${pago.uid}|${pago.rol}"] ?: Long.MAX_VALUE) < pago.periodoHasta
                TarjetaPagoResuelto(pago, falta, onRecibo, onReaplicar)
            }
        }
        masResultados(p.hayMas && p.estado == EstadoCarga.Listo, p.cargandoMas, p.errorMas, estado::masPagos)
    } else {
        val a = estado.historialAjustes
        val nombres = estado.cuentas.associate { it.uid to it.nombre }
        val visibles = a.lista.filter {
            if (busqueda is Busqueda.Nombre) (nombres[it.uid] ?: "").contains(busqueda.texto, ignoreCase = true) else true
        }
        when {
            a.estado == EstadoCarga.Error -> item { ErrorMembresias("No se pudo leer el historial", onReintentar) }
            a.estado == EstadoCarga.Cargando -> item { CargandoMembresias("Cargando el historial…") }
            visibles.isEmpty() -> item {
                EmptyState(if (hayFiltro) "No se encontró ningún ajuste con ese nombre." else "Todavía no hay ajustes ni regalos.")
            }
            else -> items(visibles.size, key = { visibles[it].id }) { i -> TarjetaAjuste(visibles[i], nombres[visibles[i].uid]) }
        }
        masResultados(a.hayMas && a.estado == EstadoCarga.Listo, a.cargandoMas, a.errorMas, estado::masAjustes)
    }
}

private fun LazyListScope.masResultados(hayMas: Boolean, cargando: Boolean, error: Boolean, onMas: () -> Unit) {
    if (!hayMas) return
    item {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (error) Text("No se pudieron cargar más. Revisa tu conexión.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            SecondaryButton(if (cargando) "Cargando…" else "Cargar más", onMas, enabled = !cargando)
        }
    }
}

@Composable
internal fun TarjetaPagoResuelto(p: PagoMembresia, falta: Boolean, onRecibo: (PagoMembresia) -> Unit, onReaplicar: (PagoMembresia) -> Unit) {
    CruceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (p.reciboNumero != null) Vigencia.reciboTexto(p.reciboNumero) else "Sin recibo",
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f)
                )
                StatusBadge(p.estado, colorDeEstado(p.estado))
            }
            Text(
                "${p.nombre.ifBlank { "Vecino sin nombre" }} · ${p.rolMembresia?.etiqueta ?: p.rol} · ${soles(p.monto)}",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                Vigencia.fechaHoraLima(if (p.aprobadoEn > 0) p.aprobadoEn else p.creadoEn) + if (p.estado == EstadoPago.APROBADO) " · ${periodo(p)}" else "",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (p.estado == EstadoPago.RECHAZADO && p.motivo.isNotBlank()) {
                Text("Motivo: ${p.motivo}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (falta) Text("Falta terminar de aplicar el vencimiento.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            if (p.estado == EstadoPago.APROBADO) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Ver recibo", { onRecibo(p) }, Modifier.weight(1f), icon = Icons.Rounded.Receipt)
                    if (falta) PrimaryButton("Reaplicar", { onReaplicar(p) }, Modifier.weight(1f), icon = Icons.Rounded.Refresh)
                }
            }
        }
    }
}

@Composable
private fun TarjetaAjuste(a: AjusteMembresia, nombre: String?) {
    val esRegalo = a.tipo == "regalo"
    CruceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(nombre ?: "Vecino", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                StatusBadge(if (esRegalo) "Regalo" else "Ajuste", if (esRegalo) BadgeColor.GREEN else BadgeColor.BLUE)
            }
            val dias = if (a.dias > 0) "+${a.dias} días" else "${a.dias} días".replace('-', '−')
            Text(
                "${if (a.rol == "taxi") "Taxi" else "Tienda"} · $dias",
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "${if (a.venceAnterior > 0) Vigencia.fechaLima(a.venceAnterior) else "Sin membresía"} → ${if (a.venceNuevo > 0) Vigencia.fechaLima(a.venceNuevo) else "Sin membresía"}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(a.motivo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(Vigencia.fechaHoraLima(a.fecha), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** **Ver recibo**: los datos del recibo interno de un pago aprobado. No es un comprobante de SUNAT. */
@Composable
fun ReciboDialogo(p: PagoMembresia, onCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Recibo ${Vigencia.reciboTexto(p.reciboNumero)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FilaDato("Fecha", Vigencia.fechaHoraLima(p.aprobadoEn))
                FilaDato("Vecino", p.nombre.ifBlank { "Vecino sin nombre" })
                FilaDato("Membresía de", p.rolMembresia?.etiqueta ?: p.rol)
                FilaDato("Periodo", "${Vigencia.fechaLima(p.periodoDesde)} – ${Vigencia.fechaLima(p.periodoHasta)}")
                FilaDato("Monto", soles(p.monto))
                FilaDato("Código", p.codigo)
                FilaDato("Operación", p.operacion)
                FilaDato("Beneficiario", p.beneficiario.ifBlank { "—" })
                Text(
                    "Constancia interna de la aplicación. No es un comprobante de SUNAT.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        },
        confirmButton = { PrimaryButton("Cerrar", onCerrar) },
    )
}

private sealed interface Fase {
    object Revisando : Fase
    object Listo : Fase
    data class No(val motivo: String) : Fase
    data class Error(val mensaje: String) : Fase
}

/**
 * **Reaplicar**: repite el paso 2 de una aprobación (copiar el vencimiento) sin sumar días. Antes comprueba que sea el último pago
 * aprobado de la cuenta y que no haya ajustes posteriores, para no deshacer un ajuste manual.
 */
@Composable
fun ReaplicarDialogo(p: PagoMembresia, onCerrar: () -> Unit, onHecho: () -> Unit) {
    var fase by remember(p.id) { mutableStateOf<Fase>(Fase.Revisando) }
    var guardando by remember(p.id) { mutableStateOf(false) }
    var resultado by remember(p.id) { mutableStateOf<ResultadoConstancia?>(null) }
    var error by remember(p.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val quien = p.nombre.ifBlank { "este vecino" }

    LaunchedEffect(p.id) {
        fase = when (val r = MembresiaOperaciones.revisarReaplicar(p)) {
            is MembresiaOperaciones.Resultado.Fallo -> Fase.Error(r.mensaje)
            is MembresiaOperaciones.Resultado.Hecho -> if (r.valor.puede) Fase.Listo else Fase.No(r.valor.motivo)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!guardando) onCerrar() },
        title = { Text("¿Reaplicar el recibo ${Vigencia.reciboTexto(p.reciboNumero)}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "El pago de $quien ya figura aprobado, pero su vencimiento no llegó al ${Vigencia.fechaLima(p.periodoHasta)}. " +
                        "Reaplicar termina de copiarlo; no suma días otra vez.",
                    style = MaterialTheme.typography.bodyLarge
                )
                when (val f = fase) {
                    Fase.Revisando -> Text("Revisando…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    is Fase.No -> Text("No se puede reaplicar: ${f.motivo}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    is Fase.Error -> Text(f.mensaje, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    Fase.Listo -> {}
                }
                if (error != null) Text(error!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                if (resultado != null) Text(resultado!!.texto, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            }
        },
        confirmButton = {
            if (resultado != null) PrimaryButton("Cerrar", onCerrar)
            else PrimaryButton(
                if (guardando) "Reaplicando…" else "Reaplicar",
                {
                    scope.launch {
                        guardando = true; error = null
                        when (val r = MembresiaOperaciones.reaplicar(p)) {
                            is MembresiaOperaciones.Resultado.Fallo -> error = r.mensaje
                            is MembresiaOperaciones.Resultado.Hecho -> {
                                val c = r.valor.copias
                                resultado = ResultadoConstancia(
                                    "Listo: $quien queda vigente hasta el ${Vigencia.fechaLima(r.valor.venceMs)}." +
                                        if (c.choferQuitado) " Quedó sin vigencia: se quitó de los choferes activos." else "",
                                )
                                onHecho()
                            }
                        }
                        guardando = false
                    }
                },
                enabled = fase == Fase.Listo && !guardando
            )
        },
        dismissButton = { if (resultado == null) SecondaryButton("Cancelar", onCerrar, enabled = !guardando) },
    )
}
