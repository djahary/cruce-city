package com.cruceelmilagro.app.ui.chat

/**
 * Unified message model for the chat.
 * type = "message"  -> regular text bubble
 * type = "order"    -> interactive order card with status buttons
 */
@androidx.annotation.Keep  // Firestore lo lee/escribe por reflexión: R8 no debe quitarle el constructor sin argumentos ni los miembros (ver proguard-rules.pro y ClasesDeFirestoreTest)
data class MessageModel(
    val senderId: String = "",
    val text: String = "",
    val timestamp: Long = 0L,
    val type: String = "message",       // "message" | "order"
    // Order-specific fields (only used when type == "order")
    val orderId: String = "",
    val orderStatus: String = "",       // "pendiente" | "enviado" | "completado" | "cancelado"
    val orderProductName: String = "",
    val orderTotal: Double = 0.0,
    val orderBuyerUid: String = "",
    val orderSellerUid: String = "",
    val messageId: String = "",
    // Quoted community post fields for direct chat replies
    val quotedPostId: String = "",
    val quotedPostContent: String = "",
    val quotedPostAuthorName: String = "",
    val quotedPostImageUrl: String = "",
    val quotedPostType: String = "",
    // New fields for media and reactions
    val fileData: String = "",          // Base64 encoded file content
    val fileName: String = "",          // For documents
    val fileDuration: Long = 0L,        // For audio messages
    val reactions: Map<String, String> = emptyMap(), // Map of userId to reaction string (emoji)
    // UIDs que eliminaron este mensaje SOLO para ellos (no se borra para el otro).
    val deletedFor: List<String> = emptyList()
)
