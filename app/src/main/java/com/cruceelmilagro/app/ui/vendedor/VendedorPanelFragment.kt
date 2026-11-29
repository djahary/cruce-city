package com.cruceelmilagro.app.ui.vendedor

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.cruceelmilagro.app.databinding.FragmentVendedorPanelBinding
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class VendedorPanelFragment : Fragment() {

    private var _binding: FragmentVendedorPanelBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentVendedorPanelBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { requireActivity().onBackPressed() }

        val adapter = VendedorPagerAdapter(this)
        binding.viewPager.adapter = adapter
        
        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, position ->
            tab.text = when (position) {
                0 -> "Resumen"
                1 -> "Mis Productos"
                2 -> "Agregar Producto"
                else -> ""
            }
        }.attach()

        // Pestaña inicial opcional (p. ej. al venir del banner "Publica tus productos").
        val initialTab = arguments?.getInt("initialTab", 0) ?: 0
        if (initialTab in 0..2) {
            binding.viewPager.post { if (_binding != null) binding.viewPager.currentItem = initialTab }
        }
    }

    fun selectTab(index: Int) {
        if (_binding != null) {
            binding.viewPager.currentItem = index
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}