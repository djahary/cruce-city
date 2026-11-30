package com.mypk2.myapplication.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.ui.Routes
import com.mypk2.myapplication.ui.components.BentoGrid
import com.mypk2.myapplication.ui.components.BentoTile
import com.mypk2.myapplication.ui.components.CruceCard
import com.mypk2.myapplication.ui.components.TileVariant
import com.mypk2.myapplication.ui.components.bentoGap
import com.mypk2.myapplication.ui.components.bentoMargin
import com.mypk2.myapplication.ui.theme.CruceSpacing
import com.mypk2.myapplication.ui.theme.TouchMin

private data class MasItem(val route: String, val label: String, val desc: String, val icon: ImageVector)

/**
 * "Más" como hub Bento (decisión 0008): ocho tarjetas de acción y "Cerrar sesión" lineal al final,
 * en color de error. La lógica de cierre de sesión (`onLogout`) es de Seguridad y no cambia.
 */
@Composable
fun MasScreen(onNavigate: (String) -> Unit, onLogout: () -> Unit) {
    val items = listOf(
        MasItem(Routes.COMUNIDAD, "Comunidad", "Moderación del muro vecinal", Icons.Rounded.Forum),
        MasItem(Routes.OBRAS, "Plan de Obras", "Proyectos y avances del pueblo", Icons.Rounded.Construction),
        MasItem(Routes.USUARIOS, "Vecinos", "Gestión de roles y accesos", Icons.Rounded.ManageAccounts),
        MasItem(Routes.MEMBRESIAS, "Membresías", "Pagos, vencimientos y cobro", Icons.Rounded.Payments),
        MasItem(Routes.DIRECTORIO, "Directorio", "Autoridades y líderes de calle", Icons.Rounded.ContactPhone),
        MasItem(Routes.CONFIGURACION, "Configuración", "Ajustes y difusión masiva", Icons.Rounded.Settings),
        // Spec 025: el contador sale de `DataCache` (lo cuenta el Dashboard): abrir Más no lee nada.
        MasItem(
            Routes.REPORTES, "Reportes de la app",
            "Problemas que mandan los vecinos" + DataCache.reportesNuevos.takeIf { it > 0 }?.let { " · ${if (it >= 100) "99+" else it} nuevos" }.orEmpty(),
            Icons.Rounded.BugReport
        ),
        // Spec 030: octava tarjeta (la cuadrícula queda pareja). Solo lectura; no lee nada hasta que se abre.
        MasItem(Routes.AUDITORIA, "Historial de acciones", "Lo que hicieron los administradores", Icons.Rounded.History),
        // Decisión 0034: novena tarjeta. El aviso a casi toda la pantalla de Inicio, con sus días y su imagen.
        MasItem(Routes.CARTEL, "Cartel de Inicio", "Aviso con imagen, días y destino", Icons.Rounded.Campaign),
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = bentoMargin(), vertical = CruceSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(bentoGap())
    ) {
        val tiles: List<@Composable (Modifier) -> Unit> = items.map { item ->
            @Composable { m: Modifier ->
                BentoTile(
                    TileVariant.Accion, item.label, m,
                    description = item.desc, icon = item.icon,
                    onClick = { onNavigate(item.route) },
                    contentDescription = "${item.label}: ${item.desc}"
                )
            }
        }
        BentoGrid(tiles, fillLastRow = true) // 8 tarjetas: la cuadrícula queda pareja

        CruceCard(onClick = onLogout, modifier = Modifier.fillMaxWidth().padding(top = CruceSpacing.sm)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = TouchMin).padding(horizontal = CruceSpacing.lg, vertical = CruceSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(24.dp))
                Text(
                    "Cerrar sesión",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 14.dp)
                )
            }
        }
    }
}
