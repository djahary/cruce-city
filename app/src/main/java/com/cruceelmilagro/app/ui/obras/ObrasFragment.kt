package com.cruceelmilagro.app.ui.obras

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentObrasBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/** Plan de obras (spec 006 B4): lista con filtros por estado y estados de carga, vacío y error; sin obras de ejemplo. */
@AndroidEntryPoint
class ObrasFragment : Fragment() {

    private var _binding: FragmentObrasBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ObrasViewModel by viewModels()
    private lateinit var adapter: ObrasAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentObrasBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        adapter = ObrasAdapter { obra ->
            val bundle = Bundle().apply { putString("obraId", obra.id) }
            findNavController().navigate(R.id.obraDetalleFragment, bundle)
        }

        binding.rvObras.layoutManager = LinearLayoutManager(requireContext())
        binding.rvObras.adapter = adapter
        binding.estados.btnReintentar.setOnClickListener { viewModel.loadObras() }

        binding.cgFiltros.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                val filtro = when (checkedIds[0]) {
                    R.id.chipTodas -> "Todas"
                    R.id.chipPlanificacion -> "En Planificación"
                    R.id.chipEjecucion -> "En Ejecución"
                    R.id.chipFinalizado -> "Finalizado"
                    else -> "Todas"
                }
                viewModel.setFiltro(filtro)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.obrasState.collect { estado ->
                val b = _binding ?: return@collect
                val e = b.estados
                e.pbCargando.visibility = if (estado is ObrasUi.Cargando) View.VISIBLE else View.GONE
                e.llError.visibility = if (estado is ObrasUi.Error) View.VISIBLE else View.GONE
                val vacio = estado is ObrasUi.Lista && estado.obras.isEmpty()
                e.llVacio.visibility = if (vacio) View.VISIBLE else View.GONE
                if (vacio && estado is ObrasUi.Lista) {
                    if (estado.hayObras) {
                        e.tvVacioTitulo.text = "No hay obras en este estado"
                        e.tvVacioMensaje.text = "Prueba con otro filtro para ver más proyectos del barrio."
                    } else {
                        e.tvVacioTitulo.text = "Aún no hay obras publicadas"
                        e.tvVacioMensaje.text = "Cuando la directiva publique un proyecto del barrio, lo verás aquí."
                    }
                }
                b.rvObras.visibility = if (estado is ObrasUi.Lista && !vacio) View.VISIBLE else View.GONE
                adapter.submitList((estado as? ObrasUi.Lista)?.obras ?: emptyList())
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
