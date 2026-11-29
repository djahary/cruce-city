package com.cruceelmilagro.app.ui.directorio

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter

class DirectorioPagerAdapter(fragment: Fragment) : FragmentStateAdapter(fragment) {
    // Decisión 0013: el Directorio tiene 2 pestañas, Autoridades y Líderes de calle (Emergencias se eliminó)
    override fun getItemCount(): Int = 2

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> DirAutoridadesFragment()
            else -> DirLideresFragment()
        }
    }
}