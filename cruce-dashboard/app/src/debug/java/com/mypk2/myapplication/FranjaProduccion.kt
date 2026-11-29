package com.mypk2.myapplication

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * SOLO DEBUG. Una prueba de humo nunca debe poder tocar producción sin que se note: si la variante debug NO tiene el marcador
 * `files/usar_emuladores.txt` (ver [DebugEmuladores]), la app habla con el Firebase REAL y una **franja roja fija** lo dice en todas las
 * pantallas, incluida la de entrar. Con el marcador (emuladores) no se ve nada. La franja usa los colores del tema (error / sobre error).
 *
 * En `release` existe una versión que solo muestra el contenido: el APK publicado no cambia.
 */
@Composable
fun FranjaProduccion(contenido: @Composable () -> Unit) {
    val contexto = LocalContext.current
    val enProduccion = remember { !DebugEmuladores.conectadoAEmuladores(contexto) }
    if (!enProduccion) {
        contenido()
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.error).statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .semantics { contentDescription = "Atención: conectado a producción" },
            contentAlignment = Alignment.Center
        ) {
            Text(
                "Conectado a PRODUCCIÓN", color = MaterialTheme.colorScheme.onError,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold
            )
        }
        // La franja ya ocupó la barra de estado: el contenido no la vuelve a reservar.
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.statusBars)) { contenido() }
    }
}
