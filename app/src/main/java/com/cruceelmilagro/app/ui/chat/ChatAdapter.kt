package com.cruceelmilagro.app.ui.chat

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.ItemChatMessageSentBinding
import com.cruceelmilagro.app.databinding.ItemChatMessageReceivedBinding
import com.cruceelmilagro.app.databinding.ItemChatOrderCardBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatAdapter(
    private var messages: List<MessageModel>,
    private val currentUserId: String,
    private val onOrderAction: (MessageModel, String) -> Unit,   // (message, action)
    private val onReactionClick: (MessageModel, String) -> Unit, // (message, emoji)
    private val onMediaClick: (MessageModel) -> Unit,
    private val onDeleteForMe: (MessageModel) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        const val TYPE_SENT     = 1
        const val TYPE_RECEIVED = 2
        const val TYPE_ORDER    = 3

        // order actions
        const val ACTION_ENVIADO   = "enviado"
        const val ACTION_COMPLETADO = "completado"
        const val ACTION_CANCELADO  = "cancelado"
    }

    private var mediaPlayer: android.media.MediaPlayer? = null
    private var playingMessageId: String? = null
    private val playbackHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var playbackRunnable: Runnable? = null
    private var recyclerView: RecyclerView? = null

    // Marca de tiempo hasta la cual el otro usuario ya leyó (para las palomitas).
    var peerSeenAt: Long = 0L
        set(value) { if (value != field) { field = value; notifyDataSetChanged() } }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        this.recyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        stopPlayback()
        this.recyclerView = null
    }

    fun stopPlayback() {
        playbackRunnable?.let { playbackHandler.removeCallbacks(it) }
        playbackRunnable = null
        try {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        mediaPlayer = null
        
        val prevId = playingMessageId
        playingMessageId = null
        if (prevId != null) {
            val idx = messages.indexOfFirst { it.messageId == prevId }
            if (idx != -1) {
                notifyItemChanged(idx)
            }
        }
    }

    private fun playAudio(msg: MessageModel, position: Int) {
        if (position == RecyclerView.NO_POSITION) return
        
        if (playingMessageId == msg.messageId) {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    mp.pause()
                    updatePlayPauseUI(position, isPlaying = false)
                } else {
                    mp.start()
                    updatePlayPauseUI(position, isPlaying = true)
                }
            }
            return
        }

        stopPlayback()

        playingMessageId = msg.messageId
        notifyItemChanged(position)

        try {
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val context = recyclerView?.context ?: return
            val tempFile = java.io.File.createTempFile("audio_inline_", ".mp4", context.cacheDir)
            tempFile.writeBytes(bytes)

            mediaPlayer = android.media.MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
                setOnCompletionListener {
                    stopPlayback()
                    tempFile.delete()
                }
            }

            mediaPlayer?.start()
            startProgressUpdates(position, tempFile)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(recyclerView?.context, "Error al reproducir audio: ${e.message}", Toast.LENGTH_SHORT).show()
            stopPlayback()
        }
    }

    private fun updatePlayPauseUI(position: Int, isPlaying: Boolean) {
        val holder = recyclerView?.findViewHolderForAdapterPosition(position) ?: return
        val playPauseBtn = when (holder) {
            is SentVH -> holder.b.ibAudioPlayPause
            is ReceivedVH -> holder.b.ibAudioPlayPause
            else -> null
        }
        playPauseBtn?.setImageResource(
            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )
    }

    private fun startProgressUpdates(position: Int, tempFile: java.io.File) {
        playbackRunnable = object : Runnable {
            override fun run() {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying) {
                    val holder = recyclerView?.findViewHolderForAdapterPosition(position)
                    if (holder != null) {
                        val progressSb = when (holder) {
                            is SentVH -> holder.b.sbAudioProgress
                            is ReceivedVH -> holder.b.sbAudioProgress
                            else -> null
                        }
                        val timeTv = when (holder) {
                            is SentVH -> holder.b.tvAudioDuration
                            is ReceivedVH -> holder.b.tvAudioDuration
                            else -> null
                        }

                        progressSb?.max = mp.duration
                        progressSb?.progress = mp.currentPosition
                        timeTv?.text = formatDuration(mp.currentPosition.toLong()) + " / " + formatDuration(mp.duration.toLong())
                    }
                    playbackHandler.postDelayed(this, 100)
                } else if (mp == null) {
                    tempFile.delete()
                }
            }
        }
        playbackHandler.post(playbackRunnable!!)
    }

    private fun formatDuration(ms: Long): String {
        val sec = (ms / 1000) % 60
        val min = (ms / 1000) / 60
        return String.format(Locale.US, "%d:%02d", min, sec)
    }

    override fun getItemViewType(position: Int): Int {
        val msg = messages[position]
        if (msg.type == "order") return TYPE_ORDER
        return if (msg.senderId == currentUserId) TYPE_SENT else TYPE_RECEIVED
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_SENT     -> SentVH(ItemChatMessageSentBinding.inflate(inflater, parent, false))
            TYPE_RECEIVED -> ReceivedVH(ItemChatMessageReceivedBinding.inflate(inflater, parent, false))
            else          -> OrderVH(ItemChatOrderCardBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val msg = messages[position]
        when (holder) {
            is SentVH     -> holder.bind(msg)
            is ReceivedVH -> holder.bind(msg)
            is OrderVH    -> holder.bind(msg)
        }
    }

    override fun getItemCount() = messages.size

    var activeTheme: String = "default"

    fun updateData(newMessages: List<MessageModel>) {
        messages = newMessages
        notifyDataSetChanged()
    }

    fun updateTheme(theme: String) {
        activeTheme = theme
        notifyDataSetChanged()
    }

    // ─────────────── SENT ───────────────
    inner class SentVH(val b: ItemChatMessageSentBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(msg: MessageModel) {
            b.tvMessageTime.text = formatTs(msg.timestamp)

            // Estado: 1 palomita gris = enviado; 2 palomitas azules = visto.
            if (peerSeenAt > 0L && msg.timestamp <= peerSeenAt) {
                b.ivMessageStatus.setImageResource(R.drawable.ic_check_double)
                b.ivMessageStatus.setColorFilter(b.root.cruceColor(R.color.cruce_info))
            } else {
                b.ivMessageStatus.setImageResource(R.drawable.ic_check_single)
                b.ivMessageStatus.setColorFilter(b.root.cruceColor(R.color.cruce_text_secondary))
            }
            
            // Tema de chat (spec 006): solo tiñe la burbuja propia, con contenedores del sistema (texto legible en claro y oscuro)
            val tinte = when (activeTheme) {
                "sunset" -> R.color.cruce_error_container
                "forest" -> R.color.cruce_success_container
                "midnight" -> R.color.cruce_info_container
                else -> null
            }
            b.llBubbleBody.backgroundTintList = tinte?.let { android.content.res.ColorStateList.valueOf(b.root.cruceColor(it)) }

            bindQuotedPost(
                msg.quotedPostId,
                msg.quotedPostAuthorName,
                msg.quotedPostContent,
                msg.quotedPostImageUrl,
                b.llQuotedPostContainer,
                b.tvQuotedAuthor,
                b.tvQuotedContent,
                b.cvQuotedImage,
                b.ivQuotedImage
            )
            bindMediaAndReactions(
                msg = msg,
                position = adapterPosition,
                bubbleBody = b.llBubbleBody,
                textTv = b.tvMessageText,
                imageCard = b.cvMessageImage,
                imageView = b.ivMessageImage,
                videoCard = b.cvMessageVideo,
                videoThumb = b.ivMessageVideoThumbnail,
                docCard = b.cvMessageDocument,
                docNameTv = b.tvDocName,
                docSizeTv = b.tvDocSize,
                audioLayout = b.llMessageAudio,
                audioPlayPauseBtn = b.ibAudioPlayPause,
                audioProgressBar = b.sbAudioProgress,
                audioDurationTv = b.tvAudioDuration,
                reactionsContainer = b.llReactionsContainer,
                reactionsTv = b.tvReactionsText
            )
        }
    }

    // ─────────────── RECEIVED ───────────────
    inner class ReceivedVH(val b: ItemChatMessageReceivedBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(msg: MessageModel) {
            b.tvMessageTime.text = formatTs(msg.timestamp)
            
            // La burbuja recibida no cambia con el tema: usa siempre surface_variant
            b.llBubbleBody.backgroundTintList = null

            bindQuotedPost(
                msg.quotedPostId,
                msg.quotedPostAuthorName,
                msg.quotedPostContent,
                msg.quotedPostImageUrl,
                b.llQuotedPostContainer,
                b.tvQuotedAuthor,
                b.tvQuotedContent,
                b.cvQuotedImage,
                b.ivQuotedImage
            )
            bindMediaAndReactions(
                msg = msg,
                position = adapterPosition,
                bubbleBody = b.llBubbleBody,
                textTv = b.tvMessageText,
                imageCard = b.cvMessageImage,
                imageView = b.ivMessageImage,
                videoCard = b.cvMessageVideo,
                videoThumb = b.ivMessageVideoThumbnail,
                docCard = b.cvMessageDocument,
                docNameTv = b.tvDocName,
                docSizeTv = b.tvDocSize,
                audioLayout = b.llMessageAudio,
                audioPlayPauseBtn = b.ibAudioPlayPause,
                audioProgressBar = b.sbAudioProgress,
                audioDurationTv = b.tvAudioDuration,
                reactionsContainer = b.llReactionsContainer,
                reactionsTv = b.tvReactionsText
            )
        }
    }

    private fun bindQuotedPost(
        quotedPostId: String,
        quotedPostAuthor: String,
        quotedPostContent: String,
        quotedPostImageUrl: String,
        container: View,
        authorTv: android.widget.TextView,
        contentTv: android.widget.TextView,
        imageCard: View,
        imageView: android.widget.ImageView
    ) {
        if (quotedPostId.isNotEmpty()) {
            container.visibility = View.VISIBLE
            authorTv.text = quotedPostAuthor.ifBlank { "Vecino" }
            contentTv.text = quotedPostContent.ifBlank { "..." }
            
            if (quotedPostImageUrl.isNotEmpty()) {
                imageCard.visibility = View.VISIBLE
                try {
                    val context = container.context
                    if (quotedPostImageUrl.startsWith("data:image") || quotedPostImageUrl.length > 1000) {
                        val base64Image = if (quotedPostImageUrl.contains(",")) quotedPostImageUrl.substringAfter(",") else quotedPostImageUrl
                        val imageBytes = android.util.Base64.decode(base64Image, android.util.Base64.DEFAULT)
                        com.bumptech.glide.Glide.with(context)
                            .asBitmap()
                            .load(imageBytes)
                            .into(imageView)
                    } else {
                        com.bumptech.glide.Glide.with(context)
                            .load(quotedPostImageUrl)
                            .into(imageView)
                    }
                } catch (e: Exception) {
                    imageCard.visibility = View.GONE
                }
            } else {
                imageCard.visibility = View.GONE
            }
        } else {
            container.visibility = View.GONE
        }
    }

    /** Ignora los placeholders viejos ("[Foto]", etc.) para no mostrarlos como caption. */
    private fun realCaption(text: String): String {
        val t = text.trim()
        if (t == "[Foto]" || t == "[Video]" || t == "[Nota de voz]" || t.startsWith("[Documento:")) return ""
        return t
    }

    private fun bindMediaAndReactions(
        msg: MessageModel,
        position: Int,
        bubbleBody: View,
        textTv: android.widget.TextView,
        imageCard: View,
        imageView: android.widget.ImageView,
        videoCard: View,
        videoThumb: android.widget.ImageView,
        docCard: View,
        docNameTv: android.widget.TextView,
        docSizeTv: android.widget.TextView,
        audioLayout: View,
        audioPlayPauseBtn: android.widget.ImageButton,
        audioProgressBar: android.widget.SeekBar,
        audioDurationTv: android.widget.TextView,
        reactionsContainer: View,
        reactionsTv: android.widget.TextView
    ) {
        imageCard.visibility = View.GONE
        videoCard.visibility = View.GONE
        docCard.visibility = View.GONE
        audioLayout.visibility = View.GONE
        textTv.visibility = View.VISIBLE

        when (msg.type) {
            "image" -> {
                imageCard.visibility = View.VISIBLE
                com.cruceelmilagro.app.utils.ImageHelper.loadImage(imageView, msg.fileData)
                val caption = realCaption(msg.text)
                if (caption.isBlank()) {
                    textTv.visibility = View.GONE
                } else {
                    textTv.visibility = View.VISIBLE
                    textTv.text = caption
                }
                imageCard.setOnClickListener { onMediaClick(msg) }
            }
            "video" -> {
                videoCard.visibility = View.VISIBLE
                videoThumb.setImageResource(R.drawable.ic_camera) 
                videoThumb.imageTintList = android.content.res.ColorStateList.valueOf(videoThumb.cruceColor(R.color.cruce_text_secondary))
                val caption = realCaption(msg.text)
                if (caption.isBlank()) {
                    textTv.visibility = View.GONE
                } else {
                    textTv.visibility = View.VISIBLE
                    textTv.text = caption
                }
                videoCard.setOnClickListener { onMediaClick(msg) }
            }
            "document" -> {
                docCard.visibility = View.VISIBLE
                docNameTv.text = msg.fileName.ifBlank { "Archivo" }
                val sizeBytes = (msg.fileData.length * 3) / 4
                val sizeKb = sizeBytes / 1024
                docSizeTv.text = if (sizeKb > 1024) "${sizeKb/1024} MB" else "$sizeKb KB"
                val caption = realCaption(msg.text)
                if (caption.isBlank()) {
                    textTv.visibility = View.GONE
                } else {
                    textTv.visibility = View.VISIBLE
                    textTv.text = caption
                }
                docCard.setOnClickListener { onMediaClick(msg) }
            }
            "audio" -> {
                audioLayout.visibility = View.VISIBLE
                textTv.visibility = View.GONE
                
                if (msg.messageId == playingMessageId) {
                    audioPlayPauseBtn.setImageResource(android.R.drawable.ic_media_pause)
                    audioProgressBar.isEnabled = true
                    audioProgressBar.max = mediaPlayer?.duration ?: 100
                    audioProgressBar.progress = mediaPlayer?.currentPosition ?: 0
                    
                    audioProgressBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                            if (fromUser) {
                                mediaPlayer?.seekTo(progress)
                            }
                        }
                        override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                        override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
                    })
                } else {
                    audioPlayPauseBtn.setImageResource(android.R.drawable.ic_media_play)
                    audioProgressBar.isEnabled = false
                    audioProgressBar.progress = 0
                    audioProgressBar.setOnSeekBarChangeListener(null)
                    
                    val durationSec = msg.fileDuration / 1000
                    val min = durationSec / 60
                    val sec = durationSec % 60
                    audioDurationTv.text = String.format(Locale.US, "%d:%02d", min, sec)
                }
                
                audioPlayPauseBtn.setOnClickListener { playAudio(msg, position) }
                audioLayout.setOnClickListener { playAudio(msg, position) }
            }
            else -> {
                textTv.text = msg.text
            }
        }

        if (msg.reactions.isNotEmpty()) {
            reactionsContainer.visibility = View.VISIBLE
            val grouped = msg.reactions.values.groupingBy { it }.eachCount()
            val text = grouped.entries.joinToString(" ") { "${it.key} ${it.value}" }
            reactionsTv.text = text
        } else {
            reactionsContainer.visibility = View.GONE
        }

        bubbleBody.setOnLongClickListener {
            showReactionsDialog(bubbleBody, msg)
            true
        }
    }

    private fun showReactionsDialog(view: View, message: MessageModel) {
        val context = view.context
        val density = context.resources.displayMetrics.density

        // Contenedor vertical: fila de emojis arriba + "Eliminar para mí" abajo.
        val root = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            background = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.bg_reaction_dialog)
        }

        val emojiRow = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
        }
        root.addView(emojiRow)

        val emojis = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setView(root)
            .create()

        emojis.forEach { emoji ->
            val textView = android.widget.TextView(context).apply {
                nunito()
                text = emoji
                textSize = 24f
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                isClickable = true
                focusable = android.view.View.FOCUSABLE
                val outValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
                background = androidx.core.content.ContextCompat.getDrawable(context, outValue.resourceId)

                setOnClickListener {
                    dialog.dismiss()
                    onReactionClick(message, emoji)
                }
            }
            emojiRow.addView(textView)
        }

        // Separador
        root.addView(View(context).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, (1 * density).toInt()
            ).apply { topMargin = (8 * density).toInt(); bottomMargin = (4 * density).toInt() }
            setBackgroundColor(context.cruceColor(R.color.cruce_outline))
        })

        // Eliminar para mí
        val deleteRow = android.widget.TextView(context).apply {
            nunito()
            text = "🗑  Eliminar para mí"
            textSize = 15f
            setTextColor(context.cruceColor(R.color.cruce_error))
            setPadding((10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt())
            isClickable = true
            val outValue = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            background = androidx.core.content.ContextCompat.getDrawable(context, outValue.resourceId)
            setOnClickListener {
                dialog.dismiss()
                onDeleteForMe(message)
            }
        }
        root.addView(deleteRow)

        dialog.show()
    }

    // ─────────────── ORDER CARD ───────────────
    inner class OrderVH(val b: ItemChatOrderCardBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(msg: MessageModel) {
            b.tvOrderProductName.text = msg.orderProductName.ifBlank { "Pedido" }
            b.tvOrderTotal.text = "Total: S/ ${String.format(Locale.US, "%.2f", msg.orderTotal)}"
            b.tvOrderId.text = "#${msg.orderId.takeLast(6).uppercase()}"

            // Estado con texto + par relleno/texto del sistema (nunca solo color)
            val (statusLabel, colores) = when (msg.orderStatus) {
                "pendiente"  -> Pair("⏳ Pendiente",   R.color.cruce_warning to R.color.cruce_on_warning)
                "enviado"    -> Pair("🚚 Enviado",     R.color.cruce_info to R.color.cruce_on_info)
                "completado" -> Pair("✓ Completado",  R.color.cruce_success to R.color.cruce_on_success)
                "cancelado"  -> Pair("✕ Cancelado",   R.color.cruce_error to R.color.cruce_on_error)
                else         -> Pair("Pedido",         R.color.cruce_primary to R.color.cruce_on_primary)
            }
            b.chipOrderStatus.text = statusLabel
            b.chipOrderStatus.chipBackgroundColor =
                android.content.res.ColorStateList.valueOf(b.root.cruceColor(colores.first))
            b.chipOrderStatus.setTextColor(b.root.cruceColor(colores.second))

            val isSeller = currentUserId == msg.orderSellerUid
            val isBuyer  = currentUserId == msg.orderBuyerUid

            b.btnMarcarEnviado.visibility     = View.GONE
            b.btnCancelarPedido.visibility    = View.GONE
            b.btnConfirmarRecibido.visibility = View.GONE

            when (msg.orderStatus) {
                "pendiente" -> {
                    if (isSeller) {
                        b.btnMarcarEnviado.visibility  = View.VISIBLE
                        b.btnCancelarPedido.visibility = View.VISIBLE
                    }
                }
                "enviado" -> {
                    if (isBuyer) {
                        b.btnConfirmarRecibido.visibility = View.VISIBLE
                    }
                    if (isSeller) {
                        b.btnCancelarPedido.visibility = View.VISIBLE
                    }
                }
                "completado", "cancelado" -> {
                }
            }

            b.btnMarcarEnviado.setOnClickListener     { onOrderAction(msg, ACTION_ENVIADO) }
            b.btnCancelarPedido.setOnClickListener    { onOrderAction(msg, ACTION_CANCELADO) }
            b.btnConfirmarRecibido.setOnClickListener { onOrderAction(msg, ACTION_COMPLETADO) }
        }
    }

    private fun formatTs(ts: Long): String = try {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(ts))
    } catch (e: Exception) { "" }
}
