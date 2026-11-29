package com.mypk2.myapplication.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Escala de espaciado (múltiplos de 4 dp) — spec 002. Margen lateral de pantalla: 16 dp. */
object CruceSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val screenMargin = 16.dp
}

/** Zona táctil mínima (constitución, principio 4). */
val TouchMin = 48.dp

/** Formas: tarjeta 20 · chip 16 · campo 14 · hoja 28 · tile 24 · insignia 8 · botón píldora. */
object CruceShapes {
    val card = RoundedCornerShape(20.dp)
    val chip = RoundedCornerShape(16.dp)
    val field = RoundedCornerShape(14.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val tile = RoundedCornerShape(24.dp)
    val badge = RoundedCornerShape(8.dp)
    val pill = RoundedCornerShape(percent = 50)
    val circle = CircleShape
}

/** Medidas del sistema Bento (spec 016 §3 y maqueta aprobada, decisión 0008). */
object CruceBento {
    val gap = 12.dp
    val gapWide = 16.dp          // tablet (≥ 600 dp)
    val margin = 16.dp
    val marginWide = 24.dp
    val padding = 16.dp
    val minHeight = 120.dp
    val iconContainer = 40.dp
    val icon = 24.dp
    val wideBreakpoint = 600     // dp
}

val CruceMaterialShapes = Shapes(
    extraSmall = CruceShapes.badge,
    small = CruceShapes.field,
    medium = CruceShapes.card,
    large = CruceShapes.tile,
    // Diálogos (AlertDialog) usan extraLarge: con `sheet` solo se redondeaban las esquinas de arriba (visto en emulador, spec 018).
    // Las hojas inferiores toman solo la parte de arriba de esta forma, así que no cambian.
    extraLarge = RoundedCornerShape(28.dp)
)
