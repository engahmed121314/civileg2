package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
import kotlin.math.pow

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
    /** Face the toe steel belongs to, from the net-moment sign: "BOTTOM" (upward bearing governs, the usual case) or "TOP". */
    val toeSteelFace: String = "BOTTOM",
    /** Face the heel steel belongs to, from the net-moment sign: "TOP" (downward load governs, the usual case) or "BOTTOM". */
    val heelSteelFace: String = "TOP",
    val safetyChecks: List<WallSafetyCheck>,
    val codeNotes: List<String>
)

data class WallSafetyCheck(
    val name: String,
    val isSafe: Boolean,
    val value: Double,
    val limit: Double,
    val description: String
)

interface RetainingWallDesign {
    fun designRetainingWall(input: RetainingWallInput): RetainingWallResult

    companion object {
        fun selectBars(requiredArea: Double, maxBars: Int = 12): Pair<Int, Int> {
            val diameters = intArrayOf(10, 12, 13, 16, 18, 20, 22, 25, 28, 32)
            for (n in 1..maxBars) {
                for (d in diameters) {
                    val area = n * Math.PI * (d / 2.0).pow(2)
                    if (area >= requiredArea) return Pair(n, d)
                }
            }
            return Pair(maxBars, diameters.last())
        }

        /**
         * Wall-mesh bar selection: like [selectBars] but honoring ECP 203-2025 Table 6-14 bar limits -
         * at least [minBars] bars per metre (4 -> spacing <= 250 mm) and no bar below [minDia].
         */
        fun selectWallBars(requiredArea: Double, minBars: Int = 4, minDia: Int = 10, maxBars: Int = 12): Pair<Int, Int> {
            val diameters = intArrayOf(8, 10, 12, 13, 16, 18, 20, 22, 25, 28, 32).filter { it >= minDia }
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