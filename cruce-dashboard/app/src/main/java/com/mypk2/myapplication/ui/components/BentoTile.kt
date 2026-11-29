package com.mypk2.myapplication.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.ui.theme.CruceBento
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.CruceTextStyles
import com.mypk2.myapplication.ui.theme.TouchMin
import com.mypk2.myapplication.ui.theme.cruce

/**
 * Las 6 variantes de tarjeta de la spec 016 (maqueta aprobada, decisión 0008):
 * Acción · Dato · Media · Lista · Destacado (máx. 1 por pantalla) · Cálido.
 */
enum class TileVariant { Accion, Dato, Media, Lista, Destacado, Calido }

/** Color del círculo del ícono. Siempre pares contenedor/contenido que pasan contraste. */
enum class TileTone { Primary, Accent, Success, Warning, Info }

@Composable
private fun toneColors(tone: TileTone): Pair<Color, Color> {
    val s = MaterialTheme.colorScheme
    val c = MaterialTheme.cruce
    return when (tone) {
        TileTone.Primary -> s.primaryContainer to s.onPrimaryContainer
        TileTone.Accent -> c.accent to c.onAccent
        TileTone.Success -> c.successContainer to c.onSuccessContainer
        TileTone.Warning -> c.warningContainer to c.onWarningContainer
        TileTone.Info -> c.infoContainer to c.onInfoContainer
    }
}

@Composable
private fun IconCircle(icon: ImageVector, bg: Color, fg: Color, size: Dp = CruceBento.iconContainer, iconSize: Dp = CruceBento.icon) {
    Box(Modifier.size(size).clip(CruceShapes.circle).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(iconSize))
    }
}

/**
 * Tarjeta Bento. Toda la tarjeta es tocable (`onClick`) con ripple y rol de botón; `contentDescription`
 * describe la acción ("Pedir mototaxi"). Nunca altura fija: solo `minHeight` 120 dp, para que el texto
 * grande (fuente al 130 %) no se recorte.
 *
 * - Acción: [icon] + [title] + [description].
 * - Dato: [icon] + [value] (número) + [title] + [description].
 * - Destacado: [icon] + [title] + [description] + [actionLabel] como botón visual.
 * - Media: [imageData] + velo; [title] y [description] en blanco.
 * - Lista: [title] + "Ver todo" ([actionLabel] + [onActionClick]) + [content] con 2–3 filas.
 * - Cálido: [title] como etiqueta en mayúsculas + [description]; acción opcional ([actionLabel], [onActionClick]).
 */
@Composable
fun BentoTile(
    variant: TileVariant,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    tone: TileTone = TileTone.Primary,
    value: String? = null,
    imageData: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val c = MaterialTheme.cruce
    val container = when (variant) {
        TileVariant.Destacado -> scheme.primary
        TileVariant.Calido -> c.accentContainer
        TileVariant.Media -> scheme.surfaceVariant
        else -> scheme.surface
    }
    val border = if (variant == TileVariant.Accion || variant == TileVariant.Dato || variant == TileVariant.Lista)
        BorderStroke(1.dp, scheme.outlineVariant) else null
    val minHeight = if (variant == TileVariant.Media) 170.dp else CruceBento.minHeight
    val cd = contentDescription
    val a11y = if (cd != null) Modifier.semantics(mergeDescendants = true) { this.contentDescription = cd } else Modifier
    val sized = modifier.heightIn(min = minHeight).then(a11y)

    val body: @Composable () -> Unit = {
        when (variant) {
            TileVariant.Accion -> Column(
                Modifier.fillMaxWidth().padding(CruceBento.padding),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                if (icon != null) {
                    val (bg, fg) = toneColors(tone); IconCircle(icon, bg, fg)
                }
                Spacer(Modifier.height(8.dp))
                TileTexts(title, description)
            }

            TileVariant.Dato -> Column(
                Modifier.fillMaxWidth().padding(CruceBento.padding),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        val (bg, fg) = toneColors(tone); IconCircle(icon, bg, fg)
                    }
                    Spacer(Modifier.weight(1f))
                    if (value != null) Text(value, style = CruceTextStyles.tileValue, color = scheme.onSurface)
                }
                Spacer(Modifier.height(6.dp))
                TileTexts(title, description)
            }

            TileVariant.Destacado -> Column(
                Modifier.fillMaxWidth().padding(CruceBento.padding),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                if (icon != null) IconCircle(icon, scheme.onPrimary.copy(alpha = 0.18f), scheme.onPrimary, size = 48.dp, iconSize = 26.dp)
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = CruceTextStyles.tileTitleLarge, color = scheme.onPrimary)
                    if (description != null) Text(description, style = MaterialTheme.typography.bodyMedium, color = scheme.onPrimary.copy(alpha = 0.92f))
                }
                if (actionLabel != null) {
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(CruceShapes.pill).background(scheme.onPrimary)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(actionLabel, style = MaterialTheme.typography.titleSmall, color = scheme.primary) }
                }
            }

            TileVariant.Media -> Box(Modifier.fillMaxWidth().heightIn(min = minHeight)) {
                RemoteImage(imageData, Modifier.matchParentSize(), cornerRadius = 0.dp)
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(0.2f to Color.Transparent, 1f to c.scrim)
                    )
                )
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(CruceBento.padding),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = c.onScrim, maxLines = 2)
                    if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = c.onScrim)
                }
            }

            TileVariant.Lista -> Column(
                Modifier.fillMaxWidth().padding(CruceBento.padding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = CruceTextStyles.tileTitle, color = scheme.onSurface)
                    if (actionLabel != null && onActionClick != null) {
                        Box(
                            Modifier.defaultMinSize(minHeight = TouchMin, minWidth = TouchMin)
                                .clickable(role = Role.Button, onClick = onActionClick),
                            contentAlignment = Alignment.CenterEnd
                        ) { Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = scheme.primary) }
                    }
                }
                content?.invoke(this)
            }

            TileVariant.Calido -> Row(
                Modifier.fillMaxWidth().padding(CruceBento.padding),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (icon != null) IconCircle(icon, c.accent, c.onAccent)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = scheme.onSurfaceVariant)
                    if (description != null) Text(description, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                }
                if (actionLabel != null && onActionClick != null) {
                    SecondaryButton(actionLabel, onActionClick)
                }
            }
        }
    }

    if (onClick != null) {
        Surface(onClick = onClick, modifier = sized, shape = CruceShapes.tile, color = container, border = border, content = body)
    } else {
        Surface(modifier = sized, shape = CruceShapes.tile, color = container, border = border, content = body)
    }
}

@Composable
private fun TileTexts(title: String, description: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = CruceTextStyles.tileTitle, color = MaterialTheme.colorScheme.onSurface)
        if (description != null) {
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ───────────────────────── Cuadrícula ─────────────────────────

/** 2 columnas en teléfono; 4 desde 600 dp (spec 016 §2). */
@Composable
fun rememberBentoColumns(): Int =
    if (LocalConfiguration.current.screenWidthDp >= CruceBento.wideBreakpoint) 4 else 2

/** Espacio uniforme entre tarjetas: 12 dp (16 en pantallas anchas). */
@Composable
fun bentoGap(): Dp = if (rememberBentoColumns() >= 4) CruceBento.gapWide else CruceBento.gap

/** Margen lateral de la cuadrícula: 16 dp (24 en pantallas anchas). */
@Composable
fun bentoMargin(): Dp = if (rememberBentoColumns() >= 4) CruceBento.marginWide else CruceBento.margin

/**
 * Fila bento: las tarjetas de una fila miden lo mismo de alto. Cada hijo usa
 * `Modifier.weight(1f).fillMaxHeight()` (o `weight(2f)` para una tarjeta ancha).
 */
@Composable
fun BentoRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(bentoGap()),
        content = content
    )
}

/** Cuadrícula de tarjetas del mismo tamaño (1×1): reparte en filas de `columns`; con `fillLastRow` la tarjeta impar de 2 columnas ocupa el ancho. */
@Composable
fun BentoGrid(
    tiles: List<@Composable (Modifier) -> Unit>,
    modifier: Modifier = Modifier,
    columns: Int = rememberBentoColumns(),
    fillLastRow: Boolean = false
) {
    val gap = if (columns >= 4) CruceBento.gapWide else CruceBento.gap
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        tiles.chunked(columns).forEach { rowTiles ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                rowTiles.forEach { tile -> tile(Modifier.weight(1f).fillMaxHeight()) }
                // fillLastRow (solo con 2 columnas): una tarjeta sola en la última fila ocupa el ancho completo.
                if (!(fillLastRow && columns == 2)) repeat(columns - rowTiles.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
