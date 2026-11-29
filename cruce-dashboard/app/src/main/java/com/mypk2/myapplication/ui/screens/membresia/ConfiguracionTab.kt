package com.mypk2.myapplication.ui.screens.membresia

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.membresia.ConsecuenciasConfig
import com.mypk2.myapplication.data.membresia.CuentaMembresia
import com.mypk2.myapplication.data.membresia.ImagenTope
import com.mypk2.myapplication.data.membresia.MembresiaCobro
import com.mypk2.myapplication.data.membresia.MembresiaConfig
import com.mypk2.myapplication.data.membresia.MembresiaOperaciones
import com.mypk2.myapplication.data.membresia.TOPE_IMAGEN
import com.mypk2.myapplication.data.membresia.ValidacionMembresia
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.TouchMin
import com.mypk2.myapplication.ui.theme.cruce
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pestaña **Configuración**: un solo formulario que guarda `appConfig/membresia` y `membresia_cobro/actual` en un lote. */
fun LazyListScope.pestanaConfiguracion(estado: MembresiasEstado, onGuardado: () -> Unit, onReintentar: () -> Unit) {
    when {
        estado.configEstado == EstadoCarga.Error -> item { ErrorMembresias("No se pudo leer la configuración", onReintentar) }
        estado.configEstado == EstadoCarga.Cargando -> item { CargandoMembresias("Cargando la configuración…") }
        else -> item {
            ConfiguracionFormulario(estado.config, estado.cobro, estado.cuentas, estado.ahora, onGuardado)
        }
    }
}

private fun numeroTexto(x: Double): String = if (x == Math.floor(x)) x.toLong().toString() else x.toString()

/** Lee la imagen elegida (reduciéndola al cargarla) y la comprime hasta el tope. Corre fuera del hilo principal. */
private fun leerYComprimir(contexto: Context, uri: Uri): ImagenTope.Resultado? {
    val resolver = contexto.contentResolver
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    // Con `inJustDecodeBounds` el decodificador devuelve nulo a propósito: solo se leen las medidas.
    (resolver.openInputStream(uri) ?: return null).use { BitmapFactory.decodeStream(it, null, medidas) }
    if (medidas.outWidth <= 0 || medidas.outHeight <= 0) return null
    var muestra = 1
    while (maxOf(medidas.outWidth, medidas.outHeight) / muestra > ImagenTope.LADO_MAX * 2) muestra *= 2
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = muestra }) }
        ?: return null
    return ImagenTope.comprimirHastaTope(bitmap, TOPE_IMAGEN)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfiguracionFormulario(
    config: MembresiaConfig?,
    cobro: MembresiaCobro?,
    cuentas: List<CuentaMembresia>,
    ahora: Long,
    onGuardado: () -> Unit,
) {
    // Valores iniciales: los guardados, o los por defecto del primer uso (cobro apagado).
    val base = config ?: MembresiaConfig.PorDefecto
    var habilitada by remember(config) { mutableStateOf(base.habilitada) }
    var fecha by remember(config) { mutableStateOf(base.cobroDesde?.let { Vigencia.aFechaInputLima(it) }.orEmpty()) }
    var precioTienda by remember(config) { mutableStateOf(numeroTexto(base.precioTienda)) }
    var precioTaxi by remember(config) { mutableStateOf(numeroTexto(base.precioTaxi)) }
    var duracion by remember(config) { mutableStateOf(base.duracionDias.toString()) }
    var gracia by remember(config) { mutableStateOf(base.graciaDias.toString()) }
    var gratis by remember(config) { mutableStateOf(base.diasGratisNuevas.toString()) }
    var beneficiario by remember(cobro) { mutableStateOf(cobro?.beneficiario.orEmpty()) }
    var instrucciones by remember(cobro) { mutableStateOf(cobro?.instrucciones.orEmpty()) }
    var qr by remember(cobro) { mutableStateOf(cobro?.qrYape.orEmpty()) }

    var errores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var ocupado by remember { mutableStateOf(false) }
    var comprimiendo by remember { mutableStateOf(false) }
    var errorServidor by remember { mutableStateOf<String?>(null) }
    var guardado by remember { mutableStateOf(false) }
    var confirmando by remember { mutableStateOf<Pair<ValidacionMembresia.ConfigValida, List<String>>?>(null) }
    var mostrarFecha by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val contexto = LocalContext.current

    val selector = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                comprimiendo = true; guardado = false
                val r = try { withContext(Dispatchers.IO) { leerYComprimir(contexto, uri) } } catch (e: Throwable) { android.util.Log.w("ConfiguracionTab", "No se pudo leer el QR elegido", e); null }
                when (r) {
                    is ImagenTope.Resultado.Listo -> { qr = r.base64; errores = errores - "qrYape" }
                    ImagenTope.Resultado.NoCabe -> errores = errores + ("qrYape" to "La imagen no cabe ni reduciéndola: elige una más pequeña.")
                    null -> errores = errores + ("qrYape" to "No se pudo leer esa imagen. Elige otra.")
                }
                comprimiendo = false
            }
        }
    }

    fun guardar(v: ValidacionMembresia.ConfigValida) {
        scope.launch {
            ocupado = true; errorServidor = null; guardado = false
            when (val r = MembresiaOperaciones.guardarConfiguracion(v)) {
                is MembresiaOperaciones.Resultado.Fallo -> errorServidor = r.mensaje
                is MembresiaOperaciones.Resultado.Hecho -> { guardado = true; onGuardado() }
            }
            ocupado = false
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (config == null) {
            AvisoInformativo("Todavía no configuraste la membresía: nadie será suspendido. Completa los datos, sube el QR y enciende el cobro cuando estés listo.")
        }
        if (guardado) {
            val c = MaterialTheme.cruce
            Text(
                "Configuración guardada.", style = MaterialTheme.typography.titleSmall, color = c.onSuccessContainer,
                modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.successContainer).padding(16.dp)
            )
        } else if (errorServidor != null) {
            val c = MaterialTheme.cruce
            Text(
                errorServidor!!, style = MaterialTheme.typography.titleSmall, color = c.onErrorContainer,
                modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.errorContainer).padding(16.dp)
            )
        }

        CruceCard(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = TouchMin).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Cobro de la membresía", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (habilitada) "Encendido: corre desde la fecha de inicio." else "Apagado: nadie queda suspendido.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = habilitada, onCheckedChange = { habilitada = it; guardado = false })
            }
        }

        // Fecha de inicio: medianoche de Lima.
        CruceCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Inicio del cobro", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                val ms = Vigencia.medianocheLima(fecha)
                Text(
                    if (ms != null) Vigencia.fechaLima(ms) else "Todavía no elegiste una fecha",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (errores["cobroDesde"] != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                errores["cobroDesde"]?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                Text(
                    "Hasta esa fecha todos los vendedores y choferes están vigentes (es su mes gratis).",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SecondaryButton("Elegir fecha", { mostrarFecha = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.CalendarMonth)
            }
        }

        Campo(precioTienda, { precioTienda = it; errores = errores - "precioTienda" }, "Precio de la tienda (S/)", errores["precioTienda"], KeyboardType.Decimal)
        Campo(precioTaxi, { precioTaxi = it; errores = errores - "precioTaxi" }, "Precio del taxi (S/)", errores["precioTaxi"], KeyboardType.Decimal)
        Campo(duracion, { duracion = it; errores = errores - "duracionDias" }, "Duración de cada pago (días)", errores["duracionDias"], KeyboardType.Number)
        Campo(gracia, { gracia = it; errores = errores - "graciaDias" }, "Días de gracia tras vencer (0 a 30)", errores["graciaDias"], KeyboardType.Number)
        Campo(gratis, { gratis = it; errores = errores - "diasGratisNuevas" }, "Días gratis para cuentas nuevas (0 a 90)", errores["diasGratisNuevas"], KeyboardType.Number)
        Campo(beneficiario, { beneficiario = it; errores = errores - "beneficiario" }, "Nombre del beneficiario (sin teléfonos)", errores["beneficiario"], KeyboardType.Text)
        OutlinedTextField(
            value = instrucciones, onValueChange = { instrucciones = it; errores = errores - "instrucciones" }, minLines = 3, modifier = Modifier.fillMaxWidth(),
            label = { Text("Instrucciones de pago (sin teléfonos)") }, isError = errores["instrucciones"] != null,
            supportingText = { errores["instrucciones"]?.let { Text(it) } ?: Text("${instrucciones.trim().length}/${ValidacionMembresia.INSTRUCCIONES_MAX}") },
        )

        // QR de Yape.
        CruceCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("QR de Yape", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                val imagen = remember(qr) { decodificarImagen(qr) }
                if (imagen != null) {
                    Box(Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(CruceShapes.card).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        Image(imagen, "Vista previa del QR de Yape", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp))
                    }
                } else if (qr.isNotEmpty()) {
                    Text("No se puede mostrar la imagen guardada. Elige una nueva.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                } else {
                    Text("Todavía no hay QR. Súbelo desde la galería; no se muestra ningún número de teléfono.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    "${"%,d".format(java.util.Locale.US, qr.length).replace(',', ' ')} de ${"%,d".format(java.util.Locale.US, TOPE_IMAGEN).replace(',', ' ')} caracteres",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                errores["qrYape"]?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SecondaryButton(
                        if (comprimiendo) "Preparando…" else "Elegir de la galería",
                        { selector.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        Modifier.weight(1f), icon = Icons.Rounded.Image, enabled = !comprimiendo
                    )
                    if (qr.isNotEmpty()) SecondaryButton("Quitar", { qr = ""; guardado = false }, Modifier.weight(0.7f), icon = Icons.Rounded.Delete)
                }
            }
        }

        if (errores.isNotEmpty()) {
            Text("Revisa los campos marcados en rojo.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        }
        PrimaryButton(
            if (ocupado) "Guardando…" else "Guardar configuración",
            {
                errorServidor = null; guardado = false
                val v = ValidacionMembresia.validarConfig(
                    ValidacionMembresia.FormularioConfig(habilitada, fecha, precioTienda, precioTaxi, duracion, gracia, gratis, beneficiario, instrucciones, qr)
                )
                errores = v.errores
                // Si el día no cambió se conserva la marca de tiempo guardada (el formulario trabaja por día, a medianoche de Lima).
                val valida = v.valor?.let { x ->
                    val guardada = config?.cobroDesde
                    if (guardada != null && Vigencia.aFechaInputLima(guardada) == fecha) x.copy(config = x.config.copy(cobroDesde = guardada)) else x
                }
                if (valida != null) {
                    val consecuencias = ConsecuenciasConfig.textos(config, valida.config, cuentas, ahora)
                    if (consecuencias.isEmpty()) guardar(valida) else confirmando = valida to consecuencias
                }
            },
            Modifier.fillMaxWidth(), enabled = !ocupado && !comprimiendo
        )
    }

    confirmando?.let { (valida, textos) ->
        ConfirmarDialog(
            titulo = "¿Guardar la configuración?",
            mensaje = textos.joinToString("\n\n"),
            textoConfirmar = "Guardar",
            peligro = false,
            onConfirmar = { confirmando = null; guardar(valida) },
            onCancelar = { confirmando = null },
        )
    }

    if (mostrarFecha) {
        val inicial = runCatching { LocalDate.parse(fecha).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        val estadoFecha = rememberDatePickerState(initialSelectedDateMillis = inicial)
        DatePickerDialog(
            onDismissRequest = { mostrarFecha = false },
            confirmButton = {
                TextButton(onClick = {
                    estadoFecha.selectedDateMillis?.let { fecha = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString(); errores = errores - "cobroDesde"; guardado = false }
                    mostrarFecha = false
                }, modifier = Modifier.heightIn(min = TouchMin)) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { mostrarFecha = false }, modifier = Modifier.heightIn(min = TouchMin)) { Text("Cancelar") } },
        ) { DatePicker(state = estadoFecha) }
    }
}

@Composable
private fun Campo(valor: String, onCambio: (String) -> Unit, etiqueta: String, error: String?, teclado: KeyboardType) {
    OutlinedTextField(
        value = valor, onValueChange = onCambio, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(etiqueta) }, isError = error != null, supportingText = { error?.let { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = teclado),
    )
}
