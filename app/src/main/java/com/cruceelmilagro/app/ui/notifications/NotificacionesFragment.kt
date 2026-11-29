package com.cruceelmilagro.app.ui.notifications

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.cruceelmilagro.app.databinding.FragmentNotificacionesBinding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class NotificacionesFragment : Fragment() {

    private var _binding: FragmentNotificacionesBinding? = null
    private val binding get() = _binding!!
    private lateinit var adapter: NotificacionesAdapter

    @Inject
    lateinit var repository: NotificationsRepository

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNotificacionesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupRecyclerView()
        setupListeners()
        observeNotifications()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }
    }

    private fun setupRecyclerView() {
        adapter = NotificacionesAdapter { notificacion ->
            if (!notificacion.leida) {
                repository.markAsRead(notificacion.id)
                Toast.makeText(context, "Notificación leída", Toast.LENGTH_SHORT).show()
            }
        }

        binding.rvNotifications.layoutManager = LinearLayoutManager(requireContext())
        binding.rvNotifications.adapter = adapter
        binding.estados.contenido = binding.rvNotifications
        binding.estados.alReintentar = { repository.reintentar() }
    }

    private fun setupListeners() {
        // Mark all as read button click
        binding.btnMarkAllRead.setOnClickListener {
            val unreadCount = repository.notifications.value.count { !it.leida }
            if (unreadCount > 0) {
                repository.markAllAsRead()
                Toast.makeText(context, "Todas las notificaciones leídas", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "No tienes notificaciones sin leer", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun observeNotifications() {
        // Esqueleto hasta la primera respuesta; después lista, vacío o error (nunca datos de ejemplo).
        viewLifecycleOwner.lifecycleScope.launch {
            combine(repository.notifications, repository.cargada, repository.conError) { lista, cargada, error ->
                Triple(lista, cargada, error)
            }.collect { (list, cargada, error) ->
                if (_binding == null) return@collect
                adapter.submitList(list)
                updateUnreadCount(list)
                val estados = binding.estados
                when {
                    !cargada -> estados.cargando()
                    error && list.isEmpty() -> estados.error("No pudimos cargar tus notificaciones")
                    list.isEmpty() -> estados.vacio("¡Estás al día!", "No tienes notificaciones pendientes.")
                    else -> estados.conDatos()
                }
            }
        }
    }

    private fun updateUnreadCount(list: List<Notificacion>) {
        val unreadCount = list.count { !it.leida }
        if (unreadCount > 0) {
            binding.tvUnreadCount.text = "Tienes $unreadCount notificaciones nuevas"
            binding.tvUnreadCount.visibility = View.VISIBLE
            binding.btnMarkAllRead.visibility = View.VISIBLE
        } else {
            binding.tvUnreadCount.visibility = View.GONE
            binding.btnMarkAllRead.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
