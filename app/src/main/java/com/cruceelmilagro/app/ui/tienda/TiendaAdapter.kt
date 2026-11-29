package com.cruceelmilagro.app.ui.tienda

import com.cruceelmilagro.app.utils.cruceColor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.widget.SearchView
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.Anuncio
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.data.model.Promocion
import com.cruceelmilagro.app.databinding.ItemProductoTiendaBinding
import com.cruceelmilagro.app.databinding.ItemTiendaBannerBinding
import com.cruceelmilagro.app.databinding.ItemTiendaBannerImageBinding
import com.cruceelmilagro.app.databinding.ItemTiendaCategoriesBinding
import com.cruceelmilagro.app.databinding.ItemTiendaEstadoBinding
import com.cruceelmilagro.app.databinding.ItemTiendaHeaderBinding
import com.cruceelmilagro.app.databinding.ItemTiendaSkeletonBinding

sealed class TiendaItem {
    object Header : TiendaItem()
    data class Categories(val selectedCategory: String) : TiendaItem()
    data class Banners(val promociones: List<Promocion>) : TiendaItem()
    data class Product(val producto: Producto) : TiendaItem()
    data class AdProduct(val anuncio: Anuncio) : TiendaItem()
    /** Esqueleto de carga (spec 006). */
    object Skeleton : TiendaItem()
    /** Sin productos (error = false) o no se pudo cargar (error = true, con «Reintentar»). */
    data class Estado(val error: Boolean) : TiendaItem()
}

class TiendaAdapter(
    private val onVenderClick: () -> Unit,
    private val onSearch: (String) -> Unit,
    private val onCategorySelect: (String) -> Unit,
    private val onProductClick: (Producto) -> Unit,
    private val onBannerClick: (Promocion) -> Unit,
    private val onLikeToggle: (Producto, Boolean) -> Unit = { _, _ -> },
    private val onAdClick: (Anuncio) -> Unit = { },
    private val onReintentar: () -> Unit = { }
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<TiendaItem>()

    /** Texto con el que se abre la Tienda desde el buscador del Inicio (decisión 0009 §2.1); se aplica una sola vez. */
    var initialQuery: String? = null

    fun submitList(newItems: List<TiendaItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int {
        return when (items[position]) {
            is TiendaItem.Header -> 0
            is TiendaItem.Categories -> 1
            is TiendaItem.Banners -> 2
            is TiendaItem.Product -> 3
            is TiendaItem.AdProduct -> 4
            is TiendaItem.Skeleton -> 5
            is TiendaItem.Estado -> 6
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            0 -> HeaderViewHolder(ItemTiendaHeaderBinding.inflate(inflater, parent, false))
            1 -> CategoriesViewHolder(ItemTiendaCategoriesBinding.inflate(inflater, parent, false))
            2 -> BannersViewHolder(ItemTiendaBannerBinding.inflate(inflater, parent, false))
            3 -> ProductViewHolder(ItemProductoTiendaBinding.inflate(inflater, parent, false))
            4 -> AdViewHolder(ItemProductoTiendaBinding.inflate(inflater, parent, false))
            5 -> object : RecyclerView.ViewHolder(ItemTiendaSkeletonBinding.inflate(inflater, parent, false).root) {}
            6 -> EstadoViewHolder(ItemTiendaEstadoBinding.inflate(inflater, parent, false))
            else -> throw IllegalArgumentException("Invalid viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val type = getItemViewType(position)
        val lp = holder.itemView.layoutParams as? StaggeredGridLayoutManager.LayoutParams
        // Productos y anuncios in-feed van en columnas; lo demás a ancho completo.
        lp?.isFullSpan = type != 3 && type != 4

        when (val item = items[position]) {
            is TiendaItem.Header -> (holder as HeaderViewHolder).bind()
            is TiendaItem.Categories -> (holder as CategoriesViewHolder).bind(item)
            is TiendaItem.Banners -> (holder as BannersViewHolder).bind(item)
            is TiendaItem.Product -> (holder as ProductViewHolder).bind(item)
            is TiendaItem.AdProduct -> (holder as AdViewHolder).bind(item)
            is TiendaItem.Skeleton -> Unit
            is TiendaItem.Estado -> (holder as EstadoViewHolder).bind(item)
        }
    }

    inner class EstadoViewHolder(private val binding: ItemTiendaEstadoBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TiendaItem.Estado) {
            val dp = binding.root.resources.displayMetrics.density
            val lado = ((if (item.error) 72 else 112) * dp).toInt()
            binding.ivEstado.layoutParams = binding.ivEstado.layoutParams.apply { width = lado; height = lado }
            binding.ivEstado.setImageResource(if (item.error) com.cruceelmilagro.app.R.drawable.romeo_preocupado else com.cruceelmilagro.app.R.drawable.romeo_compras)
            if (item.error) {
                binding.tvEstadoTitulo.text = "No pudimos cargar la tienda"
                binding.tvEstadoMensaje.text = "Revisa tu conexión e inténtalo de nuevo."
                binding.btnReintentar.visibility = View.VISIBLE
                binding.btnReintentar.setOnClickListener { onReintentar() }
            } else {
                binding.tvEstadoTitulo.text = "No hay productos aquí"
                binding.tvEstadoMensaje.text = "Prueba con otra categoría o busca con otras palabras."
                binding.btnReintentar.visibility = View.GONE
            }
        }
    }

    inner class AdViewHolder(private val binding: ItemProductoTiendaBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TiendaItem.AdProduct) {
            val ad = item.anuncio
            binding.tvNombre.text = ad.titulo.ifBlank { "Publicidad" }
            binding.tvPrecio.text = "Patrocinado"
            binding.tvVendedor.text = "Anuncio"
            binding.ivFavorite.visibility = android.view.View.GONE
            binding.tvPromoBadge.text = "📣 AD"
            binding.tvPromoBadge.visibility = android.view.View.VISIBLE
            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(binding.ivProducto, ad.imagenMini(), ad.imagen)
            binding.root.setOnClickListener { onAdClick(ad) }
        }
    }

    override fun getItemCount() = items.size

    inner class HeaderViewHolder(private val binding: ItemTiendaHeaderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind() {
            binding.chipVender.setOnClickListener { onVenderClick() }

            binding.searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                override fun onQueryTextSubmit(query: String?): Boolean {
                    onSearch(query ?: "")
                    return true
                }
                override fun onQueryTextChange(newText: String?): Boolean {
                    onSearch(newText ?: "")
                    return true
                }
            })

            initialQuery?.let { q ->
                initialQuery = null
                // Fuera del bind: buscar vuelve a emitir la lista (notifyDataSetChanged) y no puede ocurrir en pleno layout
                binding.searchView.post {
                    binding.searchView.isIconified = false
                    binding.searchView.setQuery(q, true)
                }
            }
        }
    }

    inner class CategoriesViewHolder(private val binding: ItemTiendaCategoriesBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TiendaItem.Categories) {
            binding.chipGroupCategorias.setOnCheckedStateChangeListener(null)
            when (item.selectedCategory) {
                "Todos" -> binding.chipGroupCategorias.check(R.id.chipTodos)
                "Promociones" -> binding.chipGroupCategorias.check(R.id.chipPromociones)
                "Comida" -> binding.chipGroupCategorias.check(R.id.chipComida)
                "Ropa" -> binding.chipGroupCategorias.check(R.id.chipRopa)
                "Electrónica" -> binding.chipGroupCategorias.check(R.id.chipElectronica)
                "Servicios" -> binding.chipGroupCategorias.check(R.id.chipServicios)
                "Verduras" -> binding.chipGroupCategorias.check(R.id.chipVerduras)
                "Otros" -> binding.chipGroupCategorias.check(R.id.chipOtros)
            }
            binding.chipGroupCategorias.setOnCheckedStateChangeListener { group, checkedIds ->
                if (checkedIds.isNotEmpty()) {
                    val cat = when (checkedIds[0]) {
                        R.id.chipTodos -> "Todos"
                        R.id.chipPromociones -> "Promociones"
                        R.id.chipComida -> "Comida"
                        R.id.chipRopa -> "Ropa"
                        R.id.chipElectronica -> "Electrónica"
                        R.id.chipServicios -> "Servicios"
                        R.id.chipVerduras -> "Verduras"
                        R.id.chipOtros -> "Otros"
                        else -> "Todos"
                    }
                    onCategorySelect(cat)
                }
            }
        }
    }

    inner class BannersViewHolder(private val binding: ItemTiendaBannerBinding) : RecyclerView.ViewHolder(binding.root) {
        private val carouselHandler = android.os.Handler(android.os.Looper.getMainLooper())
        private var carouselRunnable: Runnable? = null
        fun bind(item: TiendaItem.Banners) {
            val adapter = BannerAdapter(item.promociones, onBannerClick)
            binding.vpBanners.adapter = adapter
            // Auto-desplazamiento del carrusel cuando hay más de un banner.
            carouselRunnable?.let { carouselHandler.removeCallbacks(it) }
            if (item.promociones.size > 1) {
                carouselRunnable = object : Runnable {
                    override fun run() {
                        val count = item.promociones.size
                        if (count > 1) {
                            val next = (binding.vpBanners.currentItem + 1) % count
                            binding.vpBanners.setCurrentItem(next, true)
                        }
                        carouselHandler.postDelayed(this, 4000)
                    }
                }
                carouselHandler.postDelayed(carouselRunnable!!, 4000)
            }
        }
    }

    inner class ProductViewHolder(private val binding: ItemProductoTiendaBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TiendaItem.Product) {
            val prod = item.producto
            binding.tvNombre.text = prod.nombre
            if (prod.tieneOferta()) {
                val sb = android.text.SpannableStringBuilder()
                sb.append(String.format(java.util.Locale.US, "S/ %.2f  ", prod.precioOferta))
                val start = sb.length
                sb.append(String.format(java.util.Locale.US, "S/ %.2f", prod.precio))
                sb.setSpan(android.text.style.StrikethroughSpan(), start, sb.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(android.text.style.ForegroundColorSpan(binding.root.cruceColor(R.color.cruce_text_secondary)), start, sb.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(android.text.style.RelativeSizeSpan(0.75f), start, sb.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                binding.tvPrecio.text = sb
                // Distintivo de oferta con el % de descuento.
                val pct = if (prod.precio > 0) Math.round((1 - prod.precioOferta / prod.precio) * 100).toInt() else 0
                binding.tvPromoBadge.text = if (pct > 0) "🔥 -$pct%" else "🔥 OFERTA"
                binding.tvPromoBadge.visibility = android.view.View.VISIBLE
            } else {
                binding.tvPrecio.text = String.format(java.util.Locale.US, "S/ %.2f", prod.precio)
                binding.tvPromoBadge.visibility = android.view.View.GONE
            }

            var displayVendedor = prod.vendedorNombre
            if (displayVendedor.isBlank() || displayVendedor.matches(Regex("\\d+"))) {
                displayVendedor = "Tienda Local"
            }
            binding.tvVendedor.text = "Por: $displayVendedor"

            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivProducto, prod.imagenMini())

            // Determine like state from SharedPreferences (local fast cache)
            val context = binding.root.context
            val sharedPrefs = context.getSharedPreferences("cruce_tienda_prefs", android.content.Context.MODE_PRIVATE)
            val favoritesSet = sharedPrefs.getStringSet("favorites", emptySet()) ?: emptySet()
            var isFavorited = favoritesSet.contains(prod.idProducto)

            if (isFavorited) {
                binding.ivFavorite.setImageResource(R.drawable.ic_favorite_filled)
            } else {
                binding.ivFavorite.setImageResource(R.drawable.ic_favorite_border)
            }

            binding.ivFavorite.setOnClickListener {
                val current = sharedPrefs.getStringSet("favorites", emptySet()) ?: emptySet()
                val mutable = current.toMutableSet()
                if (isFavorited) {
                    mutable.remove(prod.idProducto)
                    binding.ivFavorite.setImageResource(R.drawable.ic_favorite_border)
                    android.widget.Toast.makeText(context, "Eliminado de favoritos", android.widget.Toast.LENGTH_SHORT).show()
                    isFavorited = false
                } else {
                    mutable.add(prod.idProducto)
                    binding.ivFavorite.setImageResource(R.drawable.ic_favorite_filled)
                    android.widget.Toast.makeText(context, "¡Agregado a favoritos!", android.widget.Toast.LENGTH_SHORT).show()
                    isFavorited = true
                }
                sharedPrefs.edit().putStringSet("favorites", mutable).apply()
                // Notify fragment to sync with Firestore
                onLikeToggle(prod, isFavorited)
            }

            binding.root.setOnClickListener { onProductClick(prod) }
        }
    }
}

class BannerAdapter(
    private val promos: List<Promocion>,
    private val onClick: (Promocion) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        const val CTA_TIPO = "cta_publicar"
        private const val TYPE_IMAGE = 0
        private const val TYPE_CTA = 1
    }

    override fun getItemViewType(position: Int): Int =
        if (promos[position].tipo == CTA_TIPO) TYPE_CTA else TYPE_IMAGE

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_CTA) {
            CtaViewHolder(inflater.inflate(com.cruceelmilagro.app.R.layout.item_tienda_banner_cta, parent, false))
        } else {
            ImageViewHolder(ItemTiendaBannerImageBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val promo = promos[position]
        if (holder is ImageViewHolder) {
            com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(holder.imageView, promo.imagenRemota(), promo.imagen)
        }
        holder.itemView.setOnClickListener { onClick(promo) }
    }

    override fun getItemCount() = promos.size

    class ImageViewHolder(binding: ItemTiendaBannerImageBinding) : RecyclerView.ViewHolder(binding.root) {
        val imageView = binding.ivBanner
    }

    class CtaViewHolder(view: View) : RecyclerView.ViewHolder(view)
}