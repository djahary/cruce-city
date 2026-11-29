package com.mypk2.myapplication.ui.screens.membresia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.membresia.PagoMembresia
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.data.membresia.Vigencia.Busqueda
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.StatusBadge

/** ¿Este pago coincide con lo que se escribió en el buscador? (en la pestaña Pendientes el filtro es local) */
fun coincideConBusqueda(p: PagoMembresia, b: Busqueda): Boolean = when (b) {
    Busqueda.Vacia -> true
    is Busqueda.Nombre -> p.nombre.contains(b.texto, ignoreCase = true)
    is Busqueda.Codigo -> p.codigo == b.texto
    is Busqueda.Operacion -> p.operacion == b.texto
    is Busqueda.Recibo -> false // un pago pendiente todavía no tiene recibo
}

/** Pestaña **Pendientes**: los pagos por revisar, del más antiguo al más nuevo, con sus cuatro estados. */
fun LazyListScope.pestanaPendientes(
    estado: EstadoCarga,
    pagos: List<PagoMembresia>,
    busqueda: Busqueda,
    hayFiltro: Boolean,
    onAbrir: (PagoMembresia) -> Unit,
    onReintentar: () -> Unit,
) {
    when {
        estado == EstadoCarga.Error && pagos.isEmpty() ->
            item { ErrorMembresias("No se pudieron cargar los pagos", onReintentar) }
        estado == EstadoCarga.Cargando && pagos.isEmpty() ->
            item { CargandoMembresias("Cargando los pagos…") }
        else -> {
            val visibles = pagos.filter { coincideConBusqueda(it, busqueda) }
            if (visibles.isEmpty()) {
                item {
                    EmptyState(
                        if (hayFiltro) "Ningún pago pendiente coincide con tu búsqueda."
                        else "No hay pagos por revisar. Cuando un vecino pague su membresía, aparecerá aquí."
                    )
                }
            } else {
                items(visibles.size, key = { visibles[it].id }) { i -> TarjetaPagoPendiente(visibles[i], onAbrir) }
            }
        }
    }
}

@Composable
fun TarjetaPagoPendiente(pago: PagoMembresia, onAbrir: (PagoMembresia) -> Unit) {
    CruceCard(Modifier.fillMaxWidth(), onClick = { onAbrir(pago) }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    pago.nombre.ifBlank { "Vecino sin nombre" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatusBadge(pago.rolMembresia?.etiqueta ?: pago.rol, BadgeColor.BLUE)
            }
            Text(
                "Operación ${pago.operacion}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "${pago.codigo} · ${soles(pago.monto)} · ${Vigencia.fechaHoraLima(pago.creadoEn)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PrimaryButton("Revisar constancia", { onAbrir(pago) }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Rounded.Receipt)
        }
    }
}
