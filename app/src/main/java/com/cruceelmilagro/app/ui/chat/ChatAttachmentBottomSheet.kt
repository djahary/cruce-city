package com.cruceelmilagro.app.ui.chat

import com.cruceelmilagro.app.utils.cruceColor

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.cruceelmilagro.app.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class ChatAttachmentBottomSheet(
    private val onOptionSelected: (Int) -> Unit, // 0: Galería, 1: Cámara, 4: Documento
    private val onQuickImageSelected: (Uri) -> Unit // returns Uri
) : BottomSheetDialogFragment() {

    private lateinit var rvQuickGallery: RecyclerView

    private val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        android.Manifest.permission.READ_MEDIA_IMAGES
    } else {
        android.Manifest.permission.READ_EXTERNAL_STORAGE
    }

    private val requestPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            loadRecentImages()
        } else {
            Toast.makeText(context, "Permiso de almacenamiento denegado. No se pueden cargar imágenes recientes.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.layout_chat_attachment_bottom_sheet, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Bind options click listeners
        view.findViewById<View>(R.id.btnAttachGallery).setOnClickListener {
            dismiss()
            onOptionSelected(0)
        }
        view.findViewById<View>(R.id.btnAttachCamera).setOnClickListener {
            dismiss()
            onOptionSelected(1)
        }
        view.findViewById<View>(R.id.btnAttachDoc).setOnClickListener {
            dismiss()
            onOptionSelected(4)
        }

        // Setup horizontal quick gallery preview
        rvQuickGallery = view.findViewById(R.id.rvQuickGallery)
        rvQuickGallery.layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)

        checkAndRequestPermission()
    }

    private fun checkAndRequestPermission() {
        val context = context ?: return
        if (ContextCompat.checkSelfPermission(context, permissionToRequest) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            loadRecentImages()
        } else {
            requestPermissionLauncher.launch(permissionToRequest)
        }
    }

    private fun loadRecentImages() {
        val context = context ?: return
        val list = mutableListOf<Uri>()
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
        val queryUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

        try {
            context.contentResolver.query(
                queryUri,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                var count = 0
                while (cursor.moveToNext() && count < 20) {
                    val id = cursor.getLong(idColumn)
                    val contentUri = Uri.withAppendedPath(queryUri, id.toString())
                    list.add(contentUri)
                    count++
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val divider = view?.findViewById<View>(R.id.vGalleryDivider)
        if (list.isEmpty()) {
            rvQuickGallery.visibility = View.GONE
            divider?.visibility = View.GONE
        } else {
            rvQuickGallery.visibility = View.VISIBLE
            divider?.visibility = View.VISIBLE
            rvQuickGallery.adapter = QuickGalleryAdapter(list) { uri ->
                dismiss()
                onQuickImageSelected(uri)
            }
        }
    }

    private class QuickGalleryAdapter(
        private val images: List<Uri>,
        private val onImageClick: (Uri) -> Unit
    ) : RecyclerView.Adapter<QuickGalleryAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val density = parent.context.resources.displayMetrics.density
            val size = (100 * density).toInt()
            val margin = (4 * density).toInt()

            val iv = ImageView(parent.context).apply {
                layoutParams = ViewGroup.MarginLayoutParams(size, size).apply {
                    setMargins(margin, 0, margin, 0)
                }
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(parent.context.cruceColor(R.color.cruce_text_secondary))
            }
            return VH(iv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = images[position]
            com.bumptech.glide.Glide.with(holder.itemView.context)
                .load(item)
                .into(holder.itemView as ImageView)
            holder.itemView.setOnClickListener { onImageClick(item) }
        }

        override fun getItemCount() = images.size

        class VH(view: View) : RecyclerView.ViewHolder(view)
    }
}
