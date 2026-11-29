package com.cruceelmilagro.app.ui.directorio

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.data.model.LiderCalle
import com.cruceelmilagro.app.databinding.FragmentDirLideresBinding
import com.cruceelmilagro.app.databinding.ItemDirectorioLiderBinding
import com.cruceelmilagro.app.databinding.ItemDirectorioLiderHeaderBinding
import com.cruceelmilagro.app.ui.base.UiState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

@AndroidEntryPoint
class DirLideresFragment : Fragment() {
    private var _binding: FragmentDirLideresBinding? = null
    private val binding get() = _binding!!
    private val viewModel: DirectorioViewModel by viewModels({ requireParentFragment() })
    private lateinit var adapter: LideresAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDirLideresBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = LideresAdapter { telefono ->
            try {
                // El marcador queda listo; el vecino decide si llama
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$telefono")))
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, "No se pudo abrir el marcador. Teléfono: $telefono", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        binding.rvLideres.layoutManager = LinearLayoutManager(requireContext())
        binding.rvLideres.adapter = adapter
        binding.estados.btnReintentar.setOnClickListener { viewModel.escuchar() }

        binding.etBuscar.setText(viewModel.lideresQuery)
        binding.etBuscar.doAfterTextChanged { viewModel.filterLideres(it?.toString() ?: "") }
        binding.etBuscar.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                v.clearFocus()
                true
            } else false
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.lideresState.collect { state ->
                val b = _binding ?: return@collect
                val e = b.estados
                e.pbCargando.visibility = if (state is UiState.Loading) View.VISIBLE else View.GONE
                e.llError.visibility = if (state is UiState.Error) View.VISIBLE else View.GONE
                val vacio = state is UiState.Success && state.data.isEmpty()
                e.llVacio.visibility = if (vacio) View.VISIBLE else View.GONE
                if (vacio) {
                    if (viewModel.lideresQuery.isNotEmpty()) {
                        e.tvVacioTitulo.text = "No encontramos a nadie"
                        e.tvVacioMensaje.text = "Prueba con otro nombre o con el nombre de la calle."
                    } else {
                        e.tvVacioTitulo.text = "Aún no hay líderes de calle registrados"
                        e.tvVacioMensaje.text = "Cuando la directiva los agregue, los verás aquí."
                    }
                }
                b.rvLideres.visibility = if (state is UiState.Success && !vacio) View.VISIBLE else View.GONE

                // Secciones por calle (la lista ya viene ordenada por calle y nombre)
                val data = (state as? UiState.Success)?.data ?: emptyList()
                val items = mutableListOf<Any>()
                for ((calle, lideres) in data.groupBy { it.calle }) {
                    items.add(calle) // encabezado de sección
                    items.addAll(lideres)
                }
                adapter.submitList(items)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class LideresAdapter(
    private val onCallClick: (String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val items = mutableListOf<Any>()

    fun submitList(newItems: List<Any>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int {
        return if (items[position] is String) 0 else 1
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) {
            HeaderViewHolder(ItemDirectorioLiderHeaderBinding.inflate(inflater, parent, false))
        } else {
            LiderViewHolder(ItemDirectorioLiderBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        if (holder is HeaderViewHolder && item is String) {
            holder.bind(item)
        } else if (holder is LiderViewHolder && item is LiderCalle) {
            holder.bind(item)
        }
    }

    override fun getItemCount() = items.size

    inner class HeaderViewHolder(private val binding: ItemDirectorioLiderHeaderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(calle: String) {
            binding.tvHeader.text = calle
        }
    }

    inner class LiderViewHolder(private val binding: ItemDirectorioLiderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(lider: LiderCalle) {
            binding.tvName.text = lider.nombreApellido
            binding.tvPhone.text = lider.celular
            binding.tvInitial.text = lider.nombreApellido.trim().firstOrNull()?.uppercase() ?: ""
            binding.btnCall.contentDescription = "Llamar a ${lider.nombreApellido}, ${lider.celular}"
            binding.btnCall.setOnClickListener { onCallClick(lider.celular) }
            binding.root.setOnClickListener { onCallClick(lider.celular) }
        }
    }
}
