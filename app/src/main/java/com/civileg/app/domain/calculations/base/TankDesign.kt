package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import com.civileg.app.domain.entities.ReinforcementResult
import kotlinx.parcelize.Parcelize

interface TankDesign {
    fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType = TankType.RECTANGULAR
    ): TankResult
}

enum class TankType {
    RECTANGULAR_GROUND, CIRCULAR_GROUND,
    RECTANGULAR_ELEVATED, CIRCULAR_ELEVATED,
    RECTANGULAR_UNDERGROUND, CIRCULAR_UNDERGROUND,
    RECTANGULAR, CIRCULAR
}

@Parcelize
data class TankResult(
    val wallThickness: Double,
    val baseThickness: Double,
    val wallReinforcement: ReinforcementResult,
    val baseReinforcement: ReinforcementResult,
    val capacityM3: Double,
    val concreteVolume: Double,
    val steelWeight: Double,
    val cost: Double,
    val isSafe: Boolean,
    val pressure: Double, // kN/m²
    val maxMomentWall: Double = 0.0,
    val maxMomentBase: Double = 0.0,
    val maxShearWall: Double = 0.0,
    val factorOfSafetyUplift: Double = 0.0,
    val structuralSystem: String = "",
    val recommendations: List<String> = emptyList(),
    val safetyChecks: List<TankSafetyCheck> = emptyList(),
    val warnings: List<String> = emptyList(),
    /** English twin of [warnings], index-parallel; empty when not migrated. */
    val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
    /** Cover the engine used (mm); 0 = not recorded. */
    val coverMm: Double = 0.0
) : Parcelable {
    /** A supported check actually failed (outranks any incomplete assessment). */
    val hasFailedCheck: Boolean get() = safetyChecks.any { !it.isSafe && !it.notAssessed }
    /** False when any part of the tank is outside the sourced scope. [isSafe] alone does not say the tank is fully assessed. */
    val assessmentComplete: Boolean get() = safetyChecks.none { it.notAssessed }
}

@Parcelize
data class TankSafetyCheck(
    val name: String,
    val value: Double,
    val limit: Double,
    val unit: String,
    val isSafe: Boolean,
    val description: String = "",
    /** True when the check could not be assessed from a sourced method (outside scope). It is neither a pass nor a strength failure. */
    val notAssessed: Boolean = false
) : Parcelable

/**
 * The uplift row for the ACI and SBC lanes. The ratio is statics: tank weight over the buoyancy of the displaced
 * water, groundwater taken at the surface.
 *
 * The limit is what the loads code prints, read as groundwater being H. SBC 301 2.2 defines H as "load due to
 * lateral earth pressure, ground water pressure, or pressure of bulk materials", so the uplift is H; 2.3.2 prints
 * 0.9D + 1.6H (Eq. 2.3.2-6, -7) and its only exception zeroes H when it counteracts W or E, not D; and 1.4.5 takes
 * the dead load resisting uplift at "the minimum dead load likely to be in place". So 0.9D >= 1.6 x uplift, and
 * FS >= 1.6/0.9 = 1.78. The same code prints the other classification too: as F, 2.3.2-1 is 1.4(D + F), a ratio of
 * 1.0. Both numbers are printed; which applies is the code's classification of the load, not ours, so the row
 * names both and judges on the H reading.
 */
internal const val UPLIFT_LIMIT_GROUNDWATER_AS_H = 1.6 / 0.9

internal fun upliftCheck(ratio: Double): TankSafetyCheck = TankSafetyCheck(
    "Uplift Safety Factor", ratio, UPLIFT_LIMIT_GROUNDWATER_AS_H, "-",
    isSafe = ratio >= UPLIFT_LIMIT_GROUNDWATER_AS_H,
    description = "Tank weight over the buoyancy of the displaced water, groundwater at the surface; " +
        "SBC 301 2.2 puts ground water pressure in H, 2.3.2 prints 0.9D + 1.6H, and 1.4.5 takes the dead load at its minimum, " +
        "so the requirement is 1.6/0.9 = 1.78; classified as F instead, 2.3.2-1 is 1.4(D + F) and the printed ratio is 1.0"
)

/**
 * The uplift row for the ECP lane. Same ratio, no limit: the ECP 203-2025 print gives no flotation factor. Its
 * stability limit state (3-1-4, printed 3-5) requires a sufficient safety factor and prints no value, so the ratio
 * is shown alone, the limit is NaN, and the row judges nothing. It is not an app value: the row says what the print
 * does and does not carry.
 */
internal fun upliftRatioNoLimit(ratio: Double): TankSafetyCheck = TankSafetyCheck(
    "Uplift Safety Factor", ratio, Double.NaN, "-",
    isSafe = false,
    description = "Tank weight over the buoyancy of the displaced water, groundwater at the surface; " +
        "the ECP 203-2025 print carries no flotation factor (the stability limit state, 3-1-4 printed 3-5, " +
        "requires a sufficient safety factor and prints no value)",
    notAssessed = true
)
