package com.civileg.app.domain.calculations.ecp

import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The minimum flexural steel of the ECP 203-2025 retaining wall: the stem, which is a wall, and the toe and
 * heel, which are foundation elements. Every value here was read from the supplied scan of the code; the
 * clause numbers are the code's and no page number is printed in the app.
 *
 * Two rules are carried on every element and the greater governs, because the code states the minimum in two
 * places and neither one exempts the other:
 *  - the element's own clause: 6-5-2-2 with its items for the wall (printed 6-61 and 6-62), 6-7-1-1 item 2
 *    for the foundation (printed 6-69). Both state their percentages of the ACTUAL gross concrete area
 *    Ac = b x t.
 *  - 4-2-1-2-4-c item 1 with Eq (4-9), mu_min = 0.225 sqrt(fcu)/fy and not less than 1.1/fy (printed 4-10),
 *    whose ratio is As/(b d). That is the basis ECPBeam and ECPFooting already use, with the same separation
 *    of the two areas they record: Eq (4-9) on b x d, the percentage floors on the gross Ac.
 *
 * Wall, 6-5-2-2-1: the total vertical steel is not less than 0.50% of the concrete section area required in
 * design, A_c,req. This page designs the thickness it was given and never reduces it, so A_c,req is the
 * provided Ac - the largest value that line can take, and the one applied here.
 * Table (6-14) bending row: the tension face is not less than 0.15% of Ac at fcu <= 30 and 0.18% at fcu >= 40,
 * linear between (0.25% for ordinary mild steel), with the condition printed on the same row that the two
 * faces together are not less than 0.40% of Ac.
 * Foundation, 6-7-1-1 item 2: the same percentages of Ac, and at least five 12 mm bars per metre.
 *
 * Horizontal steel, 6-5-2-2-2 (printed 6-62): 0.30% of Ac for ordinary mild steel and 0.25% for high-grade
 * ribbed steel; the bar is not smaller than 0.25 x the vertical bar diameter and not less than 8 mm; the
 * spacing is not more than 15 x the vertical bar diameter or 200 mm.
 *
 * There is no 0.26 sqrt(fcu)/fy form anywhere in the 2025 text. The three sites that carried it had no
 * printed sentence behind them and are replaced by the rules above.
 */
internal object EcpWallMinSteel {

    /** Both faces together, Table (6-14) bending row, as a share of the gross Ac. */
    const val TWO_FACE_TOTAL_RATIO = 0.0040

    /** Total vertical steel, 6-5-2-2-1, as a share of A_c,req (taken as the provided Ac). */
    const val TOTAL_VERTICAL_RATIO = 0.0050

    /** Five 12 mm bars per metre, 6-7-1-1 item 2: 5 x pi x 12^2/4 = 565.49 mm2/m. */
    val FIVE_BARS_12: Double = 5.0 * PI * 36.0

    /** Eq (4-9) on b x d: max(0.225 sqrt(fcu)/fy, 1.1/fy) x b x d. */
    fun eq49Area(fcu: Double, fy: Double, b: Double, d: Double): Double =
        max(0.225 * sqrt(fcu) / fy, 1.1 / fy) * b * d

    /** The clause percentage floors on the actual gross concrete area b x t. */
    fun floorArea(fcu: Double, fy: Double, b: Double, t: Double): Double =
        EcpMinSteel.floorRatio(fcu, fy) * b * t

    /** 6-5-2-2-2: 0.30% of Ac for ordinary mild steel, 0.25% for high-grade ribbed steel. */
    fun horizontalRatio(fy: Double): Double = if (fy <= 240.0) 0.0030 else 0.0025

    /** 6-5-2-2-2: the horizontal bar is not smaller than 0.25 x the vertical bar and not less than 8 mm. */
    fun horizontalMinDiameter(verticalBarDiameter: Int): Double = max(8.0, 0.25 * verticalBarDiameter)

    /** 6-5-2-2-2: the horizontal spacing is not more than 15 x the vertical bar diameter or 200 mm. */
    fun horizontalMaxSpacing(verticalBarDiameter: Int): Double = min(15.0 * verticalBarDiameter, 200.0)

    /** The governing minimum of one element, and the sentence the page prints for it. */
    data class Minimum(val area: Double, val governing: String, val statement: String)

    /** Stem tension face: the wall minima of 6-5-2-2 and Eq (4-9), the greater governing. */
    fun stem(fcu: Double, fy: Double, b: Double, d: Double, t: Double): Minimum {
        val ac = b * t
        val floorRatio = EcpMinSteel.floorRatio(fcu, fy)
        val eq49 = eq49Area(fcu, fy, b, d)
        val floor = floorRatio * ac
        val twoFaceTotal = TWO_FACE_TOTAL_RATIO * ac
        val totalVertical = TOTAL_VERTICAL_RATIO * ac
        val terms = listOf(
            "6-5-2-2-1 total vertical 0.50% of A_c,req (the provided Ac here) = ${num(totalVertical)} mm2/m both faces" to totalVertical / 2.0,
            "Table (6-14) bending row ${pct(floorRatio)} of Ac = ${num(floor)} mm2/m on the tension face" to floor,
            "Table (6-14) both faces together 0.40% of Ac = ${num(twoFaceTotal)} mm2/m" to twoFaceTotal / 2.0,
            "4-2-1-2-4-c Eq (4-9) 0.225 sqrt(fcu)/fy on b x d = ${num(eq49)} mm2/m" to eq49
        )
        return governing("Stem tension face", terms)
    }

    /** Toe or heel: 6-7-1-1 item 2 and Eq (4-9), the greater governing. */
    fun footing(fcu: Double, fy: Double, b: Double, d: Double, t: Double, element: String): Minimum {
        val floorRatio = EcpMinSteel.floorRatio(fcu, fy)
        val eq49 = eq49Area(fcu, fy, b, d)
        val terms = listOf(
            "6-7-1-1 item 2 ${pct(floorRatio)} of Ac = ${num(floorRatio * b * t)} mm2/m" to floorRatio * b * t,
            "6-7-1-1 item 2 five 12 mm bars per metre = ${num(FIVE_BARS_12)} mm2/m" to FIVE_BARS_12,
            "4-2-1-2-4-c Eq (4-9) 0.225 sqrt(fcu)/fy on b x d = ${num(eq49)} mm2/m" to eq49
        )
        return governing(element, terms)
    }

    private fun governing(element: String, terms: List<Pair<String, Double>>): Minimum {
        val bestIndex = terms.indices.maxByOrNull { terms[it].second }!!
        val best = terms[bestIndex]
        val others = terms.filterIndexed { index, _ -> index != bestIndex }
        val statement = buildString {
            append("$element minimum steel ${num(best.second)} mm2/m: ${best.first} governs.")
            if (others.isNotEmpty()) {
                append(" Also carried on this section, and smaller: ")
                append(others.joinToString("; ") { "${it.first} = ${num(it.second)} mm2/m" })
                append(". The greater of the rules carried governs.")
            }
        }
        return Minimum(best.second, best.first, statement)
    }

    private fun num(value: Double): String = String.format(Locale.US, "%.0f", value)

    private fun pct(ratio: Double): String = String.format(Locale.US, "%.3f%%", ratio * 100.0)
}
