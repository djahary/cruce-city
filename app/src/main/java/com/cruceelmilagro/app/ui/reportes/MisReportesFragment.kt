package com.cruceelmilagro.app.ui.reportes

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.membresia.MembresiaLogica
import com.cruceelmilagro.app.data.reportes.EstadoReporte
import com.cruceelmilagro.app.data.reportes.ReporteApp
import com.cruceelmilagro.app.databinding.FragmentMisReportesBinding
import com.cruceelmilagro.app.utils.cruceColor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * «Mis reportes» (spec 025 R4). v1 (decisión 0018 §6): solo categoría, fecha, un trozo de la descripción y el estado.
 * Sin detalle, sin captura y sin respuesta del admin.
 */
@AndroidEntryPoint
class MisReportesFragment : Fragment() {

    private var _binding: FragmentMisReportesBinding? = null
    private val binding get() = _binding!!
    private val vm: MisReportesViewModel by viewModels()
    private val adapter = ReportesAdapter()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMisReportesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.rvReportes.layoutManager = LinearLayoutManager(requireContext())
        binding.rvReportes.adapter = adapter
        binding.estados.contenido = binding.rvReportes
        binding.estados.filasEsqueleto(3)
        binding.estados.alReintentar = { vm.cargar() }
        binding.btnActualizar.setOnClickListener { vm.cargar() }
        binding.btnVerMas.setOnClickListener { vm.verMas() }
        binding.btnReportar.setOnClickListener {
            findNavController().navigate(R.id.reportarProblemaFragment)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.ui.collect(::pintar) }
        }
    }

    private fun pintar(u: UiMisReportes) {
        adapter.submitList(u.reportes)
        when (u.estado) {
            EstadoLista.CARGANDO -> binding.estados.cargando()
            EstadoLista.CON_DATOS -> binding.estados.conDatos()
            EstadoLista.VACIO -> binding.estados.vacio(
                getString(R.string.reporte_mis_vacio_titulo), getString(R.string.reporte_mis_vacio_mensaje)
            )
            EstadoLista.ERROR -> binding.estados.error(
                getString(R.string.reporte_mis_error_titulo), getString(R.string.reporte_mis_error_mensaje)
            )
            EstadoLista.SIN_RED -> binding.estados.error(
                getString(R.string.reporte_mis_sin_red_titulo), getString(R.string.reporte_mis_sin_red_mensaje)
            )
        }
        binding.btnVerMas.visibility = if (u.hayMas && u.estado == EstadoLista.CON_DATOS && !u.cargandoMas) View.VISIBLE else View.GONE
        binding.pbMas.visibility = if (u.cargandoMas) View.VISIBLE else View.GONE
        binding.btnActualizar.isEnabled = u.estado != EstadoLista.CARGANDO
    }

    override fun onDestroyView() {
        binding.rvReportes.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private class ReportesAdapter : RecyclerView.Adapter<ReportesAdapter.VH>() {
        private var items: List<ReporteApp> = emptyList()

        fun submitList(nuevos: List<ReporteApp>) {
            if (nuevos == items) return
            items = nuevos
            notifyDataSetChanged()
        }

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val categoria: TextView = v.findViewById(R.id.tvCategoria)
            val estado: TextView = v.findViewById(R.id.tvEstado)
            val fecha: TextView = v.findViewById(R.id.tvFecha)
            val descripcion: TextView = v.findViewById(R.id.tvDescripcion)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_mi_reporte, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val r = items[position]
            val ctx = h.itemView.context
            val cat = r.categoria?.let { ctx.getString(it.textoRes()) } ?: ctx.getString(R.string.reporte_categoria_otra)
            h.categoria.text = cat

            val (textoRes, iconoRes, colorRes) = when (r.estado) {
                EstadoReporte.NUEVO -> Triple(R.string.reporte_estado_nuevo, R.drawable.ic_reporte_nuevo, R.color.cruce_warning)
                EstadoReporte.VISTO -> Triple(R.string.reporte_estado_visto, R.drawable.ic_reporte_visto, R.color.cruce_info)
                EstadoReporte.RESUELTO -> Triple(R.string.reporte_estado_resuelto, R.drawable.ic_reporte_resuelto, R.color.cruce_success)
            }
            val estadoTexto = ctx.getString(textoRes)
            h.estado.text = estadoTexto
            h.estado.setTextColor(ctx.cruceColor(colorRes))
            h.estado.setCompoundDrawablesRelativeWithIntrinsicBounds(iconoRes, 0, 0, 0)
            h.estado.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(ctx.cruceColor(colorRes))
            h.estado.contentDescription = ctx.getString(R.string.reporte_estado_accesibilidad, estadoTexto)

            val fecha = r.creadoEnMs?.let { MembresiaLogica.fechaCorta(it) } ?: ctx.getString(R.string.reporte_mis_enviando)
            h.fecha.text = fecha
            h.descripcion.text = r.descripcion
            h.itemView.contentDescription = ctx.getString(R.string.reporte_fila_accesibilidad, cat, estadoTexto, fecha) + ". " + r.descripcion
        }
    }
}
