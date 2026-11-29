package com.cruceelmilagro.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentHomeBinding
import com.cruceelmilagro.app.ui.base.UiState
import com.cruceelmilagro.app.ui.notifications.NotificationsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Inicio en bento (spec 004). Una sola lista: encabezado · buscador · bloque bento · noticias · obras.
 * Pull-to-refresh y paginación de noticias (`loadMoreNews`) intactos.
 */
@AndroidEntryPoint
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HomeViewModel by viewModels()
    private lateinit var adapter: HomeAdapter

    @Inject
    lateinit var notificationsRepository: NotificationsRepository

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupRefresh()
        setupObservers()
        observeUnreadNotifications()
    }

    /** Cambiar de pestaña conservando su estado (misma pila que la barra inferior). */
    private fun tabNavOptions() = navOptions {
        popUpTo(findNavController().graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    /**
     * Abrir una pestaña **con argumentos** (filtro de Comunidad, búsqueda de la Tienda): sin `restoreState`,
     * porque restaurar el estado guardado de la pestaña ignoraría los argumentos nuevos.
     */
    private fun tabWithArgsNavOptions() = navOptions {
        popUpTo(findNavController().graph.startDestinationId) { saveState = true }
        launchSingleTop = true
    }

    private fun setupRefresh() {
        binding.swipeRefreshLayout.setOnRefreshListener {
            viewModel.refreshAllData()
            binding.swipeRefreshLayout.postDelayed({
                _binding?.swipeRefreshLayout?.isRefreshing = false
            }, 1200)
        }
    }

    private fun setupRecyclerView() {
        adapter = HomeAdapter(
            onServiceClick = { service ->
                when (service) {
                    "itaxi" -> findNavController().navigate(R.id.iTaxiMapFragment)
                    "obras" -> findNavController().navigate(R.id.obrasFragment)
                    // Directorio es una pantalla empujada (con flecha atrás), no una pestaña
                    "directorio" -> findNavController().navigate(R.id.directorioFragment)
                    "reclamos" -> {
                        val bundle = Bundle().apply { putString("filtro", "Reclamo") }
                        findNavController().navigate(R.id.comunidadFragment, bundle, tabWithArgsNavOptions())
                    }
                    "ofertas" -> findNavController().navigate(R.id.tiendaFragment, null, tabNavOptions())
                }
            },
            onSearch = { texto ->
                // Decisión 0009 §2.1: el buscador abre la Tienda con el texto escrito
                val bundle = Bundle().apply { putString("busqueda", texto) }
                findNavController().navigate(R.id.tiendaFragment, bundle, tabWithArgsNavOptions())
            },
            onProfileClick = {
                // Perfil es una pestaña: se navega como pestaña para que la barra inferior quede sincronizada
                findNavController().navigate(R.id.perfilFragment, null, tabNavOptions())
            },
            onNotificationsClick = { findNavController().navigate(R.id.notificacionesFragment) },
            onProductoClick = { producto ->
                val bundle = Bundle().apply { putString("idProducto", producto.idProducto) }
                findNavController().navigate(R.id.productoDetalleFragment, bundle)
            },
            onFilterSelect = { location -> viewModel.setLocationFilter(location) },
            onNewsClick = { noticia ->
                val bundle = Bundle().apply { putString("idNoticia", noticia.idNoticia) }
                findNavController().navigate(R.id.noticiaDetalleFragment, bundle)
            },
            onObraFilterSelect = { filter -> viewModel.setObraFilter(filter) },
            onObraClick = { obra ->
                val bundle = Bundle().apply { putString("obraId", obra.id) }
                findNavController().navigate(R.id.obraDetalleFragment, bundle)
            }
        )

        val layoutManager = LinearLayoutManager(requireContext())
        binding.rvHome.layoutManager = layoutManager
        binding.rvHome.adapter = adapter

        binding.rvHome.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val totalItemCount = layoutManager.itemCount
                val lastVisibleItemPosition = layoutManager.findLastVisibleItemPosition()
                if (totalItemCount <= lastVisibleItemPosition + 2) {
                    viewModel.loadMoreNews()
                }
            }
        })
    }

    private fun setupObservers() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.homeState.collect { state ->
                val binding = _binding ?: return@collect
                when (state) {
                    is UiState.Loading -> adapter.submitList(listOf(HomeItem.Skeleton))
                    is UiState.Success -> {
                        binding.swipeRefreshLayout.isRefreshing = false
                        adapter.submitList(buildItems(state.data))
                    }
                    is UiState.Error -> {
                        binding.swipeRefreshLayout.isRefreshing = false
                        adapter.submitList(listOf(HomeItem.Header(null, ""), HomeItem.Error))
                    }
                }
            }
        }
    }

    private fun buildItems(data: HomeData): List<HomeItem> {
        val items = mutableListOf<HomeItem>()
        items.add(HomeItem.Header(data.nombre, data.fotoPerfil))
        items.add(HomeItem.Search)
        items.add(HomeItem.Bento(BentoData(data.noticiaDestacada, data.dailyFact, data.obrasEnEjecucion, data.ofertas)))

        // Feed lineal de noticias con chips de ubicación
        items.add(HomeItem.NewsHeader)
        items.add(HomeItem.Filters(data.selectedLocation))
        if (data.noticiaDestacada == null && data.normalNews.isEmpty()) {
            items.add(HomeItem.EmptyNews)
        } else {
            data.normalNews.forEach { items.add(HomeItem.NormalNews(it)) }
        }

        // Obras con filtros por estado
        items.add(HomeItem.ObrasHeader(data.selectedObraFilter))
        if (data.filteredObras.isEmpty()) {
            items.add(HomeItem.EmptyObras)
        } else {
            data.filteredObras.forEach { items.add(HomeItem.ObraCard(it)) }
        }
        return items
    }

    private fun observeUnreadNotifications() {
        viewLifecycleOwner.lifecycleScope.launch {
            notificationsRepository.notifications.collect { list ->
                // La vista pudo destruirse (p. ej. al navegar a un chat desde una notificación)
                if (_binding == null) return@collect
                adapter.setHayAvisos(list.any { !it.leida })
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
