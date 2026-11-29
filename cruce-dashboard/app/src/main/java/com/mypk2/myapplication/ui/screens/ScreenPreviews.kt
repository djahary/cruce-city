package com.mypk2.myapplication.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.ui.theme.CruceAdminTheme

/*
 * Previews de las 4 pantallas que se revisan en claro y oscuro (spec 008, criterio 3):
 * Dashboard, Noticias, Tienda y Más. No hay Firebase en el preview: las cargas se omiten y
 * se usan cifras de ejemplo. Abrir en Android Studio → panel Preview.
 */
@Composable
private fun PreviewFrame(content: @Composable () -> Unit) {
    DataCache.usersCount = 128; DataCache.requestsCount = 3; DataCache.choferesOnline = 5
    DataCache.viajesActivos = 2; DataCache.productsCount = 46; DataCache.obrasCount = 4
    DataCache.obrasEjecucion = 2; DataCache.obrasProgreso = 58; DataCache.postsTotal = 31
    DataCache.quejas = 9; DataCache.sugerencias = 15; DataCache.reclamos = 7
    DataCache.choferRequestsPending = 1; DataCache.adRequestsPending = 0
    DataCache.datosEducativos.clear(); DataCache.datosEducativos.add("El Cruce el Milagro es nuestro hogar.")
    DataCache.noticiasLoaded = true; DataCache.tiendaLoaded = true; DataCache.homeLoaded = true
    CruceAdminTheme(darkOverride = isSystemInDarkTheme()) {
        Surface(color = MaterialTheme.colorScheme.background) { content() }
    }
}

private const val W = 390
private const val H = 800

@Preview(name = "Dashboard · claro", widthDp = W, heightDp = 1500)
@Composable private fun DashboardLight() = PreviewFrame { DashboardScreen() }

@Preview(name = "Dashboard · oscuro", widthDp = W, heightDp = 1500, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun DashboardDark() = PreviewFrame { DashboardScreen() }

@Preview(name = "Más · claro", widthDp = W, heightDp = H)
@Composable private fun MasLight() = PreviewFrame { MasScreen(onNavigate = {}, onLogout = {}) }

@Preview(name = "Más · oscuro", widthDp = W, heightDp = H, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun MasDark() = PreviewFrame { MasScreen(onNavigate = {}, onLogout = {}) }

@Preview(name = "Noticias · claro", widthDp = W, heightDp = H)
@Composable private fun NoticiasLight() = PreviewFrame { NoticiasScreen() }

@Preview(name = "Noticias · oscuro", widthDp = W, heightDp = H, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun NoticiasDark() = PreviewFrame { NoticiasScreen() }

@Preview(name = "Tienda · claro", widthDp = W, heightDp = H)
@Composable private fun TiendaLight() = PreviewFrame { TiendaScreen() }

@Preview(name = "Tienda · oscuro", widthDp = W, heightDp = H, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable private fun TiendaDark() = PreviewFrame { TiendaScreen() }

@Preview(name = "Dashboard · fuente 130 %", widthDp = W, heightDp = 1800, fontScale = 1.3f)
@Composable private fun DashboardBigFont() = PreviewFrame { DashboardScreen() }
