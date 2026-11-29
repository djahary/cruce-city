package com.mypk2.myapplication.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.Autoridad
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.DirectorioOrden
import com.mypk2.myapplication.data.DirectorioRepo
import com.mypk2.myapplication.data.DirectorioValidacion
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.LiderCalle
import com.mypk2.myapplication.data.ResultadoEscritura
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.DangerButton
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.LoadingBox
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.rememberToast
import com.mypk2.myapplication.ui.theme.CruceAdminTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PESTAÑAS = listOf("Autoridades", "Líderes de calle")

/** Contacto que se está creando (`id == null`) o editando en el formulario. */
private data class FormularioContacto(
    val esLider: Boolean,
    val id: String?,
    val primero: String,   // cargo (autoridad) o calle (líder)
    val nombre: String,
    val celular: String,
)

/** Contacto que se va a eliminar (pide confirmación). */
private data class Eliminacion(val esLider: Boolean, val id: String, val titulo: String)

/**
 * Directorio (spec 018). Lista lineal en tarjetas, no es hub. Lee `autoridades` y `lideres` en vivo y permite
 * crear, editar y eliminar; no hay datos de ejemplo: lo que se ve es lo que hay en Firestore. Decisión 0013: sin Emergencias.
 */
@Composable
fun DirectorioScreen() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var intento by remember { mutableIntStateOf(0) }
    var formulario by remember { mutableStateOf<FormularioContacto?>(null) }
    var eliminacion by remember { mutableStateOf<Eliminacion?>(null) }
    var ocupado by remember { mutableStateOf(false) }          // hay una escritura en curso
    var errorServidor by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    // Lectura en vivo mientras la pantalla está abierta; "Reintentar" vuelve a engancharla.
    DisposableEffect(intento) {
        val autoridadesEnVivo = DirectorioRepo.escucharAutoridades()
        val lideresEnVivo = DirectorioRepo.escucharLideres()
        onDispose { autoridadesEnVivo.remove(); lideresEnVivo.remove() }
    }

    val autoridades by remember { derivedStateOf { DirectorioOrden.autoridades(DataCache.autoridades.toList()) } }
    val lideres by remember { derivedStateOf { DirectorioOrden.lideres(DataCache.lideres.toList()) } }

    fun nuevo() {
        errorServidor = null
        formulario = FormularioContacto(esLider = tab == 1, id = null, primero = "", nombre = "", celular = "")
    }

    /** Dice qué pasó con la escritura. Solo `Guardado` afirma que se guardó. Devuelve true si hay que cerrar el diálogo. */
    fun resolver(r: ResultadoEscritura, exito: String, enCola: String): Boolean = when (r) {
        ResultadoEscritura.Guardado -> { toast(exito); true }
        ResultadoEscritura.EnCola -> { toast(enCola); true }
        is ResultadoEscritura.Fallo -> { errorServidor = r.mensaje; false }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0), // la barra superior de Navigation ya reserva el espacio de la barra de estado
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nuevo() },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text(if (tab == 0) "Nueva autoridad" else "Nuevo líder", style = MaterialTheme.typography.titleSmall) }
            )
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp).padding(top = 16.dp)) {
            PageHeader("Directorio", "Las autoridades y los líderes de calle que ve la comunidad en la app.")
            PestañasDirectorio(tab) { tab = it }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (tab == 0) {
                    ListaDirectorio(
                        estado = DataCache.autoridadesEstado,
                        datos = autoridades,
                        textoVacio = "Todavía no hay autoridades en el directorio.",
                        textoAgregar = "Agregar autoridad",
                        onAgregar = { nuevo() },
                        onReintentar = { intento++ },
                    ) { a: Autoridad ->
                        val quien = a.nombreApellido.ifBlank { a.cargo }
                        ContactoCard(titulo = a.cargo, subtitulo = a.nombreApellido, dato = null) {
                            AccionesContacto(
                                quien = quien,
                                onEditar = {
                                    errorServidor = null
                                    formulario = FormularioContacto(false, a.id, a.cargo, a.nombreApellido, "")
                                },
                                onEliminar = { errorServidor = null; eliminacion = Eliminacion(false, a.id, quien) }
                            )
                        }
                    }
                } else {
                    ListaDirectorio(
                        estado = DataCache.lideresEstado,
                        datos = lideres,
                        textoVacio = "Todavía no hay líderes de calle en el directorio.",
                        textoAgregar = "Agregar líder",
                        onAgregar = { nuevo() },
                        onReintentar = { intento++ },
                    ) { l: LiderCalle ->
                        val quien = l.nombreApellido.ifBlank { l.calle }
                        ContactoCard(titulo = l.calle, subtitulo = l.nombreApellido, dato = formatoCelular(l.celular)) {
                            AccionesContacto(
                                quien = quien,
                                onEditar = {
                                    errorServidor = null
                                    formulario = FormularioContacto(true, l.id, l.calle, l.nombreApellido, l.celular)
                                },
                                onEliminar = { errorServidor = null; eliminacion = Eliminacion(true, l.id, quien) }
                            )
                        }
                    }
                }
            }
        }
    }

    formulario?.let { f ->
        FormularioDirectorio(
            form = f,
            guardando = ocupado,
            errorServidor = errorServidor,
            onGuardar = { primero, nombre, celular ->
                scope.launch {
                    ocupado = true; errorServidor = null
                    val r = when {
                        f.esLider && f.id == null -> DirectorioRepo.crearLider(primero, nombre, celular)
                        f.esLider -> DirectorioRepo.actualizarLider(f.id!!, primero, nombre, celular)
                        f.id == null -> DirectorioRepo.crearAutoridad(primero, nombre)
                        else -> DirectorioRepo.actualizarAutoridad(f.id, primero, nombre)
                    }
                    ocupado = false
                    val exito = if (f.id == null) "Contacto guardado" else "Cambios guardados"
                    if (resolver(r, exito, "Sin conexión: se guardará cuando vuelva internet.")) formulario = null
                }
            },
            onCerrar = { formulario = null }
        )
    }

    eliminacion?.let { e ->
        ConfirmarEliminar(
            quien = e.titulo,
            eliminando = ocupado,
            errorServidor = errorServidor,
            onConfirmar = {
                scope.launch {
                    ocupado = true; errorServidor = null
                    val r = if (e.esLider) DirectorioRepo.eliminarLider(e.id) else DirectorioRepo.eliminarAutoridad(e.id)
                    ocupado = false
                    if (resolver(r, "Contacto eliminado", "Sin conexión: se eliminará cuando vuelva internet.")) eliminacion = null
                }
            },
            onCancelar = { eliminacion = null }
        )
    }
}

@Composable
private fun PestañasDirectorio(seleccionada: Int, onElegir: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PESTAÑAS.forEachIndexed { i, nombre ->
            FilterChip(
                selected = seleccionada == i,
                onClick = { onElegir(i) },
                label = { Text(nombre, style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

/** Una lista con sus cuatro estados: cargando, error, vacía y con datos. */
@Composable
private fun <T> ListaDirectorio(
    estado: EstadoCarga,
    datos: List<T>,
    textoVacio: String,
    textoAgregar: String,
    onAgregar: () -> Unit,
    onReintentar: () -> Unit,
    fila: @Composable (T) -> Unit,
) {
    when {
        estado == EstadoCarga.Error && datos.isEmpty() -> ErrorDirectorio(onReintentar)
        estado == EstadoCarga.Cargando && datos.isEmpty() -> CargandoDirectorio()
        datos.isEmpty() -> EmptyState(textoVacio) { PrimaryButton(textoAgregar, onAgregar, icon = Icons.Filled.Add) }
        else -> LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 88.dp), // deja libre el botón flotante
            modifier = Modifier.fillMaxSize()
        ) {
            items(datos) { fila(it) }
        }
    }
}

@Composable
private fun CargandoDirectorio() {
    // Sin internet Firestore no da error, solo no responde: pasado un rato se avisa en vez de dejar un "cargando" mudo.
    var lento by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(8_000); lento = true }
    LoadingBox(if (lento) "Sigue cargando… revisa tu conexión a internet." else "Cargando el directorio…")
}

@Composable
private fun ErrorDirectorio(onReintentar: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "No se pudo cargar el directorio",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            "Revisa tu conexión a internet e inténtalo de nuevo.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
        )
        SecondaryButton("Reintentar", onReintentar)
    }
}

/**
 * Tarjeta de un contacto: título (cargo o calle), nombre y, si hay, el celular en `primary`.
 * `acciones` se dibuja a la derecha (Editar / Eliminar).
 */
@Composable
private fun ContactoCard(
    titulo: String,
    subtitulo: String,
    dato: String?,
    acciones: @Composable RowScope.() -> Unit = {},
) {
    CruceCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitulo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (dato != null) {
                    Text(dato, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
            acciones()
        }
    }
}

/** Editar y Eliminar: dos `IconButton` de 48 dp que nombran a la persona para el lector de pantalla. */
@Composable
private fun RowScope.AccionesContacto(quien: String, onEditar: () -> Unit, onEliminar: () -> Unit) {
    IconButton(onClick = onEditar) {
        Icon(Icons.Filled.Edit, contentDescription = "Editar a $quien", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    IconButton(onClick = onEliminar) {
        Icon(Icons.Filled.Delete, contentDescription = "Eliminar a $quien", tint = MaterialTheme.colorScheme.error)
    }
}

/**
 * Formulario de crear/editar. Un campo por dato con etiqueta visible; el error sale junto al campo
 * (después del primer intento de guardar). "Guardar" se desactiva mientras guarda y el diálogo solo
 * se cierra si el servidor confirmó (lo decide quien lo llama).
 */
@Composable
private fun FormularioDirectorio(
    form: FormularioContacto,
    guardando: Boolean,
    errorServidor: String?,
    onGuardar: (primero: String, nombre: String, celular: String) -> Unit,
    onCerrar: () -> Unit,
) {
    var primero by rememberSaveable { mutableStateOf(form.primero) }
    var nombre by rememberSaveable { mutableStateOf(form.nombre) }
    var celular by rememberSaveable { mutableStateOf(form.celular) }
    var intentoGuardar by rememberSaveable { mutableStateOf(false) }

    val errPrimero = DirectorioValidacion.validarNombre(primero, if (form.esLider) "la calle" else "el cargo")
    val errNombre = DirectorioValidacion.validarNombre(nombre, "el nombre y apellido")
    val errCelular = if (form.esLider) DirectorioValidacion.validarCelular(celular) else null

    fun guardar() {
        intentoGuardar = true
        if (errPrimero == null && errNombre == null && errCelular == null && !guardando) onGuardar(primero, nombre, celular)
    }

    val titulo = when {
        form.esLider && form.id == null -> "Nuevo líder de calle"
        form.esLider -> "Editar líder de calle"
        form.id == null -> "Nueva autoridad"
        else -> "Editar autoridad"
    }
    val siguiente = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)

    AlertDialog(
        onDismissRequest = { if (!guardando) onCerrar() },
        title = { Text(titulo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CampoDirectorio(
                    valor = primero, onCambio = { primero = it },
                    etiqueta = if (form.esLider) "Calle" else "Cargo",
                    error = errPrimero.takeIf { intentoGuardar }, enabled = !guardando, teclado = siguiente
                )
                CampoDirectorio(
                    valor = nombre, onCambio = { nombre = it }, etiqueta = "Nombre y apellido",
                    error = errNombre.takeIf { intentoGuardar }, enabled = !guardando,
                    teclado = if (form.esLider) siguiente else siguiente.copy(imeAction = ImeAction.Done),
                    acciones = KeyboardActions(onDone = { guardar() })
                )
                if (form.esLider) {
                    CampoDirectorio(
                        valor = celular, onCambio = { celular = it }, etiqueta = "Celular (9 dígitos)",
                        error = errCelular.takeIf { intentoGuardar }, enabled = !guardando,
                        teclado = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                        acciones = KeyboardActions(onDone = { guardar() })
                    )
                }
                if (errorServidor != null) MensajeDeError(errorServidor)
            }
        },
        confirmButton = { PrimaryButton(if (guardando) "Guardando…" else "Guardar", onClick = { guardar() }, enabled = !guardando) },
        dismissButton = { SecondaryButton("Cancelar", onClick = onCerrar, enabled = !guardando) }
    )
}

@Composable
private fun CampoDirectorio(
    valor: String,
    onCambio: (String) -> Unit,
    etiqueta: String,
    error: String?,
    enabled: Boolean,
    teclado: KeyboardOptions,
    acciones: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = onCambio,
        label = { Text(etiqueta) },
        isError = error != null,
        supportingText = { if (error != null) Text(error) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = teclado,
        keyboardActions = acciones,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun MensajeDeError(mensaje: String) {
    Text(
        mensaje,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/** "¿Eliminar a <nombre>? No se puede deshacer." con botón de peligro y "Cancelar". */
@Composable
private fun ConfirmarEliminar(
    quien: String,
    eliminando: Boolean,
    errorServidor: String?,
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!eliminando) onCancelar() },
        title = { Text("¿Eliminar a $quien?") },
        text = {
            Column {
                Text("No se puede deshacer.", style = MaterialTheme.typography.bodyLarge)
                if (errorServidor != null) MensajeDeError(errorServidor)
            }
        },
        confirmButton = { DangerButton(if (eliminando) "Eliminando…" else "Eliminar", onClick = onConfirmar, enabled = !eliminando) },
        dismissButton = { SecondaryButton("Cancelar", onClick = onCancelar, enabled = !eliminando) }
    )
}

/** "987654321" → "987 654 321" para leerlo mejor; si no son 9 dígitos se muestra tal cual. */
private fun formatoCelular(celular: String): String =
    if (celular.length == 9 && celular.all { it in '0'..'9' }) "${celular.substring(0, 3)} ${celular.substring(3, 6)} ${celular.substring(6)}" else celular

// ---------- Previews (spec 018, T4.2): lista y formulario en claro, oscuro y fuente 130 % ----------
// Sin Firebase: datos de ejemplo solo para dibujar, nunca llegan a la app.
@Composable
private fun PreviewDirectorio(content: @Composable () -> Unit) {
    CruceAdminTheme(darkOverride = isSystemInDarkTheme()) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

@Composable
private fun ListaDeEjemplo() {
    PageHeader("Directorio", "Las autoridades y los líderes de calle que ve la comunidad en la app.")
    PestañasDirectorio(1) {}
    ContactoCard("Avenida Principal", "Luis Torres", formatoCelular("912345678")) {
        AccionesContacto("Luis Torres", {}, {})
    }
    ContactoCard("Jirón Los Olivos con un nombre de calle bastante largo", "Rosa Díaz Quispe", formatoCelular("987654321")) {
        AccionesContacto("Rosa Díaz Quispe", {}, {})
    }
}

@Composable
private fun FormularioDeEjemplo() {
    // El AlertDialog no se dibuja en el panel de Preview: se muestran sus campos, uno con error.
    val teclado = KeyboardOptions.Default
    CruceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Nuevo líder de calle", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            CampoDirectorio("Avenida Principal", {}, "Calle", null, true, teclado)
            CampoDirectorio("L", {}, "Nombre y apellido", "Escribe al menos 2 letras.", true, teclado)
            CampoDirectorio("887654321", {}, "Celular (9 dígitos)", "El celular empieza con 9.", true, teclado)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                SecondaryButton("Cancelar", {})
                PrimaryButton("Guardar", {})
            }
        }
    }
}

@Preview(name = "Directorio · lista · claro", widthDp = 360, heightDp = 560)
@Composable private fun DirectorioListaClaro() = PreviewDirectorio { ListaDeEjemplo() }

@Preview(name = "Directorio · lista · oscuro", widthDp = 360, heightDp = 560, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun DirectorioListaOscuro() = PreviewDirectorio { ListaDeEjemplo() }

@Preview(name = "Directorio · lista · fuente 130 %", widthDp = 360, heightDp = 760, fontScale = 1.3f)
@Composable private fun DirectorioListaFuenteGrande() = PreviewDirectorio { ListaDeEjemplo() }

@Preview(name = "Directorio · formulario · claro", widthDp = 360, heightDp = 460)
@Composable private fun DirectorioFormularioClaro() = PreviewDirectorio { FormularioDeEjemplo() }

@Preview(name = "Directorio · formulario · oscuro", widthDp = 360, heightDp = 460, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun DirectorioFormularioOscuro() = PreviewDirectorio { FormularioDeEjemplo() }
