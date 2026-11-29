package com.mypk2.myapplication.ui.screens.membresia

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.membresia.CuentaMembresia
import com.mypk2.myapplication.data.membresia.MembresiaConfig
import com.mypk2.myapplication.data.membresia.MembresiaOperaciones
import com.mypk2.myapplication.data.membresia.ValidacionMembresia
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.TouchMin
import com.mypk2.myapplication.ui.theme.cruce
import kotlinx.coroutines.launch

/**
 * **Ajustar días** (pantalla completa dentro de Membresías): elegir la cuenta (si no viene de una tarjeta), sumar o restar días
 * con un motivo obligatorio y ver «Hoy → quedará» antes de guardar. La fórmula es la de [Vigencia.ajusteManual]; el guardado,
 * [MembresiaOperaciones.ajustarDias] (lote con el ajuste y `venceX`, y luego la copia del vencimiento).
 */
@Composable
fun AjustarDias(
    cuentas: List<CuentaMembresia>,
    inicial: CuentaMembresia?,
    config: MembresiaConfig?,
    ahora: Long,
    onCerrar: () -> Unit,
    onHecho: () -> Unit,
) {
    var cuenta by remember { mutableStateOf(inicial) }
    var suma by remember { mutableStateOf(true) }
    var dias by remember { mutableStateOf("") }
    var motivo by remember { mutableStateOf("") }
    var errores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var ocupado by remember { mutableStateOf(false) }
    var errorServidor by remember { mutableStateOf<String?>(null) }
    var resultado by remember { mutableStateOf<ResultadoConstancia?>(null) }
    var confirmando by remember { mutableStateOf<ValidacionMembresia.AjusteValido?>(null) }
    val scope = rememberCoroutineScope()
    val desplazamiento = rememberScrollState()

    BackHandler { onCerrar() }
    LaunchedEffect(resultado, errorServidor) { if (resultado != null || errorServidor != null) desplazamiento.animateScrollTo(0) }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(desplazamiento).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = TouchMin)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.padding(end = 8.dp))
                Text("Volver a Membresías", style = MaterialTheme.typography.titleSmall)
            }
            Text("Ajustar días", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)

            if (resultado != null) {
                val c = MaterialTheme.cruce
                val (fondo, texto) = if (resultado!!.advertencia) c.warningContainer to c.onWarningContainer else c.successContainer to c.onSuccessContainer
                Text(
                    resultado!!.texto, style = MaterialTheme.typography.titleSmall, color = texto,
                    modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(fondo).padding(16.dp)
                )
            } else if (errorServidor != null) {
                val c = MaterialTheme.cruce
                Text(
                    errorServidor!!, style = MaterialTheme.typography.titleSmall, color = c.onErrorContainer,
                    modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.errorContainer).padding(16.dp)
                )
            }

            val elegida = cuenta
            if (elegida == null) {
                SelectorDeCuenta(cuentas, config, ahora) { cuenta = it }
            } else if (resultado == null) {
                FormularioAjuste(
                    cuenta = elegida, config = config, ahora = ahora,
                    suma = suma, onSuma = { suma = it }, dias = dias, onDias = { dias = it; errores = errores - "dias" },
                    motivo = motivo, onMotivo = { motivo = it; errores = errores - "motivo" }, errores = errores,
                    cambiarCuenta = if (inicial == null) ({ cuenta = null }) else null,
                )
            }
        }

        val elegida = cuenta
        if (elegida != null && resultado == null) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 12.dp)) {
                PrimaryButton(
                    if (ocupado) "Guardando…" else "Guardar ajuste",
                    {
                        errorServidor = null
                        val v = ValidacionMembresia.validarAjuste(if (suma || dias.isBlank()) dias.trim() else "-" + dias.trim(), motivo)
                        errores = v.errores
                        if (v.ok) confirmando = v.valor
                    },
                    Modifier.fillMaxWidth(), enabled = !ocupado
                )
            }
        } else if (resultado != null) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 12.dp)) {
                PrimaryButton("Volver a Membresías", onCerrar, Modifier.fillMaxWidth())
            }
        }
    }

    val aj = confirmando
    val elegida = cuenta
    if (aj != null && elegida != null) {
        val previsto = Vigencia.ajusteManual(elegida.venceX, aj.dias, config, ahora).venceNuevo
        ConfirmarDialog(
            titulo = "¿${if (aj.dias > 0) "Sumar ${aj.dias}" else "Restar ${-aj.dias}"} día(s) a ${elegida.nombre}?",
            mensaje = "Cuenta de ${elegida.rol.etiqueta.lowercase()}. Hoy: ${Vigencia.estadoDeCuenta(elegida.venceX, config, ahora).texto}. " +
                "Quedará: ${Vigencia.estadoDeCuenta(previsto, config, ahora).texto}. Motivo: ${aj.motivo}",
            textoConfirmar = "Guardar",
            peligro = aj.dias < 0,
            onConfirmar = {
                confirmando = null
                scope.launch {
                    ocupado = true; errorServidor = null
                    when (val r = MembresiaOperaciones.ajustarDias(elegida.uid, elegida.rol, aj.dias, aj.motivo)) {
                        is MembresiaOperaciones.Resultado.Fallo -> errorServidor = r.mensaje
                        is MembresiaOperaciones.Resultado.Hecho -> { resultado = textoAjuste(elegida, aj.dias, r.valor, config, ahora); onHecho() }
                    }
                    ocupado = false
                }
            },
            onCancelar = { confirmando = null },
        )
    }
}

private fun textoAjuste(c: CuentaMembresia, dias: Int, a: MembresiaOperaciones.AjusteHecho, cfg: MembresiaConfig?, ahora: Long): ResultadoConstancia {
    val accion = if (dias > 0) "Se sumaron $dias" else "Se restaron ${-dias}"
    val estado = Vigencia.estadoDeCuenta(a.venceNuevo, cfg, ahora).texto + "."
    val partes = buildList {
        add("$accion día(s) a ${c.nombre} (${c.rol.etiqueta}). $estado")
        if (a.copias?.choferQuitado == true) add("Quedó sin vigencia: se quitó de los choferes activos.")
        if (a.errorCopias != null) add(a.errorCopias)
    }
    return ResultadoConstancia(partes.joinToString(" "), advertencia = a.errorCopias != null)
}

@Composable
private fun SelectorDeCuenta(cuentas: List<CuentaMembresia>, config: MembresiaConfig?, ahora: Long, onElegir: (CuentaMembresia) -> Unit) {
    var texto by remember { mutableStateOf("") }
    Text("Elige la cuenta", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    OutlinedTextField(
        value = texto, onValueChange = { texto = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text("Buscar por nombre o negocio") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
    )
    val visibles = cuentas.filter { texto.isBlank() || it.nombre.contains(texto.trim(), true) || it.negocio.contains(texto.trim(), true) }
        .sortedBy { it.nombre.lowercase() }.take(30)
    if (visibles.isEmpty()) {
        EmptyState(if (cuentas.isEmpty()) "Todavía no hay cuentas con rol de vendedor o chofer." else "Ninguna cuenta coincide con tu búsqueda.")
    }
    visibles.forEach { c ->
        CruceCard(Modifier.fillMaxWidth(), onClick = { onElegir(c) }) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = TouchMin).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(c.nombre, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(Vigencia.estadoDeCuenta(c.venceX, config, ahora).texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusBadge(c.rol.etiqueta, BadgeColor.BLUE)
            }
        }
    }
}

@Composable
private fun FormularioAjuste(
    cuenta: CuentaMembresia,
    config: MembresiaConfig?,
    ahora: Long,
    suma: Boolean,
    onSuma: (Boolean) -> Unit,
    dias: String,
    onDias: (String) -> Unit,
    motivo: String,
    onMotivo: (String) -> Unit,
    errores: Map<String, String>,
    cambiarCuenta: (() -> Unit)?,
) {
    CruceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(cuenta.nombre, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                StatusBadge(cuenta.rol.etiqueta, BadgeColor.BLUE)
            }
            val estado = Vigencia.estadoDeCuenta(cuenta.venceX, config, ahora)
            StatusBadge(estado.texto, estado.tono.aInsignia())
            if (cambiarCuenta != null) {
                TextButton(onClick = cambiarCuenta, modifier = Modifier.heightIn(min = TouchMin)) { Text("Elegir otra cuenta", style = MaterialTheme.typography.titleSmall) }
            }
        }
    }

    Text("¿Qué quieres hacer?", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(true to "Sumar días", false to "Restar días").forEach { (esSuma, texto) ->
            FilterChip(
                selected = suma == esSuma, onClick = { onSuma(esSuma) },
                label = { Text(texto, style = MaterialTheme.typography.labelLarge) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
    OutlinedTextField(
        value = dias, onValueChange = { onDias(it.filter { ch -> ch.isDigit() }.take(4)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text("Cantidad de días (1 a 365)") }, isError = errores["dias"] != null,
        supportingText = { errores["dias"]?.let { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    OutlinedTextField(
        value = motivo, onValueChange = onMotivo, minLines = 2, modifier = Modifier.fillMaxWidth(),
        label = { Text("Motivo (queda en el historial)") }, isError = errores["motivo"] != null,
        supportingText = { errores["motivo"]?.let { Text(it) } ?: Text("${motivo.trim().length}/${ValidacionMembresia.MOTIVO_MAX}") },
    )

    // «Hoy → quedará»: la misma fórmula que se guardará.
    val n = dias.trim().toIntOrNull()
    if (n != null && n in 1..ValidacionMembresia.DIAS_MAX) {
        val d = if (suma) n else -n
        val nuevo = Vigencia.ajusteManual(cuenta.venceX, d, config, ahora).venceNuevo
        val c = MaterialTheme.cruce
        Column(
            Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.infoContainer).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Hoy: ${Vigencia.estadoDeCuenta(cuenta.venceX, config, ahora).texto}", style = MaterialTheme.typography.bodyMedium, color = c.onInfoContainer)
            Text("Quedará: ${Vigencia.estadoDeCuenta(nuevo, config, ahora).texto}", style = MaterialTheme.typography.titleSmall, color = c.onInfoContainer)
        }
    }
    if (config != null && Vigencia.libre(config, ahora)) {
        AvisoInformativo("El cobro no corre ahora: el ajuste cambia la fecha, pero nadie queda suspendido todavía.")
    }
    if (!suma && cuenta.rol.clave == "taxi") {
        AvisoInformativo("Si el chofer queda sin vigencia y está activo, se quitará de los choferes activos.")
    }
}
