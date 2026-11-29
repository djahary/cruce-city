package com.mypk2.myapplication.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Tokens de color del sistema "Moderno y cálido" (spec 002 + decisión 0005).
 * ÚNICO lugar con hexadecimales de la app. Los mismos valores que
 * app/src/main/res/values{,-night}/colors.xml de la app de vecinos y que
 * cruce-dashboard/src/styles/tokens.css del panel web (referencia: sdd/specs/002-sistema-diseno/referencia.md).
 *
 * M3 no tiene success / warning / info / accent / textHint / scrim / chart: van en [CruceColors],
 * que se lee con `MaterialTheme.cruce`.
 */

/** Colores extra del sistema que Material 3 no trae. */
@Immutable
class CruceColors(
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val textHint: Color,
    val scrim: Color,
    /** Texto sobre foto con velo (`scrim`): blanco fijo en ambos modos. */
    val onScrim: Color,
    /** Paleta de gráficos: la misma que `--cruce-chart-1…5` del panel web. */
    val chart1: Color,
    val chart2: Color,
    val chart3: Color,
    val chart4: Color,
    val chart5: Color,
) {
    val chart: List<Color> get() = listOf(chart1, chart2, chart3, chart4, chart5)
}

val LocalCruceColors = staticCompositionLocalOf { LightCruceColors }

// ───────────────────────── Modo claro ─────────────────────────
val LightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF134E4A),
    secondary = Color(0xFF0F766E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    tertiary = Color(0xFFF59E0B),
    onTertiary = Color(0xFF1C1917),
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF1C1917),
    background = Color(0xFFFFFBF5),
    onBackground = Color(0xFF1C1917),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1917),
    surfaceVariant = Color(0xFFF5EFE6),
    onSurfaceVariant = Color(0xFF57534E),
    surfaceTint = Color(0xFF0F766E),
    inverseSurface = Color(0xFF292524),
    inverseOnSurface = Color(0xFFFAFAF9),
    inversePrimary = Color(0xFF5EEAD4),
    error = Color(0xFFB91C1C),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    // outline = borde de CONTROLES (campos, contorno): ≥ 3:1. outlineVariant = decorativo (tarjetas, divisores).
    outline = Color(0xFF857D74),
    outlineVariant = Color(0xFFE7E0D6),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFF5EFE6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF5EFE6),
    surfaceContainerHighest = Color(0xFFF5EFE6),
)

val LightCruceColors = CruceColors(
    accent = Color(0xFFF59E0B),
    onAccent = Color(0xFF1C1917),
    accentContainer = Color(0xFFFEF3C7),
    success = Color(0xFF15803D),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF14532D),
    warning = Color(0xFFB45309),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFEDD5),
    onWarningContainer = Color(0xFF7C2D12),
    info = Color(0xFF1D4ED8),
    onInfo = Color(0xFFFFFFFF),
    infoContainer = Color(0xFFDBEAFE),
    onInfoContainer = Color(0xFF1E3A8A),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    textHint = Color(0xFF6F6862),
    scrim = Color(0x99000000),
    onScrim = Color(0xFFFFFFFF),
    chart1 = Color(0xFF0F766E),
    chart2 = Color(0xFFB45309),
    chart3 = Color(0xFF1D4ED8),
    chart4 = Color(0xFFBE185D),
    chart5 = Color(0xFF6D28D9),
)

// ───────────────────────── Modo oscuro ─────────────────────────
val DarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF5EEAD4),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF134E4A),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFF5EEAD4),
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF134E4A),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF1C1917),
    tertiaryContainer = Color(0xFF422006),
    onTertiaryContainer = Color(0xFFFAFAF9),
    background = Color(0xFF1C1917),
    onBackground = Color(0xFFFAFAF9),
    surface = Color(0xFF292524),
    onSurface = Color(0xFFFAFAF9),
    surfaceVariant = Color(0xFF3A3431),
    onSurfaceVariant = Color(0xFFD6D3D1),
    surfaceTint = Color(0xFF5EEAD4),
    inverseSurface = Color(0xFFFAFAF9),
    inverseOnSurface = Color(0xFF1C1917),
    inversePrimary = Color(0xFF0F766E),
    error = Color(0xFFF87171),
    onError = Color(0xFF1C1917),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    outline = Color(0xFF8A8279),
    outlineVariant = Color(0xFF44403C),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A3431),
    surfaceDim = Color(0xFF1C1917),
    surfaceContainerLowest = Color(0xFF1C1917),
    surfaceContainerLow = Color(0xFF292524),
    surfaceContainer = Color(0xFF292524),
    surfaceContainerHigh = Color(0xFF3A3431),
    surfaceContainerHighest = Color(0xFF3A3431),
)

val DarkCruceColors = CruceColors(
    accent = Color(0xFFFBBF24),
    onAccent = Color(0xFF1C1917),
    accentContainer = Color(0xFF422006),
    success = Color(0xFF4ADE80),
    onSuccess = Color(0xFF1C1917),
    successContainer = Color(0xFF14532D),
    onSuccessContainer = Color(0xFFDCFCE7),
    warning = Color(0xFFFBBF24),
    onWarning = Color(0xFF1C1917),
    warningContainer = Color(0xFF431407),
    onWarningContainer = Color(0xFFFFEDD5),
    info = Color(0xFF93C5FD),
    onInfo = Color(0xFF1C1917),
    infoContainer = Color(0xFF1E3A8A),
    onInfoContainer = Color(0xFFDBEAFE),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    textHint = Color(0xFFA8A29E),
    scrim = Color(0x99000000),
    onScrim = Color(0xFFFFFFFF),
    chart1 = Color(0xFF5EEAD4),
    chart2 = Color(0xFFFBBF24),
    chart3 = Color(0xFF93C5FD),
    chart4 = Color(0xFFF9A8D4),
    chart5 = Color(0xFFC4B5FD),
)
