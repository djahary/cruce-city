package com.cruceelmilagro.app.ui.membresia

import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.drawToBitmap
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.data.membresia.MembresiaLogica
import com.cruceelmilagro.app.data.membresia.PagoMembresia
import com.cruceelmilagro.app.data.membresia.RolMembresia
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.Locale

/**
 * Recibo `R-000123` de un pago aprobado (spec 023 T3.4): N.º, fecha, nombre, rol, periodo (desde–hasta), monto, código, operación,
 * beneficiario y el texto «Constancia interna». Se comparte como imagen. No hay ningún campo ni mención de comprobante SUNAT.
 */
class ReciboDialogFragment : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val a = requireArguments()
        val vista = layoutInflater.inflate(R.layout.dialog_recibo, null)

        val numero = MembresiaLogica.reciboTexto(a.getLong("recibo"))
        val rol = if (a.getString("rol") == RolMembresia.TAXI.id) "iTaxi" else "Tienda"
        val desde = a.getLong("desde"); val hasta = a.getLong("hasta"); val aprobado = a.getLong("aprobado")
        val periodo = if (desde > 0 && hasta > 0) "${MembresiaLogica.fechaConAnio(desde)} al ${MembresiaLogica.fechaConAnio(hasta)}" else "—"
        val filas = listOf(
            "Fecha" to (if (aprobado > 0) MembresiaLogica.fechaConAnio(aprobado) else "—"),
            "Nombre" to a.getString("nombre").orEmpty(),
            "Membresía" to rol,
            "Periodo" to periodo,
            "Código" to a.getString("codigo").orEmpty(),
            "Operación" to a.getString("operacion").orEmpty(),
            "Beneficiario" to a.getString("beneficiario").orEmpty().ifBlank { "—" }
        ).joinToString("\n") { "${it.first}: ${it.second}" }

        vista.findViewById<TextView>(R.id.tvReciboNumero).text = numero
        vista.findViewById<TextView>(R.id.tvReciboMonto).text = String.format(Locale.US, "S/ %.2f", a.getDouble("monto"))
        vista.findViewById<TextView>(R.id.tvReciboFilas).text = filas

        val dialogo = MaterialAlertDialogBuilder(requireContext()).setView(vista).create()
        vista.findViewById<Button>(R.id.btnReciboCerrar).setOnClickListener { dismiss() }
        vista.findViewById<Button>(R.id.btnReciboCompartir).setOnClickListener {
            compartir(vista.findViewById(R.id.reciboVista), numero)
        }
        return dialogo
    }

    /** Dibuja el recibo como imagen y abre el menú de compartir. */
    private fun compartir(vista: android.view.View, numero: String) {
        try {
            val bitmap: Bitmap = vista.drawToBitmap()
            val carpeta = File(requireContext().cacheDir, "recibos").apply { mkdirs() }
            val archivo = File(carpeta, "recibo_$numero.png")
            archivo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(requireContext(), "com.cruceelmilagro.app.fileprovider", archivo)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "Recibo $numero · Cruce City")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Compartir recibo"))
        } catch (e: Exception) {
            Toast.makeText(context, "No se pudo compartir el recibo", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        fun mostrar(fm: FragmentManager, p: PagoMembresia) {
            ReciboDialogFragment().apply {
                arguments = Bundle().apply {
                    putLong("recibo", p.reciboNumero ?: 0L)
                    putString("rol", p.rol.id)
                    putString("nombre", p.nombre)
                    putString("codigo", p.codigo)
                    putString("operacion", p.operacion)
                    putString("beneficiario", p.beneficiario)
                    putDouble("monto", p.monto)
                    putLong("desde", p.periodoDesdeMs ?: 0L)
                    putLong("hasta", p.periodoHastaMs ?: 0L)
                    putLong("aprobado", p.aprobadoEnMs ?: 0L)
                }
            }.show(fm, "recibo")
        }
    }
}
