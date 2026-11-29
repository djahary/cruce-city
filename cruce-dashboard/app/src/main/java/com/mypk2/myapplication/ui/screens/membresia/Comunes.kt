package com.mypk2.myapplication.ui.screens.membresia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.membresia.Vigencia
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.LoadingBox
import com.mypk2.myapplication.ui.components.SecondaryButton
import kotlinx.coroutines.delay

/** 10 → «S/ 10.00». */
fun soles(monto: Double): String = "S/ " + String.format(java.util.Locale.US, "%.2f", monto)

/** Color de la insignia según el tono de un estado de cuenta (el estado siempre va escrito, nunca solo en color). */
fun Vigencia.Tono.aInsignia(): BadgeColor = when (this) {
    Vigencia.Tono.SUCCESS -> BadgeColor.GREEN
    Vigencia.Tono.INFO -> BadgeColor.BLUE
    Vigencia.Tono.WARNING -> BadgeColor.YELLOW
    Vigencia.Tono.ERROR -> BadgeColor.RED
    Vigencia.Tono.NEUTRAL -> BadgeColor.GRAY
}

/** «Cargando…» que avisa pasado un rato (sin internet Firestore no da error, solo no responde). */
@Composable
fun CargandoMembresias(texto: String) {
    var lento by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(8_000); lento = true }
    LoadingBox(if (lento) "Sigue cargando… revisa tu conexión a internet." else texto)
}

/** Error de una pestaña, con **Reintentar**. */
@Composable
fun ErrorMembresias(titulo: String, onReintentar: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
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

/** Una línea «etiqueta · valor» de una constancia o de un recibo. */
@Composable
fun FilaDato(etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Text(valor, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(0.58f))
    }
}
