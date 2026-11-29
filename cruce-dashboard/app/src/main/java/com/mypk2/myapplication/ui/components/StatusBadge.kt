package com.mypk2.myapplication.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.CruceTextStyles
import com.mypk2.myapplication.ui.theme.cruce

enum class BadgeColor { GREEN, RED, YELLOW, BLUE, ORANGE, GRAY }

fun badgeFor(value: String?): BadgeColor = when (value?.lowercase()) {
    "finalizado", "verificado", "aprobado", "publicado", "sugerencia" -> BadgeColor.GREEN
    "en ejecución", "en ejecucion" -> BadgeColor.ORANGE
    "en planificación", "en planificacion", "en viaje", "aceptado", "encamino" -> BadgeColor.BLUE
    "queja", "rechazado", "cancelado" -> BadgeColor.RED
    "reclamo", "pendiente", "pendiente verificación", "solicitado" -> BadgeColor.YELLOW
    else -> BadgeColor.GRAY
}

/** Insignia de estado: el estado siempre va escrito, nunca solo en color. Texto de 12 sp. */
@Composable
fun StatusBadge(text: String, color: BadgeColor = badgeFor(text)) {
    val c = MaterialTheme.cruce
    val scheme = MaterialTheme.colorScheme
    val (bg: Color, fg: Color) = when (color) {
        BadgeColor.GREEN -> c.successContainer to c.onSuccessContainer
        BadgeColor.RED -> c.errorContainer to c.onErrorContainer
        BadgeColor.YELLOW -> c.warningContainer to c.onWarningContainer
        BadgeColor.BLUE -> c.infoContainer to c.onInfoContainer
        BadgeColor.ORANGE -> c.accentContainer to c.onWarningContainer
        BadgeColor.GRAY -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    Box(
        Modifier
            .clip(CruceShapes.pill)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = fg, style = CruceTextStyles.badge)
    }
}
