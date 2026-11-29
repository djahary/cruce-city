package com.mypk2.myapplication.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Confirmación antes de una acción que no se puede deshacer (eliminar, rechazar, quitar un rol).
 * Siempre nombra lo que se va a afectar: pasa el nombre en `titulo` ("¿Eliminar «Arroz»?") y la consecuencia en `mensaje`.
 * Botón de peligro (`DangerButton`) + "Cancelar"; ambos con alto mínimo de 48 dp.
 */
@Composable
fun ConfirmarDialog(
    titulo: String,
    mensaje: String,
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit,
    textoConfirmar: String = "Eliminar",
    /** `true` (por defecto) = botón rojo de acción destructiva; `false` = botón principal (p. ej. «Aprobar»). */
    peligro: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = { Text(mensaje, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { if (peligro) DangerButton(textoConfirmar, onClick = onConfirmar) else PrimaryButton(textoConfirmar, onClick = onConfirmar) },
        dismissButton = { SecondaryButton("Cancelar", onClick = onCancelar) }
    )
}

/** Acción pendiente de confirmar: qué preguntar y qué hacer si el usuario acepta. */
class Confirmacion(
    val titulo: String,
    val mensaje: String,
    val textoConfirmar: String = "Eliminar",
    /** `false` para acciones que no destruyen nada (p. ej. «Aprobar»): el botón sale en el color principal. */
    val peligro: Boolean = true,
    val accion: () -> Unit,
)

/** Muestra el diálogo de la [Confirmacion] pendiente (si hay una) y la limpia al aceptar o cancelar. */
@Composable
fun ConfirmarPendiente(pendiente: Confirmacion?, onLimpiar: () -> Unit) {
    if (pendiente == null) return
    ConfirmarDialog(
        titulo = pendiente.titulo,
        mensaje = pendiente.mensaje,
        textoConfirmar = pendiente.textoConfirmar,
        peligro = pendiente.peligro,
        onConfirmar = { pendiente.accion(); onLimpiar() },
        onCancelar = onLimpiar
    )
}
