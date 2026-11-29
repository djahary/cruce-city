package com.cruceelmilagro.app.ui.baja

import com.cruceelmilagro.app.utils.limitarAnchoContenido
import com.cruceelmilagro.app.utils.respetarBarrasDelSistema

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.Enlaces
import com.cruceelmilagro.app.data.auth.IngresoGoogle
import com.cruceelmilagro.app.data.baja.ErrorBaja
import com.cruceelmilagro.app.data.baja.Fase
import com.cruceelmilagro.app.databinding.ActivityEliminarCuentaBinding
import com.cruceelmilagro.app.ui.MainActivity
import com.cruceelmilagro.app.ui.auth.LoginActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * «Eliminar mi cuenta» (spec 028): confirmación (qué se borra, qué se conserva y por qué), reingreso con Google, progreso por fase, errores con
 * «Reintentar» y éxito. También es donde cae la app al abrirse con la marca `enBaja` puesta (reanuda sola). Mientras corre, «Atrás» no sale:
 * solo «Seguir más tarde» cierra la pantalla (la baja sigue pendiente y se reanuda al abrir la app).
 */
@AndroidEntryPoint
class EliminarCuentaActivity : AppCompatActivity() {
    private var romeoSaludado = false


    private lateinit var binding: ActivityEliminarCuentaBinding
    private val viewModel: EliminarCuentaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEliminarCuentaBinding.inflate(layoutInflater)
        setContentView(binding.root)
        limitarAnchoContenido()
        respetarBarrasDelSistema()

        onBackPressedDispatcher.addCallback(this) {
            when (viewModel.pantalla.value) {
                is PantallaBaja.Progreso -> Unit   // no se sale a la mitad: «Seguir más tarde»
                PantallaBaja.Exito -> irALaBienvenida()
                else -> finish()
            }
        }

        binding.cbEntiendo.setOnCheckedChangeListener { _, marcada -> if (marcada) binding.tvErrorCasilla.visibility = View.GONE }
        binding.btnEliminar.setOnClickListener {
            if (!binding.cbEntiendo.isChecked) {
                binding.tvErrorCasilla.visibility = View.VISIBLE
            } else {
                viewModel.confirmar()
            }
        }
        binding.btnCancelar.setOnClickListener { finish() }
        binding.btnVolverSuspendida.setOnClickListener { finish() }
        binding.btnCancelarReingreso.setOnClickListener { finish() }
        binding.btnReingresar.setOnClickListener { viewModel.reingresar(this, getString(R.string.default_web_client_id)) }
        binding.btnReintentar.setOnClickListener { viewModel.reintentar() }
        binding.btnSeguirMasTarde.setOnClickListener { irALaApp() }
        binding.btnSeguirMasTardeError.setOnClickListener { irALaApp() }
        binding.btnExito.setOnClickListener { irALaBienvenida() }

        observar()
        viewModel.iniciar()
    }

    private fun observar() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.pantalla.collect { p -> mostrar(p) }
            }
        }
    }

    private fun mostrar(p: PantallaBaja) {
        binding.progressCarga.visibility = if (p is PantallaBaja.Cargando) View.VISIBLE else View.GONE
        binding.layoutConfirmacion.visibility = if (p is PantallaBaja.Confirmacion) View.VISIBLE else View.GONE
        binding.layoutSuspendida.visibility = if (p is PantallaBaja.Suspendida) View.VISIBLE else View.GONE
        binding.layoutReingreso.visibility = if (p is PantallaBaja.Reingreso) View.VISIBLE else View.GONE
        binding.layoutProgreso.visibility = if (p is PantallaBaja.Progreso) View.VISIBLE else View.GONE
        binding.layoutError.visibility = if (p is PantallaBaja.Error) View.VISIBLE else View.GONE
        binding.layoutExito.visibility = if (p is PantallaBaja.Exito) View.VISIBLE else View.GONE
        if (p is PantallaBaja.Exito && !romeoSaludado) {
            romeoSaludado = true
            com.cruceelmilagro.app.ui.components.RomeoUi.saludar(binding.ivRomeoDespedida)   // Romeo se despide (0031)
        }
        binding.tvTitulo.setText(if (p is PantallaBaja.Exito) R.string.baja_exito_titulo else R.string.baja_titulo)
        when (p) {
            PantallaBaja.Suspendida -> binding.tvSuspendida.text = getString(R.string.baja_suspendida_texto, Enlaces.CORREO_PRIVACIDAD)
            is PantallaBaja.Reingreso ->
                binding.tvReingreso.text = getString(if (p.errorReingreso) R.string.ingreso_fallo else R.string.baja_reingreso_texto)
            is PantallaBaja.Progreso -> {
                val e = p.estado
                val fase = textoDeFase(e.fase)
                binding.tvFase.text = if (e.total > 0) getString(R.string.baja_progreso_detalle, fase, e.hechos, e.total) else fase
                binding.barraBaja.progress = e.porcentaje()
            }
            is PantallaBaja.Error -> binding.tvError.text = getString(textoDeError(p.causa))
            else -> Unit
        }
    }

    private fun textoDeFase(f: Fase): String = getString(
        when (f) {
            Fase.MARCA -> R.string.baja_fase_1
            Fase.TIENDA -> R.string.baja_fase_2
            Fase.CONTENIDO -> R.string.baja_fase_3
            Fase.RELACIONES -> R.string.baja_fase_4
            Fase.CON_OTROS -> R.string.baja_fase_5
            Fase.DINERO -> R.string.baja_fase_6
            Fase.REPORTES -> R.string.baja_fase_7
            Fase.SOLICITUDES -> R.string.baja_fase_8
            Fase.DISPOSITIVO -> R.string.baja_fase_9
            Fase.LOTE_FINAL -> R.string.baja_fase_10
        }
    )

    private fun textoDeError(e: ErrorBaja): Int = when (e) {
        ErrorBaja.SIN_RED -> R.string.baja_error_sin_red
        ErrorBaja.CUOTA -> R.string.baja_error_cuota
        ErrorBaja.SESION_ANTIGUA -> R.string.baja_error_sesion
        ErrorBaja.SIN_PERMISO, ErrorBaja.SUSPENDIDA -> R.string.baja_error_permiso
        ErrorBaja.OTRO -> R.string.baja_error_otro
    }

    /** «Seguir más tarde»: la marca queda puesta y `MainActivity` reanuda la baja al abrir. */
    private fun irALaApp() {
        finish()
    }

    private fun irALaBienvenida() {
        IngresoGoogle.cerrarSesion(this)
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }
}
