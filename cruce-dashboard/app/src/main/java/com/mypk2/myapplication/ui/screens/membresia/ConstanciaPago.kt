package com.mypk2.myapplication.ui.screens.membresia

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mypk2.myapplication.data.membresia.MembresiaConfig
import com.mypk2.myapplication.data.membresia.MembresiaOperaciones
import com.mypk2.myapplication.data.membresia.MembresiaRepo
import com.mypk2.myapplication.data.membresia.PagoMembresia
import com.mypk2.myapplication.data.membresia.ValidacionMembresia
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.DangerButton
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.TouchMin
import com.mypk2.myapplication.ui.theme.cruce
import kotlinx.coroutines.launch

/** Lo que se sabe de quien paga además del propio pago: para el periodo que se otorgaría y los avisos. */
data class ContextoDePago(
    val perfil: MembresiaRepo.PerfilDePago?,
    /** Cuántos pagos aprobados ya usaron este código (nulo si todavía se está consultando o falló). */
    val aprobadosConCodigo: Long?,
    val cargando: Boolean,
)

/**
 * **Constancia de pago** (pantalla completa, no un diálogo): el número de operación en grande para compararlo con el Yape, los
 * datos del vecino, el periodo que se otorgaría, la captura (toca para ampliarla con zoom) y, abajo, **Rechazar** y **Aprobar**.
 * Los avisos son informativos: no bloquean nada.
 */
@Composable
fun ConstanciaPago(
    pago: PagoMembresia,
    config: MembresiaConfig?,
    ahora: Long,
    onCerrar: () -> Unit,
) {
    var contexto by remember(pago.id) { mutableStateOf(ContextoDePago(null, null, cargando = true)) }
    var ocupado by remember(pago.id) { mutableStateOf(false) }
    var mensajeError by remember(pago.id) { mutableStateOf<String?>(null) }
    var resultado by remember(pago.id) { mutableStateOf<ResultadoConstancia?>(null) }
    var confirmando by remember(pago.id) { mutableStateOf(false) }
    var rechazando by remember(pago.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pago.id) {
        val rol = pago.rolMembresia
        val perfil = runCatching { if (rol != null) MembresiaRepo.leerPerfilDePago(pago.uid, rol) else null }.getOrNull()
        val repetidos = runCatching { MembresiaRepo.contarAprobadosConCodigo(pago.codigo) }.getOrNull()
        contexto = ContextoDePago(perfil, repetidos, cargando = false)
    }

    val quien = pago.nombre.ifBlank { "este vecino" }
    val rol = pago.rolMembresia
    val perfil = contexto.perfil

    fun aprobar() {
        scope.launch {
            ocupado = true; mensajeError = null
            when (val r = MembresiaOperaciones.aprobarPago(pago.id)) {
                is MembresiaOperaciones.Resultado.Fallo -> mensajeError = r.mensaje
                is MembresiaOperaciones.Resultado.Hecho -> resultado = textoAprobado(quien, r.valor)
            }
            ocupado = false
        }
    }

    fun rechazar(motivo: String) {
        scope.launch {
            ocupado = true; mensajeError = null
            when (val r = MembresiaOperaciones.rechazarPago(pago.id, motivo)) {
                is MembresiaOperaciones.Resultado.Fallo -> mensajeError = r.mensaje
                is MembresiaOperaciones.Resultado.Hecho -> resultado = ResultadoConstancia(
                    "Pago rechazado. ${if (r.valor) "Se avisó a $quien en su bandeja." else "No se pudo avisar a $quien en su bandeja."}",
                    advertencia = !r.valor
                )
            }
            rechazando = false
            ocupado = false
        }
    }

    ConstanciaContenido(
        pago, config, contexto, ahora, onCerrar,
        acciones = if (resultado == null) AccionesConstancia({ mensajeError = null; confirmando = true }, { mensajeError = null; rechazando = true }, ocupado) else null,
        resultado = resultado,
        mensajeError = mensajeError,
    )

    if (confirmando) {
        val periodo = if (config != null && perfil != null && perfil.existe && rol != null) Vigencia.periodoDePago(perfil.venceX, config, ahora) else null
        ConfirmarDialog(
            titulo = "¿Aprobar el pago de $quien?",
            mensaje = if (periodo != null && rol != null) {
                "Se habilitará a $quien (${rol.etiqueta}) del ${Vigencia.fechaLima(periodo.desde)} al ${Vigencia.fechaLima(periodo.hasta)}, y se le enviará su recibo."
            } else {
                "Se habilitará a $quien (${rol?.etiqueta ?: pago.rol}) un mes más y se le enviará su recibo."
            },
            textoConfirmar = "Aprobar",
            peligro = false,
            onConfirmar = { confirmando = false; aprobar() },
            onCancelar = { confirmando = false },
        )
    }
    if (rechazando) {
        DialogoRechazo(quien, ocupado, mensajeError, onConfirmar = { rechazar(it) }, onCancelar = { rechazando = false })
    }
}

/** Texto de lo que pasó al aprobar (también cuando faltó el paso 2: entonces es una advertencia que no se puede pasar por alto). */
private fun textoAprobado(quien: String, a: MembresiaOperaciones.Aprobado): ResultadoConstancia {
    val recibo = Vigencia.reciboTexto(a.aprobacion.numero)
    val ap = a.aplicacion
    if (ap == null) return ResultadoConstancia(a.errorAplicar.orEmpty(), advertencia = true)
    val partes = buildList {
        add("Pago aprobado: recibo $recibo. $quien queda vigente hasta el ${Vigencia.fechaLima(ap.venceMs)}.")
        if (!ap.avisado) add("No se pudo avisar a $quien en su bandeja.")
        if (ap.copias.choferPendiente) add("Su chofer reaparecerá en cuanto su app envíe su posición.")
    }
    return ResultadoConstancia(partes.joinToString(" "), advertencia = !ap.avisado)
}

/** Cómo terminó la operación: el texto y si hay que mirarlo con cuidado (advertencia) o es un éxito limpio. */
data class ResultadoConstancia(val texto: String, val advertencia: Boolean = false)

/** Los dos botones del pie. */
data class AccionesConstancia(val onAprobar: () -> Unit, val onRechazar: () -> Unit, val ocupado: Boolean)

/** Pide el motivo del rechazo (3 a 200 letras): el vecino lo verá en su bandeja. */
@Composable
private fun DialogoRechazo(quien: String, ocupado: Boolean, errorServidor: String?, onConfirmar: (String) -> Unit, onCancelar: () -> Unit) {
    var motivo by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!ocupado) onCancelar() },
        title = { Text("¿Rechazar el pago de $quien?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Escribe el motivo: $quien lo verá en su bandeja y podrá enviar otra captura.", style = MaterialTheme.typography.bodyLarge)
                OutlinedTextField(
                    value = motivo,
                    onValueChange = { motivo = it; error = null },
                    label = { Text("Motivo del rechazo") },
                    isError = error != null,
                    supportingText = { error?.let { Text(it) } },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorServidor != null) Text(errorServidor, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            DangerButton(if (ocupado) "Guardando…" else "Rechazar", enabled = !ocupado, onClick = {
                val v = ValidacionMembresia.validarMotivo(motivo)
                if (v.ok) onConfirmar(v.valor!!) else error = v.errores[""]
            })
        },
        dismissButton = { SecondaryButton("Cancelar", onClick = onCancelar, enabled = !ocupado) }
    )
}

@Composable
fun ConstanciaContenido(
    pago: PagoMembresia,
    config: MembresiaConfig?,
    contexto: ContextoDePago,
    ahora: Long,
    onCerrar: () -> Unit,
    acciones: AccionesConstancia? = null,
    resultado: ResultadoConstancia? = null,
    mensajeError: String? = null,
) {
    var ampliada by remember(pago.id) { mutableStateOf(false) }
    val imagen = remember(pago.captura) { decodificarImagen(pago.captura) }
    val rol = pago.rolMembresia
    val perfil = contexto.perfil

    BackHandler(enabled = !ampliada) { onCerrar() }

    // Al terminar Aprobar o Rechazar, vuelve arriba: ahí está el resultado.
    val desplazamiento = rememberScrollState()
    LaunchedEffect(resultado, mensajeError) { if (resultado != null || mensajeError != null) desplazamiento.animateScrollTo(0) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(desplazamiento).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(onClick = onCerrar, modifier = Modifier.heightIn(min = TouchMin)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.padding(end = 8.dp))
                    Text("Volver a los pagos", style = MaterialTheme.typography.titleSmall)
                }

                // Cómo terminó Aprobar o Rechazar: arriba, para que se vea sin desplazarse.
                if (resultado != null) {
                    val c = MaterialTheme.cruce
                    val (fondo, texto) = if (resultado.advertencia) c.warningContainer to c.onWarningContainer else c.successContainer to c.onSuccessContainer
                    Text(
                        resultado.texto,
                        style = MaterialTheme.typography.titleSmall,
                        color = texto,
                        modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(fondo).padding(16.dp)
                    )
                } else if (mensajeError != null) {
                    val c = MaterialTheme.cruce
                    Text(
                        mensajeError,
                        style = MaterialTheme.typography.titleSmall,
                        color = c.onErrorContainer,
                        modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.errorContainer).padding(16.dp)
                    )
                }

                // El dato que el admin compara con su Yape: grande y con espacio entre dígitos.
                CruceCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Número de operación", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            pago.operacion,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 3.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        Text(
                            "Compáralo con el que aparece en tu Yape.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                CruceCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        FilaDato("Vecino", pago.nombre.ifBlank { "Vecino sin nombre" })
                        FilaDato("Membresía de", rol?.etiqueta ?: pago.rol)
                        FilaDato("Código", pago.codigo)
                        FilaDato("Monto", soles(pago.monto))
                        FilaDato("Enviado", Vigencia.fechaHoraLima(pago.creadoEn))
                        when {
                            contexto.cargando -> FilaDato("Vence hoy", "Consultando…")
                            perfil == null || !perfil.existe -> FilaDato("Vence hoy", "No se pudo consultar la cuenta")
                            rol != null -> FilaDato("Vence hoy", Vigencia.estadoDeCuenta(perfil.venceX, config, ahora).texto)
                        }
                        val periodo = if (config != null && perfil != null && perfil.existe) Vigencia.periodoDePago(perfil.venceX, config, ahora) else null
                        if (resultado == null) FilaDato(
                            "Si lo apruebas",
                            when {
                                periodo != null -> "del ${Vigencia.fechaLima(periodo.desde)} al ${Vigencia.fechaLima(periodo.hasta)}"
                                config == null -> "Primero configura la membresía"
                                contexto.cargando -> "Calculando…"
                                else -> "—"
                            }
                        )
                    }
                }

                Avisos(pago, config, contexto)

                // La captura: miniatura que se amplía con zoom.
                Text("Captura del pago", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                if (imagen != null) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(CruceShapes.card)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(onClickLabel = "Ampliar la captura") { ampliada = true },
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.Image(
                            bitmap = imagen,
                            contentDescription = "Captura del pago de ${pago.nombre}. Toca para ampliar.",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)
                        )
                    }
                    TextButton(onClick = { ampliada = true }, modifier = Modifier.heightIn(min = TouchMin)) {
                        Icon(Icons.Rounded.ZoomIn, null, Modifier.padding(end = 8.dp))
                        Text("Ampliar con zoom", style = MaterialTheme.typography.titleSmall)
                    }
                } else {
                    Text(
                        if (pago.captura.isBlank()) "Este pago no trae captura." else "No se pudo mostrar la captura.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Pie fijo, al alcance del pulgar.
            if (resultado != null) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 12.dp)) {
                    PrimaryButton("Volver a los pagos", onCerrar, Modifier.fillMaxWidth())
                }
            } else if (acciones != null) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DangerButton("Rechazar", acciones.onRechazar, Modifier.weight(1f), icon = Icons.Rounded.Close, enabled = !acciones.ocupado)
                    PrimaryButton(if (acciones.ocupado) "Guardando…" else "Aprobar", acciones.onAprobar, Modifier.weight(1f), icon = Icons.Rounded.Check, enabled = !acciones.ocupado)
                }
            }
        }

        if (ampliada && imagen != null) {
            BackHandler { ampliada = false }
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim)) {
                ImagenConZoom(imagen, "Captura del pago de ${pago.nombre}", Modifier.fillMaxSize())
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
}

/** Avisos informativos de la constancia: ninguno impide aprobar, solo piden mirar con más cuidado. */
@Composable
private fun Avisos(pago: PagoMembresia, config: MembresiaConfig?, contexto: ContextoDePago) {
    val avisos = buildList {
        val rol = pago.rolMembresia
        if (config != null && rol != null && Math.abs(config.precioDe(rol) - pago.monto) > 0.004) {
            add("El monto (${soles(pago.monto)}) no coincide con el precio actual (${soles(config.precioDe(rol))}). Puede ser un pago hecho con otro precio: revísalo antes de aprobar.")
        }
        val perfil = contexto.perfil
        if (perfil != null && !perfil.existe) add("La cuenta de este vecino ya no existe.")
        else if (perfil != null && !perfil.tieneRol && rol != null) {
            add("Este vecino ya no tiene el rol de ${rol.etiqueta.lowercase()}. Aprobar le suma el mes, pero no le devuelve el rol.")
        }
        val repetidos = contexto.aprobadosConCodigo
        if (repetidos != null && repetidos > 0) {
            add("Ya hay $repetidos pago(s) aprobado(s) con este mismo código de referencia.")
        }
    }
    avisos.forEach { texto ->
        val c = MaterialTheme.cruce
        Row(
            Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.infoContainer).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Rounded.Info, null, tint = c.onInfoContainer)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = c.onInfoContainer, modifier = Modifier.weight(1f))
        }
    }
}
