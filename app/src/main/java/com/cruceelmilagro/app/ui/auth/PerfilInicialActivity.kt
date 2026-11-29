package com.cruceelmilagro.app.ui.auth

import com.cruceelmilagro.app.utils.limitarAnchoContenido
import com.cruceelmilagro.app.utils.respetarBarrasDelSistema

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.Enlaces
import com.cruceelmilagro.app.data.actualizacion.Oferta
import com.cruceelmilagro.app.data.auth.IngresoGoogle
import com.cruceelmilagro.app.data.auth.PerfilInicialLogica
import com.cruceelmilagro.app.data.auth.PerfilInicialLogica.Campo
import com.cruceelmilagro.app.data.auth.PerfilInicialLogica.Motivo
import com.cruceelmilagro.app.databinding.ActivityPerfilInicialBinding
import com.cruceelmilagro.app.ui.MainActivity
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionDialogFragment
import com.cruceelmilagro.app.ui.actualizacion.ActualizacionViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch

/**
 * Perfil inicial (spec 026): nombre, DNI, celular y la casilla del aviso de privacidad. Sin perfil completo **no se entra a la app**
 * (la puerta es `MainActivity`). Cerrar la app a medias deja la sesión y vuelve aquí; «Salir» cierra la sesión y no deja nada escrito.
 */
@AndroidEntryPoint
class PerfilInicialActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPerfilInicialBinding
    private val viewModel: PerfilInicialViewModel by viewModels()
    private val actualizacion: ActualizacionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPerfilInicialBinding.inflate(layoutInflater)
        setContentView(binding.root)
        limitarAnchoContenido()
        respetarBarrasDelSistema()

        // Atrás sale de la app sin cerrar la sesión: al volver cae otra vez aquí
        onBackPressedDispatcher.addCallback(this) { finishAffinity() }

        // El nombre de Google se prellena solo la primera vez (al girar, el campo conserva lo que el vecino escribió)
        if (savedInstanceState == null) binding.etNombre.setText(viewModel.nombreDeGoogle())

        binding.btnCrear.setOnClickListener { crear() }
        binding.etTelefono.setOnEditorActionListener { _, accion, _ ->
            if (accion == EditorInfo.IME_ACTION_DONE) { crear(); true } else false
        }
        binding.cbAviso.setOnCheckedChangeListener { _, marcada -> if (marcada) binding.tvAvisoError.visibility = View.GONE }
        binding.tvAvisoEnlace.setOnClickListener { abrirAviso() }
        binding.btnSalir.setOnClickListener { salir() }

        observarEstado()
        iniciarActualizacion()
    }

    private fun crear() {
        val r = PerfilInicialLogica.validar(
            binding.etNombre.text?.toString().orEmpty(),
            binding.etDni.text?.toString().orEmpty(),
            binding.etTelefono.text?.toString().orEmpty(),
            binding.cbAviso.isChecked
        )
        mostrarErrores(r.errores)
        if (!r.valido) return
        if (!hayRed()) {
            mostrarMensaje(getString(R.string.perfil_inicial_sin_red))
            return
        }
        binding.tvMensaje.visibility = View.GONE
        viewModel.crear(r)
    }

    private fun mostrarErrores(errores: Map<Campo, Motivo>) {
        binding.tilNombre.error = errores[Campo.NOMBRE]?.let {
            getString(when (it) {
                Motivo.VACIO -> R.string.perfil_inicial_error_nombre_vacio
                Motivo.MUY_CORTO -> R.string.perfil_inicial_error_nombre_corto
                else -> R.string.perfil_inicial_error_nombre_largo
            })
        }
        binding.tilDni.error = errores[Campo.DNI]?.let {
            getString(if (it == Motivo.VACIO) R.string.perfil_inicial_error_dni_vacio else R.string.perfil_inicial_error_dni_formato)
        }
        binding.tilTelefono.error = errores[Campo.TELEFONO]?.let {
            getString(if (it == Motivo.VACIO) R.string.perfil_inicial_error_telefono_vacio else R.string.perfil_inicial_error_telefono_formato)
        }
        binding.tvAvisoError.visibility = if (errores.containsKey(Campo.AVISO)) View.VISIBLE else View.GONE
    }

    private fun observarEstado() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.estado.collect { e ->
                    val guardando = e is EstadoPerfilInicial.Guardando
                    binding.progress.visibility = if (guardando) View.VISIBLE else View.GONE
                    binding.btnCrear.isEnabled = !guardando
                    binding.btnCrear.text = getString(if (guardando) R.string.perfil_inicial_creando else R.string.perfil_inicial_crear)
                    when (e) {
                        EstadoPerfilInicial.Creado -> {
                            // Romeo celebra la primera entrada a Inicio, una sola vez (0031): MainActivity lo muestra y borra la marca
                            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.let {
                                getSharedPreferences("romeo_prefs", MODE_PRIVATE).edit().putString("bienvenida_pendiente", it).apply()
                            }
                            startActivity(Intent(this@PerfilInicialActivity, MainActivity::class.java))
                            finish()
                        }
                        EstadoPerfilInicial.Rechazado -> { mostrarMensaje(getString(R.string.perfil_inicial_rechazado)); viewModel.mensajeVisto() }
                        EstadoPerfilInicial.SinRed -> { mostrarMensaje(getString(R.string.perfil_inicial_sin_red)); viewModel.mensajeVisto() }
                        EstadoPerfilInicial.SinSesion -> salir()
                        else -> Unit
                    }
                }
            }
        }
    }

    private fun mostrarMensaje(texto: String) {
        binding.tvMensaje.text = texto
        binding.tvMensaje.visibility = View.VISIBLE
    }

    private fun hayRed(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** El texto completo vive en la página publicada (única fuente): se abre en el navegador, sin WebView. */
    private fun abrirAviso() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Enlaces.POLITICA_PRIVACIDAD)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.perfil_inicial_enlace_error, Toast.LENGTH_LONG).show()
        }
    }

    /** Cierra la sesión (Firebase y Credential Manager) y vuelve a la bienvenida. No deja ni perfil ni DNI. */
    private fun salir() {
        IngresoGoogle.cerrarSesion(this)
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    // ───────────── Obligatoria de la 024: también aquí, para que no se esquive con una sesión a medio perfil ─────────────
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
        actualizacion.alVolverDeAjustes()
        actualizacion.comprobarAlAbrir()
        val o = actualizacion.oferta.value
        if (o.oferta == Oferta.OBLIGATORIA && o.info != null) {
            ActualizacionDialogFragment.sincronizar(supportFragmentManager, actualizacion, o.oferta, o.info)
        }
    }
}
