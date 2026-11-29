package com.cruceelmilagro.app.debug

import android.os.Bundle
import android.view.LayoutInflater
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.ui.components.BentoTile

/**
 * Galería de depuración (solo `debug`): muestra las 6 variantes de [BentoTile] y la composición del Inicio
 * para revisarlas en claro/oscuro y con fuente al 130 %.
 *
 * Abrir con:  adb shell am start -n com.cruceelmilagro.app/.debug.TileGalleryActivity
 */
class TileGalleryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tile_gallery)

        findViewById<BentoTile>(R.id.galMedia).apply {
            setMediaResource(R.drawable.img_cruce_milagro)
            setOnTileClick { toast("Noticia") }
        }
        findViewById<BentoTile>(R.id.galITaxi).setOnTileClick { toast("iTaxi") }
        findViewById<BentoTile>(R.id.galDirectorio).setOnTileClick { toast("Directorio") }
        findViewById<BentoTile>(R.id.galObras).setOnTileClick { toast("Obras") }
        findViewById<BentoTile>(R.id.galReclamos).setOnTileClick { toast("Reclamos") }
        findViewById<BentoTile>(R.id.galNotif).setOnTileClick { toast("Notificaciones") }

        // Variante lista con filas escritas en código (en la app real vendrán de los datos)
        val lista = findViewById<BentoTile>(R.id.galLista)
        lista.setOnSeeAllClick { toast("Ver todo") }
        val inflater = LayoutInflater.from(this)
        listOf("Atún · S/ 4.0", "Pan integral · S/ 1.5", "Gaseosa · S/ 3.0").forEach { texto ->
            val fila = inflater.inflate(android.R.layout.simple_list_item_1, lista.listContainer, false) as TextView
            fila.text = texto
            lista.listContainer?.addView(fila)
        }
    }

    private fun toast(texto: String) = Toast.makeText(this, texto, Toast.LENGTH_SHORT).show()
}
