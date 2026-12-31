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
    /**
     * The second vertical mesh, on the face opposite the design steel: ECP 203 6-5-2-6 requires two meshes, one on
     * each face of a wall, and this is the one the engine did not design before. Empty on the codes whose own clause
     * exempts a cantilever retaining wall from the second layer.
     */
    val stemInnerMeshRebar: String = "",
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
     * The active thrust split into the parts the factors were computed on, kN per m run: the soil's own pressure
     * (dry triangle, submerged constant and buoyant triangle together), the surcharge rectangle, and the water's
     * triangle. They add to [paTotal], which is the total the engine divided the resisting forces by. The page used
     * to print its own dry formula instead, which is 61.33 on a wall whose total is 74.41 once water is in it.
     */
    /**
     * The water table depth the design ran with, metres from the top of the wall, exactly as the engine received it.
     * Carried rather than re-derived: the sheet draws the water line and the water pressure from this number, and it
     * used to be handed 0.0 on every design, which the drawing reads as "no water" - so a wall designed with water
     * above its base drew a dry sheet.
     */
    val waterTableDepthM: Double,
    val paSoil: Double = 0.0,
    val paSurcharge: Double = 0.0,
    val paWater: Double = 0.0,
    val paTotal: Double = 0.0,
    /**
     * The uniform surcharge the design ran with, kPa, exactly as the engine received it. The sheet's pressure block
     * needs it to draw the constant intensity the surcharge puts on the wall, and it is carried rather than derived:
     * a number re-derived from the thrust would print a computed value where the design used an input, and 0.0 on a
     * wall designed with 10 kPa would be the same kind of wrong figure this row exists to remove.
     */
    val surchargeKpa: Double = 0.0
)

data class WallSafetyCheck(
    val name: String,
    val isSafe: Boolean,
    val value: Double,
    val limit: Double,
    val description: String,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (a factor of safety, a provided area). */
    val direction: CheckDirection = CheckDirection.CAPACITY,
    /**
     * The row reached no verdict because its quantity does not exist for this design, as opposed to exceeding a limit.
     * [description] then says what is missing and what the engineer has to do, and [value] carries no number: the page
     * prints the sentence where the figure would be.
     */
    val notAssessed: Boolean = false,
    /**
     * A row that states a constraint the design was held to and carries no verdict: the bar-spacing ceiling is one.
     *
     * It prints as the ceiling and the clause it comes from, never as "actual / limit" - there is no demand to compare
     * against a ceiling the design already satisfies - and it is not part of any pass count or verdict, on the page or
     * in the report. Same shape and same reason as DesignSafetyCheck.informational.
     */
    val informational: Boolean = false
)

interface RetainingWallDesign {
    fun designRetainingWall(input: RetainingWallInput): RetainingWallResult

    companion object {
        fun selectBars(
            requiredArea: Double,
            maxSpacingMm: Double,
            maxBars: Int = 12,
            /** A count a code prints outright, where it prints a count rather than a spacing. */
            countFloor: Int = 1
        ): Pair<Int, Int> {
            // The app's own catalog, from 10 mm up: RebarCatalog is the one list of commercial bars, and
            // isValidDiameter(13) has always been false there. This array used to carry 13 instead of 14, which is a
            // size the app cannot order, and a schedule that printed it was asking for a bar nobody supplies.
            val diameters = com.civileg.app.domain.entities.RebarSubsets.BARS_8_TO_32.diametersIn
                .filter { it >= 10 }.toIntArray()
            // The strip is 1 m wide, so n bars means 1000/n mm on centres. A count below ceil(1000/maxSpacingMm) is a
            // spacing the clause does not allow however small the required area is: the selector used to answer
            // 1Ø28 at 1000 mm on a footing heel because it only ever looked at the area.
            val minBars = maxOf(1, Math.ceil(1000.0 / maxSpacingMm).toInt(), countFloor.coerceIn(1, maxBars))
            for (n in minBars..maxBars) {
                for (d in diameters) {
                    val area = n * Math.PI * (d / 2.0).pow(2)
                    if (area >= requiredArea) return Pair(n, d)
                }
            }
            // The fallback is the largest bar the selector will adopt, which is the design's ceiling and not the
            // market's range: the catalog now reaches 40 mm, and an ordinary heel must not silently be offered it.
            return Pair(maxBars, diameters.last())
        }

        fun formatRebar(count: Int, dia: Int): String = "${count}\u03A6${dia}"

        /**
         * The cantilever moment on the toe under a linear bearing distribution, per metre run, about the stem face.
         *
         * The form depends on which end carries the peak, and that is a fact about the wall, not a convention:
         * the pressure distribution's centroid IS the vertical resultant, so when the resultant falls on the toe side
         * of the base centreline the peak is at the toe edge, and when it falls on the heel side the peak is at the
         * stem face.
         *
         *   peak at the toe edge (resultant toe-ward):   maxBP*toe^2/3 + minBP*toe^2/6
         *   peak at the stem face (resultant heel-ward): maxBP*toe^2/6 + minBP*toe^2/3
         *
         * Both reduce to q*toe^2/2 when maxBP = minBP = q, which is why a uniform case cannot tell them apart and
         * why the trapezoid has to be pinned separately. The expression this replaces, maxBP*toe^2/2 - minBP*toe^2/6,
         * is a third low at uniform pressure and up to three times high at the stem-face peak.
         */
        fun toeCantileverMoment(maxBP: Double, minBP: Double, toe: Double, peakAtToeEdge: Boolean): Double =
            if (peakAtToeEdge) maxBP * toe * toe / 3.0 + minBP * toe * toe / 6.0
            else maxBP * toe * toe / 6.0 + minBP * toe * toe / 3.0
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
