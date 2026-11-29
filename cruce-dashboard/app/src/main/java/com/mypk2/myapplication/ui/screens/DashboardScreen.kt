package com.mypk2.myapplication.ui.screens

import com.google.firebase.firestore.AggregateSource
import com.mypk2.myapplication.data.solicitudes.EstadoSolicitud
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.mypk2.myapplication.data.DataCache
import com.mypk2.myapplication.data.await
import com.mypk2.myapplication.data.db
import com.mypk2.myapplication.data.membresia.MembresiaRepo
import com.mypk2.myapplication.data.reportes.ReportesRepo
import com.mypk2.myapplication.data.reportes.ResultadoReportes
import com.mypk2.myapplication.ui.Routes
import com.mypk2.myapplication.ui.components.BadgeColor
import com.mypk2.myapplication.ui.components.BentoGrid
import com.mypk2.myapplication.ui.components.BentoTile
import com.mypk2.myapplication.ui.components.StatusBadge
import com.mypk2.myapplication.ui.components.TileTone
import com.mypk2.myapplication.ui.components.TileVariant
import com.mypk2.myapplication.ui.components.bentoGap
import com.mypk2.myapplication.ui.components.bentoMargin
import com.mypk2.myapplication.ui.theme.CruceShapes
import com.mypk2.myapplication.ui.theme.CruceSpacing
import com.mypk2.myapplication.ui.theme.TouchMin
import com.mypk2.myapplication.ui.theme.cruce
import androidx.compose.ui.platform.LocalInspectionMode
import com.mypk2.myapplication.data.DatoDelDia

private val ACTIVE_TRIP_STATES = setOf(
    "Solicitado", "ContraofertaPasajero", "ContraofertaChofer", "Aceptado", "EnCamino", "En Viaje"
)

/**
 * Resumen del panel en Bento (spec 016, maqueta "Panel admin · Resumen"): encabezado lineal,
 * acción principal (única tarjeta Destacado), indicadores, gráfico, "Por aprobar", frase del pueblo
 * y dos accesos. Todo el color y la tipografía salen de MaterialTheme.
 */
@Composable
fun DashboardScreen(onNavigate: (String) -> Unit = {}) {
    val inPreview = LocalInspectionMode.current // en @Preview no hay Firebase
    LaunchedEffect(Unit) {
        if (inPreview) return@LaunchedEffect
        runCatching {
            val users = db.collection("users").get().await()
            DataCache.usersCount = users.size()
            DataCache.vendedoresCount = users.documents.count { it.getBoolean("esVendedor") == true }
            DataCache.choferesCount = users.documents.count { it.getBoolean("esChofer") == true }
            // Spec 027: las solicitudes aprobadas ya no se borran, así que «por aprobar» cuenta SOLO las `Pendiente` (`count()` del servidor).
            DataCache.requestsCount = db.collection("solicitudes_vendedor").whereIn("estado", EstadoSolicitud.VARIANTES_PENDIENTE)
                .count().get(AggregateSource.SERVER).await().count.toInt()
            DataCache.productsCount = db.collection("productos").get().await().size()

            val noticias = db.collection("noticias").get().await()
            DataCache.noticiasCount = noticias.size()
            DataCache.ultimaNoticia = noticias.documents
                .maxByOrNull { it.getTimestamp("fechaPublicacion")?.seconds ?: 0L }
                ?.getString("titulo") ?: ""

            val obras = db.collection("obras").get().await()
            DataCache.obrasCount = obras.size()
            val progresos = obras.documents.map { (it.getLong("progreso") ?: 0L).toInt() }
            DataCache.obrasProgreso = if (progresos.isNotEmpty()) progresos.average().toInt() else 0
            DataCache.obrasEjecucion = obras.documents.count { it.getString("estado") == "En Ejecución" }
            DataCache.obrasFinalizadas = obras.documents.count { it.getString("estado") == "Finalizado" }

            DataCache.choferesOnline = db.collection("choferes_activos").get().await()
                .documents.count { it.getBoolean("online") == true }
            DataCache.viajesActivos = db.collection("viajes").get().await()
                .documents.count { it.getString("estado") in ACTIVE_TRIP_STATES }

            val posts = db.collection("publicaciones").get().await()
            DataCache.postsTotal = posts.size()
            DataCache.quejas = posts.documents.count { it.getString("tipo") == "Queja" }
            DataCache.sugerencias = posts.documents.count { it.getString("tipo") == "Sugerencia" }
            DataCache.reclamos = posts.documents.count { it.getString("tipo") == "Reclamo" }
            DataCache.dashLoaded = true
        }
        // Lecturas del bloque "Por aprobar" y del dato del día: aparte, para que un fallo no frene el resto.
        runCatching {
            DataCache.choferRequestsPending = db.collection("solicitudes_chofer").whereIn("estado", EstadoSolicitud.VARIANTES_PENDIENTE)
                .count().get(AggregateSource.SERVER).await().count.toInt()
        }
        runCatching { DataCache.pagosMembresiaPending = MembresiaRepo.contarPendientes().toInt() }
        // Spec 025: `count()` del servidor, sin escucha en vivo; si falla, la fila lo dice en vez de inventar un número.
        DataCache.reportesNuevos = (ReportesRepo.contarNuevos() as? ResultadoReportes.Hecho)?.valor ?: -1
        runCatching {
            DataCache.adRequestsPending = db.collection("solicitudes_publicidad").get().await()
                .documents.count { it.getString("estado").equals("pendiente", ignoreCase = true) }
        }
        runCatching {
            val arr = db.collection("appConfig").document("home").get().await().get("datosEducativos") as? List<*>
            DataCache.datosEducativos.clear()
            arr?.filterIsInstance<String>()?.filter { it.isNotBlank() }?.let { DataCache.datosEducativos.addAll(it) }
        }
    }

    // Dato del día común a los tres clientes: (díaDelAño − 1) mod n, en hora de America/Lima (decisión 0010 §1).
    val datoDelDia = DatoDelDia.de(DataCache.datosEducativos) ?: "Aún no hay datos del día. Agrega uno en Noticias."


    val gap = bentoGap()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = bentoMargin(), vertical = CruceSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        Column(Modifier.padding(bottom = 4.dp)) {
            Text("Hola, administrador", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "Lo que necesita tu atención hoy en Cruce el Milagro",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        // Acción principal de la pantalla: la única tarjeta Destacado.
        BentoTile(
            TileVariant.Destacado, "Publicar noticia", Modifier.fillMaxWidth(),
            description = "Avisa a todos los vecinos",
            icon = Icons.Rounded.Newspaper,
            onClick = { onNavigate(Routes.NOTICIAS) },
            contentDescription = "Publicar una noticia para todos los vecinos"
        )

        BentoGrid(listOf(
            { m -> BentoTile(TileVariant.Dato, "Vecinos registrados", m, description = "Total en la app",
                icon = Icons.Rounded.Groups, tone = TileTone.Primary, value = DataCache.usersCount.toString(),
                onClick = { onNavigate(Routes.USUARIOS) },
                contentDescription = "Vecinos registrados: ${DataCache.usersCount}. Abrir la lista de vecinos") },
            { m -> BentoTile(TileVariant.Dato, "Vendedores por aprobar", m, description = "Solicitudes nuevas",
                icon = Icons.Rounded.Storefront, tone = TileTone.Warning, value = DataCache.requestsCount.toString(),
                onClick = { onNavigate(Routes.TIENDA) },
                contentDescription = "Vendedores por aprobar: ${DataCache.requestsCount}. Abrir la tienda") },
            { m -> BentoTile(TileVariant.Dato, "Choferes en línea", m, description = "Ahora mismo",
                icon = Icons.Rounded.LocalTaxi, tone = TileTone.Success, value = DataCache.choferesOnline.toString(),
                onClick = { onNavigate(Routes.ITAXI) },
                contentDescription = "Choferes en línea: ${DataCache.choferesOnline}. Abrir iTaxi") },
            { m -> BentoTile(TileVariant.Dato, "Viajes activos", m, description = "En curso",
                icon = Icons.Rounded.DirectionsCar, tone = TileTone.Info, value = DataCache.viajesActivos.toString(),
                onClick = { onNavigate(Routes.ITAXI) },
                contentDescription = "Viajes activos: ${DataCache.viajesActivos}. Abrir iTaxi") },
            { m -> BentoTile(TileVariant.Dato, "Productos", m, description = "En la tienda",
                icon = Icons.Rounded.ShoppingBag, tone = TileTone.Primary, value = DataCache.productsCount.toString(),
                onClick = { onNavigate(Routes.TIENDA) },
                contentDescription = "Productos: ${DataCache.productsCount}. Abrir la tienda") },
            { m -> BentoTile(TileVariant.Dato, "Avance de obras", m,
                description = "${DataCache.obrasEjecucion} en ejecución · ${DataCache.obrasCount} en total",
                icon = Icons.Rounded.Construction, tone = TileTone.Warning, value = "${DataCache.obrasProgreso}%",
                onClick = { onNavigate(Routes.OBRAS) },
                contentDescription = "Avance promedio de obras: ${DataCache.obrasProgreso} por ciento. Abrir obras") },
        ))

        // Gráfico (ancho): publicaciones del muro por tipo. Cada barra lleva nombre y cifra: el dato no depende del color.
        BentoTile(
            TileVariant.Lista, "Publicaciones del muro", Modifier.fillMaxWidth(),
            actionLabel = "Ver muro", onActionClick = { onNavigate(Routes.COMUNIDAD) }
        ) {
            WallChart(DataCache.postsTotal, DataCache.quejas, DataCache.sugerencias, DataCache.reclamos)
        }

        // Por aprobar: lista corta con "Ver todo" hacia cada módulo.
        BentoTile(TileVariant.Lista, "Por aprobar", Modifier.fillMaxWidth()) {
            PendingRow("Solicitudes de vendedor", DataCache.requestsCount) { onNavigate(Routes.TIENDA) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PendingRow("Solicitudes de chofer", DataCache.choferRequestsPending) { onNavigate(Routes.ITAXI) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PendingRow("Publicidad de vendedores", DataCache.adRequestsPending) { onNavigate(Routes.TIENDA) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PendingRow("Pagos de membresía", DataCache.pagosMembresiaPending) { onNavigate(Routes.MEMBRESIAS) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PendingRow("Reportes de la app", DataCache.reportesNuevos, "nuevo", "nuevos") { onNavigate(Routes.REPORTES) }
        }

        BentoTile(
            TileVariant.Calido, "Dato del día · en la app hoy", Modifier.fillMaxWidth(),
            description = datoDelDia, icon = Icons.Rounded.Lightbulb,
            actionLabel = "Editar", onActionClick = { onNavigate(Routes.NOTICIAS_DATOS) }
        )

        BentoGrid(listOf(
            { m -> BentoTile(TileVariant.Accion, "Nueva obra", m, description = "Registrar y avisar a todos",
                icon = Icons.Rounded.Construction, tone = TileTone.Warning,
                onClick = { onNavigate(Routes.OBRAS) }, contentDescription = "Registrar una obra nueva") },
            { m -> BentoTile(TileVariant.Accion, "Aviso a todos", m, description = "Notificación a cada vecino",
                icon = Icons.Rounded.Campaign, tone = TileTone.Info,
                onClick = { onNavigate(Routes.CONFIGURACION) }, contentDescription = "Enviar un aviso a todos los vecinos") },
        ))
    }
}

@Composable
private fun PendingRow(label: String, count: Int, singular: String = "pendiente", plural: String = "pendientes", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TouchMin).clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(end = 8.dp))
        if (count < 0) StatusBadge("No se pudo contar", BadgeColor.GRAY)
        else if (count > 0) StatusBadge("$count ${if (count == 1) singular else plural}", BadgeColor.YELLOW)
        else StatusBadge("Al día", BadgeColor.GREEN)
    }
}

@Composable
private fun ColumnScope.WallChart(total: Int, quejas: Int, sugerencias: Int, reclamos: Int) {
    val chart = MaterialTheme.cruce
    val max = maxOf(quejas, sugerencias, reclamos, 1)
    Text("$total publicaciones en total", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    BarRow("Quejas", quejas, max, chart.chart1)
    BarRow("Sugerencias", sugerencias, max, chart.chart2)
    BarRow("Reclamos", reclamos, max, chart.chart3)
}

@Composable
private fun BarRow(label: String, count: Int, max: Int, color: Color) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        Box(
            Modifier.fillMaxWidth().padding(top = 6.dp).height(10.dp)
                .clip(CruceShapes.pill).background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                Modifier.fillMaxWidth(count.toFloat() / max).fillMaxHeight()
                    .clip(CruceShapes.pill).background(color)
            )
        }
    }
}
