package com.cruceelmilagro.app.ui.components

import android.content.Context
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import com.cruceelmilagro.app.R

/**
 * Diálogo breve de éxito con Romeo celebrando (0031, punto 6): para donde no hay una pantalla de éxito (pedido confirmado, perfil creado).
 * No es una pantalla nueva: se cierra con el botón o tocando fuera, y [alCerrar] siempre se llama una vez.
 */
object RomeoDialogo {
    fun exito(
        contexto: Context,
        @StringRes titulo: Int,
        @StringRes mensaje: Int,
        @StringRes boton: Int = R.string.romeo_boton_entendido,
        mensajeArgs: Array<Any> = emptyArray(),
        alCerrar: () -> Unit = {}
    ): AlertDialog {
        val vista = LayoutInflater.from(contexto).inflate(R.layout.dialog_romeo, null)
        RomeoUi.decorativo(vista.findViewById<ImageView>(R.id.ivRomeoDialogo))
        vista.findViewById<TextView>(R.id.tvRomeoTitulo).setText(titulo)
        vista.findViewById<TextView>(R.id.tvRomeoMensaje).text = contexto.getString(mensaje, *mensajeArgs)
        var avisado = false
        val cerrar = { if (!avisado) { avisado = true; alCerrar() } }
        val dialogo = androidx.appcompat.app.AlertDialog.Builder(contexto)
            .setView(vista)
            .setPositiveButton(boton) { d, _ -> d.dismiss() }
            .setOnDismissListener { cerrar() }
            .create()
        dialogo.show()
        RomeoUi.saludar(vista.findViewById(R.id.ivRomeoDialogo))
        return dialogo
    }
}
