package com.mypk2.myapplication.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxHeight
import com.mypk2.myapplication.ui.theme.CruceAdminTheme

/** Las 6 variantes a tamaño de teléfono. Para revisar claro, oscuro y fuente al 130 % (spec 016 §7). */
@Composable
private fun TileSheet() {
    CruceAdminTheme(darkOverride = isSystemInDarkTheme()) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BentoRow {
                    BentoTile(
                        TileVariant.Destacado, "Pide tu mototaxi", Modifier.weight(1f).fillMaxHeight(),
                        description = "Choferes del barrio", icon = Icons.Rounded.LocalTaxi,
                        actionLabel = "Pedir ahora", onClick = {}, contentDescription = "Pedir mototaxi"
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BentoTile(TileVariant.Accion, "Directorio", description = "Contactos y autoridades", icon = Icons.Rounded.ContactPhone, onClick = {})
                        BentoTile(TileVariant.Dato, "Obras", description = "1 en ejecución", icon = Icons.Rounded.Construction,
                            tone = TileTone.Warning, value = "3", onClick = {})
                    }
                }
                BentoTile(TileVariant.Media, "Título de la noticia en dos líneas como máximo", Modifier.fillMaxWidth(),
                    description = "Hace 1 h · Cruce el Milagro", imageData = null, onClick = {})
                BentoTile(TileVariant.Lista, "Pendientes", Modifier.fillMaxWidth(), actionLabel = "Ver todo", onActionClick = {}) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Solicitud de vendedor", color = MaterialTheme.colorScheme.onSurface)
                        StatusBadge("Pendiente")
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Solicitud de chofer", color = MaterialTheme.colorScheme.onSurface)
                        StatusBadge("Pendiente")
                    }
                }
                BentoTile(TileVariant.Calido, "Dato del día", Modifier.fillMaxWidth(),
                    description = "El Cruce el Milagro es nuestro hogar.", icon = Icons.Rounded.Lightbulb)
            }
        }
    }
}

@Preview(name = "Tarjetas · claro", widthDp = 390, heightDp = 900)
@Composable
private fun TilesLight() = TileSheet()

@Preview(name = "Tarjetas · oscuro", widthDp = 390, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TilesDark() = TileSheet()

@Preview(name = "Tarjetas · fuente 130 %", widthDp = 390, heightDp = 1100, fontScale = 1.3f)
@Composable
private fun TilesBigFont() = TileSheet()
