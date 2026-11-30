package com.cruceelmilagro.app.ui.home

import android.annotation.SuppressLint
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.model.Noticia
import com.cruceelmilagro.app.data.model.Producto
import com.cruceelmilagro.app.databinding.ItemHomeBentoBinding
import com.cruceelmilagro.app.databinding.ItemHomeEmptyNewsBinding
import com.cruceelmilagro.app.databinding.ItemHomeEmptyObrasBinding
import com.cruceelmilagro.app.databinding.ItemHomeFiltersBinding
import com.cruceelmilagro.app.databinding.ItemHomeHeaderBinding
import com.cruceelmilagro.app.databinding.ItemHomeNewsHeaderBinding
import com.cruceelmilagro.app.databinding.ItemHomeObrasHeaderBinding
import com.cruceelmilagro.app.databinding.ItemHomeOfertaBinding
import com.cruceelmilagro.app.databinding.ItemHomeSearchBinding
import com.cruceelmilagro.app.databinding.ItemHomeSkeletonBinding
import com.cruceelmilagro.app.databinding.ItemNoticiaNormalBinding
import com.cruceelmilagro.app.databinding.ItemObraBinding
import com.cruceelmilagro.app.ui.obras.Obra
import com.cruceelmilagro.app.ui.obras.ObraEstado
import com.cruceelmilagro.app.ui.perfil.PerfilAvatar
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.Timestamp
import java.util.Locale

/** Datos del bloque bento (spec 004 / decisión 0013: sin Pagos ni Emergencias). */
data class BentoData(
    val noticia: Noticia?,
    val dato: String,
    /** null = no hay obras reales: el tile no muestra ningún número. */
    val obrasEnEjecucion: Int?,
    val ofertas: List<Producto>
)

sealed class HomeItem {
    data class Header(val nombre: String?, val fotoPerfil: String) : HomeItem()
    object Search : HomeItem()
    data class Bento(val data: BentoData) : HomeItem()
    data class Filters(val selectedLocation: String) : HomeItem()
    data class NormalNews(val noticia: Noticia) : HomeItem()
    data class ObrasHeader(val selectedFilter: String) : HomeItem()
    data class ObraCard(val obra: Obra) : HomeItem()
    object NewsHeader : HomeItem()
    object EmptyNews : HomeItem()
    object EmptyObras : HomeItem()
    /** Mensaje amable cuando el Inicio no pudo cargar. */
    object Error : HomeItem()
    /** Esqueleto de carga con la forma de los tiles. */
    object Skeleton : HomeItem()
}

@SuppressLint("ClickableViewAccessibility")
fun View.setOnScaleClickListener(onClick: () -> Unit) {
    this.setOnTouchListener { v, event ->
        when (event.action) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(100).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start()
        }
        false
    }
    this.setOnClickListener { onClick() }
}

/** «Hace 5 min», «Hace 2 h», «Ayer», «Hace 3 días». Vacío si la noticia no trae fecha. */
internal fun tiempoRelativo(ts: Timestamp?): String {
    ts ?: return ""
    val min = (System.currentTimeMillis() - ts.toDate().time) / 60_000
    return when {
        min < 1 -> "Ahora"
        min < 60 -> "Hace $min min"
        min < 24 * 60 -> "Hace ${min / 60} h"
        min < 48 * 60 -> "Ayer"
        else -> "Hace ${min / (24 * 60)} días"
    }
}

private fun metaNoticia(n: Noticia): String =
    listOf(n.ubicacion, tiempoRelativo(n.fechaPublicacion)).filter { it.isNotBlank() }.joinToString(" · ")

class HomeAdapter(
    private val onServiceClick: (String) -> Unit,
    private val onSearch: (String) -> Unit,
    private val onProfileClick: () -> Unit,
    private val onNotificationsClick: () -> Unit,
    private val onProductoClick: (Producto) -> Unit,
    private val onFilterSelect: (String) -> Unit,
    private val onNewsClick: (Noticia) -> Unit,
    private val onObraFilterSelect: (String) -> Unit,
    private val onObraClick: (Obra) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<HomeItem>()
    private var hayAvisos = false

    fun submitList(newItems: List<HomeItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    /** Punto ámbar de la campana (notificaciones sin leer). */
    fun setHayAvisos(value: Boolean) {
        if (hayAvisos == value) return
        hayAvisos = value
        val pos = items.indexOfFirst { it is HomeItem.Header }
        if (pos >= 0) notifyItemChanged(pos)
    }

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is HomeItem.Header -> 0
        is HomeItem.Search -> 1
        is HomeItem.Bento -> 2
        is HomeItem.Filters -> 3
        is HomeItem.NormalNews -> 4
        is HomeItem.ObrasHeader -> 5
        is HomeItem.ObraCard -> 6
        is HomeItem.NewsHeader -> 7
        is HomeItem.EmptyNews -> 8
        is HomeItem.EmptyObras -> 9
        is HomeItem.Skeleton -> 10
        is HomeItem.Error -> 11
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            0 -> HeaderViewHolder(ItemHomeHeaderBinding.inflate(inflater, parent, false))
            1 -> SearchViewHolder(ItemHomeSearchBinding.inflate(inflater, parent, false))
            2 -> BentoViewHolder(ItemHomeBentoBinding.inflate(inflater, parent, false))
            3 -> FiltersViewHolder(ItemHomeFiltersBinding.inflate(inflater, parent, false))
            4 -> NormalNewsViewHolder(ItemNoticiaNormalBinding.inflate(inflater, parent, false))
            5 -> ObrasHeaderViewHolder(ItemHomeObrasHeaderBinding.inflate(inflater, parent, false))
            6 -> ObraCardViewHolder(ItemObraBinding.inflate(inflater, parent, false))
            7 -> object : RecyclerView.ViewHolder(ItemHomeNewsHeaderBinding.inflate(inflater, parent, false).root) {}
            8, 11 -> EmptyNewsViewHolder(ItemHomeEmptyNewsBinding.inflate(inflater, parent, false))
            9 -> object : RecyclerView.ViewHolder(ItemHomeEmptyObrasBinding.inflate(inflater, parent, false).root) {}
            10 -> object : RecyclerView.ViewHolder(ItemHomeSkeletonBinding.inflate(inflater, parent, false).root) {}
            else -> throw IllegalArgumentException("Invalid view type")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is HomeItem.Header -> (holder as HeaderViewHolder).bind(item)
            is HomeItem.Search -> (holder as SearchViewHolder).bind()
            is HomeItem.Bento -> (holder as BentoViewHolder).bind(item.data)
            is HomeItem.Filters -> (holder as FiltersViewHolder).bind(item)
            is HomeItem.NormalNews -> (holder as NormalNewsViewHolder).bind(item)
            is HomeItem.ObrasHeader -> (holder as ObrasHeaderViewHolder).bind(item)
            is HomeItem.ObraCard -> (holder as ObraCardViewHolder).bind(item)
            is HomeItem.EmptyNews -> (holder as EmptyNewsViewHolder).bind(error = false)
            is HomeItem.Error -> (holder as EmptyNewsViewHolder).bind(error = true)
            is HomeItem.NewsHeader, is HomeItem.EmptyObras, is HomeItem.Skeleton -> Unit
        }
    }

    override fun getItemCount() = items.size

    // ───────────────────────── Encabezado y buscador ─────────────────────────

    inner class HeaderViewHolder(private val binding: ItemHomeHeaderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HomeItem.Header) {
            binding.tvGreeting.text = if (item.nombre.isNullOrBlank()) "Hola, vecino" else "Hola, ${item.nombre}"
            PerfilAvatar.bind(binding.root.context, com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty(), item.fotoPerfil, item.nombre ?: "Vecino", binding.ivProfile, binding.tvInitial)
            binding.vNotificationBadge.visibility = if (hayAvisos) View.VISIBLE else View.GONE
            binding.flNotifications.contentDescription =
                if (hayAvisos) "Notificaciones: tienes avisos sin leer" else "Notificaciones"
            binding.flNotifications.setOnClickListener { onNotificationsClick() }
            binding.flProfile.setOnClickListener { onProfileClick() }
        }
    }

    inner class SearchViewHolder(private val binding: ItemHomeSearchBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind() {
            binding.etSearch.setOnEditorActionListener { v, actionId, event ->
                val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                if (actionId == EditorInfo.IME_ACTION_SEARCH || enter) {
                    val texto = v.text.toString().trim()
                    v.text = ""
                    onSearch(texto)
                    true
                } else false
            }
        }
    }

    // ───────────────────────── Bloque bento ─────────────────────────

    inner class BentoViewHolder(private val binding: ItemHomeBentoBinding) : RecyclerView.ViewHolder(binding.root) {
        private val ofertasAdapter = OfertasAdapter(onProductoClick)

        init {
            binding.rvOfertas.layoutManager =
                LinearLayoutManager(binding.root.context, LinearLayoutManager.HORIZONTAL, false)
            binding.rvOfertas.adapter = ofertasAdapter
            com.cruceelmilagro.app.ui.components.LetraGrande.apilarSiHaceFalta(binding.rowTaxi, binding.root.resources.getDimensionPixelSize(com.cruceelmilagro.app.R.dimen.cruce_bento_gap))
            binding.tileITaxi.setOnTileClick("Pedir un mototaxi") { onServiceClick("itaxi") }
            binding.tileDirectorio.setOnTileClick("Abrir el directorio de autoridades y líderes") { onServiceClick("directorio") }
            binding.tileReclamos.setOnTileClick("Hacer un reclamo o reportar un problema") { onServiceClick("reclamos") }
            binding.tileOfertas.setOnSeeAllClick { onServiceClick("ofertas") }
        }

        fun bind(data: BentoData) {
            // Noticia destacada: con foto (media) o, si no tiene, tarjeta cálida
            val noticia = data.noticia
            binding.tileNoticia.visibility = View.GONE
            binding.tileNoticiaTexto.visibility = View.GONE
            if (noticia != null) {
                if (noticia.tieneImagen()) {
                    binding.tileNoticia.visibility = View.VISIBLE
                    binding.tileNoticia.setTitle(noticia.titulo)
                    binding.tileNoticia.setSubtitle(metaNoticia(noticia))
                    binding.tileNoticia.setMedia(noticia.imagenMini(), noticia.imagenUrl)
                    binding.tileNoticia.setOnTileClick("Leer la noticia: ${noticia.titulo}") { onNewsClick(noticia) }
                } else {
                    binding.tileNoticiaTexto.visibility = View.VISIBLE
                    binding.tileNoticiaTexto.setTitle(noticia.titulo)
                    binding.tileNoticiaTexto.setOnTileClick("Leer la noticia: ${noticia.titulo}") { onNewsClick(noticia) }
                }
            }

            // Obras: solo el número real; sin datos reales no se inventa ninguno
            val n = data.obrasEnEjecucion
            if (n == null) {
                binding.tileObras.setValue(null)
                binding.tileObras.setSubtitle("Mira el plan de obras del barrio")
                binding.tileObras.setOnTileClick("Abrir el plan de obras") { onServiceClick("obras") }
            } else {
                binding.tileObras.setValue(n.toString())
                val texto = when (n) {
                    0 -> "Ninguna en ejecución por ahora"
                    1 -> "1 obra en ejecución"
                    else -> "$n obras en ejecución"
                }
                binding.tileObras.setSubtitle(texto)
                binding.tileObras.setOnTileClick("Abrir el plan de obras. $texto") { onServiceClick("obras") }
            }

            // Dato del día
            binding.tileDato.setTitle(data.dato)

            // Ofertas
            if (data.ofertas.isEmpty()) {
                binding.tileOfertas.visibility = View.GONE
            } else {
                binding.tileOfertas.visibility = View.VISIBLE
                ofertasAdapter.submitList(data.ofertas)
            }
        }
    }

    private class OfertasAdapter(
        private val onClick: (Producto) -> Unit
    ) : RecyclerView.Adapter<OfertasAdapter.ViewHolder>() {
        private val items = mutableListOf<Producto>()

        fun submitList(list: List<Producto>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            ViewHolder(ItemHomeOfertaBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(items[position])
        override fun getItemCount() = items.size

        inner class ViewHolder(private val binding: ItemHomeOfertaBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(p: Producto) {
                binding.tvNombre.text = p.nombre
                binding.tvPrecio.text = String.format(Locale.US, "S/ %.2f", p.precioEfectivo())
                binding.tvPrecioAntes.text = String.format(Locale.US, "Antes S/ %.2f", p.precio)
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrar(binding.ivProducto, p.imagenMini())
                binding.root.contentDescription =
                    "${p.nombre}, oferta ${String.format(Locale.US, "S/ %.2f", p.precioEfectivo())}"
                binding.root.setOnClickListener { onClick(p) }
            }
        }
    }

    // ───────────────────────── Noticias ─────────────────────────

    inner class FiltersViewHolder(private val binding: ItemHomeFiltersBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HomeItem.Filters) {
            binding.chipGroupLocation.setOnCheckedStateChangeListener(null)

            when (item.selectedLocation) {
                "Cruce el Milagro" -> binding.chipGroupLocation.check(R.id.chipCruce)
                "Pacasmayo" -> binding.chipGroupLocation.check(R.id.chipPacasmayo)
                "San Pedro de Lloc" -> binding.chipGroupLocation.check(R.id.chipSanPedro)
            }

            binding.chipGroupLocation.setOnCheckedStateChangeListener { _, checkedIds ->
                if (checkedIds.isNotEmpty()) {
                    val location = when (checkedIds[0]) {
                        R.id.chipCruce -> "Cruce el Milagro"
                        R.id.chipPacasmayo -> "Pacasmayo"
                        R.id.chipSanPedro -> "San Pedro de Lloc"
                        else -> "Cruce el Milagro"
                    }
                    onFilterSelect(location)
                }
            }
        }
    }

    inner class NormalNewsViewHolder(private val binding: ItemNoticiaNormalBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HomeItem.NormalNews) {
            val noticia = item.noticia
            binding.tvTitle.text = noticia.titulo
            binding.tvSummary.text = noticia.contenido
            binding.tvMeta.text = metaNoticia(noticia)

            if (noticia.tieneImagen()) {
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(binding.ivImage, noticia.imagenMini(), noticia.imagenUrl)
            } else {
                binding.ivImage.setImageResource(R.drawable.ic_logo_white)
            }

            binding.root.setOnScaleClickListener { onNewsClick(noticia) }
        }
    }

    inner class EmptyNewsViewHolder(private val binding: ItemHomeEmptyNewsBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(error: Boolean) {
            if (error) {
                binding.tvEmptyNewsTitle.text = "No pudimos cargar el Inicio"
                binding.tvEmptyNewsMessage.text = "Revisa tu conexión y desliza hacia abajo para volver a intentarlo."
            } else {
                binding.tvEmptyNewsTitle.text = "Aún no hay noticias aquí"
                binding.tvEmptyNewsMessage.text = "Cuando se publique una noticia de esta localidad, la verás en este lugar."
            }
        }
    }

    // ───────────────────────── Obras ─────────────────────────

    inner class ObrasHeaderViewHolder(private val binding: ItemHomeObrasHeaderBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HomeItem.ObrasHeader) {
            binding.cgObrasFilters.setOnCheckedStateChangeListener(null)

            when (item.selectedFilter) {
                "Todas" -> binding.cgObrasFilters.check(R.id.chipObraTodas)
                "En Planificación" -> binding.cgObrasFilters.check(R.id.chipObraPlanificacion)
                "En Ejecución" -> binding.cgObrasFilters.check(R.id.chipObraEjecucion)
                "Finalizado" -> binding.cgObrasFilters.check(R.id.chipObraFinalizado)
            }

            binding.cgObrasFilters.setOnCheckedStateChangeListener { _, checkedIds ->
                if (checkedIds.isNotEmpty()) {
                    val filter = when (checkedIds[0]) {
                        R.id.chipObraTodas -> "Todas"
                        R.id.chipObraPlanificacion -> "En Planificación"
                        R.id.chipObraEjecucion -> "En Ejecución"
                        R.id.chipObraFinalizado -> "Finalizado"
                        else -> "Todas"
                    }
                    onObraFilterSelect(filter)
                }
            }
        }
    }

    inner class ObraCardViewHolder(private val binding: ItemObraBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HomeItem.ObraCard) {
            val obra = item.obra
            binding.tvTitulo.text = obra.titulo
            binding.tvDescripcion.text = obra.descripcionCorta
            binding.tvUpdateDate.text = "Actualizado: ${obra.fechaActualizacion}"
            binding.tvStatus.text = obra.estado
            ObraEstado.aplicar(binding.root.context, obra.estado, binding.vStatusDot, binding.tvStatus)

            val miniObra = com.cruceelmilagro.app.data.imagenes.Imagenes.mini("obras", obra.id, obra.imagenesVersion)
            if (miniObra != null || obra.imageUrl.startsWith("http")) {
                binding.ivObra.visibility = View.VISIBLE
                com.cruceelmilagro.app.ui.imagenes.ImagenesUi.mostrarOUrl(binding.ivObra, miniObra, obra.imageUrl)
            } else {
                binding.ivObra.visibility = View.GONE
            }

            if (obra.progreso != null) {
                binding.llProgress.visibility = View.VISIBLE
                binding.pbProgress.progress = obra.progreso
                binding.tvProgressPercent.text = "${obra.progreso}%"
            } else {
                binding.llProgress.visibility = View.GONE
            }

            binding.root.setOnScaleClickListener { onObraClick(obra) }
        }
    }
}
