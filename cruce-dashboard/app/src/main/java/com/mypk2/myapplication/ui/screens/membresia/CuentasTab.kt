package com.mypk2.myapplication.ui.screens.membresia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.membresia.CuentaMembresia
import com.mypk2.myapplication.data.membresia.MembresiaConfig
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.data.membresia.Vigencia.Busqueda
import com.mypk2.myapplication.data.membresia.Vigencia.CuentaConEstado
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.cruce

/** ¿Esta cuenta coincide con lo que se escribió en el buscador? El nombre (o el del negocio) se filtra en pantalla. */
fun cuentaCoincide(c: CuentaMembresia, b: Busqueda): Boolean = when (b) {
    is Busqueda.Nombre -> c.nombre.contains(b.texto, ignoreCase = true) || c.negocio.contains(b.texto, ignoreCase = true)
    else -> true // código, recibo y operación buscan pagos, no cuentas
}

/** Aviso cuando el cobro está apagado o todavía no empieza: nadie queda suspendido, y por eso no hay «vencidas». */
fun avisoDelCobro(cfg: MembresiaConfig?, ahora: Long): String? {
    if (!Vigencia.libre(cfg, ahora)) return null
    return if (cfg == null || !cfg.habilitada) {
        "El cobro está apagado: nadie queda suspendido ni se marca como vencido. Las fechas de abajo son solo informativas."
    } else {
        "El cobro empieza el ${Vigencia.fechaLima(cfg.cobroDesde ?: 0L)}: hasta entonces nadie queda suspendido. Quien aparece abajo está en el mes gratis."
    }
}

/**
 * Pestañas **Vencen pronto** (≤ 7 días, incluye el mes gratis) y **Vencidas** (incluye «Sin membresía»): una fila por cuenta con rol
 * (quien tiene los dos roles aparece dos veces). Cada tarjeta ofrece **Ajustar días**.
 */
fun LazyListScope.pestanaCuentas(
    estadoCarga: EstadoCarga,
    cuentas: List<CuentaConEstado>,
    cfg: MembresiaConfig?,
    ahora: Long,
    busqueda: Busqueda,
    hayFiltro: Boolean,
    textoVacio: String,
    mostrarDias: Boolean,
    onAjustar: (CuentaMembresia?) -> Unit,
    onReintentar: () -> Unit,
) {
    val aviso = avisoDelCobro(cfg, ahora)
    if (aviso != null) item { AvisoInformativo(aviso) }
    item { PrimaryButton("Ajustar días a una cuenta", { onAjustar(null) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Tune) }
    when {
        estadoCarga == EstadoCarga.Error && cuentas.isEmpty() -> item { ErrorMembresias("No se pudieron cargar las cuentas", onReintentar) }
        estadoCarga == EstadoCarga.Cargando && cuentas.isEmpty() -> item { CargandoMembresias("Cargando las cuentas…") }
        else -> {
            val visibles = cuentas.filter { cuentaCoincide(it.cuenta, busqueda) }
            if (visibles.isEmpty()) {
                item { EmptyState(if (hayFiltro) "Ninguna cuenta coincide con tu búsqueda." else textoVacio) }
            } else {
                items(visibles.size, key = { "${visibles[it].cuenta.uid}|${visibles[it].cuenta.rol.clave}" }) { i ->
                    TarjetaCuenta(visibles[i], ahora, mostrarDias, onAjustar)
                }
            }
        }
    }
}

@Composable
fun AvisoInformativo(texto: String) {
    val c = MaterialTheme.cruce
    Row(
        Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.infoContainer).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Rounded.Info, null, tint = c.onInfoContainer)
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = c.onInfoContainer, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TarjetaCuenta(c: CuentaConEstado, ahora: Long, mostrarDias: Boolean, onAjustar: (CuentaMembresia) -> Unit) {
    CruceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(c.cuenta.nombre, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    if (c.cuenta.negocio.isNotBlank() && c.cuenta.rol.clave == "tienda") {
                        Text(c.cuenta.negocio, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                StatusBadge(c.cuenta.rol.etiqueta, BadgeColor.BLUE)
            }
            StatusBadge(c.estado.texto, c.estado.tono.aInsignia())
            if (mostrarDias) {
                val dias = Vigencia.diasRestantes(c.efectivo, ahora)
                Text(
                    if (dias <= 0) "Vence hoy" else if (dias == 1L) "Falta 1 día" else "Faltan $dias días",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SecondaryButton("Ajustar días", { onAjustar(c.cuenta) }, Modifier.fillMaxWidth().padding(top = 4.dp), icon = Icons.Rounded.Tune)
        }
    }
}
