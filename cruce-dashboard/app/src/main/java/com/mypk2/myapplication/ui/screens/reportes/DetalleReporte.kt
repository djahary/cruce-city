package com.mypk2.myapplication.ui.screens.reportes

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.PrivadoRepo
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.data.reportes.Categoria
import com.mypk2.myapplication.data.reportes.EstadoReporte
import com.mypk2.myapplication.data.reportes.NombreAndroid
import com.mypk2.myapplication.data.reportes.ReporteApp
import com.mypk2.myapplication.data.reportes.ReportesOperaciones
import com.mypk2.myapplication.data.reportes.ReportesRepo
import com.mypk2.myapplication.data.reportes.ResultadoReportes
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.screens.aInsignia
import com.mypk2.myapplication.ui.screens.membresia.FilaDato
import com.mypk2.myapplication.ui.screens.membresia.ImagenConZoom
import com.mypk2.myapplication.ui.screens.membresia.decodificarImagen
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.TouchMin
import com.mypk2.myapplication.ui.theme.cruce
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Qué se sabe de la captura de un reporte. */
private sealed interface CapturaEstado {
    object Sin : CapturaEstado
    object Borrada : CapturaEstado
    object Cargando : CapturaEstado
    object NoExiste : CapturaEstado
    data class Error(val mensaje: String) : CapturaEstado
    data class Lista(val imagen: ImageBitmap) : CapturaEstado
}

/** Qué se sabe del teléfono del vecino: no se pide hasta que el administrador pulsa el botón, y se descarta al cerrar el detalle. */
private sealed interface TelefonoEstado {
    object NoPedido : TelefonoEstado
    object Cargando : TelefonoEstado
    object SinDatos : TelefonoEstado
    data class Dato(val telefono: String) : TelefonoEstado
    object Error : TelefonoEstado
}

/**
 * Detalle de un reporte (pantalla completa dentro de Reportes; Atrás vuelve a la lista). Quién reporta (con el teléfono **bajo
 * demanda**), qué pasó (descripción completa como TEXTO), datos técnicos y la captura (que se lee **solo aquí**, nunca al listar).
 * Al abrir un reporte `nuevo` pasa solo a «visto»; el pie permite **Marcar como resuelto**, que borra la captura en la misma transacción.
 */
@Composable
fun DetalleReporte(reporte: ReporteApp, estado: ReportesEstado, onCerrar: () -> Unit) {
    var actual by remember(reporte.id) { mutableStateOf(reporte.estado) }
    var captura by remember(reporte.id) {
        mutableStateOf<CapturaEstado>(
            when {
                !reporte.tieneCaptura -> CapturaEstado.Sin
                reporte.estado == EstadoReporte.RESUELTO.codigo -> CapturaEstado.Borrada // se borró al resolver: no se gasta una lectura
                else -> CapturaEstado.Cargando
            }
        )
    }
    var intentoCaptura by remember(reporte.id) { mutableIntStateOf(0) }
    var telefono by remember(reporte.id) { mutableStateOf<TelefonoEstado>(TelefonoEstado.NoPedido) }
    var cambiadoEn by remember(reporte.id) { mutableLongStateOf(reporte.actualizadoEn) }  // marca de tiempo del servidor del último cambio
    var nota by remember(reporte.id) { mutableStateOf<String?>(null) }       // el «visto» automático falló: no bloquea la lectura
    var error by remember(reporte.id) { mutableStateOf<String?>(null) }
    var resultado by remember(reporte.id) { mutableStateOf<String?>(null) }
    var ocupado by remember(reporte.id) { mutableStateOf(false) }
    var confirmando by remember(reporte.id) { mutableStateOf(false) }
    var ampliada by remember(reporte.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val contexto = LocalContext.current
    val desplazamiento = rememberScrollState()
    val quien = reporte.nombre.ifBlank { "este vecino" }

    BackHandler(enabled = !ampliada) { onCerrar() }
    LaunchedEffect(resultado, error) { if (resultado != null || error != null) desplazamiento.animateScrollTo(0) }

    // La captura se lee SOLO al abrir el detalle (y al pulsar Reintentar), nunca al listar.
    LaunchedEffect(reporte.id, intentoCaptura) {
        if (captura == CapturaEstado.Borrada || captura == CapturaEstado.Sin) return@LaunchedEffect
        captura = CapturaEstado.Cargando
        captura = when (val r = ReportesRepo.leerCaptura(reporte.id)) {
            is ResultadoReportes.Fallo -> CapturaEstado.Error(r.mensaje)
            is ResultadoReportes.Hecho -> {
                val imagen = r.valor?.let { withContext(Dispatchers.Default) { decodificarImagen(it) } }
                if (imagen != null) CapturaEstado.Lista(imagen) else CapturaEstado.NoExiste
            }
        }
    }

    // Tras un cambio propio se relee el reporte (1 lectura) para mostrar «Cambiado el» con la hora del SERVIDOR, no la del teléfono.
    suspend fun refrescarFecha() {
        (ReportesRepo.leerReporte(reporte.id) as? ResultadoReportes.Hecho)?.valor?.let { if (it.actualizadoEn > 0) cambiadoEn = it.actualizadoEn }
    }

    // «Visto» automático (decisión 0019 #2): solo si la lista lo leyó como `nuevo`, una vez por apertura y sin bloquear la lectura.
    LaunchedEffect(reporte.id) {
        if (!EstadoReporte.debeMarcarseVisto(reporte.estado)) return@LaunchedEffect
        when (val r = ReportesOperaciones.cambiarEstado(reporte, EstadoReporte.VISTO)) {
            is ResultadoReportes.Hecho -> { actual = EstadoReporte.VISTO.codigo; estado.aplicarCambio(reporte.id, reporte.estado, EstadoReporte.VISTO); refrescarFecha() }
            is ResultadoReportes.Fallo -> nota = "No se pudo marcar como visto: ${r.mensaje} Puedes seguir leyéndolo."
        }
    }

    fun pedirTelefono() {
        telefono = TelefonoEstado.Cargando
        scope.launch {
            telefono = try {
                PrivadoRepo.telefonoDe(reporte.uid)?.let { TelefonoEstado.Dato(it) } ?: TelefonoEstado.SinDatos
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TelefonoEstado.Error // sin registrar el contenido: es un dato personal
            }
        }
    }

    fun resolver() {
        scope.launch {
            ocupado = true; error = null
            when (val r = ReportesOperaciones.cambiarEstado(reporte.copy(estado = actual), EstadoReporte.RESUELTO)) {
                is ResultadoReportes.Hecho -> {
                    val antes = actual
                    actual = EstadoReporte.RESUELTO.codigo
                    if (reporte.tieneCaptura) captura = CapturaEstado.Borrada
                    estado.aplicarCambio(reporte.id, antes, EstadoReporte.RESUELTO)
                    nota = null  // ya no vale «No se pudo marcar como visto»
                    refrescarFecha()
                    resultado = "Reporte de $quien marcado como resuelto" + if (reporte.tieneCaptura) "; se borró su captura." else "."
                }
                is ResultadoReportes.Fallo -> {
                    error = r.mensaje
                    if (r.codigo == "conflicto") {
                        // Otra persona lo cambió: se muestra lo que hay ahora.
                        (ReportesRepo.leerReporte(reporte.id) as? ResultadoReportes.Hecho)?.valor?.let { actual = it.estado; estado.sincronizar(it) }
                    }
                }
            }
            ocupado = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(desplazamiento).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = TouchMin)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.padding(end = 8.dp))
                    Text("Volver a los reportes", style = MaterialTheme.typography.titleSmall)
                }
                val c = MaterialTheme.cruce
                resultado?.let {
                    Text(it, style = MaterialTheme.typography.titleSmall, color = c.onSuccessContainer, modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.successContainer).padding(16.dp))
                }
                error?.let {
                    Text(it, style = MaterialTheme.typography.titleSmall, color = c.onErrorContainer, modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.errorContainer).padding(16.dp))
                }
                nota?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onWarningContainer, modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.warningContainer).padding(12.dp))
                }

                // ---- Quién reporta (el teléfono solo si se pide)
                CruceCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(reporte.nombre.ifBlank { "Vecino sin nombre" }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        when (val t = telefono) {
                            TelefonoEstado.NoPedido -> SecondaryButton("Ver teléfono de contacto", { pedirTelefono() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Phone)
                            TelefonoEstado.Cargando -> Text("Buscando el teléfono…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TelefonoEstado.SinDatos -> Text("Este vecino no tiene teléfono guardado.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TelefonoEstado.Error -> {
                                Text("No se pudo leer el teléfono.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                                SecondaryButton("Reintentar", { pedirTelefono() })
                            }
                            is TelefonoEstado.Dato -> {
                                Text(t.telefono, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                                PrimaryButton("Llamar", {
                                    val numero = t.telefono.filter { it.isDigit() || it == '+' }
                                    // Abre el marcador (no llama solo ni pide permiso).
                                    runCatching { contexto.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$numero"))) }
                                }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Call)
                                Text("Contáctalo por los medios de la directiva.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                // ---- Qué pasó
                CruceCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(Categoria.etiquetaDe(reporte.categoria), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                            StatusBadge(EstadoReporte.etiquetaDe(actual), EstadoReporte.tonoDe(actual).aInsignia())
                        }
                        FilaDato("Enviado", Vigencia.fechaHoraLima(reporte.creadoEn))
                        if (cambiadoEn > 0) FilaDato("Cambiado el", Vigencia.fechaHoraLima(cambiadoEn))
                        // La descripción es TEXTO: nunca HTML ni enlaces convertidos; se respetan los saltos de línea.
                        Text(reporte.descripcion, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp))
                    }
                }

                // ---- Datos técnicos
                CruceCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Datos técnicos", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 4.dp))
                        FilaDato("App", if (reporte.appVersionCode > 0) "${reporte.appVersionName} (código ${reporte.appVersionCode})" else reporte.appVersionName.ifBlank { "—" })
                        FilaDato("Android", NombreAndroid.completo(reporte.androidSdk))
                        FilaDato("Modelo", reporte.modelo.ifBlank { "—" })
                    }
                }

                // ---- Captura (solo aquí)
                if (captura != CapturaEstado.Sin) {
                    Text("Captura de pantalla", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    when (val cap = captura) {
                        CapturaEstado.Sin -> {}
                        CapturaEstado.Borrada -> Text("La captura se borró al resolver el reporte.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        CapturaEstado.Cargando -> Text("Cargando captura…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        CapturaEstado.NoExiste -> Text("Este reporte no trae la captura.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is CapturaEstado.Error -> {
                            Text("No se pudo cargar la captura. ${cap.mensaje}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            SecondaryButton("Reintentar", { intentoCaptura++ })
                        }
                        is CapturaEstado.Lista -> {
                            Box(
                                Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(CruceShapes.card).background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable(onClickLabel = "Ampliar la captura") { ampliada = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Image(cap.imagen, "Captura de pantalla que envió $quien. Toca para ampliar.", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp))
                            }
                            TextButton(onClick = { ampliada = true }, modifier = Modifier.heightIn(min = TouchMin)) {
                                Icon(Icons.Rounded.ZoomIn, null, Modifier.padding(end = 8.dp))
                                Text("Ampliar con zoom", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }

            // ---- Pie fijo, al alcance del pulgar
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (actual == EstadoReporte.RESUELTO.codigo) {
                    Text("Este reporte está resuelto: ya no se puede cambiar.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                } else {
                    PrimaryButton(if (ocupado) "Guardando…" else "Marcar como resuelto", { error = null; confirmando = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Check, enabled = !ocupado)
                }
            }
        }

        val cap = captura
        if (ampliada && cap is CapturaEstado.Lista) {
            BackHandler { ampliada = false }
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim)) {
                ImagenConZoom(cap.imagen, "Captura de pantalla que envió $quien", Modifier.fillMaxSize())
                IconButton(onClick = { ampliada = false }, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).heightIn(min = TouchMin)) {
                    Icon(Icons.Rounded.Close, "Cerrar la captura", tint = MaterialTheme.cruce.onScrim)
                }
                Text(
                    "Pellizca para acercar · doble toque para alternar",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.cruce.onScrim,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(CruceShapes.pill)
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f)).padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }

    if (confirmando) {
        ConfirmarDialog(
            titulo = "¿Marcar como resuelto el reporte de $quien?",
            mensaje = if (reporte.tieneCaptura) "Al marcarlo como resuelto se borra la captura para liberar espacio. Esto no se puede deshacer." else "Ya no se podrá cambiar su estado.",
            textoConfirmar = "Marcar como resuelto",
            peligro = reporte.tieneCaptura,
            onConfirmar = { confirmando = false; resolver() },
            onCancelar = { confirmando = false },
        )
    }
}
