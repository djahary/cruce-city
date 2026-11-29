package com.cruceelmilagro.app.ui.auth

import com.cruceelmilagro.app.utils.limitarAnchoContenido
import com.cruceelmilagro.app.utils.respetarBarrasDelSistema

import android.content.Context
import android.content.Intent
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.core.content.ContextCompat
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.animation.AnimationUtils
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.actualizacion.Oferta
import com.cruceelmilagro.app.data.auth.ErrorIngreso
import com.cruceelmilagro.app.databinding.ActivityLoginBinding
import com.cruceelmilagro.app.ui.auth.vitrina.VitrinaController
import com.cruceelmilagro.app.ui.MainActivity
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionDialogFragment
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * Bienvenida e ingreso (spec 026): **una sola forma de entrar y de crear cuenta, «Continuar con Google»**. Sin formulario de DNI y
 * contraseña, sin «Regístrate aquí». Si la cuenta no tiene perfil, pasa a [PerfilInicialActivity].
 */
@AndroidEntryPoint
class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private val viewModel: LoginViewModel by viewModels()
    private val actualizacion: ActualizacionViewModel by viewModels()
    private var vitrina: VitrinaController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (viewModel.checkSessionActive()) {
            irALaApp()
            return
        }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        limitarAnchoContenido()
        respetarBarrasDelSistema()

        // Evitar volver a la MainActivity al presionar Atrás desde el Login
        onBackPressedDispatcher.addCallback(this) { finishAffinity() }

        prepararDiseno()

        binding.btnGoogle.setOnClickListener { continuarConGoogle() }
        binding.btnAgregarCuenta.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google")))
        }
        observarEstado()
        iniciarActualizacion()
    }

    /** Rediseño de la bienvenida (0028, adenda 12): foto en duotono, tres filas con los íconos reales y entrada suave. */
    private fun prepararDiseno() {
        // La cabecera ocupa cerca del 40 % del alto (como la página de descarga), con un mínimo para que quepan los textos
        val dm = resources.displayMetrics
        binding.cabecera.minimumHeight = maxOf((dm.heightPixels * 0.40f).toInt(), (232 * dm.density).toInt())

        // Duotono: la foto se pasa a gris y, con su poca opacidad, se funde con el verde de la cabecera (nítida, sin velo turbio)
        binding.ivFoto.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        fila(binding.filaMoto, R.drawable.ic_bento_moto, R.string.bienvenida_fila_moto, R.color.bienvenida_icono_verde, R.color.bienvenida_icono_verde_fondo)
        fila(binding.filaTienda, R.drawable.ic_bento_tienda, R.string.bienvenida_fila_tienda, R.color.bienvenida_icono_ambar, R.color.bienvenida_icono_ambar_fondo)
        fila(binding.filaComunidad, R.drawable.ic_bento_comunidad, R.string.bienvenida_fila_comunidad, R.color.bienvenida_icono_celeste, R.color.bienvenida_icono_celeste_fondo)

        prepararVitrina()

        // Romeo saluda al entrar (~600 ms); con las animaciones del sistema apagadas se queda quieto (0031).
        com.cruceelmilagro.app.ui.components.RomeoUi.decorativo(binding.ivRomeo)
        com.cruceelmilagro.app.ui.components.RomeoUi.saludar(binding.ivRomeo, 250)

        // Entrada discreta (~300 ms). Con las animaciones del teléfono apagadas, nada se mueve.
        val animar = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        if (animar) {
            val dp = resources.displayMetrics.density
            for (v in listOf<View>(binding.placaLogo, binding.contenido)) {
                v.alpha = 0f
                v.translationY = 12 * dp
                v.animate().alpha(1f).translationY(0f).setDuration(300).setStartDelay(if (v === binding.contenido) 60 else 0).start()
            }
        }
    }

    /**
     * Vitrina animada (prompt 26). Solo si el alto es de unos 700 dp o más **y** de verdad cabe sin desplazar (al 130 % y 160 % la letra crece y
     * puede no caber): si no, quedan las tres filas de siempre. Con las animaciones del sistema apagadas, cada escena se ve quieta y completa.
     */
    private fun prepararVitrina() {
        val dm = resources.displayMetrics
        if (dm.heightPixels / dm.density < ALTO_MINIMO_VITRINA_DP) return
        val animaciones = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        binding.filaMoto.root.visibility = View.GONE
        binding.filaTienda.root.visibility = View.GONE
        binding.filaComunidad.root.visibility = View.GONE
        binding.vitrina.root.visibility = View.VISIBLE
        val controlador = VitrinaController(binding.vitrina, animaciones)
        vitrina = controlador
        controlador.iniciar()
        // ¿Cabe sin desplazar? Si el contenido es más alto que la pantalla, se quita la vitrina y vuelven las filas
        binding.root.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                binding.root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                if (binding.columna.height > binding.scroll.height + 1) ocultarVitrina()
            }
        })
    }

    /** Un error tiene prioridad (se ve completo sin desplazar), o la vitrina no cabe: se para y vuelven las tres filas. */
    private fun ocultarVitrina() {
        vitrina?.detener()
        vitrina = null
        binding.vitrina.root.visibility = View.GONE
        binding.filaMoto.root.visibility = View.VISIBLE
        binding.filaTienda.root.visibility = View.VISIBLE
        binding.filaComunidad.root.visibility = View.VISIBLE
    }

    override fun onPause() {
        super.onPause()
        vitrina?.pausar()
    }

    private fun fila(f: com.cruceelmilagro.app.databinding.FilaBienvenidaBinding, icono: Int, texto: Int, color: Int, fondo: Int) {
        f.filaIcono.setImageResource(icono)
        f.filaIcono.setColorFilter(ContextCompat.getColor(this, color))
        f.filaFondo.setCardBackgroundColor(ContextCompat.getColor(this, fondo))
        f.filaTexto.setText(texto)
    }

    private fun continuarConGoogle() {
        if (!hayRed()) {
            mostrarMensaje(getString(R.string.ingreso_sin_red), conAgregarCuenta = false)
            return
        }
        // `default_web_client_id` lo genera el plugin de google-services desde el cliente web del `google-services.json` (si falta, no compila)
        viewModel.ingresar(this, getString(R.string.default_web_client_id))
    }

    private fun hayRed(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun observarEstado() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.estado.collect { e ->
                    val cargando = e is EstadoIngreso.Cargando
                    binding.progressIngreso.visibility = if (cargando) View.VISIBLE else View.GONE
                    binding.btnGoogle.isEnabled = !cargando
                    when (e) {
                        EstadoIngreso.IrALaApp -> irALaApp()
                        EstadoIngreso.IrAPerfilInicial -> {
                            startActivity(Intent(this@LoginActivity, PerfilInicialActivity::class.java))
                            finish()
                        }
                        is EstadoIngreso.Fallo -> {
                            mostrarMensaje(textoDe(e.motivo), conAgregarCuenta = e.motivo == ErrorIngreso.SIN_CUENTA_GOOGLE)
                            viewModel.mensajeVisto()
                        }
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun textoDe(m: ErrorIngreso): String = getString(
        when (m) {
            ErrorIngreso.CANCELADO -> R.string.ingreso_cancelado
            ErrorIngreso.SIN_RED -> R.string.ingreso_sin_red
            ErrorIngreso.SIN_CUENTA_GOOGLE -> R.string.ingreso_sin_cuenta
            ErrorIngreso.SIN_PLAY_SERVICES -> R.string.ingreso_sin_play
            ErrorIngreso.SIN_CONFIGURAR -> R.string.ingreso_sin_configurar
            ErrorIngreso.FALLO -> R.string.ingreso_fallo
        }
    )

    /** El mensaje queda en pantalla (no se pierde como un Snackbar) y el lector de pantalla lo anuncia. */
    private fun mostrarMensaje(texto: String, conAgregarCuenta: Boolean) {
        ocultarVitrina()
        binding.tvMensaje.text = texto
        binding.tvMensaje.visibility = View.VISIBLE
        binding.btnAgregarCuenta.visibility = if (conAgregarCuenta) View.VISIBLE else View.GONE
    }

    // ───────────── Actualización propia (spec 024): también sin sesión, para poder forzarla aunque el ingreso falle ─────────────
    private fun iniciarActualizacion() {
        actualizacion.comprobarAlAbrir()
        lifecycleScope.launch {
            actualizacion.oferta.collect { o ->
                ActualizacionDialogFragment.sincronizar(supportFragmentManager, actualizacion, o.oferta, o.info)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        vitrina?.reanudar()
        actualizacion.alVolverDeAjustes()
        // Obligatoria guardada: relee en cada vuelta a primer plano (si hay red) y sigue bloqueando hasta que el servidor diga lo contrario
        actualizacion.comprobarAlAbrir()
        val o = actualizacion.oferta.value
        if (o.oferta == Oferta.OBLIGATORIA && o.info != null) {
            ActualizacionDialogFragment.sincronizar(supportFragmentManager, actualizacion, o.oferta, o.info)
        }
    }

    private fun irALaApp() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private companion object {
        /** Por debajo de este alto (en dp) no hay sitio para la vitrina: quedan las tres filas. */
        const val ALTO_MINIMO_VITRINA_DP = 700
    }
}
