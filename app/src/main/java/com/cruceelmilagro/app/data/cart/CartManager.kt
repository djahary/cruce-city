package com.cruceelmilagro.app.data.cart

import com.cruceelmilagro.app.data.model.Producto

data class CartItem(
    val producto: Producto,
    var cantidad: Int = 1
)

object CartManager {
    private val items = mutableMapOf<String, CartItem>()

    fun addItem(producto: Producto) {
        val existing = items[producto.idProducto]
        if (existing != null) {
            existing.cantidad++
        } else {
            items[producto.idProducto] = CartItem(producto)
        }
    }

    fun getItems(): List<CartItem> = items.values.toList()

    fun updateCantidad(productoId: String, cantidad: Int) {
        if (cantidad <= 0) {
            items.remove(productoId)
        } else {
            items[productoId]?.cantidad = cantidad
        }
    }

    fun clear() {
        items.clear()
    }

    fun getTotal(): Double {
        return items.values.sumOf { it.producto.precioEfectivo() * it.cantidad }
    }
    
    fun getItemCount(): Int {
        return items.values.sumOf { it.cantidad }
    }
}
