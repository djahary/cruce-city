package com.cruceelmilagro.app.ui.chofer

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.cruceelmilagro.app.databinding.FragmentChoferGananciasBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import dagger.hilt.android.AndroidEntryPoint
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class ChoferGananciasFragment : Fragment() {

    private var _binding: FragmentChoferGananciasBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var db: FirebaseFirestore

    @Inject
    lateinit var auth: FirebaseAuth

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChoferGananciasBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbarGanancias.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbarGanancias.setNavigationOnClickListener { requireActivity().onBackPressed() }

        calcularGanancias()
    }

    private fun calcularGanancias() {
        val currentUid = auth.currentUser?.uid ?: return

        db.collection("viajes")
            .whereIn("choferPreferido", listOf("", currentUid))   // spec 029: misma condición que las reglas de lectura de viajes (un viaje que acepté es abierto o dirigido a mí)
            .whereEqualTo("uidChofer", currentUid)
            .whereEqualTo("estado", "Finalizado")
            .get()
            .addOnSuccessListener { querySnapshot ->
                if (isAdded && _binding != null && querySnapshot != null) {
                    var totalHoy = 0.0
                    var totalSemana = 0.0
                    var totalMes = 0.0

                    val diasMontos = DoubleArray(7)
                    val semanasMontos = DoubleArray(4)
                    val mesesMontos = DoubleArray(3)

                    val calNow = Calendar.getInstance()
                    val hoyDia = calNow.get(Calendar.DAY_OF_YEAR)
                    val hoyAnio = calNow.get(Calendar.YEAR)
                    
                    val calItem = Calendar.getInstance()

                    for (doc in querySnapshot.documents) {
                        val precio = doc.getDouble("precioFinal") ?: 0.0
                        val timestamp = doc.getTimestamp("timestamp") ?: doc.getTimestamp("fecha")
                        val date = timestamp?.toDate() ?: Date()

                        calItem.time = date
                        val itemDia = calItem.get(Calendar.DAY_OF_YEAR)
                        val itemSemana = calItem.get(Calendar.WEEK_OF_YEAR)
                        val itemMes = calItem.get(Calendar.MONTH)
                        val itemAnio = calItem.get(Calendar.YEAR)

                        if (itemDia == hoyDia && itemAnio == hoyAnio) {
                            totalHoy += precio
                        }

                        if (itemSemana == calNow.get(Calendar.WEEK_OF_YEAR) && itemAnio == hoyAnio) {
                            totalSemana += precio
                            
                            val dayOfWeek = calItem.get(Calendar.DAY_OF_WEEK)
                            val index = when (dayOfWeek) {
                                Calendar.MONDAY -> 0
                                Calendar.TUESDAY -> 1
                                Calendar.WEDNESDAY -> 2
                                Calendar.THURSDAY -> 3
                                Calendar.FRIDAY -> 4
                                Calendar.SATURDAY -> 5
                                Calendar.SUNDAY -> 6
                                else -> 0
                            }
                            diasMontos[index] += precio
                        }

                        if (itemMes == calNow.get(Calendar.MONTH) && itemAnio == hoyAnio) {
                            totalMes += precio

                            val dayOfMonth = calItem.get(Calendar.DAY_OF_MONTH)
                            val weekIndex = ((dayOfMonth - 1) / 7).coerceAtMost(3)
                            semanasMontos[weekIndex] += precio
                        }

                        val diffMonths = (calNow.get(Calendar.YEAR) - itemAnio) * 12 + (calNow.get(Calendar.MONTH) - itemMes)
                        if (diffMonths in 0..2) {
                            mesesMontos[diffMonths] += precio
                        }
                    }

                    binding.tvGananciasHoy.text = "S/ %.2f".format(totalHoy)
                    binding.tvGananciasSemana.text = "S/ %.2f".format(totalSemana)
                    binding.tvGananciasMes.text = "S/ %.2f".format(totalMes)

                    val maxDia = diasMontos.maxOrNull() ?: 1.0
                    val scaleDia = if (maxDia > 0) maxDia else 1.0
                    binding.pbLunes.progress = ((diasMontos[0] / scaleDia) * 100).toInt()
                    binding.tvMontoLunes.text = "S/ %.2f".format(diasMontos[0])
                    
                    binding.pbMartes.progress = ((diasMontos[1] / scaleDia) * 100).toInt()
                    binding.tvMontoMartes.text = "S/ %.2f".format(diasMontos[1])

                    binding.pbMiercoles.progress = ((diasMontos[2] / scaleDia) * 100).toInt()
                    binding.tvMontoMiercoles.text = "S/ %.2f".format(diasMontos[2])

                    binding.pbJueves.progress = ((diasMontos[3] / scaleDia) * 100).toInt()
                    binding.tvMontoJueves.text = "S/ %.2f".format(diasMontos[3])

                    binding.pbViernes.progress = ((diasMontos[4] / scaleDia) * 100).toInt()
                    binding.tvMontoViernes.text = "S/ %.2f".format(diasMontos[4])

                    binding.pbSabado.progress = ((diasMontos[5] / scaleDia) * 100).toInt()
                    binding.tvMontoSabado.text = "S/ %.2f".format(diasMontos[5])

                    binding.pbDomingo.progress = ((diasMontos[6] / scaleDia) * 100).toInt()
                    binding.tvMontoDomingo.text = "S/ %.2f".format(diasMontos[6])

                    val maxSemana = semanasMontos.maxOrNull() ?: 1.0
                    val scaleSemana = if (maxSemana > 0) maxSemana else 1.0
                    binding.pbSemana1.progress = ((semanasMontos[0] / scaleSemana) * 100).toInt()
                    binding.tvMontoSemana1.text = "S/ %.2f".format(semanasMontos[0])

                    binding.pbSemana2.progress = ((semanasMontos[1] / scaleSemana) * 100).toInt()
                    binding.tvMontoSemana2.text = "S/ %.2f".format(semanasMontos[1])

                    binding.pbSemana3.progress = ((semanasMontos[2] / scaleSemana) * 100).toInt()
                    binding.tvMontoSemana3.text = "S/ %.2f".format(semanasMontos[2])

                    binding.pbSemana4.progress = ((semanasMontos[3] / scaleSemana) * 100).toInt()
                    binding.tvMontoSemana4.text = "S/ %.2f".format(semanasMontos[3])

                    val maxMes = mesesMontos.maxOrNull() ?: 1.0
                    val scaleMes = if (maxMes > 0) maxMes else 1.0
                    
                    binding.tvLabelMesActual.text = getMonthName(calNow.get(Calendar.MONTH))
                    binding.pbMesActual.progress = ((mesesMontos[0] / scaleMes) * 100).toInt()
                    binding.tvMontoMesActual.text = "S/ %.2f".format(mesesMontos[0])

                    val calPrev1 = Calendar.getInstance().apply { add(Calendar.MONTH, -1) }
                    binding.tvLabelMesAnterior.text = getMonthName(calPrev1.get(Calendar.MONTH))
                    binding.pbMesAnterior.progress = ((mesesMontos[1] / scaleMes) * 100).toInt()
                    binding.tvMontoMesAnterior.text = "S/ %.2f".format(mesesMontos[1])

                    val calPrev2 = Calendar.getInstance().apply { add(Calendar.MONTH, -2) }
                    binding.tvLabelHace2Meses.text = getMonthName(calPrev2.get(Calendar.MONTH))
                    binding.pbHace2Meses.progress = ((mesesMontos[2] / scaleMes) * 100).toInt()
                    binding.tvMontoHace2Meses.text = "S/ %.2f".format(mesesMontos[2])
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(context, "Error al calcular ingresos: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun getMonthName(month: Int): String {
        return when (month) {
            Calendar.JANUARY -> "Enero"
            Calendar.FEBRUARY -> "Febrero"
            Calendar.MARCH -> "Marzo"
            Calendar.APRIL -> "Abril"
            Calendar.MAY -> "Mayo"
            Calendar.JUNE -> "Junio"
            Calendar.JULY -> "Julio"
            Calendar.AUGUST -> "Agosto"
            Calendar.SEPTEMBER -> "Septiembre"
            Calendar.OCTOBER -> "Octubre"
            Calendar.NOVEMBER -> "Noviembre"
            Calendar.DECEMBER -> "Diciembre"
            else -> "Mes"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
