package com.cruceelmilagro.app.ui.vendedor

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter

class VendedorPagerAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {
    override fun getItemCount(): Int = 3

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> PanelResumenFragment()
            1 -> PanelMisProductosFragment()
            2 -> PanelAgregarProductoFragment()
            else -> PanelResumenFragment()
        }
    }
}