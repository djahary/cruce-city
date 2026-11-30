package com.cruceelmilagro.app.ui.directorio

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.data.model.Autoridad
import com.cruceelmilagro.app.databinding.FragmentDirAutoridadesBinding
import com.cruceelmilagro.app.databinding.ItemDirectorioAutoridadBinding
import com.cruceelmilagro.app.ui.base.UiState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class DirAutoridadesFragment : Fragment() {
    private var _binding: FragmentDirAutoridadesBinding? = null
    private val binding get() = _binding!!
    // ViewModel del fragmento padre: las dos pestañas comparten las lecturas en vivo
    private val viewModel: DirectorioViewModel by viewModels({ requireParentFragment() })
    private val adapter = AutoridadesAdapter { telefono ->
        try {
            // Como en los líderes: el marcador queda listo y el vecino decide si llama
            startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:$telefono")))
        } catch (e: Exception) {
            android.widget.Toast.makeText(context, "No se pudo abrir el marcador. Teléfono: $telefono", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDirAutoridadesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.rvAutoridades.layoutManager = LinearLayoutManager(requireContext())
        binding.rvAutoridades.adapter = adapter
        binding.estados.btnReintentar.setOnClickListener { viewModel.escuchar() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.autoridadesState.collect { state ->
                val b = _binding ?: return@collect
                val e = b.estados
                e.pbCargando.visibility = if (state is UiState.Loading) View.VISIBLE else View.GONE
                e.llError.visibility = if (state is UiState.Error) View.VISIBLE else View.GONE
                val vacio = state is UiState.Success && state.data.isEmpty()
                e.llVacio.visibility = if (vacio) View.VISIBLE else View.GONE
                if (vacio) {
                    e.tvVacioTitulo.text = "Aún no hay autoridades registradas"
                    e.tvVacioMensaje.text = "Cuando la directiva las agregue, las verás aquí."
                }
                b.rvAutoridades.visibility = if (state is UiState.Success && !vacio) View.VISIBLE else View.GONE
                adapter.submitList((state as? UiState.Success)?.data ?: emptyList())
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class AutoridadesAdapter(private val onCallClick: (String) -> Unit) : RecyclerView.Adapter<AutoridadesAdapter.ViewHolder>() {
    private val items = mutableListOf<Autoridad>()

    fun submitList(newItems: List<Autoridad>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(ItemDirectorioAutoridadBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(private val binding: ItemDirectorioAutoridadBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: Autoridad) {
            binding.tvRole.text = item.cargo
            binding.tvName.text = item.nombreApellido
            binding.tvInitial.text = item.nombreApellido.trim().firstOrNull()?.uppercase() ?: ""
            if (item.tieneCelular()) {
                val celular = item.celular.trim()
                binding.tvPhone.text = celular
                binding.tvPhone.visibility = View.VISIBLE
                binding.btnCall.visibility = View.VISIBLE
                binding.btnCall.contentDescription = "Llamar a ${item.nombreApellido}, ${item.cargo}, $celular"
                binding.btnCall.setOnClickListener { onCallClick(celular) }
                binding.root.contentDescription = "${item.cargo}: ${item.nombreApellido}. Celular $celular"
            } else {
                // Sin número (opcional): no se muestra nada y no queda hueco
                binding.tvPhone.visibility = View.GONE
                binding.btnCall.visibility = View.GONE
                binding.btnCall.setOnClickListener(null)
                binding.root.contentDescription = "${item.cargo}: ${item.nombreApellido}"
            }
        }
    }
}
