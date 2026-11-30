package com.cruceelmilagro.app.ui.cartel

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.Cartel
import com.cruceelmilagro.app.data.model.CartelDestino
import com.cruceelmilagro.app.databinding.DialogCartelBinding
import com.cruceelmilagro.app.ui.imagenes.ImagenesUi

/** Quien sabe llevar al vecino a una pantalla de la app (la `MainActivity`). */
interface CartelNavegador {
    fun irADestinoDeCartel(destino: CartelDestino)
}

/**
 * Cartel de Inicio (decisión 0034): ocupa casi toda la pantalla y muestra la imagen completa, sin recortes. **Sin argumentos en el constructor**: los
 * datos van en `arguments` (ids, títulos, versiones y destinos de hasta 3 carteles), así que sobrevive a que Android recree la pantalla.
 * Si hay varios, se pasan deslizando, con puntos. «Cerrar» y la ✕ lo cierran; con un destino, tocar la imagen o el botón de acción lleva ahí y cierra.
 */
class CartelDialogFragment : DialogFragment() {

    private var _binding: DialogCartelBinding? = null
    private val binding get() = _binding!!

    private lateinit var carteles: List<Cartel>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_TITLE, 0)
        carteles = leerArgumentos(arguments)
        if (carteles.isEmpty()) dismissAllowingStateLoss()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }

    override fun onStart() {
        super.onStart()
        // Casi toda la pantalla: ancho y alto completos (la tarjeta deja su margen)
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog?.window?.setDimAmount(0.6f)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogCartelBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (carteles.isEmpty()) return

        binding.pagerCartel.adapter = PaginasAdapter(carteles) { alTocarImagen(it) }
        binding.pagerCartel.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = mostrarPagina(position)
        })
        crearPuntos(carteles.size)
        mostrarPagina(0)

        binding.btnCerrarCartel.setOnClickListener { dismissAllowingStateLoss() }
        binding.btnXCartel.setOnClickListener { dismissAllowingStateLoss() }
        binding.btnAccionCartel.setOnClickListener { ir(carteles[binding.pagerCartel.currentItem]) }
    }

    private fun alTocarImagen(posicion: Int) {
        val c = carteles.getOrNull(posicion) ?: return
        if (c.destino.llevaAAlgunLado) ir(c)
    }

    private fun ir(cartel: Cartel) {
        if (!cartel.destino.llevaAAlgunLado) return
        val navegador = activity as? CartelNavegador
        dismissAllowingStateLoss()
        navegador?.irADestinoDeCartel(cartel.destino)
    }

    private fun mostrarPagina(posicion: Int) {
        val b = _binding ?: return
        val c = carteles.getOrNull(posicion) ?: return
        val texto = c.destino.textoBoton
        b.btnAccionCartel.visibility = if (texto != null) View.VISIBLE else View.GONE
        if (texto != null) b.btnAccionCartel.text = texto
        for (i in 0 until b.llPuntosCartel.childCount) b.llPuntosCartel.getChildAt(i).alpha = if (i == posicion) 1f else 0.35f
    }

    private fun crearPuntos(cuantos: Int) {
        if (cuantos <= 1) { binding.llPuntosCartel.visibility = View.GONE; return }
        val d = resources.displayMetrics.density
        for (i in 0 until cuantos) {
            val punto = View(requireContext()).apply {
                layoutParams = ViewGroup.MarginLayoutParams((10 * d).toInt(), (10 * d).toInt()).apply { setMargins((4 * d).toInt(), 0, (4 * d).toInt(), 0) }
                setBackgroundResource(R.drawable.shape_circle)
                alpha = if (i == 0) 1f else 0.35f
            }
            binding.llPuntosCartel.addView(punto)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private class PaginasAdapter(
        private val items: List<Cartel>,
        private val alTocar: (Int) -> Unit
    ) : RecyclerView.Adapter<PaginasAdapter.Pagina>() {
        class Pagina(val imagen: ImageView) : RecyclerView.ViewHolder(imagen)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Pagina =
            Pagina(LayoutInflater.from(parent.context).inflate(R.layout.item_cartel_pagina, parent, false) as ImageView)

        override fun onBindViewHolder(holder: Pagina, position: Int) {
            val c = items[position]
            holder.imagen.contentDescription = c.titulo          // el título es el texto alternativo para TalkBack
            ImagenesUi.mostrar(holder.imagen, c.imagen())
            holder.imagen.setOnClickListener { alTocar(position) }
        }

        override fun getItemCount() = items.size
    }

    companion object {
        const val ETIQUETA = "CartelInicio"
        private const val K_IDS = "ids"
        private const val K_TITULOS = "titulos"
        private const val K_VERSIONES = "versiones"
        private const val K_DESTINOS = "destinos"

        fun mostrar(fm: FragmentManager, carteles: List<Cartel>) {
            if (carteles.isEmpty() || fm.isStateSaved || fm.findFragmentByTag(ETIQUETA) != null) return
            CartelDialogFragment().apply {
                arguments = Bundle().apply {
                    putStringArrayList(K_IDS, ArrayList(carteles.map { it.id }))
                    putStringArrayList(K_TITULOS, ArrayList(carteles.map { it.titulo }))
                    putStringArrayList(K_VERSIONES, ArrayList(carteles.map { it.imagenVersion }))
                    putStringArrayList(K_DESTINOS, ArrayList(carteles.map { it.destino.valor }))
                }
            }.show(fm, ETIQUETA)
        }

        /** Cierra el cartel si está abierto (otra ventana con más prioridad aparece encima). */
        fun cerrarSiHay(fm: FragmentManager) {
            (fm.findFragmentByTag(ETIQUETA) as? CartelDialogFragment)?.dismissAllowingStateLoss()
        }

        fun estaAbierto(fm: FragmentManager): Boolean = fm.findFragmentByTag(ETIQUETA) != null

        internal fun leerArgumentos(a: Bundle?): List<Cartel> {
            val ids = a?.getStringArrayList(K_IDS) ?: return emptyList()
            val titulos = a.getStringArrayList(K_TITULOS).orEmpty()
            val versiones = a.getStringArrayList(K_VERSIONES).orEmpty()
            val destinos = a.getStringArrayList(K_DESTINOS).orEmpty()
            return ids.indices.map { i ->
                Cartel(id = ids[i], titulo = titulos.getOrElse(i) { "" }, imagenVersion = versiones.getOrElse(i) { "" },
                    destino = CartelDestino.deValor(destinos.getOrNull(i)))
            }
        }
    }
}
