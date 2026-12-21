package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.pow
import com.civileg.app.domain.entities.CheckDirection

data class RetainingWallInput(
    val wallHeight: Double,
    val stemBaseThickness: Double,
    val stemTopThickness: Double,
    val baseWidth: Double,
    val baseThickness: Double,
    val toeLength: Double,
    val heelLength: Double,
    val soilDensity: Double,
    val frictionAngle: Double,
    val surchargeLoad: Double,
    val waterTableDepth: Double,
    val fcu: Double,
    val fy: Double,
    val baseFrictionCoeff: Double = 0.5,
    val soilBearingCapacity: Double = 200.0,
    // ردم طيني (متماسك)؟ معاملات الأمان ضد الانقلاب/الانزلاق = 2.0؛ للردم الرملي (الافتراضي) = 1.5
    val isCohesiveBackfill: Boolean = false
)

data class RetainingWallResult(
    val isSafe: Boolean,
    val designCode: DesignCode,
    val overturningFS: Double,
    val slidingFS: Double,
    val bearingFS: Double,
    val maxBearingPressure: Double,
    val minBearingPressure: Double,
    val stemMoment: Double,
    val stemShear: Double,
    val stemMainRebar: String,
    val stemMainRebarArea: Double,
    val stemDistributionRebar: String,
    val toeMoment: Double,
    val toeShear: Double,
    val toeRebar: String,
    /** Required toe bottom steel, mm2/m, after the code's minimum-steel floor: the governing requirement. */
    val toeAs: Double,
    /** Toe bottom steel the moment alone needs, mm2/m, before the minimum-steel floor; toeAs above this means the minimum governs. */
    val toeAsFlexure: Double,
    val heelMoment: Double,
    val heelShear: Double,
    val heelRebar: String,
    /** Required heel top steel, mm2/m, after the code's minimum-steel floor: the governing requirement. */
    val heelAs: Double,
    /** Heel top steel the cantilever moment alone needs, mm2/m, before the minimum-steel floor; heelAs above this means the minimum governs. */
    val heelAsFlexure: Double,
    val safetyChecks: List<WallSafetyCheck>,
    val codeNotes: List<String>
)

data class WallSafetyCheck(
    val name: String,
    val isSafe: Boolean,
    val value: Double,
    val limit: Double,
    val description: String,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (a factor of safety, a provided area). */
    val direction: CheckDirection = CheckDirection.CAPACITY
)

interface RetainingWallDesign {
    fun designRetainingWall(input: RetainingWallInput): RetainingWallResult

    companion object {
        /**
         * Bars for a 1 m design strip, with the clause's maximum spacing applied inside selection.
         *
         * Area alone is not a detail: a 1 m heel whose required area is met by one bar returned one bar over the whole
         * metre, which bills at 1000 mm centres and cannot be built. [maxSpacingMm] is the clause maximum for the
         * member type being designed - ACI 318M-14 11.7.2.1 for a cast-in-place wall, the lesser of 3h and 450 mm;
         * ACI 318M-14 7.7.2.3 for a slab or footing strip, the same lesser of 3h and 450 mm -
         * and selection may not return fewer bars than that spacing allows, whatever the area asks for.
         */
        fun selectBars(
            requiredArea: Double,
            maxSpacingMm: Double? = null,
            stripWidthMm: Double = 1000.0,
            maxBars: Int = 12
        ): Pair<Int, Int> {
            val diameters = intArrayOf(10, 12, 13, 16, 18, 20, 22, 25, 28, 32)
            val minCount = if (maxSpacingMm != null && maxSpacingMm > 0.0) {
                ceil(stripWidthMm / maxSpacingMm).toInt().coerceIn(1, maxBars)
            } else 1
            for (n in minCount..maxBars) {
                for (d in diameters) {
                    val area = n * Math.PI * (d / 2.0).pow(2)
                    if (area >= requiredArea) return Pair(n, d)
                }
            }
            return Pair(maxBars, diameters.last())
        }

        fun formatRebar(count: Int, dia: Int): String = "${count}\u03A6${dia}"
    }
}

/**
 * The retaining wall steel quantity this app issues, which has exactly two states, both decided where the row is
 * built: the bar schedule total for the whole wall when a schedule could be built, otherwise the stem main bars per
 * metre run times the wall length. The second is an estimate and is not the schedule total.
 */
object RetainingWallSteelBasis {
    /** A schedule was built: the figure is its whole-wall total. */
    val SCHEDULE_NOTE: String = "bar schedule total for the whole wall (designed bars from that schedule), not a " +
        "designed-bar area product"
    /** No schedule: the figure is the per-metre stem estimate times the wall length. */
    val ESTIMATE_NOTE: String = "stem main bars per metre run x wall length, not the bar schedule total (no schedule " +
        "could be built for this wall)"
    /** The sentence that matches the figure that is printed. */
    fun note(scheduleSteelKg: Double?): String = if (scheduleSteelKg != null) SCHEDULE_NOTE else ESTIMATE_NOTE
}
