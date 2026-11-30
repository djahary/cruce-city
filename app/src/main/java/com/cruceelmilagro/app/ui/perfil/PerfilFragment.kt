package com.cruceelmilagro.app.ui.perfil

import com.cruceelmilagro.app.ui.components.enlazar

import com.cruceelmilagro.app.data.membresia.RolMembresia

import com.cruceelmilagro.app.data.membresia.MembresiaRepository

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentPerfilBinding
import com.cruceelmilagro.app.ui.auth.LoginActivity
import com.cruceelmilagro.app.ui.notifications.NotificationsRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.cruceelmilagro.app.BuildConfig
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionDialogFragment
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionViewModel

/**
 * Perfil como hub bento (spec 003, B3). Es una pestaña de la barra inferior.
 * La edición de datos vive en [EditarPerfilFragment] y el historial de compras en [MisComprasFragment].
 */
@AndroidEntryPoint
class PerfilFragment : Fragment() {

    private var _binding: FragmentPerfilBinding? = null
    private val binding get() = _binding!!

    @Inject lateinit var auth: FirebaseAuth
    @Inject lateinit var db: FirebaseFirestore
    @Inject lateinit var notificationsRepository: NotificationsRepository
    @Inject lateinit var membresia: MembresiaRepository
    private val actualizacion: ActualizacionViewModel by activityViewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentPerfilBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Letra grande (0033): las filas de dos columnas y el encabezado se apilan para que nada se parta ni se corte
        val sep = resources.getDimensionPixelSize(com.cruceelmilagro.app.R.dimen.cruce_bento_gap)
        com.cruceelmilagro.app.ui.components.LetraGrande.apilarSiHaceFalta(binding.rowCompras, sep)
        com.cruceelmilagro.app.ui.components.LetraGrande.apilarSiHaceFalta(binding.rowNotificaciones, sep)
        com.cruceelmilagro.app.ui.components.LetraGrande.apilarSiHaceFalta(binding.rowEncabezado, sep)
        binding.cardMembresiaTienda.enlazar(this, membresia, RolMembresia.TIENDA)
        binding.cardMembresiaTaxi.enlazar(this, membresia, RolMembresia.TAXI)
        enlazarActualizacion()
        // Spec 027: tras completar la dirección, la tarjeta de la solicitud vuelve a su estado normal y se relee la dirección
        childFragmentManager.setFragmentResultListener(com.cruceelmilagro.app.ui.solicitudes.CompletarDireccionDialogFragment.RESULTADO, viewLifecycleOwner) { _, _ ->
            if (_binding != null) setupDriverTile(false, "Pendiente")
        }
        // Reportes de problemas (spec 025)
        binding.tileReportar.setOnTileClick(getString(R.string.reporte_perfil_reportar_titulo)) { findNavController().navigate(R.id.reportarProblemaFragment) }
        binding.tileMisReportes.setOnTileClick(getString(R.string.reporte_perfil_mis_titulo)) { findNavController().navigate(R.id.misReportesFragment) }

        val uid = auth.currentUser?.uid
        if (uid == null) {
            redirectToLogin()
            return
        }

        binding.btnEditarPerfil.setOnClickListener { findNavController().navigate(R.id.editarPerfilFragment) }

        binding.tileCompras.setOnTileClick("Abrir mis compras: pedidos, favoritos y chats") {
            findNavController().navigate(R.id.misComprasFragment)
        }
        binding.tileGuardados.setOnTileClick("Abrir mis publicaciones guardadas") {
            // Mis guardados = pestaña «Guardadas» de mi perfil en la Comunidad (users/{uid}/guardados)
            val bundle = Bundle().apply {
                putString("authorUid", uid)
                putInt("initialTab", PERFIL_COMUNIDAD_TAB_GUARDADAS)
            }
            findNavController().navigate(R.id.perfilComunidadFragment, bundle)
        }
        binding.tileNotificaciones.setOnTileClick("Abrir notificaciones") {
            findNavController().navigate(R.id.notificacionesFragment)
        }
        updateThemeTile()

        binding.btnSignOut.setOnClickListener {
            com.cruceelmilagro.app.data.auth.IngresoGoogle.cerrarSesion(requireContext())
            Toast.makeText(context, "Sesión cerrada", Toast.LENGTH_SHORT).show()
            redirectToLogin()
        }

        binding.tvEliminarCuenta.setOnClickListener {
            startActivity(Intent(requireContext(), com.cruceelmilagro.app.ui.baja.EliminarCuentaActivity::class.java))
        }

        loadUser(uid)
        loadOrdersCount(uid)
        observeNotifications()
    }

    // ───────────────────────── Datos ─────────────────────────

    private fun loadUser(uid: String) {
        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (_binding == null) return@addOnSuccessListener
                val name = doc.getString("nombre")?.takeIf { it.isNotBlank() }
                    ?: auth.currentUser?.displayName ?: "Vecino"
                val esAdmin = doc.getBoolean("esAdmin") ?: false
                val esVendedor = doc.getBoolean("esVendedor") ?: false
                val esChofer = doc.getBoolean("esChofer") ?: false
                val choferStatus = doc.getString("choferStatus") ?: ""

                binding.tvUserName.text = name
                binding.tvUserRole.text = buildRoleText(esAdmin, esVendedor, esChofer)
                PerfilAvatar.bind(this, uid, doc.getString("fotoVersion"), name, binding.ivUserProfilePic, binding.tvUserInitial)

                setupStoreTile(esVendedor)
                setupDriverTile(esChofer, choferStatus)
            }
            .addOnFailureListener {
                if (_binding == null) return@addOnFailureListener
                // Sin conexión: se muestra lo que ya sabe la sesión y se conservan las invitaciones
                val name = auth.currentUser?.displayName ?: "Vecino"
                binding.tvUserName.text = name
                PerfilAvatar.bind(this, uid, null, name, binding.ivUserProfilePic, binding.tvUserInitial)
                setupStoreTile(false)
                setupDriverTile(false, "")
            }
    }

    private fun buildRoleText(esAdmin: Boolean, esVendedor: Boolean, esChofer: Boolean): String {
        val partes = mutableListOf("Vecino")
        if (esVendedor) partes += "Vendedor"
        if (esChofer) partes += "Chofer"
        if (esAdmin) partes += "Administrador"
        partes += "Cruce el Milagro"
        return partes.joinToString(" · ")
    }

    /** Vendedor → su panel; quien no lo es ve una invitación con borde punteado. */
    private fun setupStoreTile(esVendedor: Boolean) {
        val tile = binding.tileTienda
        if (esVendedor) {
            tile.setDashed(false)
            tile.setTitle("Mi tienda")
            tile.setSubtitle("Panel de vendedor")
            tile.setOnTileClick("Abrir el panel de mi tienda") { findNavController().navigate(R.id.vendedorPanelFragment) }
        } else {
            tile.setDashed(true)
            tile.setTitle("¿Tienes un negocio?")
            tile.setSubtitle("Vende en Cruce City")
            tile.setOnTileClick("Solicitar ser vendedor: vende en Cruce City") {
                findNavController().navigate(R.id.solicitudVendedorFragment)
            }
        }
    }

    private fun setupDriverTile(esChofer: Boolean, choferStatus: String) {
        val tile = binding.tileChofer
        tile.visibility = View.VISIBLE
        when {
            esChofer -> {
                tile.setDashed(false)
                tile.setTitle("Panel de chofer")
                tile.setSubtitle("Recibe viajes y comparte tu ubicación")
                tile.setOnTileClick("Abrir el panel de chofer") { findNavController().navigate(R.id.choferPanelFragment) }
            }
            choferStatus == "Pendiente" -> {
                tile.setDashed(false)
                tile.setTitle("Solicitud en proceso")
                tile.setSubtitle("Estamos verificando tus documentos. Te avisaremos cuando esté aprobada.")
                tile.setOnTileClick(null, null) // no hay nada que abrir mientras se verifica
                tile.contentDescription = "Solicitud de chofer en proceso. Estamos verificando tus documentos."
                refinarSolicitudPendiente(tile)
            }
            else -> {
                tile.setDashed(true)
                tile.setTitle("¿Tienes mototaxi?")
                tile.setSubtitle("Registra tu mototaxi y recibe viajes de vecinos")
                tile.setOnTileClick("Solicitar ser chofer de iTaxi") {
                    findNavController().navigate(R.id.solicitudChoferFragment)
                }
            }
        }
    }

    /**
     * Spec 027: con la solicitud de chofer pendiente se lee **su** `documentos/direccion` (1 lectura). Si falta (solicitud antigua), la tarjeta dice
     * «Falta la dirección» y abre «Completar la dirección»; si está verificada lo dice; si no, queda «Solicitud en proceso».
     */
    private fun refinarSolicitudPendiente(tile: com.cruceelmilagro.app.ui.components.BentoTile) {
        val uid = auth.currentUser?.uid ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val l = com.cruceelmilagro.app.data.solicitudes.DireccionRepository(db)
                    .leer(com.cruceelmilagro.app.data.solicitudes.TipoSolicitud.CHOFER, uid)
                if (_binding == null) return@launch
                when (l.estado) {
                    com.cruceelmilagro.app.data.solicitudes.DireccionLogica.EstadoDireccion.FALTA -> {
                        tile.setTitle(getString(R.string.solicitud_direccion_falta_titulo))
                        tile.setSubtitle(getString(R.string.solicitud_direccion_falta_subtitulo))
                        tile.setOnTileClick(getString(R.string.solicitud_direccion_falta_titulo) + ". " + getString(R.string.solicitud_direccion_falta_subtitulo)) {
                            com.cruceelmilagro.app.ui.solicitudes.CompletarDireccionDialogFragment.mostrar(
                                childFragmentManager, com.cruceelmilagro.app.data.solicitudes.TipoSolicitud.CHOFER, l.existe, l.direccion, l.referencia
                            )
                        }
                    }
                    com.cruceelmilagro.app.data.solicitudes.DireccionLogica.EstadoDireccion.VERIFICADA ->
                        tile.setSubtitle(getString(R.string.solicitud_direccion_verificada_subtitulo))
                    com.cruceelmilagro.app.data.solicitudes.DireccionLogica.EstadoDireccion.EN_VERIFICACION ->
                        tile.setSubtitle(getString(R.string.solicitud_direccion_pendiente))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // sin red o sin permiso: la tarjeta sigue como «Solicitud en proceso»
            }
        }
    }

    private fun loadOrdersCount(uid: String) {
        db.collection("pedidos").whereEqualTo("uidComprador", uid).get()
            .addOnSuccessListener { snap ->
                if (_binding == null) return@addOnSuccessListener
                binding.tileCompras.setValue(snap.size().toString())
                binding.tileCompras.setOnTileClick("Abrir mis compras. " + (if (snap.size() == 1) "Tienes 1 pedido" else "Tienes ${snap.size()} pedidos")) {
                    findNavController().navigate(R.id.misComprasFragment)
                }
            }
            // Sin conexión o sin permiso: el tile funciona igual, solo sin el número
    }

    private fun observeNotifications() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                notificationsRepository.notifications.collect { list ->
                    if (_binding == null) return@collect
                    val sinLeer = list.count { !it.leida }
                    binding.tileNotificaciones.setBadge(if (sinLeer > 0) sinLeer.toString() else null)
                    binding.tileNotificaciones.setSubtitle(
                        if (sinLeer > 0) "$sinLeer sin leer" else "Estás al día"
                    )
                    binding.tileNotificaciones.setOnTileClick(
                        if (sinLeer > 0) "Abrir notificaciones. Tienes $sinLeer sin leer" else "Abrir notificaciones"
                    ) { findNavController().navigate(R.id.notificacionesFragment) }
                }
            }
        }
    }

    // ───────────────────────── Actualización (spec 024) ─────────────────────────
    private fun enlazarActualizacion() {
        viewLifecycleOwner.lifecycleScope.launch {
            actualizacion.disponible.collect { info ->
                val t = binding.tileActualizacion
                if (info != null) {
                    t.setTitle(getString(R.string.actualizacion_perfil_titulo_disponible))
                    t.setSubtitle(getString(R.string.actualizacion_perfil_subtitulo_disponible, info.versionName))
                    t.setTone(com.cruceelmilagro.app.ui.components.BentoTile.Tone.WARNING)
                    t.setOnTileClick(getString(R.string.actualizacion_perfil_accion_instalar, info.versionName)) {
                        val obligatoria = actualizacion.debeBloquear()
                        actualizacion.preparar(info, obligatoria)
                        ActualizacionDialogFragment.mostrar(parentFragmentManager, obligatoria)
                    }
                } else {
                    t.setTitle(getString(R.string.actualizacion_perfil_titulo_al_dia, BuildConfig.VERSION_NAME))
                    t.setSubtitle(getString(R.string.actualizacion_perfil_subtitulo_buscar))
                    t.setTone(com.cruceelmilagro.app.ui.components.BentoTile.Tone.INFO)
                    t.setOnTileClick(getString(R.string.actualizacion_perfil_accion_buscar)) { buscarActualizacion() }
                }
            }
        }
    }

    private fun buscarActualizacion() {
        binding.tileActualizacion.setSubtitle(getString(R.string.actualizacion_perfil_buscando))
        viewLifecycleOwner.lifecycleScope.launch {
            val leido = actualizacion.buscarAhora()
            if (_binding == null) return@launch
            when {
                actualizacion.disponible.value != null -> Unit   // la tarjeta ya cambió
                leido -> binding.tileActualizacion.setSubtitle(getString(R.string.actualizacion_perfil_mas_reciente))
                else -> binding.tileActualizacion.setSubtitle(getString(R.string.actualizacion_perfil_sin_red))
            }
        }
    }

    // ───────────────────────── Tema ─────────────────────────
    // ThemePrefs.theme_mode: 0 = del sistema, 1 = claro, 2 = oscuro (lo lee CruceElMilagroApp al arrancar)

    private fun themePrefs() = requireContext().getSharedPreferences("ThemePrefs", Context.MODE_PRIVATE)

    private fun updateThemeTile() {
        val actual = when (themePrefs().getInt("theme_mode", 0)) {
            1 -> "Claro"
            2 -> "Oscuro"
            else -> "Automático"
        }
        binding.tileTema.setSubtitle(actual)
        binding.tileTema.setOnTileClick("Cambiar el tema. Ahora: $actual") { showThemeDialog() }
    }

    private fun showThemeDialog() {
        val prefs = themePrefs()
        val modos = intArrayOf(1, 2, 0)
        val etiquetas = arrayOf("Claro", "Oscuro", "Automático (el del teléfono)")
        val seleccionado = modos.indexOf(prefs.getInt("theme_mode", 0)).coerceAtLeast(0)
        AlertDialog.Builder(requireContext())
            .setTitle("Tema")
            .setSingleChoiceItems(etiquetas, seleccionado) { dialog, which ->
                val modo = modos[which]
                prefs.edit().putInt("theme_mode", modo).apply()
                AppCompatDelegate.setDefaultNightMode(
                    when (modo) {
                        1 -> AppCompatDelegate.MODE_NIGHT_NO
                        2 -> AppCompatDelegate.MODE_NIGHT_YES
                        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    }
                )
                dialog.dismiss()
                // Al cambiar el tema la actividad se recrea; el subtítulo se actualiza con la vista nueva
                _binding?.let { updateThemeTile() }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ───────────────────────── Sesión ─────────────────────────

    private fun redirectToLogin() {
        val intent = Intent(requireContext(), LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        requireActivity().finish()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        /** Posición de la pestaña «Guardadas» en [com.cruceelmilagro.app.ui.comunidad.PerfilComunidadFragment]. */
        const val PERFIL_COMUNIDAD_TAB_GUARDADAS = 3
    }
}
