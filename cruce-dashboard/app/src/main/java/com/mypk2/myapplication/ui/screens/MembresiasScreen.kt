package com.mypk2.myapplication.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import com.mypk2.myapplication.data.membresia.CuentaMembresia
import com.mypk2.myapplication.data.membresia.EstadoPago
import com.mypk2.myapplication.data.membresia.MembresiaRepo
import com.mypk2.myapplication.ui.screens.membresia.AjustarDias
import com.mypk2.myapplication.ui.screens.membresia.CargandoMembresias
import com.mypk2.myapplication.ui.screens.membresia.ErrorMembresias
import com.mypk2.myapplication.ui.screens.membresia.ReaplicarDialogo
import com.mypk2.myapplication.ui.screens.membresia.ReciboDialogo
import com.mypk2.myapplication.ui.screens.membresia.TarjetaPagoPendiente
import com.mypk2.myapplication.ui.screens.membresia.TarjetaPagoResuelto
import com.mypk2.myapplication.ui.screens.membresia.VistaHistorial
import com.mypk2.myapplication.ui.screens.membresia.pestanaConfiguracion
import com.mypk2.myapplication.ui.screens.membresia.pestanaCuentas
import com.mypk2.myapplication.ui.screens.membresia.pestanaHistorial
import kotlinx.coroutines.delay
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.membresia.MembresiaConfig
import com.mypk2.myapplication.data.membresia.PagoMembresia
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.ui.components.BentoGrid
import com.mypk2.myapplication.ui.components.BentoTile
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.TileTone
import com.mypk2.myapplication.ui.components.TileVariant
import com.mypk2.myapplication.ui.screens.membresia.ConstanciaPago
import com.mypk2.myapplication.ui.screens.membresia.MembresiasEstado
import com.mypk2.myapplication.ui.screens.membresia.coincideConBusqueda
import com.mypk2.myapplication.ui.screens.membresia.pestanaPendientes
import com.mypk2.myapplication.ui.theme.CruceAdminTheme
import com.mypk2.myapplication.ui.theme.TouchMin

/** Las cinco pestañas (spec 023, plan-admin-movil §2.1). El índice se recuerda al girar el teléfono. */
private enum class Pestana(val titulo: String) {
    PENDIENTES("Pendientes"), VENCEN_PRONTO("Vencen pronto"), VENCIDAS("Vencidas"), HISTORIAL("Historial"), CONFIGURACION("Configuración")
}

/**
 * **Membresías** (spec 023): pagos por revisar, cuentas que vencen o ya vencieron, historial y configuración del cobro.
 * Lista lineal con tarjetas (no es hub): arriba un resumen en cuatro tiles, el buscador y las pestañas. Una persona con los dos
 * roles aparece dos veces, una por rol. Solo el administrador entra aquí; las reglas de Firestore son la barrera real.
 */
@Composable
fun MembresiasScreen() {
    val scope = rememberCoroutineScope()
    val estado = remember { MembresiasEstado(scope) }
    var intento by remember { mutableStateOf(0) }
    var pestana by rememberSaveable { mutableStateOf(Pestana.PENDIENTES) }
    var consulta by rememberSaveable { mutableStateOf("") }
    var vistaHistorial by rememberSaveable { mutableStateOf(VistaHistorial.PAGOS) }
    var abierto by remember { mutableStateOf<PagoMembresia?>(null) }
    var ajustando by remember { mutableStateOf<IntentoAjuste?>(null) }
    var recibo by remember { mutableStateOf<PagoMembresia?>(null) }
    var reaplicando by remember { mutableStateOf<PagoMembresia?>(null) }

    // Los pagos pendientes se escuchan en vivo mientras la pantalla está abierta; **Reintentar** vuelve a engancharlos.
    DisposableEffect(intento) {
        val enVivo = estado.escuchar()
        estado.cargar()
        onDispose { enVivo.remove() }
    }

    // El historial pesa (cada pago trae su captura): solo se pide al abrir esa pestaña y al actualizar.
    LaunchedEffect(pestana == Pestana.HISTORIAL, estado.version) { if (pestana == Pestana.HISTORIAL) estado.cargarHistorial() }

    val pago = abierto
    if (pago != null) {
        ConstanciaPago(pago = pago, config = estado.config, ahora = estado.ahora, onCerrar = { abierto = null })
        return
    }
    val ajuste = ajustando
    if (ajuste != null) {
        AjustarDias(
            cuentas = estado.cuentas, inicial = ajuste.cuenta, config = estado.config, ahora = estado.ahora,
            onCerrar = { ajustando = null }, onHecho = { estado.actualizar() },
        )
        return
    }

    val busqueda = remember(consulta) { Vigencia.leerBusqueda(consulta) }
    val clasificadas by remember { derivedStateOf { Vigencia.clasificarCuentas(estado.cuentas, estado.config, estado.ahora) } }

    // Código, recibo u operación: consulta exacta en el servidor (con una pausa, para no pedir mientras se escribe).
    val resultados by produceState<ResultadosBusqueda>(ResultadosBusqueda.Ninguno, busqueda, estado.version) {
        value = when (busqueda) {
            is Vigencia.Busqueda.Codigo, is Vigencia.Busqueda.Operacion, is Vigencia.Busqueda.Recibo -> {
                delay(600)
                value = ResultadosBusqueda.Buscando
                try { ResultadosBusqueda.Hallados(MembresiaRepo.buscarPagos(busqueda)) } catch (e: Exception) { ResultadosBusqueda.Fallo }
            }
            else -> ResultadosBusqueda.Ninguno
        }
    }

    MembresiasContenido(
        pestana = pestana,
        onPestana = { pestana = it },
        consulta = consulta,
        onConsulta = { consulta = it },
        estado = estado,
        clasificadas = clasificadas,
        cantidadPronto = if (estado.cuentasEstado == EstadoCarga.Listo) clasificadas.pronto.size else null,
        cantidadVencidas = if (estado.cuentasEstado == EstadoCarga.Listo) clasificadas.vencidas.size else null,
        busqueda = busqueda,
        resultados = resultados,
        vistaHistorial = vistaHistorial,
        onVistaHistorial = { vistaHistorial = it },
        onAbrirPago = { abierto = it },
        onAjustar = { ajustando = IntentoAjuste(it) },
        onRecibo = { recibo = it },
        onReaplicar = { reaplicando = it },
        onActualizar = { estado.actualizar() },
        onReintentar = { intento++ },
    )

    recibo?.let { ReciboDialogo(it) { recibo = null } }
    reaplicando?.let { ReaplicarDialogo(it, onCerrar = { reaplicando = null }, onHecho = { estado.actualizar() }) }
}

/** Qué cuenta se va a ajustar (nula: se elige en la pantalla). */
private data class IntentoAjuste(val cuenta: CuentaMembresia?)

/** Resultado de la búsqueda exacta de pagos. */
private sealed interface ResultadosBusqueda {
    object Ninguno : ResultadosBusqueda
    object Buscando : ResultadosBusqueda
    object Fallo : ResultadosBusqueda
    data class Hallados(val pagos: List<PagoMembresia>) : ResultadosBusqueda
}

@Composable
private fun MembresiasContenido(
    pestana: Pestana,
    onPestana: (Pestana) -> Unit,
    consulta: String,
    onConsulta: (String) -> Unit,
    estado: MembresiasEstado,
    clasificadas: Vigencia.Clasificadas,
    cantidadPronto: Int?,
    cantidadVencidas: Int?,
    busqueda: Vigencia.Busqueda,
    resultados: ResultadosBusqueda,
    vistaHistorial: VistaHistorial,
    onVistaHistorial: (VistaHistorial) -> Unit,
    onAbrirPago: (PagoMembresia) -> Unit,
    onAjustar: (CuentaMembresia?) -> Unit,
    onRecibo: (PagoMembresia) -> Unit,
    onReaplicar: (PagoMembresia) -> Unit,
    onActualizar: () -> Unit,
    onReintentar: () -> Unit,
) {
    val resumen = Vigencia.resumenCobro(estado.config, estado.ahora)
    val foco = LocalFocusManager.current

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { PageHeader("Membresías", "Pagos por revisar, cuentas que vencen y el cobro.") }
                SecondaryButton("Actualizar", onActualizar, icon = Icons.Rounded.Refresh)
            }
        }
        item {
            val tiles: List<@Composable (Modifier) -> Unit> = listOf(
                { m -> BentoTile(TileVariant.Dato, "Pendientes", m, icon = Icons.Rounded.HourglassTop, tone = TileTone.Warning,
                    value = if (estado.pendientesEstado == EstadoCarga.Listo) estado.pendientes.size.toString() else "—",
                    onClick = { onPestana(Pestana.PENDIENTES) }, contentDescription = "Pagos pendientes: ${estado.pendientes.size}. Abrir.") },
                { m -> BentoTile(TileVariant.Dato, "Vencen pronto", m, icon = Icons.Rounded.Schedule, tone = TileTone.Info,
                    value = cantidadPronto?.toString() ?: "—", description = "en 7 días",
                    onClick = { onPestana(Pestana.VENCEN_PRONTO) }) },
                { m -> BentoTile(TileVariant.Dato, "Vencidas", m, icon = Icons.Rounded.EventBusy, tone = TileTone.Accent,
                    value = cantidadVencidas?.toString() ?: "—",
                    onClick = { onPestana(Pestana.VENCIDAS) }) },
                { m -> BentoTile(TileVariant.Accion, "Cobro: ${resumen.valor}", m, icon = Icons.Rounded.Payments, tone = TileTone.Success,
                    description = resumen.texto, onClick = { onPestana(Pestana.CONFIGURACION) }) },
            )
            BentoGrid(tiles)
        }
        item { Buscador(consulta, onConsulta, foco) }

        val exacta = busqueda is Vigencia.Busqueda.Codigo || busqueda is Vigencia.Busqueda.Operacion || busqueda is Vigencia.Busqueda.Recibo
        if (exacta) {
            // Búsqueda exacta: sus resultados sustituyen a las pestañas hasta que se borre el texto.
            when (resultados) {
                ResultadosBusqueda.Ninguno, ResultadosBusqueda.Buscando -> item { CargandoMembresias("Buscando…") }
                ResultadosBusqueda.Fallo -> item { ErrorMembresias("No se pudo buscar", onReintentar = { onConsulta(consulta + " ") ; onConsulta(consulta) }) }
                is ResultadosBusqueda.Hallados ->
                    if (resultados.pagos.isEmpty()) item { EmptyState("No se encontró ningún pago con ese dato. Revisa el código, el recibo o el número de operación.") }
                    else {
                        val venceDe = estado.cuentas.associate { "${it.uid}|${it.rol.clave}" to it.venceX }
                        items(resultados.pagos.size, key = { resultados.pagos[it].id }) { i ->
                            val p = resultados.pagos[i]
                            if (p.estado == EstadoPago.PENDIENTE) TarjetaPagoPendiente(p, onAbrirPago)
                            else TarjetaPagoResuelto(
                                p, p.estado == EstadoPago.APROBADO && (venceDe["${p.uid}|${p.rol}"] ?: Long.MAX_VALUE) < p.periodoHasta, onRecibo, onReaplicar
                            )
                        }
                    }
            }
            return@LazyColumn
        }

        item { Pestanas(pestana, onPestana, estado, cantidadPronto, cantidadVencidas) }

        when (pestana) {
            Pestana.PENDIENTES -> pestanaPendientes(
                estado = estado.pendientesEstado,
                pagos = estado.pendientes,
                busqueda = busqueda,
                hayFiltro = consulta.isNotBlank(),
                onAbrir = onAbrirPago,
                onReintentar = onReintentar,
            )
            Pestana.VENCEN_PRONTO -> pestanaCuentas(
                estadoCarga = estado.cuentasEstado, cuentas = clasificadas.pronto, cfg = estado.config, ahora = estado.ahora,
                busqueda = busqueda, hayFiltro = consulta.isNotBlank(), mostrarDias = true,
                textoVacio = "Ninguna cuenta vence en los próximos 7 días.", onAjustar = onAjustar, onReintentar = onReintentar,
            )
            Pestana.VENCIDAS -> pestanaCuentas(
                estadoCarga = estado.cuentasEstado, cuentas = clasificadas.vencidas, cfg = estado.config, ahora = estado.ahora,
                busqueda = busqueda, hayFiltro = consulta.isNotBlank(), mostrarDias = false,
                textoVacio = "No hay cuentas vencidas.", onAjustar = onAjustar, onReintentar = onReintentar,
            )
            Pestana.HISTORIAL -> pestanaHistorial(
                vista = vistaHistorial, onVista = onVistaHistorial, estado = estado, busqueda = busqueda, hayFiltro = consulta.isNotBlank(),
                onRecibo = onRecibo, onReaplicar = onReaplicar, onReintentar = { estado.cargarHistorial() },
            )
            Pestana.CONFIGURACION -> pestanaConfiguracion(estado, onGuardado = { estado.cargar() }, onReintentar = { estado.cargar() })
        }
    }
}

@Composable
private fun Buscador(consulta: String, onConsulta: (String) -> Unit, foco: FocusManager) {
    OutlinedTextField(
        value = consulta,
        onValueChange = onConsulta,
        modifier = Modifier.fillMaxWidth().padding(vertical = 0.dp),
        singleLine = true,
        label = { Text("Buscar por nombre, código, recibo u operación") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (consulta.isNotEmpty()) {
                IconButton(onClick = { onConsulta("") }, modifier = Modifier.padding(0.dp)) { Icon(Icons.Rounded.Close, "Borrar la búsqueda") }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
    )
}

@Composable
private fun Pestanas(
    seleccionada: Pestana,
    onElegir: (Pestana) -> Unit,
    estado: MembresiasEstado,
    cantidadPronto: Int?,
    cantidadVencidas: Int?,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pestana.entries.forEach { p ->
            val n = when (p) {
                Pestana.PENDIENTES -> if (estado.pendientesEstado == EstadoCarga.Listo) estado.pendientes.size else null
                Pestana.VENCEN_PRONTO -> cantidadPronto
                Pestana.VENCIDAS -> cantidadVencidas
                else -> null
            }
            FilterChip(
                selected = seleccionada == p,
                onClick = { onElegir(p) },
                label = { Text(if (n != null) "${p.titulo} ($n)" else p.titulo, style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.padding(0.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

// ---------- Previews (spec 023, B2): sin Firebase, datos de ejemplo solo para dibujar ----------
private fun pagoDeEjemplo(nombre: String, op: String, rol: String = "tienda") = PagoMembresia.desde(
    op,
    mapOf("nombre" to nombre, "rol" to rol, "codigo" to "CC-7K3M9", "monto" to 10.0, "operacion" to op, "estado" to "Pendiente", "creadoEn" to 1_795_000_000_000L),
)

@Composable
private fun PreviewMembresias(content: @Composable () -> Unit) {
    CruceAdminTheme(darkOverride = isSystemInDarkTheme()) {
        Surface(color = MaterialTheme.colorScheme.background) { content() }
    }
}

@Composable
private fun ListaPendientesDeEjemplo() {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageHeader("Membresías", "Pagos por revisar, cuentas que vencen y el cobro.")
        com.mypk2.myapplication.ui.screens.membresia.TarjetaPagoPendiente(pagoDeEjemplo("Ana Quispe Huamán", "10000001"), {})
        com.mypk2.myapplication.ui.screens.membresia.TarjetaPagoPendiente(pagoDeEjemplo("Dora Ramírez con un nombre bastante largo", "00000042", "taxi"), {})
    }
}

@Composable
private fun ConstanciaDeEjemplo() {
    val cfg = MembresiaConfig(true, 1_790_000_000_000L, 12.0, 8.0, 30, 0, 7)
    com.mypk2.myapplication.ui.screens.membresia.ConstanciaContenido(
        pago = pagoDeEjemplo("Ana Quispe Huamán", "10000001"),
        config = cfg,
        contexto = com.mypk2.myapplication.ui.screens.membresia.ContextoDePago(
            com.mypk2.myapplication.data.membresia.MembresiaRepo.PerfilDePago(true, true, 1_795_500_000_000L), 1L, false
        ),
        ahora = 1_795_000_000_000L,
        onCerrar = {},
        acciones = com.mypk2.myapplication.ui.screens.membresia.AccionesConstancia({}, {}, false),
    )
}

@Preview(name = "Membresías · pendientes · claro", widthDp = 360, heightDp = 560)
@Composable private fun MembresiasPendientesClaro() = PreviewMembresias { ListaPendientesDeEjemplo() }

@Preview(name = "Membresías · pendientes · oscuro", widthDp = 360, heightDp = 560, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun MembresiasPendientesOscuro() = PreviewMembresias { ListaPendientesDeEjemplo() }

@Preview(name = "Membresías · constancia · claro", widthDp = 360, heightDp = 760)
@Composable private fun MembresiasConstanciaClaro() = PreviewMembresias { ConstanciaDeEjemplo() }

@Preview(name = "Membresías · constancia · oscuro", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun MembresiasConstanciaOscuro() = PreviewMembresias { ConstanciaDeEjemplo() }

@Preview(name = "Membresías · constancia · fuente 130 %", widthDp = 360, heightDp = 900, fontScale = 1.3f)
@Composable private fun MembresiasConstanciaFuenteGrande() = PreviewMembresias { ConstanciaDeEjemplo() }
