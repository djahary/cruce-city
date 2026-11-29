package com.cruceelmilagro.app.ui.actualizacion

import android.app.Dialog
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.Enlaces
import com.cruceelmilagro.app.data.actualizacion.InfoVersion
import com.cruceelmilagro.app.data.actualizacion.InstaladorApk
import com.cruceelmilagro.app.data.actualizacion.MensajesActualizacion
import com.cruceelmilagro.app.data.actualizacion.Oferta
import com.cruceelmilagro.app.data.actualizacion.VersionLogica
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * Pantalla de actualización (spec 024 T5–T7). **Opcional:** «Actualizar ahora» / «Más tarde». **Obligatoria:** sin «Más tarde» y sin
 * poder cerrarla (bloquea el uso hasta actualizar). Muestra la descarga con progreso, el permiso de instalación y los errores en español.
 */
@AndroidEntryPoint
class ActualizacionDialogFragment : DialogFragment() {

    private val vm: ActualizacionViewModel by activityViewModels()
    private var obligatoria = false

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        obligatoria = requireArguments().getBoolean("obligatoria")
        val vista = layoutInflater.inflate(R.layout.dialog_actualizacion, null)
        isCancelable = !obligatoria
        val dialogo = MaterialAlertDialogBuilder(requireContext()).setView(vista).create()
        dialogo.setCanceledOnTouchOutside(!obligatoria)
        // Obligatoria: tampoco se cierra con «atrás»
        if (obligatoria) dialogo.setOnKeyListener { _, tecla, _ -> tecla == android.view.KeyEvent.KEYCODE_BACK }

        val titulo = vista.findViewById<TextView>(R.id.tvActTitulo)
        val version = vista.findViewById<TextView>(R.id.tvActVersion)
        val notas = vista.findViewById<TextView>(R.id.tvActNotas)
        val aviso = vista.findViewById<TextView>(R.id.tvActObligatoria)
        val barra = vista.findViewById<ProgressBar>(R.id.pbActualizacion)
        val progreso = vista.findViewById<TextView>(R.id.tvActProgreso)
        val mensaje = vista.findViewById<TextView>(R.id.tvActMensaje)
        val principal = vista.findViewById<Button>(R.id.btnActPrincipal)
        val secundario = vista.findViewById<Button>(R.id.btnActSecundario)
        val guia = vista.findViewById<Button>(R.id.btnActGuia)
        guia.setOnClickListener {
            try {
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(Enlaces.GUIA_INSTALACION)))
            } catch (e: android.content.ActivityNotFoundException) {
                android.widget.Toast.makeText(requireContext(), R.string.actualizacion_guia_no_abre, android.widget.Toast.LENGTH_LONG).show()
            }
        }

        aviso.visibility = if (obligatoria) View.VISIBLE else View.GONE

        lifecycleScope.launch {
            vm.ui.collect { u ->
                val info = u.info
                titulo.text = when {
                    u.fase == Fase.PERMISO -> MensajesActualizacion.PERMISO_TITULO
                    u.fase == Fase.ERROR -> getString(R.string.actualizacion_titulo_error)
                    obligatoria -> getString(R.string.actualizacion_titulo_obligatoria)
                    else -> getString(R.string.actualizacion_titulo_opcional)
                }
                version.text = info?.let {
                    it.tamanoBytes?.let { t -> getString(R.string.actualizacion_version_tamano, it.versionName, VersionLogica.formatoTamano(t)) }
                        ?: getString(R.string.actualizacion_version, it.versionName)
                }.orEmpty()
                notas.text = info?.notas.orEmpty()
                notas.visibility = if (info?.notas.isNullOrBlank() || u.fase == Fase.PERMISO) View.GONE else View.VISIBLE

                val conBarra = u.fase == Fase.DESCARGANDO
                barra.visibility = if (conBarra || u.fase == Fase.VERIFICANDO || u.fase == Fase.INSTALANDO) View.VISIBLE else View.GONE
                barra.isIndeterminate = !conBarra || u.porcentaje == 0
                barra.progress = u.porcentaje
                progreso.visibility = if (conBarra) View.VISIBLE else View.GONE
                progreso.text = if (u.esperandoRed) getString(R.string.actualizacion_progreso_esperando, u.textoProgreso) else getString(R.string.actualizacion_progreso, u.porcentaje, u.textoProgreso)

                val texto = when (u.fase) {
                    Fase.PERMISO -> u.mensaje ?: MensajesActualizacion.PERMISO_TEXTO
                    Fase.VERIFICANDO -> getString(R.string.actualizacion_verificando)
                    Fase.INSTALANDO -> getString(R.string.actualizacion_instalando)
                    Fase.CONFIRMAR_SISTEMA -> getString(R.string.actualizacion_confirmar_sistema)
                    else -> u.mensaje
                }
                mensaje.text = texto.orEmpty()
                mensaje.visibility = if (texto.isNullOrBlank()) View.GONE else View.VISIBLE

                when (u.fase) {
                    Fase.OFRECIDA -> {
                        principal.text = getString(R.string.actualizacion_boton_actualizar); principal.visibility = View.VISIBLE
                        principal.setOnClickListener { vm.actualizar() }
                        // Obligatoria: no hay «Más tarde», pero se puede cerrar sesión (spec 024 T5.2)
                        secundario.text = if (obligatoria) getString(R.string.actualizacion_boton_cerrar_sesion) else getString(R.string.actualizacion_boton_mas_tarde); secundario.visibility = View.VISIBLE
                        secundario.setOnClickListener { if (obligatoria) cerrarSesion() else { vm.masTarde(); dismissAllowingStateLoss() } }
                    }
                    Fase.AVISO_DATOS -> {
                        principal.text = getString(R.string.actualizacion_boton_continuar); principal.visibility = View.VISIBLE
                        principal.setOnClickListener { vm.confirmarDatosMoviles() }
                        secundario.text = getString(R.string.actualizacion_boton_ahora_no); secundario.visibility = View.VISIBLE
                        secundario.setOnClickListener { vm.preparar(info ?: return@setOnClickListener, obligatoria) }
                    }
                    Fase.DESCARGANDO -> {
                        principal.visibility = View.GONE
                        secundario.text = getString(R.string.actualizacion_boton_cancelar_descarga); secundario.visibility = View.VISIBLE
                        secundario.setOnClickListener { vm.cancelarDescarga() }
                    }
                    Fase.VERIFICANDO, Fase.INSTALANDO, Fase.CONFIRMAR_SISTEMA -> {
                        principal.visibility = View.GONE; secundario.visibility = View.GONE
                    }
                    Fase.PERMISO -> {
                        principal.text = getString(R.string.actualizacion_boton_ir_ajustes); principal.visibility = View.VISIBLE
                        principal.setOnClickListener { startActivity(InstaladorApk.intentAjustesPermiso(requireContext())) }
                        secundario.text = if (obligatoria) getString(R.string.actualizacion_boton_cerrar_sesion) else getString(R.string.actualizacion_boton_ahora_no); secundario.visibility = View.VISIBLE
                        secundario.setOnClickListener {
                            if (obligatoria) cerrarSesion() else {
                                vm.permisoRechazado()
                                android.widget.Toast.makeText(requireContext(), MensajesActualizacion.PERMISO_RECHAZADO, android.widget.Toast.LENGTH_LONG).show()
                                dismissAllowingStateLoss()
                            }
                        }
                    }
                    Fase.ERROR -> {
                        principal.text = getString(R.string.actualizacion_boton_reintentar); principal.visibility = View.VISIBLE
                        principal.setOnClickListener { vm.reintentar() }
                        secundario.text = if (obligatoria) getString(R.string.actualizacion_boton_cerrar_sesion) else getString(R.string.actualizacion_boton_cerrar); secundario.visibility = View.VISIBLE
                        secundario.setOnClickListener { if (obligatoria) cerrarSesion() else dismissAllowingStateLoss() }
                    }
                }
                // «Cómo instalar»: solo en la obligatoria y mientras no esté descargando, verificando o instalando
                guia.visibility = if (obligatoria && u.fase in setOf(Fase.OFRECIDA, Fase.AVISO_DATOS, Fase.PERMISO, Fase.ERROR)) View.VISIBLE else View.GONE
                // Obligatoria sin sesión (pantalla de ingreso): no hay sesión que cerrar, así que no se ofrece «Cerrar sesión»
                if (obligatoria && secundario.text.toString() == getString(R.string.actualizacion_boton_cerrar_sesion) &&
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null) {
                    secundario.visibility = View.GONE
                }
            }
        }
        return dialogo
    }

    /** Cierra la sesión sin esperar a actualizar (la obligatoria no impide salir de la cuenta). */
    private fun cerrarSesion() {
        val actividad = requireActivity()
        com.cruceelmilagro.app.data.auth.IngresoGoogle.cerrarSesion(actividad)
        dismissAllowingStateLoss()
        actividad.startActivity(
            android.content.Intent(actividad, com.cruceelmilagro.app.ui.auth.LoginActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        actividad.finish()
    }

    override fun onResume() {
        super.onResume()
        vm.alVolverDeAjustes()   // al volver de Ajustes con el permiso concedido, sigue sola
    }

    /** `true` si esta pantalla se abrió como obligatoria. */
    val esObligatoria: Boolean get() = arguments?.getBoolean("obligatoria") == true

    companion object {
        private const val ETIQUETA = "actualizacion"

        /**
         * Mantiene la pantalla en sintonía con la oferta vigente (la usan `MainActivity` y `LoginActivity`):
         *  · sin oferta → la cierra (la obligatoria dejó de serlo, o el documento falta o está mal formado), salvo que ya esté descargando o instalando;
         *  · cambia entre obligatoria y opcional → la reabre con el tipo nuevo;
         *  · hay oferta y no hay pantalla → la muestra.
         */
        fun sincronizar(fm: FragmentManager, vm: ActualizacionViewModel, oferta: Oferta, info: InfoVersion?) {
            val existente = fm.findFragmentByTag(ETIQUETA) as? ActualizacionDialogFragment
            if (oferta == Oferta.NINGUNA || info == null) {
                if (existente != null && !vm.enMarcha && !fm.isStateSaved) existente.dismissAllowingStateLoss()
                return
            }
            val obligatoria = oferta == Oferta.OBLIGATORIA
            if (existente != null) {
                if (existente.esObligatoria == obligatoria || vm.enMarcha || fm.isStateSaved) return
                existente.dismissNow()
            }
            vm.preparar(info, obligatoria)
            mostrar(fm, obligatoria)
        }

        fun mostrar(fm: FragmentManager, obligatoria: Boolean) {
            if (fm.findFragmentByTag(ETIQUETA) != null || fm.isStateSaved) return
            ActualizacionDialogFragment().apply {
                arguments = Bundle().apply { putBoolean("obligatoria", obligatoria) }
            }.show(fm, ETIQUETA)
        }
    }
}
