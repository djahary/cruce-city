package com.mypk2.myapplication.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.EstadoCarga
import com.mypk2.myapplication.data.auditoria.ResultadoAccion
import com.mypk2.myapplication.data.carteles.Cartel
import com.mypk2.myapplication.data.carteles.CartelReglas
import com.mypk2.myapplication.data.carteles.CartelesRepo
import com.mypk2.myapplication.data.imagenes.ContratoImagenes
import com.mypk2.myapplication.data.imagenes.LecturaImagenes
import com.mypk2.myapplication.data.membresia.ImagenTope
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.ConfirmarDialog
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.EmptyState
import com.mypk2.myapplication.ui.components.PageHeader
import com.mypk2.myapplication.ui.components.PrimaryButton
import com.mypk2.myapplication.ui.components.SecondaryButton
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.components.rememberToast
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.TouchMin
import com.mypk2.myapplication.ui.theme.cruce
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------------------------------
// Decisión 0034 · «Cartel de Inicio»: lista con su estado, crear y editar (imagen de la galería, días con atajos, destino, activo),
// máximo 3 activos a la vez y eliminar con confirmación. Las reglas están en `CartelReglas` (puras y con pruebas).
// ---------------------------------------------------------------------------------------------------------------------

/** Imágenes de los carteles ya decodificadas y REDUCIDAS (≈ 480 px), solo en memoria. Clave: `ruta#versión`. Pocas: son pocos carteles. */
private object CartelImagenCache {
    private val lru = LruCache<String, ImageBitmap>(8)
    fun get(k: String): ImageBitmap? = lru.get(k)
    fun put(k: String, v: ImageBitmap) { lru.put(k, v) }
}

/** Base64 → bitmap reducido para que el lado mayor no pase de `maxLado` (la imagen completa mide 1280 px). */
private fun decodificarReducida(base64: String, maxLado: Int = 480): ImageBitmap? = runCatching {
    val bytes = Base64.decode(ContratoImagenes.quitarPrefijo(base64).replace(Regex("\\s"), ""), Base64.DEFAULT)
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medidas)
    var muestra = 1
    while (maxOf(medidas.outWidth, medidas.outHeight) / (muestra * 2) >= maxLado) muestra *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = muestra })?.asImageBitmap()
}.getOrNull()

/** Lee la imagen elegida (reduciéndola al cargarla) y la comprime: lado largo 1280, q 80 → 50, ≤ 300 000. Corre fuera del hilo principal. */
private fun leerYComprimir(contexto: Context, uri: Uri): ImagenTope.Resultado? {
    val resolver = contexto.contentResolver
    val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    (resolver.openInputStream(uri) ?: return null).use { BitmapFactory.decodeStream(it, null, medidas) }
    if (medidas.outWidth <= 0 || medidas.outHeight <= 0) return null
    var muestra = 1
    while (maxOf(medidas.outWidth, medidas.outHeight) / muestra > CartelReglas.LADO_IMAGEN * 2) muestra *= 2
    val bitmap: Bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = muestra }) }
        ?: return null
    return ImagenTope.comprimirHastaTope(bitmap, CartelReglas.TOPE_IMAGEN, CartelReglas.CALIDADES, CartelReglas.LADO_IMAGEN)
}

/** La imagen de un cartel (1 lectura de `imagenes/completa`, reducida y guardada en memoria). Sin imagen: un recuadro con texto. */
@Composable
private fun ImagenDeCartel(c: Cartel, modifier: Modifier, fit: ContentScale = ContentScale.Crop) {
    val clave = LecturaImagenes.claveDeCache(LecturaImagenes.rutaDeImagen(CartelesRepo.COL, c.id, "completa"), c.imagenVersion)
    var imagen by remember(clave) { mutableStateOf(CartelImagenCache.get(clave)) }
    var fallo by remember(clave) { mutableStateOf(false) }
    LaunchedEffect(clave) {
        if (imagen != null || c.imagenVersion.isBlank()) { if (c.imagenVersion.isBlank()) fallo = true; return@LaunchedEffect }
        try {
            val leida = CartelesRepo.leerImagen(c.id, c.imagenVersion)
            val bitmap = leida?.let { withContext(Dispatchers.Default) { decodificarReducida(it.data) } }
            if (bitmap != null) { CartelImagenCache.put(clave, bitmap); imagen = bitmap } else fallo = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fallo = true
        }
    }
    val b = imagen
    if (b != null) {
        Image(b, "Imagen del cartel: ${c.titulo}", contentScale = fit, modifier = modifier)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant).semantics { contentDescription = if (fallo) "Sin imagen" else "Cargando la imagen" },
            contentAlignment = Alignment.Center) {
            Text(if (fallo) "Sin imagen" else "Cargando…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun colorDelEstado(e: CartelReglas.Estado) = when (e) {
    CartelReglas.Estado.SE_MUESTRA_HOY -> BadgeColor.GREEN
    CartelReglas.Estado.PROGRAMADO -> BadgeColor.BLUE
    CartelReglas.Estado.TERMINADO -> BadgeColor.GRAY
    CartelReglas.Estado.APAGADO -> BadgeColor.ORANGE
}

/** «24 de diciembre de 2026» del último día mostrado. */
private fun diaLegible(aaaammdd: String): String = Vigencia.medianocheLima(aaaammdd)?.let { Vigencia.fechaLima(it) } ?: "Sin elegir"

@Composable
fun CartelScreen() {
    val carteles = remember { mutableStateListOf<Cartel>() }
    var estado by remember { mutableStateOf(EstadoCarga.Cargando) }
    var intento by remember { mutableStateOf(0) }
    var ahora by remember { mutableStateOf(System.currentTimeMillis()) }
    var formulario by remember { mutableStateOf<Cartel?>(null) }   // el que se edita
    var creando by remember { mutableStateOf(false) }
    var borrando by remember { mutableStateOf<Cartel?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var errorBorrar by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val toast = rememberToast()

    DisposableEffect(intento) {
        estado = EstadoCarga.Cargando
        val r = CartelesRepo.escuchar(
            onLista = { lista ->
                carteles.clear(); carteles.addAll(lista.sortedByDescending { it.desde })
                ahora = System.currentTimeMillis(); estado = EstadoCarga.Listo
            },
            onError = { estado = EstadoCarga.Error }
        )
        onDispose { r.remove() }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        PageHeader("Cartel de Inicio", "Un aviso que ocupa casi toda la pantalla de Inicio de la app. Tú eliges los días, la imagen y a dónde lleva.")
        PrimaryButton("Nuevo cartel", { creando = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
        Text(
            "Máximo ${CartelReglas.MAX_ACTIVOS} carteles activos a la vez. Cada vecino ve cada cartel una vez al día.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        )
        when {
            estado == EstadoCarga.Error && carteles.isEmpty() -> Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No se pudieron cargar los carteles", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text("Revisa tu internet e inténtalo de nuevo.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 12.dp), textAlign = TextAlign.Center)
                SecondaryButton("Reintentar", { intento++ })
            }
            estado == EstadoCarga.Cargando && carteles.isEmpty() -> Text("Cargando los carteles…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            carteles.isEmpty() -> EmptyState("Todavía no hay carteles.") { PrimaryButton("Crear el primero", { creando = true }, icon = Icons.Rounded.Add) }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                items(carteles.toList(), key = { it.id }) { c ->
                    TarjetaCartel(c, ahora, onEditar = { formulario = c }, onBorrar = { errorBorrar = null; borrando = c })
                }
            }
        }
    }

    if (creando || formulario != null) {
        val editando = formulario
        FormularioCartel(
            editando = editando,
            otros = carteles.filter { it.id != editando?.id }.map { it.rango() },
            onCerrar = { creando = false; formulario = null },
            onGuardado = { mensaje -> toast(mensaje); creando = false; formulario = null }
        )
    }

    borrando?.let { c ->
        ConfirmarDialog(
            titulo = "¿Eliminar el cartel «${c.titulo}»?",
            mensaje = "Se borra también su imagen y no se puede deshacer." + (errorBorrar?.let { "\n\n$it" } ?: ""),
            onConfirmar = {
                if (ocupado) return@ConfirmarDialog
                scope.launch {
                    ocupado = true; errorBorrar = null
                    when (val r = CartelesRepo.borrar(c)) {
                        is ResultadoAccion.Hecho -> { toast("Cartel eliminado"); borrando = null }
                        is ResultadoAccion.Fallo -> errorBorrar = r.mensaje
                    }
                    ocupado = false
                }
            },
            onCancelar = { if (!ocupado) borrando = null },
        )
    }
}

@Composable
private fun TarjetaCartel(c: Cartel, ahora: Long, onEditar: () -> Unit, onBorrar: () -> Unit) {
    val e = c.estado(ahora)
    val destino = CartelReglas.destinoDe(c.destino)
    CruceCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ImagenDeCartel(c, Modifier.width(72.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(8.dp)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.titulo, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                StatusBadge(e.texto, colorDelEstado(e))
                Text(
                    "Del ${Vigencia.fechaLima(c.desde)} al ${diaLegible(CartelReglas.ultimoDiaDe(c.hasta))}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (destino == CartelReglas.Destino.NINGUNO) "Solo se cierra" else "Lleva a: ${destino.etiqueta}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    IconButton(onClick = onEditar) { Icon(Icons.Rounded.Edit, "Editar el cartel ${c.titulo}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = onBorrar) { Icon(Icons.Rounded.Delete, "Eliminar el cartel ${c.titulo}", tint = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

/** Marco de teléfono con la imagen (sin recortes) y, abajo, el botón de destino y «Cerrar» como los verá el vecino. */
@Composable
private fun VistaPrevia(imagen: ImageBitmap?, titulo: String, destino: CartelReglas.Destino) {
    val borde = MaterialTheme.colorScheme.outline
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(180.dp).aspectRatio(9f / 18f).clip(RoundedCornerShape(20.dp)).border(BorderStroke(3.dp, borde), RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (imagen != null) Image(imagen, "Vista previa del cartel: $titulo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                else Text("Aquí se ve la imagen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            destino.boton?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary,
                    textAlign = TextAlign.Center, maxLines = 2,
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(CruceShapes.pill).background(MaterialTheme.colorScheme.primary).padding(vertical = 6.dp))
            }
            Text("Cerrar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp).fillMaxWidth().clip(CruceShapes.pill).border(BorderStroke(1.dp, borde), CruceShapes.pill).padding(vertical = 6.dp))
        }
    }
}

private enum class Fecha { PRIMER, ULTIMO }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FormularioCartel(editando: Cartel?, otros: List<CartelReglas.Rango>, onCerrar: () -> Unit, onGuardado: (String) -> Unit) {
    val ahora = remember { System.currentTimeMillis() }
    val hoy = remember { CartelReglas.atajo(1, ahora) }
    var titulo by rememberSaveable { mutableStateOf(editando?.titulo.orEmpty()) }
    var primerDia by rememberSaveable { mutableStateOf(editando?.let { Vigencia.aFechaInputLima(it.desde) } ?: hoy.first) }
    var ultimoDia by rememberSaveable { mutableStateOf(editando?.let { CartelReglas.ultimoDiaDe(it.hasta) } ?: CartelReglas.atajo(7, ahora).second) }
    var destino by rememberSaveable { mutableStateOf(CartelReglas.destinoDe(editando?.destino).clave) }
    var activo by rememberSaveable { mutableStateOf(editando?.activo ?: true) }
    var imagenNueva by rememberSaveable { mutableStateOf<String?>(null) }   // base64 ya comprimido
    var errores by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var errorServidor by remember { mutableStateOf<String?>(null) }
    var comprimiendo by remember { mutableStateOf(false) }
    var ocupado by remember { mutableStateOf(false) }
    var menuDestino by remember { mutableStateOf(false) }
    var eligiendo by remember { mutableStateOf<Fecha?>(null) }
    val scope = rememberCoroutineScope()
    val contexto = LocalContext.current

    val previaNueva = remember(imagenNueva) { imagenNueva?.let { decodificarReducida(it) } }
    var previaActual by remember(editando?.id, editando?.imagenVersion) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(editando?.id, editando?.imagenVersion) {
        if (editando == null || editando.imagenVersion.isBlank()) return@LaunchedEffect
        val clave = LecturaImagenes.claveDeCache(LecturaImagenes.rutaDeImagen(CartelesRepo.COL, editando.id, "completa"), editando.imagenVersion)
        previaActual = CartelImagenCache.get(clave) ?: runCatching {
            CartelesRepo.leerImagen(editando.id, editando.imagenVersion)?.let { withContext(Dispatchers.Default) { decodificarReducida(it.data) } }
        }.getOrNull()
    }

    val selector = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            comprimiendo = true
            val r = try { withContext(Dispatchers.IO) { leerYComprimir(contexto, uri) } } catch (e: Throwable) { android.util.Log.w("CartelScreen", "No se pudo leer la imagen elegida", e); null }
            when (r) {
                is ImagenTope.Resultado.Listo -> { imagenNueva = r.base64; errores = errores - "imagen" }
                ImagenTope.Resultado.NoCabe -> errores = errores + ("imagen" to "La imagen no cabe ni reduciéndola: elige una más pequeña.")
                null -> errores = errores + ("imagen" to "No se pudo leer esa imagen. Elige otra.")
            }
            comprimiendo = false
        }
    }

    fun guardar() {
        if (ocupado || comprimiendo) return
        errorServidor = null
        val hayImagen = imagenNueva != null || (editando?.imagenVersion?.isNotBlank() == true)
        val v = CartelReglas.validar(CartelReglas.Formulario(titulo, primerDia, ultimoDia, destino, hayImagen))
        errores = v.errores
        val valido = v.valor ?: return
        if (CartelReglas.excedeMaximo(CartelReglas.Rango(editando?.id ?: "nuevo", activo, valido.desde, valido.hasta), otros, System.currentTimeMillis())) {
            errorServidor = CartelReglas.MENSAJE_MAXIMO
            return
        }
        scope.launch {
            ocupado = true
            val r = if (editando == null) CartelesRepo.crear(valido, activo, imagenNueva!!)
            else CartelesRepo.editar(editando, valido, activo, imagenNueva)
            ocupado = false
            when (r) {
                is ResultadoAccion.Hecho -> onGuardado(if (editando == null) "Cartel creado" else "Cambios guardados")
                is ResultadoAccion.Fallo -> errorServidor = r.mensaje
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!ocupado) onCerrar() },
        title = { Text(if (editando == null) "Nuevo cartel" else "Editar cartel") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = titulo, onValueChange = { titulo = it; errores = errores - "titulo" }, label = { Text("Título (describe la imagen)") },
                    isError = errores["titulo"] != null, supportingText = { errores["titulo"]?.let { Text(it) } },
                    singleLine = true, enabled = !ocupado, modifier = Modifier.fillMaxWidth()
                )

                VistaPrevia(previaNueva ?: previaActual, titulo, CartelReglas.destinoDe(destino))
                Text(
                    "Imagen vertical, de preferencia 9:16 o 3:4. Se reduce sola a 1280 px de lado largo.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                errores["imagen"]?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                SecondaryButton(
                    if (comprimiendo) "Preparando…" else if (imagenNueva != null || previaActual != null) "Cambiar la imagen" else "Elegir de la galería",
                    { selector.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    Modifier.fillMaxWidth(), icon = Icons.Rounded.Image, enabled = !comprimiendo && !ocupado
                )

                Text("Días que se muestra", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Hoy, 1 día" to 1, "3 días" to 3, "7 días" to 7).forEach { (texto, dias) ->
                        FilterChip(selected = false, onClick = { val (a, b) = CartelReglas.atajo(dias, System.currentTimeMillis()); primerDia = a; ultimoDia = b; errores = errores - "primerDia" - "ultimoDia" },
                            label = { Text(texto) }, enabled = !ocupado)
                    }
                }
                FilaDia("Primer día", primerDia, errores["primerDia"], !ocupado) { eligiendo = Fecha.PRIMER }
                FilaDia("Último día", ultimoDia, errores["ultimoDia"], !ocupado) { eligiendo = Fecha.ULTIMO }

                Text("Al tocar el cartel, llevar a…", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Box {
                    SecondaryButton(CartelReglas.destinoDe(destino).etiqueta, { menuDestino = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.ArrowDropDown, enabled = !ocupado)
                    DropdownMenu(expanded = menuDestino, onDismissRequest = { menuDestino = false }) {
                        CartelReglas.Destino.entries.forEach { d ->
                            DropdownMenuItem(text = { Text(d.etiqueta) }, onClick = { destino = d.clave; menuDestino = false; errores = errores - "destino" },
                                modifier = Modifier.heightIn(min = TouchMin))
                        }
                    }
                }
                errores["destino"]?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }

                Row(Modifier.fillMaxWidth().heightIn(min = TouchMin), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Activo", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(if (activo) "Se muestra en los días elegidos." else "Apagado: no se muestra.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = activo, onCheckedChange = { activo = it }, enabled = !ocupado)
                }

                if (errorServidor != null) {
                    val c = MaterialTheme.cruce
                    Text(errorServidor!!, style = MaterialTheme.typography.titleSmall, color = c.onErrorContainer,
                        modifier = Modifier.fillMaxWidth().clip(CruceShapes.field).background(c.errorContainer).padding(12.dp))
                }
            }
        },
        confirmButton = { PrimaryButton(if (ocupado) "Guardando…" else "Guardar", { guardar() }, enabled = !ocupado && !comprimiendo) },
        dismissButton = { SecondaryButton("Cancelar", onCerrar, enabled = !ocupado) }
    )

    eligiendo?.let { cual ->
        val actual = if (cual == Fecha.PRIMER) primerDia else ultimoDia
        val inicial = runCatching { LocalDate.parse(actual).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        val estadoFecha = rememberDatePickerState(initialSelectedDateMillis = inicial)
        DatePickerDialog(
            onDismissRequest = { eligiendo = null },
            confirmButton = {
                TextButton(onClick = {
                    estadoFecha.selectedDateMillis?.let {
                        val d = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        if (cual == Fecha.PRIMER) { primerDia = d; errores = errores - "primerDia" } else { ultimoDia = d; errores = errores - "ultimoDia" }
                    }
                    eligiendo = null
                }, modifier = Modifier.heightIn(min = TouchMin)) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { eligiendo = null }, modifier = Modifier.heightIn(min = TouchMin)) { Text("Cancelar") } },
        ) { DatePicker(state = estadoFecha) }
    }
}

@Composable
private fun FilaDia(etiqueta: String, valor: String, error: String?, habilitado: Boolean, onElegir: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(etiqueta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(diaLegible(valor), style = MaterialTheme.typography.titleSmall, color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            SecondaryButton("Elegir", onElegir, icon = Icons.Rounded.CalendarMonth, enabled = habilitado)
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    }
}
