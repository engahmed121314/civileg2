package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import java.util.Locale
import kotlin.math.sqrt

/**
 * The anchorage line a footing sheet prints.
 *
 * Why it exists: the combined footing sheet said nothing about anchorage, and the engine carried its own length
 * computed on a bond stress that is not the code's - 0.6*sqrt(fcu) is f_ctr, the tensile strength the concrete cracks
 * at, not fbu. A sheet that prints a length without saying which factors it used has not told a reader which case it
 * designed, and two sheets printing two numbers for one bar give a reader no way to tell which is right. So the length
 * comes from the one implementation in the app, [RcDevelopmentLength.ecpTension], and the note says what it used.
 *
 * Clause: ECP 203 4-2-5-1, Eq [4-66] with the companion Eq [4-67], fbu = 0.30*sqrt(fcu/gammaC). alpha from Table 4-7
 * (1.00 for a straight end), beta 0.75 for a deformed bar, eta 1.30 for a horizontal bar with more than 300 mm of
 * concrete cast below it and 1.00 otherwise, gammaS 1.15 and gammaC 1.5. Item (c) floor: 40 phi or 300 mm for a
 * deformed bar, whichever is larger.
 *
 * Scope, stated in the note itself: straight deformed bars in tension. It gives the required length and does not check
 * the anchorage available, so it is not a verdict on the detail. No hook is credited and no hook clause is cited.
 *
 * 5-2-2 is not cited here and does not belong on a footing sheet.
 */
object AnchorageNote {

    /**
     * One note line for the bar groups a footing sheet issues, or null when there are no bars to speak of.
     *
     * @param bottomBarsMm diameters of the bars lying on the bottom mat.
     * @param topBarsMm diameters of the bars in the top mat; empty when the design has no top mat.
     * @param concreteBelowTopBarMm depth of concrete cast below the top bars, mm, which decides eta; 0 takes eta 1.00.
     */
    fun ecp(
        fcuMpa: Double,
        fyMpa: Double,
        bottomBarsMm: List<Int>,
        topBarsMm: List<Int> = emptyList(),
        concreteBelowTopBarMm: Double = 0.0
    ): String? {
        val bottom = bottomBarsMm.filter { it > 0 }.distinct().sorted()
        val top = topBarsMm.filter { it > 0 }.distinct().sorted()
        if (bottom.isEmpty() && top.isEmpty()) return null
        val etaTop = concreteBelowTopBarMm > 300.0
        val groups = mutableListOf<String>()
        if (bottom.isNotEmpty()) {
            groups.add("bottom bars " + lengths(bottom, fcuMpa, fyMpa, topBar = false) + " at eta 1.00")
        }
        if (top.isNotEmpty()) {
            groups.add(
                "top bars " + lengths(top, fcuMpa, fyMpa, topBar = etaTop) + " at eta " +
                    if (etaTop) "1.30, with ${mm(concreteBelowTopBarMm)} mm of concrete cast below the bar"
                    else "1.00"
            )
        }
        val fbu = 0.30 * sqrt(fcuMpa / RcDevelopmentLength.ECP_GAMMA_C)
        return "Anchorage (ECP 203 4-2-5-1, Eq 4-66 with Eq 4-67): " + groups.joinToString("; ") +
            "; fy ${mm(fyMpa)} MPa, fcu ${mm(fcuMpa)} MPa, alpha 1.00, beta 0.75 deformed, " +
            "fbu = 0.30*sqrt(fcu/1.5) = ${two(fbu)} MPa; " +
            "the As required / As provided reduction was not taken. " +
            "Straight deformed bars in tension only: this is the required length, not a check of the anchorage available, " +
            "and no hook is credited."
    }

    private fun lengths(dias: List<Int>, fcuMpa: Double, fyMpa: Double, topBar: Boolean): String =
        dias.joinToString(", ") { d ->
            val r = RcDevelopmentLength.ecpTension(fcuMpa, fyMpa, d.toDouble(), topBarWithMoreThan300mmBelow = topBar)
            "dia $d: Ld = ${mm(r.length)} mm (formula ${mm(r.formulaLength)} mm against the ${mm(r.minimum)} mm minimum, " +
                (if (r.formulaLength >= r.minimum) "the formula governs)" else "the minimum governs)")
        }

    private fun mm(v: Double): String = String.format(Locale.US, "%.0f", v)

    private fun two(v: Double): String = String.format(Locale.US, "%.2f", v)
}
