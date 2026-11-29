package com.mypk2.myapplication.ui.theme

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Preferencia de tema: Claro / Oscuro / Sistema (decisión 0008, pregunta 7). */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * Guarda y expone la preferencia de tema. Se inicia en `CruceApp.onCreate`.
 * Por defecto sigue al sistema; el selector está en Configuración.
 */
object ThemeSettings {
    private const val PREFS = "cruce_theme"
    private const val KEY = "mode"
    private val DEFAULT_MODE = ThemeMode.SYSTEM
    private var appContext: Context? = null

    var mode by mutableStateOf(DEFAULT_MODE)
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        val saved = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(KEY, null)
        mode = ThemeMode.values().firstOrNull { it.name == saved } ?: DEFAULT_MODE
    }

    fun update(newMode: ThemeMode) {
        mode = newMode
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY, newMode.name)?.apply()
    }
}

/** Colores extra del sistema: `MaterialTheme.cruce.success`, `.warning`, `.chart1`… */
val MaterialTheme.cruce: CruceColors
    @Composable @ReadOnlyComposable get() = LocalCruceColors.current

@Composable
fun CruceAdminTheme(darkOverride: Boolean? = null, content: @Composable () -> Unit) {
    // `darkOverride` es solo para @Preview; en la app manda ThemeSettings.
    val dark = darkOverride ?: when (ThemeSettings.mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (dark) DarkColorScheme else LightColorScheme
    val cruce = if (dark) DarkCruceColors else LightCruceColors

    // Íconos de las barras del sistema legibles según el tema de la app (no solo el del sistema).
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    CompositionLocalProvider(LocalCruceColors provides cruce) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CruceTypography,
            shapes = CruceMaterialShapes,
            content = content
        )
    }
}
