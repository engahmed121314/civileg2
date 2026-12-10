package com.civileg.app.domain.calculations.base

import android.os.Parcelable
import com.civileg.app.domain.entities.ReinforcementResult
import kotlinx.parcelize.Parcelize
import com.civileg.app.domain.entities.CheckDirection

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
    /** The base's top face: the bars at the wall, designed for the wall's base moment at the perimeter. */
    val baseReinforcement: ReinforcementResult,
    /**
     * The base's bottom face, designed for the span moment and for the printed minimum where the model gives no
     * positive span moment. Null only on a result saved before the engine designed both faces: the sheet says so
     * rather than drawing one line as if that were the whole base.
     */
    val baseBottomReinforcement: ReinforcementResult? = null,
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
    val notAssessed: Boolean = false,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (provided >= required). */
    val direction: CheckDirection = CheckDirection.CAPACITY
) : Parcelable

/**
 * The tank steel quantity this app issues: a ratio, not a take-off. Every tank code path weighs the concrete volume at
 * this one ratio, and the BOQ row, the page and the report print the sentence built from it, so the number and the
 * words beside it cannot drift apart. Before this the 120 was three separate copies (ECP literal, SBC and ACI private
 * constants) and the row said "indicative ratio" without naming the ratio.
 */
object TankSteelBasis {
    /** The single home of the tank steel ratio, kg of steel per m3 of concrete. An app estimate, not a code value. */
    const val KG_PER_M3 = 120.0
    /** The sentence printed beside the figure. */
    val NOTE: String = "indicative ratio of ${KG_PER_M3.toInt()} kg/m3 of concrete volume, not designed bars and not a " +
        "take-off from a bar schedule"
}
