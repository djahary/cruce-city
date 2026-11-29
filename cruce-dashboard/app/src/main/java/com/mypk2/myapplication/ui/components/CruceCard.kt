package com.mypk2.myapplication.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.ui.theme.CruceBento
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.CruceSpacing
import com.mypk2.myapplication.ui.theme.CruceTextStyles

/** Tarjeta del sistema: superficie, borde decorativo de 1 dp, sin sombra, radio 20 dp. */
@Composable
fun CruceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, colors = colors, border = border,
            elevation = elevation, shape = CruceShapes.card, content = content)
    } else {
        Card(modifier = modifier, colors = colors, border = border,
            elevation = elevation, shape = CruceShapes.card, content = content)
    }
}

/** Compatibilidad con las pantallas existentes: `SectionCard { … }`. */
@Composable
fun SectionCard(content: @Composable () -> Unit) {
    CruceCard(modifier = Modifier.fillMaxWidth()) { content() }
}

/**
 * Indicador numérico (compatibilidad con las pantallas no migradas a Bento).
 * Las pantallas hub usan `BentoTile(TileVariant.Dato)`.
 */
@Composable
fun StatCard(
    title: String,
    value: String,
    icon: ImageVector,
    iconColor: Color,
    iconBg: Color,
    modifier: Modifier = Modifier
) {
    CruceCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(CruceBento.padding)) {
            Box(
                Modifier.size(CruceBento.iconContainer).clip(CruceShapes.circle).background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = iconColor, modifier = Modifier.size(CruceBento.icon))
            }
            Text(value, style = CruceTextStyles.tileValue, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = CruceSpacing.md))
            Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp))
        }
    }
}
