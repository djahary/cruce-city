package com.cruceelmilagro.app.ui.home

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.ImageView
import androidx.fragment.app.DialogFragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.cruceelmilagro.app.R
import com.cruceelmilagro.app.databinding.DialogPromoPopupBinding

class PopupPromoDialogFragment(private val imageUrls: List<String>) : DialogFragment() {

    private var _binding: DialogPromoPopupBinding? = null
    private val binding get() = _binding!!

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogPromoPopupBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        // Animacion de entrada
        val anim = AnimationUtils.loadAnimation(requireContext(), R.anim.scale_fade_in)
        binding.cvRoot.startAnimation(anim)

        // Configurar ViewPager
        val adapter = PromoPagerAdapter(imageUrls)
        binding.viewPager.adapter = adapter
        
        // Simular indicadores
        setupIndicators(imageUrls.size)

        binding.btnCloseIcon.setOnClickListener { dismiss() }
        binding.tvCloseText.setOnClickListener { dismiss() }
        
        binding.btnVerTienda.setOnClickListener {
            // Navegar a tienda
            dismiss()
            try {
                findNavController().navigate(R.id.tiendaFragment)
            } catch (e: Exception) {
                // Ignore if not in correct nav host
            }
        }
    }

    private fun setupIndicators(count: Int) {
        if (count <= 1) return
        
        for (i in 0 until count) {
            val dot = View(requireContext()).apply {
                layoutParams = ViewGroup.MarginLayoutParams(16, 16).apply { setMargins(8, 0, 8, 0) }
                setBackgroundResource(R.drawable.shape_circle)
                alpha = if (i == 0) 1.0f else 0.4f
            }
            binding.llIndicators.addView(dot)
        }
        
        binding.viewPager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                for (i in 0 until binding.llIndicators.childCount) {
                    binding.llIndicators.getChildAt(i).alpha = if (i == position) 1.0f else 0.4f
                }
            }
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

class PromoPagerAdapter(private val images: List<String>) : RecyclerView.Adapter<PromoPagerAdapter.ViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_promo_image, parent, false)
        return ViewHolder(view)
    }
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val iv = holder.itemView as ImageView
        Glide.with(iv).load(images[position]).into(iv)
    }
    override fun getItemCount() = images.size
    class ViewHolder(view: View) : RecyclerView.ViewHolder(view)
}