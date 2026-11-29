package com.cruceelmilagro.app.ui.tienda

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.data.cart.CartItem
import com.cruceelmilagro.app.data.cart.CartManager
import com.cruceelmilagro.app.databinding.ItemCartProductBinding
import com.cruceelmilagro.app.utils.ImageHelper

class CartAdapter(
    private var items: List<CartItem>,
    private val onCartUpdated: () -> Unit
) : RecyclerView.Adapter<CartAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCartProductBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.bind(item)
    }

    override fun getItemCount(): Int = items.size

    fun updateData(newItems: List<CartItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    inner class ViewHolder(private val binding: ItemCartProductBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: CartItem) {
            binding.tvProductName.text = item.producto.nombre
            binding.tvProductPrice.text = "S/ ${item.producto.precio * item.cantidad}"
            binding.tvQuantity.text = item.cantidad.toString()

            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivProduct, item.producto.imagenMini())

            binding.btnPlus.setOnClickListener {
                CartManager.updateCantidad(item.producto.idProducto, item.cantidad + 1)
                onCartUpdated()
            }

            binding.btnMinus.setOnClickListener {
                CartManager.updateCantidad(item.producto.idProducto, item.cantidad - 1)
                onCartUpdated()
            }

            binding.btnDelete.setOnClickListener {
                CartManager.updateCantidad(item.producto.idProducto, 0)
                onCartUpdated()
            }
        }
    }
}
