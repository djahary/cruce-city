package com.cruceelmilagro.app.ui.chofer

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import com.cruceelmilagro.app.R

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.databinding.ItemViajeSolicitudBinding

class SolicitudesAdapter(
    private val onAceptar: (String, Double) -> Unit,
    private val onContraofertar: (String, Double) -> Unit,
    private val onFinalizar: (String) -> Unit,
    private val onItemClick: (String) -> Unit
) : RecyclerView.Adapter<SolicitudesAdapter.ViewHolder>() {

    private val items = mutableListOf<ViajeSolicitud>()

    fun submitList(newList: List<ViajeSolicitud>) {
        items.clear()
        items.addAll(newList)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(ItemViajeSolicitudBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(private val binding: ItemViajeSolicitudBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ViajeSolicitud) {
            binding.tvPasajeroNombre.text = "Usuario: ${item.pasajeroNombre}"
            binding.tvOrigen.text = item.origen
            binding.tvDestino.text = item.destino
            binding.tvDistancia.text = item.distanciaStr
            
            // Historial de negociación
            if (item.historialNegociacion.isNotEmpty()) {
                binding.llBargainSection.visibility = android.view.View.VISIBLE
                binding.tvHistorialBargain.text = item.historialNegociacion.joinToString("\n")
            } else {
                binding.llBargainSection.visibility = android.view.View.GONE
            }

            // Mostrar el precio actual de la oferta en la UI principal de la tarjeta
            binding.tvPrecio.text = "S/ %.2f".format(item.precio)

            // Permitir al chofer hacer clic en la solicitud en cualquier estado para ver la ruta en el mapa antes de aceptar
            itemView.setOnClickListener {
                onItemClick(item.id)
            }

            when (item.estado) {
                "Solicitado", "ContraofertaPasajero" -> {
                    binding.tvEsperaMensaje.visibility = android.view.View.GONE
                    binding.btnAceptar.visibility = android.view.View.VISIBLE
                    binding.btnContraofertar.visibility = android.view.View.VISIBLE
                    binding.btnAceptar.setBackgroundColor(binding.root.cruceColor(R.color.cruce_primary))
                    
                    binding.btnAceptar.text = "Aceptar S/ %.2f".format(item.precio)
                    binding.btnAceptar.setOnClickListener {
                        onAceptar(item.id, item.precio)
                    }
                    
                    binding.btnContraofertar.setOnClickListener {
                        val inputEdit = android.widget.EditText(itemView.context).apply {
                            nunito()
                            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                            setText(String.format(java.util.Locale.US, "%.2f", item.precio))
                            setSelection(text.length)
                        }
                        androidx.appcompat.app.AlertDialog.Builder(itemView.context)
                            .setTitle("Proponer Contraoferta")
                            .setMessage("Ingresa el precio que deseas proponer al cliente:")
                            .setView(inputEdit)
                            .setPositiveButton("Enviar") { _, _ ->
                                val typedPrice = inputEdit.text.toString().toDoubleOrNull()
                                if (typedPrice != null && typedPrice > 0) {
                                    onContraofertar(item.id, typedPrice)
                                } else {
                                    Toast.makeText(itemView.context, "Precio inválido", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
                "ContraofertaChofer" -> {
                    // Esperando respuesta del cliente
                    binding.tvEsperaMensaje.visibility = android.view.View.VISIBLE
                    binding.tvEsperaMensaje.setTextColor(binding.root.cruceColor(R.color.cruce_warning))
                    binding.tvEsperaMensaje.text = "Esperando respuesta del pasajero... (Propuesta: S/ %.2f)".format(item.precioPropuestoChofer)
                    binding.btnAceptar.visibility = android.view.View.GONE
                    binding.btnContraofertar.visibility = android.view.View.GONE
                }
                "Aceptado", "EnCamino" -> {
                    binding.tvEsperaMensaje.visibility = android.view.View.VISIBLE
                    binding.tvEsperaMensaje.text = "¡Viaje Aceptado! Chofer en camino."
                    binding.tvEsperaMensaje.setTextColor(binding.root.cruceColor(R.color.cruce_success))
                    
                    binding.btnContraofertar.visibility = android.view.View.GONE
                    binding.btnAceptar.visibility = android.view.View.VISIBLE
                    binding.btnAceptar.text = "Finalizar Viaje"
                    binding.btnAceptar.setBackgroundColor(binding.root.cruceColor(R.color.cruce_error))
                    binding.btnAceptar.setOnClickListener {
                        onFinalizar(item.id)
                    }
                }
            }
        }
    }
}