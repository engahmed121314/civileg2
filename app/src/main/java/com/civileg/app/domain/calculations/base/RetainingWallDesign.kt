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

/**
 * The wall's own concrete volume, from the engine's per-metre figure.
 *
 * [RetainingWallResult.concreteVolume] is cubic metres per metre run of wall: the engine designs a one-metre strip, so
 * every dimension in it is a metre and the volume it returns is for one metre of length. A page that prints that number
 * as "the concrete volume" under-states the wall by its own length - ten times on the page's default 10 m wall. The
 * page holds the length the engineer entered; this applies it, so the wall's figure and the per-metre figure are two
 * named numbers instead of one number under two readings.
 */
object RetainingWallQuantities {
    /**
     * The one-metre strip's concrete: the base slab plus the stem's trapezoid, all in metres, m3/m. This is the sum the
     * page has always computed; it lives here so the per-metre figure, the wall's figure and their tests are one rule
     * instead of a formula repeated in a caller.
     */
    fun concreteVolumePerMetreM3(
        baseWidthM: Double, baseThicknessM: Double,
        stemBaseThicknessM: Double, stemTopThicknessM: Double, heightM: Double
    ): Double = baseWidthM * baseThicknessM + (stemBaseThicknessM + stemTopThicknessM) / 2.0 * heightM

    /** The wall's own concrete volume: the per-metre figure over the length the engineer entered. */
    fun wallConcreteVolumeM3(perMetreVolumeM3: Double, wallLengthM: Double): Double = perMetreVolumeM3 * wallLengthM
}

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
    /**
     * The engine's own total active thrust per metre run, kN/m: the effective-stress sum it used for the stability
     * factors (soil above and below the water table, the submerged triangle, the water itself, and the surcharge).
     * Returned so the page prints the thrust the checks were computed from instead of recomputing a dry one beside a
     * wet factor of safety.
     */
    val activeThrustKnPerM: Double = 0.0,
    /**
     * The internal friction angle the engine was given, degrees, and the active earth pressure coefficient it used.
     * Carried so a sheet can print the angle the engineer entered: recovering it from Ka by inverting Rankine states a
     * number nobody entered, and is only right while every engine keeps the same Ka.
     */
    val frictionAngleDeg: Double = 0.0,
    val ka: Double = 0.0,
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
            val diameters = com.civileg.app.domain.entities.RebarCatalog.COMMERCIAL_DIAMETERS_MM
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
