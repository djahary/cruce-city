package com.cruceelmilagro.app.ui.reportes

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.reportes.Categoria
import com.cruceelmilagro.app.data.reportes.ReporteLogica
import com.cruceelmilagro.app.data.reportes.ResultadoEnvio
import com.cruceelmilagro.app.data.reportes.ResultadoTexto
import com.cruceelmilagro.app.databinding.FragmentReportarProblemaBinding
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date

/** Texto de la categoría en español (las etiquetas viven en `strings.xml`, prefijo `reporte_categoria_`). */
fun Categoria.textoRes(): Int = when (this) {
    Categoria.INSTALACION_ACTUALIZACION -> R.string.reporte_categoria_instalacion_actualizacion
    Categoria.INICIAR_SESION -> R.string.reporte_categoria_iniciar_sesion
    Categoria.MEMBRESIA -> R.string.reporte_categoria_membresia
    Categoria.TIENDA -> R.string.reporte_categoria_tienda
    Categoria.ITAXI -> R.string.reporte_categoria_itaxi
    Categoria.COMUNIDAD -> R.string.reporte_categoria_comunidad
    Categoria.OTRA -> R.string.reporte_categoria_otra
}

/** «Reportar un problema» (spec 025 R3): categoría, descripción (10–500, sin teléfonos ni correos), captura opcional y envío. */
@AndroidEntryPoint
class ReportarProblemaFragment : Fragment() {

    private var _binding: FragmentReportarProblemaBinding? = null
    private val binding get() = _binding!!
    private val vm: ReportarProblemaViewModel by viewModels()

    private val elegirCaptura = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.adjuntar(uri)
    }

    private val chipPorCategoria = mutableMapOf<Categoria, Chip>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentReportarProblemaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        for (c in Categoria.values()) {
            val chip = layoutInflater.inflate(R.layout.item_chip_categoria, binding.cgCategoria, false) as Chip
            chip.id = View.generateViewId()
            chip.setText(c.textoRes())
            chip.setOnCheckedChangeListener { _, marcado ->
                if (marcado) vm.elegirCategoria(c) else if (vm.ui.value.categoria == c) vm.elegirCategoria(null)
            }
            binding.cgCategoria.addView(chip)
            chipPorCategoria[c] = chip
        }

        binding.etDescripcion.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = vm.escribir(s?.toString().orEmpty())
        })
        binding.btnCaptura.setOnClickListener { elegirCaptura.launch("image/*") }
        binding.btnQuitarCaptura.setOnClickListener { vm.quitarCaptura() }
        binding.btnEnviar.setOnClickListener { vm.enviar() }
        binding.btnVerMis.setOnClickListener {
            findNavController().navigate(
                R.id.misReportesFragment, null,
                navOptions { popUpTo(R.id.reportarProblemaFragment) { inclusive = true } }
            )
        }
        binding.btnListo.setOnClickListener { findNavController().navigateUp() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.ui.collect(::pintar) }
        }
    }

    private fun pintar(u: UiReportar) {
        binding.llFormulario.visibility = if (u.enviado) View.GONE else View.VISIBLE
        binding.llExito.visibility = if (u.enviado) View.VISIBLE else View.GONE

        // Categoría marcada (solo se toca si cambió, para no disparar el oyente en bucle)
        chipPorCategoria.forEach { (c, chip) -> if (chip.isChecked != (u.categoria == c)) chip.isChecked = u.categoria == c }
        binding.tvErrorCategoria.visibility = if (u.errorCategoria) View.VISIBLE else View.GONE

        if (binding.etDescripcion.text?.toString() != u.descripcion) binding.etDescripcion.setText(u.descripcion)
        binding.tilDescripcion.error = when (u.errorTexto) {
            ResultadoTexto.MUY_CORTA -> getString(R.string.reporte_error_corta)
            ResultadoTexto.MUY_LARGA -> getString(R.string.reporte_error_larga)
            ResultadoTexto.CONTACTO_PERSONAL -> getString(R.string.reporte_error_contacto)
            ResultadoTexto.OK, null -> null
        }

        val conCaptura = u.captura != null
        binding.ivCaptura.visibility = if (conCaptura) View.VISIBLE else View.GONE
        binding.btnQuitarCaptura.visibility = if (conCaptura) View.VISIBLE else View.GONE
        if (conCaptura) ImageHelper.loadImage(binding.ivCaptura, u.captura)
        binding.tvAvisoCaptura.visibility = if (u.avisoCaptura) View.VISIBLE else View.GONE

        binding.tvSeEnviara.text = ReporteLogica.textoSeEnviara(u.datos)

        val mensaje = mensajeDe(u.resultado)
        binding.tvResultado.text = mensaje
        binding.tvResultado.visibility = if (mensaje != null) View.VISIBLE else View.GONE

        binding.pbEnviando.visibility = if (u.enviando) View.VISIBLE else View.GONE
        binding.btnEnviar.isEnabled = !u.enviando
        binding.btnEnviar.text = getString(if (u.enviando) R.string.reporte_enviando else R.string.reporte_boton_enviar)
        binding.btnCaptura.isEnabled = !u.enviando
    }

    private fun mensajeDe(r: ResultadoEnvio?): String? = when (r) {
        null, ResultadoEnvio.Enviado -> null
        ResultadoEnvio.SinRed -> getString(R.string.reporte_error_sin_red)
        is ResultadoEnvio.Espera -> getString(R.string.reporte_error_espera, r.minutos)
        is ResultadoEnvio.LlenoHasta -> getString(R.string.reporte_error_lleno, horaDeDesbloqueo(r.hastaMs))
        is ResultadoEnvio.Invalido -> null            // ya se muestra junto al campo
        ResultadoEnvio.SinNombre -> getString(R.string.reporte_error_sin_nombre)
        ResultadoEnvio.Rechazado -> getString(R.string.reporte_error_rechazado)
        ResultadoEnvio.SinConfirmar -> getString(R.string.reporte_error_sin_confirmar)
        ResultadoEnvio.Error -> getString(R.string.reporte_error_general)
    }

    /** «después de las 3:40 p. m.» o «mañana, después de las 3:40 p. m.», en la hora del teléfono (`desde + 24 h`). */
    private fun horaDeDesbloqueo(ms: Long): String {
        val hora = android.text.format.DateFormat.getTimeFormat(requireContext()).format(Date(ms))
        val hoy = Calendar.getInstance()
        val d = Calendar.getInstance().apply { timeInMillis = ms }
        val mismoDia = hoy.get(Calendar.YEAR) == d.get(Calendar.YEAR) && hoy.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)
        return getString(if (mismoDia) R.string.reporte_desbloqueo_hoy else R.string.reporte_desbloqueo_manana, hora)
    }

    override fun onDestroyView() {
        chipPorCategoria.clear()
        _binding = null
        super.onDestroyView()
    }
}
