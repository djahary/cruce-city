package com.cruceelmilagro.app.ui.chat

import com.cruceelmilagro.app.utils.nunito

import com.cruceelmilagro.app.utils.cruceColor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.FragmentAllFilesBinding
import com.cruceelmilagro.app.databinding.ItemAllFilesGridBinding
import com.cruceelmilagro.app.databinding.ItemAllFilesListBinding
import com.cruceelmilagro.app.utils.ImageHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class AllFilesFragment : Fragment() {

    private var _binding: FragmentAllFilesBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    private var chatId: String = ""
    private val allMediaList = mutableListOf<MessageModel>()
    private val filteredMediaList = mutableListOf<MessageModel>()
    private lateinit var filesAdapter: FilesAdapter

    private var mediaPlayer: android.media.MediaPlayer? = null
    private var playbackProgressHandler: android.os.Handler? = null
    private var playbackRunnable: Runnable? = null
    private var audioPlayDialog: AlertDialog? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAllFilesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        chatId = arguments?.getString("chatId") ?: ""
        if (chatId.isBlank()) {
            Toast.makeText(context, "Error: Chat no especificado", Toast.LENGTH_SHORT).show()
            findNavController().popBackStack()
            return
        }

        setupUI()
        loadAllMedia()
    }

    private fun setupUI() {
        binding.btnBack.setOnClickListener {
            findNavController().popBackStack()
        }

        filesAdapter = FilesAdapter(filteredMediaList) { message ->
            handleMediaClick(message)
        }
        binding.rvFiles.adapter = filesAdapter

        // Set default layout manager
        updateLayoutManager("image")

        binding.cgFilters.setOnCheckedStateChangeListener { _, checkedIds ->
            val selectedType = when (checkedIds.firstOrNull()) {
                R.id.chipPhotos -> "image"
                R.id.chipVideos -> "video"
                R.id.chipDocs -> "document"
                R.id.chipAudios -> "audio"
                else -> "image"
            }
            updateLayoutManager(selectedType)
            filterMedia(selectedType)
        }
    }

    private fun updateLayoutManager(type: String) {
        if (type == "image" || type == "video") {
            binding.rvFiles.layoutManager = GridLayoutManager(context, 3)
        } else {
            binding.rvFiles.layoutManager = LinearLayoutManager(context)
        }
    }

    private fun loadAllMedia() {
        val currentUid = auth.currentUser?.uid ?: return
        db.collection("chats").document(chatId).get().addOnSuccessListener { chatDoc ->
            if (_binding == null) return@addOnSuccessListener
            val clearedAtMap = chatDoc.get("clearedAt") as? Map<String, Any>
            val clearedTimestamp = clearedAtMap?.get(currentUid)?.toString()?.toLongOrNull() ?: 0L

            db.collection("chats").document(chatId)
                .collection("messages")
                .get()
                .addOnSuccessListener { snapshot ->
                    if (_binding == null) return@addOnSuccessListener
                    try {
                        allMediaList.clear()
                        val files = snapshot.documents.mapNotNull { doc ->
                            doc.toObject(MessageModel::class.java)?.copy(messageId = doc.id)
                        }.filter { msg ->
                            msg.type in listOf("image", "video", "document", "audio") && msg.timestamp > clearedTimestamp
                        }
                        allMediaList.addAll(files)

                        // Default filter to "image" (Photos)
                        filterMedia("image")
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
        }
    }

    private fun filterMedia(type: String) {
        filteredMediaList.clear()
        filteredMediaList.addAll(allMediaList.filter { it.type == type }.sortedByDescending { it.timestamp })
        filesAdapter.notifyDataSetChanged()

        if (filteredMediaList.isEmpty()) {
            binding.tvNoFiles.visibility = View.VISIBLE
            binding.rvFiles.visibility = View.GONE
        } else {
            binding.tvNoFiles.visibility = View.GONE
            binding.rvFiles.visibility = View.VISIBLE
        }
    }

    private fun handleMediaClick(msg: MessageModel) {
        when (msg.type) {
            "image" -> showFullscreenImage(msg.fileData)
            "video" -> playVideoMsg(msg)
            "audio" -> playAudioMsg(msg)
            "document" -> openDocumentMsg(msg)
        }
    }

    private fun showFullscreenImage(imageData: String) {
        try {
            val context = requireContext()
            val dialog = android.app.Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
            dialog.setContentView(R.layout.dialog_fullscreen_image)

            val ivFullscreen = dialog.findViewById<android.widget.ImageView>(R.id.ivFullscreen)
            val btnClose = dialog.findViewById<android.widget.ImageButton>(R.id.btnClose)

            ImageHelper.loadImage(ivFullscreen, imageData)

            btnClose.setOnClickListener { dialog.dismiss() }
            ivFullscreen.setOnClickListener { dialog.dismiss() }

            dialog.show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun playVideoMsg(msg: MessageModel) {
        try {
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val tempFile = File.createTempFile("video_play_", ".mp4", requireContext().cacheDir)
            tempFile.writeBytes(bytes)

            val context = requireContext()
            val builder = AlertDialog.Builder(context)
            builder.setTitle(msg.fileName.ifBlank { "Reproduciendo Video" })

            val videoView = android.widget.VideoView(context).apply {
                setVideoPath(tempFile.absolutePath)
                val mediaController = android.widget.MediaController(context)
                mediaController.setAnchorView(this)
                setMediaController(mediaController)
            }

            val layout = android.widget.FrameLayout(context).apply {
                addView(videoView, android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    800
                ))
                setPadding(20, 20, 20, 20)
            }

            builder.setView(layout)
            builder.setOnDismissListener {
                videoView.stopPlayback()
                tempFile.delete()
            }

            builder.create().show()
            videoView.start()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al reproducir video: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun playAudioMsg(msg: MessageModel) {
        try {
            stopAudioPlayback()

            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val tempFile = File.createTempFile("audio_play_", ".mp4", requireContext().cacheDir)
            tempFile.writeBytes(bytes)

            mediaPlayer = android.media.MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                prepare()
            }

            val context = requireContext()
            val builder = AlertDialog.Builder(context)
            builder.setTitle("Nota de Voz")

            val layout = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(50, 40, 50, 40)
            }

            val playPauseBtn = android.widget.ImageButton(context).apply {
                setImageResource(android.R.drawable.ic_media_pause)
                background = null
                imageTintList = android.content.res.ColorStateList.valueOf(requireContext().cruceColor(R.color.blanco))
            }

            val progressSb = android.widget.SeekBar(context).apply {
                max = mediaPlayer!!.duration
                progress = 0
            }

            val timeTv = android.widget.TextView(context).apply {
                nunito()
                text = "0:00 / " + formatDuration(mediaPlayer!!.duration.toLong())
                setTextColor(requireContext().cruceColor(R.color.cruce_text_hint))
                gravity = android.view.Gravity.CENTER
                setPadding(0, 10, 0, 0)
            }

            val controlLayout = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                addView(playPauseBtn)
                addView(progressSb, android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }

            layout.addView(controlLayout)
            layout.addView(timeTv)
            builder.setView(layout)

            builder.setOnDismissListener {
                stopAudioPlayback()
                tempFile.delete()
            }

            audioPlayDialog = builder.create().apply { show() }
            mediaPlayer!!.start()

            playPauseBtn.setOnClickListener {
                val mp = mediaPlayer ?: return@setOnClickListener
                if (mp.isPlaying) {
                    mp.pause()
                    playPauseBtn.setImageResource(android.R.drawable.ic_media_play)
                } else {
                    mp.start()
                    playPauseBtn.setImageResource(android.R.drawable.ic_media_pause)
                }
            }

            progressSb.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        mediaPlayer?.seekTo(progress)
                    }
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
            })

            playbackProgressHandler = android.os.Handler(android.os.Looper.getMainLooper())
            playbackRunnable = object : Runnable {
                override fun run() {
                    val mp = mediaPlayer
                    if (mp != null && mp.isPlaying) {
                        progressSb.progress = mp.currentPosition
                        timeTv.text = formatDuration(mp.currentPosition.toLong()) + " / " + formatDuration(mp.duration.toLong())
                    }
                    playbackProgressHandler?.postDelayed(this, 200)
                }
            }
            playbackProgressHandler?.post(playbackRunnable!!)

            mediaPlayer!!.setOnCompletionListener {
                stopAudioPlayback()
                audioPlayDialog?.dismiss()
                tempFile.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al reproducir audio: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopAudioPlayback() {
        playbackRunnable?.let { playbackProgressHandler?.removeCallbacks(it) }
        playbackRunnable = null
        playbackProgressHandler = null
        try {
            mediaPlayer?.apply {
                if (isPlaying) stop()
                release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        mediaPlayer = null
    }

    private fun formatDuration(ms: Long): String {
        val sec = (ms / 1000) % 60
        val min = (ms / 1000) / 60
        return String.format(Locale.US, "%d:%02d", min, sec)
    }

    private fun openDocumentMsg(msg: MessageModel) {
        try {
            val bytes = android.util.Base64.decode(msg.fileData, android.util.Base64.DEFAULT)
            val extension = if (msg.fileName.contains(".")) msg.fileName.substringAfterLast(".") else "pdf"
            val tempFile = File.createTempFile("doc_", ".$extension", requireContext().cacheDir)
            tempFile.writeBytes(bytes)

            val context = requireContext()
            val authority = "com.cruceelmilagro.app.fileprovider"
            val uri = androidx.core.content.FileProvider.getUriForFile(context, authority, tempFile)

            val mimeType = context.contentResolver.getType(uri) ?: when (extension.lowercase(Locale.US)) {
                "pdf" -> "application/pdf"
                "txt" -> "text/plain"
                "doc", "docx" -> "application/msword"
                "xls", "xlsx" -> "application/vnd.ms-excel"
                else -> "*/*"
            }

            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(android.content.Intent.createChooser(intent, "Abrir documento con"))
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Error al abrir documento: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        stopAudioPlayback()
        _binding = null
    }

    // ─────────────── ADAPTER FOR GRID/LIST ───────────────
    private class FilesAdapter(
        private val items: List<MessageModel>,
        private val onItemClick: (MessageModel) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        companion object {
            const val TYPE_GRID = 1
            const val TYPE_LIST = 2
        }

        override fun getItemViewType(position: Int): Int {
            val type = items[position].type
            return if (type == "image" || type == "video") TYPE_GRID else TYPE_LIST
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == TYPE_GRID) {
                val binding = ItemAllFilesGridBinding.inflate(inflater, parent, false)
                GridViewHolder(binding)
            } else {
                val binding = ItemAllFilesListBinding.inflate(inflater, parent, false)
                ListViewHolder(binding)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = items[position]
            if (holder is GridViewHolder) {
                holder.bind(item, onItemClick)
            } else if (holder is ListViewHolder) {
                holder.bind(item, onItemClick)
            }
        }

        override fun getItemCount() = items.size

        class GridViewHolder(val binding: ItemAllFilesGridBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(item: MessageModel, onClick: (MessageModel) -> Unit) {
                binding.ivVideoPlayOverlay.visibility = if (item.type == "video") View.VISIBLE else View.GONE
                if (item.type == "image") {
                    ImageHelper.loadImage(binding.ivMediaThumb, item.fileData)
                } else if (item.type == "video") {
                    binding.ivMediaThumb.setImageResource(R.drawable.ic_camera)
                    binding.ivMediaThumb.scaleType = ImageView.ScaleType.CENTER
                    binding.ivMediaThumb.imageTintList = android.content.res.ColorStateList.valueOf(binding.root.cruceColor(R.color.cruce_primary))
                }
                binding.root.setOnClickListener { onClick(item) }
            }
        }

        class ListViewHolder(val binding: ItemAllFilesListBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(item: MessageModel, onClick: (MessageModel) -> Unit) {
                binding.tvFileName.text = item.fileName.ifBlank {
                    if (item.type == "audio") "Nota de voz.mp4" else "Documento"
                }

                val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                val dateStr = sdf.format(Date(item.timestamp))

                if (item.type == "audio") {
                    binding.ivFileIcon.setImageResource(R.drawable.ic_mic)
                    val durationStr = formatDuration(item.fileDuration)
                    binding.tvFileDetails.text = "$durationStr • $dateStr"
                } else {
                    binding.ivFileIcon.setImageResource(R.drawable.ic_doc)
                    val ext = if (item.fileName.contains(".")) item.fileName.substringAfterLast(".").uppercase() else "DOC"
                    val sizeKB = (item.fileData.length * 3 / 4) / 1024
                    val sizeStr = if (sizeKB > 1024) String.format(Locale.US, "%.1f MB", sizeKB / 1024f) else "$sizeKB KB"
                    binding.tvFileDetails.text = "$ext • $sizeStr • $dateStr"
                }

                binding.root.setOnClickListener { onClick(item) }
            }

            private fun formatDuration(ms: Long): String {
                val sec = (ms / 1000) % 60
                val min = (ms / 1000) / 60
                return String.format(Locale.US, "%d:%02d", min, sec)
            }
        }
    }
}
