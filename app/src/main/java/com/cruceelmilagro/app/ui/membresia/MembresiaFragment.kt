package com.cruceelmilagro.app.ui.membresia

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.membresia.MembresiaLogica
import com.cruceelmilagro.app.data.membresia.MembresiaRepository
import com.cruceelmilagro.app.data.membresia.PagoMembresia
import com.cruceelmilagro.app.data.membresia.RolMembresia
import com.cruceelmilagro.app.data.membresia.TipoEstado
import com.cruceelmilagro.app.databinding.FragmentMembresiaBinding
import com.cruceelmilagro.app.utils.ImageHelper
import com.cruceelmilagro.app.utils.cruceColor
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

/**
 * Membresía de un rol (spec 023 T3.3): estado y fecha siempre visibles, **Renovar** con código `CC-XXXXX`, QR de Yape (sin número),
 * número de operación de 8 dígitos (texto) y captura (≤ 300 000 caracteres, base64 sin prefijo `data:`), y el historial de pagos
 * con sus estados Pendiente / Rechazado (motivo y Reenviar) / Aprobado (recibo). Argumentos: `rol` («tienda» o «taxi») y `renovar`.
 */
@AndroidEntryPoint
class MembresiaFragment : Fragment() {

    private var _binding: FragmentMembresiaBinding? = null
    private val binding get() = _binding!!

    @Inject lateinit var membresia: MembresiaRepository
    @Inject lateinit var db: FirebaseFirestore
    @Inject lateinit var auth: FirebaseAuth

    private val rol: RolMembresia by lazy {
        if (arguments?.getString("rol") == RolMembresia.TAXI.id) RolMembresia.TAXI else RolMembresia.TIENDA
    }

    private lateinit var adapter: PagosAdapter
    private var registroPagos: ListenerRegistration? = null
    private var pagos: List<PagoMembresia> = emptyList()

    /** Captura elegida (base64 sin prefijo) y, si se reenvía un pago rechazado, la operación que se reenvía. */
    private var capturaBase64: String? = null
    private var reenviando: PagoMembresia? = null
    private var codigoActual: String = ""
    private var enviando = false

    private val elegirCaptura = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) procesarCaptura(uri)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMembresiaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        adapter = PagosAdapter(
            alReenviar = { iniciarReenvio(it) },
            alVerRecibo = { ReciboDialogFragment.mostrar(childFragmentManager, it) }
        )
        binding.rvPagos.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPagos.adapter = adapter
        binding.estadosPagos.contenido = binding.rvPagos
        binding.estadosPagos.filasEsqueleto(2)
        binding.estadosPagos.alReintentar = { escucharPagos() }

        codigoActual = codigoGuardado()
        binding.tvCodigo.text = "Código: $codigoActual"
        binding.btnCopiarCodigo.setOnClickListener {
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Código de membresía", codigoActual))
            Toast.makeText(context, "Código copiado", Toast.LENGTH_SHORT).show()
        }
        binding.btnCaptura.setOnClickListener { elegirCaptura.launch("image/*") }
        binding.btnEnviarPago.setOnClickListener { enviar() }
        binding.etOperacion.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                binding.tilOperacion.error = null
                binding.tvErrorPago.visibility = View.GONE
            }
        })

        viewLifecycleOwner.lifecycleScope.launch {
            membresia.estado(rol).collect { estado ->
                if (_binding == null) return@collect
                binding.cardMembresia.mostrar(estado, conBotones = false)
                // Sin cobro por ahora no hay nada que renovar
                actualizarFormulario(renovable = estado != null && estado.tipo != TipoEstado.SIN_COBRO)
            }
        }
        cargarDatosDeCobro()
        escucharPagos()
        if (arguments?.getBoolean("renovar") == true) {
            binding.scroll.post { binding.scroll.smoothScrollTo(0, binding.llRenovar.top) }
        }
    }

    // ───────────── Código de referencia (uno por intento; se conserva hasta que se envía el pago) ─────────────
    private fun clavePrefs() = "codigo_${auth.currentUser?.uid}_${rol.id}"

    private fun codigoGuardado(): String {
        val prefs = requireContext().getSharedPreferences("membresia_prefs", Context.MODE_PRIVATE)
        val guardado = prefs.getString(clavePrefs(), null)
        if (guardado != null) return guardado
        val nuevo = MembresiaLogica.codigoNuevo()
        prefs.edit().putString(clavePrefs(), nuevo).apply()
        return nuevo
    }

    private fun renovarCodigo() {
        requireContext().getSharedPreferences("membresia_prefs", Context.MODE_PRIVATE).edit().remove(clavePrefs()).apply()
        codigoActual = codigoGuardado()
        binding.tvCodigo.text = "Código: $codigoActual"
    }

    // ───────────── Datos de cobro: QR y beneficiario (membresia_cobro/actual) ─────────────
    private fun cargarDatosDeCobro() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val doc = db.collection("membresia_cobro").document("actual").get().await()
                if (_binding == null) return@launch
                if (!doc.exists()) {
                    binding.tvCobroError.text = "El administrador aún no ha configurado el pago. Inténtalo más tarde."
                    binding.tvCobroError.visibility = View.VISIBLE
                    return@launch
                }
                binding.tvCobroError.visibility = View.GONE
                val qr = doc.getString("qrYape").orEmpty()
                if (qr.isNotBlank()) {
                    ImageHelper.loadImage(binding.ivQr, qr)   // acepta base64 con o sin prefijo data:
                    binding.ivQr.visibility = View.VISIBLE
                }
                val beneficiario = doc.getString("beneficiario").orEmpty()
                binding.tvBeneficiario.text = if (beneficiario.isNotBlank()) "Beneficiario: $beneficiario" else ""
                val instr = doc.getString("instrucciones").orEmpty()
                binding.tvInstrucciones.text = instr
                binding.tvInstrucciones.visibility = if (instr.isNotBlank()) View.VISIBLE else View.GONE
            } catch (e: Exception) {
                if (_binding == null) return@launch
                binding.tvCobroError.visibility = View.VISIBLE
            }
        }
    }

    // ───────────── Historial de pagos del usuario ─────────────
    private fun escucharPagos() {
        val uid = auth.currentUser?.uid ?: return
        registroPagos?.remove()
        binding.estadosPagos.cargando()
        registroPagos = db.collection("membresia_pagos").whereEqualTo("uid", uid)
            .addSnapshotListener { snap, err ->
                if (_binding == null) return@addSnapshotListener
                if (err != null || snap == null) {
                    binding.estadosPagos.error("No pudimos cargar tus pagos")
                    return@addSnapshotListener
                }
                pagos = snap.documents.mapNotNull { PagoMembresia.desde(it) }
                    .filter { it.rol == rol }
                    .sortedByDescending { it.creadoEnMs }
                adapter.submitList(pagos)
                if (pagos.isEmpty()) {
                    binding.estadosPagos.vacio("Aún no tienes pagos", "Cuando pagues tu membresía, aquí verás el estado y tu recibo.")
                } else {
                    binding.estadosPagos.conDatos()
                }
                actualizarFormulario(null)
            }
    }

    private var renovableUltimo = false

    /** Muestra el formulario de Renovar (o el aviso de pago en revisión). `renovable == null` = recalcular con el último valor. */
    private fun actualizarFormulario(renovable: Boolean?) {
        if (_binding == null) return
        if (renovable != null) renovableUltimo = renovable
        val hayPendiente = pagos.any { it.pendiente && reenviando == null }
        binding.llRenovar.visibility = if (renovableUltimo && !hayPendiente) View.VISIBLE else View.GONE
        binding.tvEnRevision.visibility = if (renovableUltimo && hayPendiente) View.VISIBLE else View.GONE
    }

    // ───────────── Reenviar un pago rechazado (misma operación; cambian estado, captura y creadoEn) ─────────────
    private fun iniciarReenvio(p: PagoMembresia) {
        reenviando = p
        capturaBase64 = null
        binding.ivCaptura.visibility = View.GONE
        binding.etOperacion.setText(p.operacion)
        binding.etOperacion.isEnabled = false
        binding.tvCodigo.text = "Código: ${p.codigo}"
        binding.tvRenovarTitulo.text = "Reenviar pago"
        binding.btnEnviarPago.text = "Reenviar pago"
        actualizarFormulario(null)
        binding.scroll.post { binding.scroll.smoothScrollTo(0, binding.llRenovar.top) }
    }

    private fun terminarReenvio() {
        reenviando = null
        binding.etOperacion.isEnabled = true
        binding.etOperacion.setText("")
        binding.tvRenovarTitulo.text = "Renovar membresía"
        binding.btnEnviarPago.text = "Enviar pago"
        binding.tvCodigo.text = "Código: $codigoActual"
    }

    // ───────────── Captura ─────────────
    private fun procesarCaptura(uri: Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val b64 = withContext(Dispatchers.IO) { ImageHelper.uriToBase64(requireContext(), uri) }
            if (_binding == null) return@launch
            if (b64 == null) {
                mostrarError("No se pudo procesar la imagen. Prueba con otra captura.")
                return@launch
            }
            capturaBase64 = b64      // base64 sin prefijo data: y dentro del tope MAX_BASE64_CHARS
            ImageHelper.loadImage(binding.ivCaptura, b64)
            binding.ivCaptura.visibility = View.VISIBLE
            binding.tvErrorPago.visibility = View.GONE
        }
    }

    private fun mostrarError(texto: String) {
        binding.tvErrorPago.text = texto
        binding.tvErrorPago.visibility = View.VISIBLE
    }

    // ───────────── Enviar ─────────────
    private fun enviar() {
        if (enviando) return
        val uid = auth.currentUser?.uid ?: return
        val captura = capturaBase64
        val reenvio = reenviando
        val operacion = reenvio?.operacion ?: binding.etOperacion.text.toString().trim()

        if (!MembresiaLogica.operacionValida(operacion)) {
            binding.tilOperacion.error = "Escribe exactamente 8 dígitos, tal como sale en tu constancia de Yape"
            return
        }
        if (captura == null) {
            mostrarError("Adjunta la captura de la constancia de Yape.")
            return
        }
        val config = membresia.config.value
        val perfil = membresia.perfil.value
        if (config == null || perfil == null) {
            mostrarError("Aún no se cargan los datos de la membresía. Inténtalo en unos segundos.")
            return
        }

        enviando = true
        binding.btnEnviarPago.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val ref = db.collection("membresia_pagos").document(operacion)
                if (reenvio != null) {
                    // Reenvío tras rechazo: solo cambian estado, captura y creadoEn
                    ref.update(mapOf("estado" to "Pendiente", "captura" to captura, "creadoEn" to FieldValue.serverTimestamp())).await()
                } else {
                    ref.set(
                        mapOf(
                            "uid" to uid,
                            "nombre" to perfil.nombre,
                            "rol" to rol.id,
                            "codigo" to codigoActual,
                            "monto" to config.precio(rol),
                            "operacion" to operacion,
                            "captura" to captura,
                            "estado" to "Pendiente",
                            "creadoEn" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                if (_binding == null) return@launch
                capturaBase64 = null
                binding.ivCaptura.visibility = View.GONE
                if (reenvio != null) terminarReenvio() else {
                    renovarCodigo()
                    binding.etOperacion.setText("")
                }
                Toast.makeText(context, "Pago enviado. El administrador lo revisará.", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                if (_binding == null) return@launch
                // Las reglas rechazan una operación ya usada (por ti o por otra persona), un monto que ya no es el vigente, etc.
                mostrarError(
                    "No pudimos registrar el pago. Revisa que el número de operación sea el de TU constancia y que no se haya usado antes. " +
                        "Si el precio cambió, vuelve a abrir esta pantalla."
                )
            } finally {
                enviando = false
                if (_binding != null) binding.btnEnviarPago.isEnabled = true
            }
        }
    }

    override fun onDestroyView() {
        registroPagos?.remove()
        registroPagos = null
        super.onDestroyView()
        _binding = null
    }

    // ───────────── Adaptador del historial ─────────────
    private class PagosAdapter(
        private val alReenviar: (PagoMembresia) -> Unit,
        private val alVerRecibo: (PagoMembresia) -> Unit
    ) : RecyclerView.Adapter<PagosAdapter.VH>() {

        private var items: List<PagoMembresia> = emptyList()

        fun submitList(nuevos: List<PagoMembresia>) {
            items = nuevos
            notifyDataSetChanged()
        }

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val monto: TextView = v.findViewById(R.id.tvPagoMonto)
            val estado: TextView = v.findViewById(R.id.tvPagoEstado)
            val detalle: TextView = v.findViewById(R.id.tvPagoDetalle)
            val motivo: TextView = v.findViewById(R.id.tvPagoMotivo)
            val accion: Button = v.findViewById(R.id.btnPagoAccion)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_membresia_pago, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val p = items[position]
            val ctx = h.itemView.context
            h.monto.text = String.format(Locale.US, "S/ %.2f · %s", p.monto, if (p.rol == RolMembresia.TIENDA) "tienda" else "iTaxi")
            h.estado.text = when {
                p.aprobado -> "Aprobado"
                p.rechazado -> "Rechazado"
                else -> "Pendiente"
            }
            val color = when {
                p.aprobado -> R.color.cruce_success
                p.rechazado -> R.color.cruce_error
                else -> R.color.cruce_warning
            }
            h.estado.setTextColor(ctx.cruceColor(color))
            val fecha = if (p.creadoEnMs > 0) MembresiaLogica.fechaCorta(p.creadoEnMs) else "enviando…"
            h.detalle.text = "Operación ${p.operacion} · código ${p.codigo} · $fecha" +
                (p.reciboTexto?.let { " · $it" } ?: "")
            h.motivo.visibility = if (p.rechazado && p.motivo.isNotBlank()) View.VISIBLE else View.GONE
            h.motivo.text = "Motivo: ${p.motivo}"
            when {
                p.rechazado -> {
                    h.accion.visibility = View.VISIBLE
                    h.accion.text = "Reenviar con otra captura"
                    h.accion.setOnClickListener { alReenviar(p) }
                }
                p.aprobado -> {
                    h.accion.visibility = View.VISIBLE
                    h.accion.text = "Ver recibo ${p.reciboTexto ?: ""}".trim()
                    h.accion.setOnClickListener { alVerRecibo(p) }
                }
                else -> h.accion.visibility = View.GONE
            }
        }
    }
}
