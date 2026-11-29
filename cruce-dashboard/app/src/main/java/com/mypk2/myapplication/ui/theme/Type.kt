package com.mypk2.myapplication.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mypk2.myapplication.R

/*
 * Tipografía: una sola familia, Nunito (variable, licencia OFL, empaquetada en res/font/).
 * Escala de la spec 002: Display 28 · Título 22 · Subtítulo 18 · Cuerpo 16 · Cuerpo pequeño 14 · Etiqueta 13.
 * Ningún estilo baja de 12 sp (constitución, principio 4). Requiere API 26+ para los pesos (minSdk 26).
 */
@OptIn(ExperimentalTextApi::class)
private fun nunito(weight: Int) = Font(
    resId = R.font.nunito_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight))
)

val NunitoFamily = FontFamily(nunito(400), nunito(600), nunito(700), nunito(800))

private fun style(size: Int, weight: FontWeight, line: Int = (size * 1.35f).toInt()) = TextStyle(
    fontFamily = NunitoFamily,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp
)

val CruceTypography = Typography(
    displayLarge = style(28, FontWeight.ExtraBold),
    displayMedium = style(28, FontWeight.ExtraBold),
    displaySmall = style(28, FontWeight.ExtraBold),
    headlineLarge = style(28, FontWeight.ExtraBold),   // Display
    headlineMedium = style(22, FontWeight.Bold),        // Título
    headlineSmall = style(18, FontWeight.Bold),
    titleLarge = style(22, FontWeight.Bold),            // Título de pantalla
    titleMedium = style(18, FontWeight.Bold),           // Subtítulo
    titleSmall = style(16, FontWeight.SemiBold),        // Botones, ítems de lista
    bodyLarge = style(16, FontWeight.Normal),           // Cuerpo
    bodyMedium = style(14, FontWeight.Normal),          // Cuerpo pequeño
    bodySmall = style(13, FontWeight.Normal),           // Texto de ayuda (tiles)
    labelLarge = style(13, FontWeight.SemiBold),        // Etiqueta
    labelMedium = style(13, FontWeight.SemiBold),
    labelSmall = style(12, FontWeight.SemiBold),        // Mínimo permitido
)

/** Estilos del sistema de tarjetas Bento (spec 016 / decisión 0008): título 17 sp y dato grande. */
object CruceTextStyles {
    val tileTitle = style(17, FontWeight.ExtraBold, 22)
    val tileTitleLarge = style(20, FontWeight.ExtraBold, 24)
    val tileValue = style(30, FontWeight.ExtraBold, 32)
    val kpiValue = style(34, FontWeight.ExtraBold, 36)
    val badge = style(12, FontWeight.ExtraBold, 16)
}
