package com.cruceelmilagro.app.ui.solicitudes

import android.app.Dialog
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.solicitudes.DireccionRepository
import com.cruceelmilagro.app.data.solicitudes.TipoSolicitud
import com.cruceelmilagro.app.databinding.IncludeDireccionBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * «Completar la dirección» (spec 027): para una solicitud **antigua** sin `documentos/direccion` (se crea) o con una dirección aún sin
 * verificar (se corrige). Solo los dos campos; la casilla de consentimiento ya se aceptó al enviar la solicitud.
 * Avisa con el resultado [RESULTADO] cuando se guardó, para que la pantalla de abajo se actualice.
 */
class CompletarDireccionDialogFragment : DialogFragment() {

    private var _form: DireccionForm? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val tipo = TipoSolicitud.valueOf(requireArguments().getString(ARG_TIPO)!!)
        val existe = requireArguments().getBoolean(ARG_EXISTE)
        val vista = IncludeDireccionBinding.inflate(LayoutInflater.from(requireContext()))
        val form = DireccionForm(vista, requireContext())
        _form = form
        form.configurar(
            if (tipo == TipoSolicitud.VENDEDOR) R.string.solicitud_direccion_rotulo_vendedor else R.string.solicitud_direccion_rotulo_chofer,
            conConsentimiento = null
        )
        // Al girar, los campos conservan lo escrito; solo se prellena la primera vez
        if (savedInstanceState == null) form.poner(requireArguments().getString(ARG_DIRECCION).orEmpty(), requireArguments().getString(ARG_REFERENCIA).orEmpty())

        val dialogo = AlertDialog.Builder(requireContext())
            .setTitle(R.string.solicitud_direccion_editar)
            .setView(vista.root)
            .setPositiveButton(R.string.solicitud_direccion_guardar, null)   // se engancha abajo para no cerrar con un error
            .setNegativeButton(R.string.solicitud_direccion_cancelar, null)
            .create()
        dialogo.setOnShowListener {
            val boton = dialogo.getButton(AlertDialog.BUTTON_POSITIVE)
            boton.setOnClickListener { guardar(tipo, existe, form, boton) }
        }
        return dialogo
    }

    private fun guardar(tipo: TipoSolicitud, existe: Boolean, form: DireccionForm, boton: android.widget.Button) {
        if (!form.validar()) return
        if (!hayRed()) {
            Toast.makeText(requireContext(), R.string.solicitud_direccion_sin_red, Toast.LENGTH_LONG).show()
            return
        }
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        boton.isEnabled = false
        val contexto = requireContext().applicationContext
        lifecycleScope.launch {
            try {
                DireccionRepository(FirebaseFirestore.getInstance()).guardar(tipo, uid, form.direccion, form.referencia, existe)
                Toast.makeText(contexto, R.string.solicitud_direccion_guardada, Toast.LENGTH_SHORT).show()
                parentFragmentManager.setFragmentResult(RESULTADO, bundleOf())
                dismissAllowingStateLoss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                boton.isEnabled = true
                Toast.makeText(contexto, R.string.solicitud_direccion_error_guardar, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun hayRed(): Boolean {
        val cm = requireContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _form = null
    }

    companion object {
        const val RESULTADO = "direccion_guardada"
        private const val TAG = "CompletarDireccion"
        private const val ARG_TIPO = "tipo"
        private const val ARG_EXISTE = "existe"
        private const val ARG_DIRECCION = "direccion"
        private const val ARG_REFERENCIA = "referencia"

        fun mostrar(fm: androidx.fragment.app.FragmentManager, tipo: TipoSolicitud, existe: Boolean, direccion: String, referencia: String) {
            if (fm.findFragmentByTag(TAG) != null) return
            CompletarDireccionDialogFragment().apply {
                arguments = bundleOf(ARG_TIPO to tipo.name, ARG_EXISTE to existe, ARG_DIRECCION to direccion, ARG_REFERENCIA to referencia)
            }.show(fm, TAG)
        }
    }
}
