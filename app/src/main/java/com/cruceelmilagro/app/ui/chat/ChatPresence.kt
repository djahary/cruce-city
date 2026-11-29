package com.cruceelmilagro.app.ui.chat

/**
 * Recuerda qué chat está abierto en pantalla en este momento.
 *
 * Lo usa el servicio de FCM para NO mostrar una notificación de un mensaje
 * cuyo chat ya estás viendo (en cualquier otro caso sí notifica y abre el chat).
 */
object ChatPresence {
    @Volatile
    var currentChatId: String? = null
}
