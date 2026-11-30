package com.mypk2.myapplication.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mypk2.myapplication.ui.screens.AuditoriaScreen
import com.mypk2.myapplication.ui.screens.CartelScreen
import com.mypk2.myapplication.ui.screens.ComunidadScreen
import com.mypk2.myapplication.ui.screens.ConfiguracionScreen
import com.mypk2.myapplication.ui.screens.DashboardScreen
import com.mypk2.myapplication.ui.screens.DirectorioScreen
import com.mypk2.myapplication.ui.screens.ITaxiScreen
import com.mypk2.myapplication.ui.screens.MasScreen
import com.mypk2.myapplication.ui.screens.MembresiasScreen
import com.mypk2.myapplication.ui.screens.NoticiasScreen
import com.mypk2.myapplication.ui.screens.ObrasScreen
import com.mypk2.myapplication.ui.screens.ReportesScreen
import com.mypk2.myapplication.ui.screens.TiendaScreen
import com.mypk2.myapplication.ui.screens.UsuariosScreen
import androidx.navigation.NavType
import androidx.navigation.navArgument

object Routes {
    const val DASHBOARD = "dashboard"
    const val NOTICIAS = "noticias"
    /** Noticias con argumento opcional `tab`: 0 = Noticias locales, 1 = Frase y datos del día. */
    const val NOTICIAS_PATTERN = "noticias?tab={tab}"
    const val NOTICIAS_DATOS = "noticias?tab=1"
    const val TIENDA = "tienda"
    const val ITAXI = "itaxi"
    const val MAS = "mas"
    const val DIRECTORIO = "directorio"
    const val COMUNIDAD = "comunidad"
    const val OBRAS = "obras"
    const val USUARIOS = "usuarios"
    const val MEMBRESIAS = "membresias"
    const val REPORTES = "reportes"
    /** Spec 030: «Historial de acciones» (lo que hicieron los administradores; solo lectura). */
    const val AUDITORIA = "auditoria"
    /** Decisión 0034: «Cartel de Inicio» (aviso a casi toda la pantalla de Inicio de la app). */
    const val CARTEL = "cartel"
    const val CONFIGURACION = "configuracion"
}

data class TabItem(val route: String, val label: String, val icon: ImageVector)

val bottomTabs = listOf(
    TabItem(Routes.DASHBOARD, "Inicio", Icons.Rounded.Dashboard),
    TabItem(Routes.NOTICIAS, "Noticias", Icons.Rounded.Newspaper),
    TabItem(Routes.TIENDA, "Tienda", Icons.Rounded.Storefront),
    TabItem(Routes.ITAXI, "iTaxi", Icons.Rounded.LocalTaxi),
    TabItem(Routes.MAS, "Más", Icons.Rounded.Apps),
)

fun titleFor(route: String?): String = when (route) {
    Routes.DASHBOARD -> "Dashboard"
    Routes.NOTICIAS -> "Gestión de Inicio"
    Routes.TIENDA -> "Tienda"
    Routes.ITAXI -> "Gestión iTaxi"
    Routes.MAS -> "Más Opciones"
    Routes.DIRECTORIO -> "Directorio"
    Routes.COMUNIDAD -> "Comunidad"
    Routes.OBRAS -> "Plan de Obras"
    Routes.USUARIOS -> "Vecinos"
    Routes.MEMBRESIAS -> "Membresías"
    Routes.REPORTES -> "Reportes de la app"
    Routes.AUDITORIA -> "Historial de acciones"
    Routes.CARTEL -> "Cartel de Inicio"
    Routes.CONFIGURACION -> "Configuración"
    else -> "Cruce Admin"
}

private val rootRoutes = bottomTabs.map { it.route }.toSet()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CruceAdminApp(onLogout: () -> Unit, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    // Sin los argumentos opcionales: "noticias?tab={tab}" cuenta como "noticias".
    val currentRoute = backStackEntry?.destination?.route?.substringBefore('?')
    val isRoot = currentRoute in rootRoutes

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(titleFor(currentRoute), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    if (!isRoot) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                bottomTabs.forEach { tab ->
                    val selected = currentRoute == tab.route ||
                        (tab.route == Routes.MAS && currentRoute !in rootRoutes && currentRoute != null)
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (tab.route == Routes.MAS && selected && currentRoute != Routes.MAS) {
                                // Dentro de Directorio, Vecinos, etc.: tocar «Más» vuelve a la cuadrícula (antes no hacía nada visible).
                                navController.popBackStack(Routes.MAS, inclusive = false)
                            } else {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    // «Más» siempre abre su cuadrícula; las otras pestañas recuerdan dónde estabas.
                                    restoreState = tab.route != Routes.MAS
                                }
                            }
                        },
                        icon = { Icon(tab.icon, tab.label) },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                        alwaysShowLabel = true,
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { inner ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(inner),
            enterTransition = { slideInHorizontally(tween(260)) { it / 8 } + fadeIn(tween(260)) },
            exitTransition = { fadeOut(tween(180)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { slideOutHorizontally(tween(220)) { it / 8 } + fadeOut(tween(200)) }
        ) {
            composable(Routes.DASHBOARD) { DashboardScreen(onNavigate = { route -> navController.navigate(route) }) }
            composable(
                Routes.NOTICIAS_PATTERN,
                arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })
            ) { entry -> NoticiasScreen(initialTab = entry.arguments?.getInt("tab") ?: 0) }
            composable(Routes.TIENDA) { TiendaScreen() }
            composable(Routes.ITAXI) { ITaxiScreen() }
            composable(Routes.MAS) {
                MasScreen(
                    onNavigate = { route -> navController.navigate(route) },
                    onLogout = onLogout
                )
            }
            composable(Routes.DIRECTORIO) { DirectorioScreen() }
            composable(Routes.COMUNIDAD) { ComunidadScreen() }
            composable(Routes.OBRAS) { ObrasScreen() }
            composable(Routes.USUARIOS) { UsuariosScreen() }
            composable(Routes.MEMBRESIAS) { MembresiasScreen() }
            composable(Routes.REPORTES) { ReportesScreen() }
            composable(Routes.AUDITORIA) { AuditoriaScreen() }
            composable(Routes.CARTEL) { CartelScreen() }
            composable(Routes.CONFIGURACION) { ConfiguracionScreen() }
        }
    }
}
