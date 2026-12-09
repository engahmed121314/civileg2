package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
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
    val codeNotes: List<String>,
    /**
     * The minimum-steel statements this engine applied, one per element, each naming every rule it carried
     * with its clause and which one governed on this section. Empty on an engine whose minimum steel has not
     * been read against its printed code (ACI, SBC): the page then prints no minimum-steel statement rather
     * than a generic one.
     */
    val minSteelStatements: List<String> = emptyList()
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
         * The fewest bars of one diameter that cover [requiredArea], never fewer than [minBars].
         *
         * [minBars] is the printed spacing floor of the member, as a count per metre: a rule that caps the
         * distance between bars caps how few of them a 1000 mm strip may be detailed with, whatever area they
         * cover. It defaults to 1, so a caller that has no such rule read against its code is unchanged.
         */
        fun selectBars(requiredArea: Double, maxBars: Int = 12, minBars: Int = 1): Pair<Int, Int> {
            val diameters = intArrayOf(10, 12, 13, 16, 18, 20, 22, 25, 28, 32)
            for (n in minBars..maxBars) {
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
