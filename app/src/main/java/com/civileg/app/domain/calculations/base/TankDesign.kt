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
    /** Concrete by member, m3: the base slab, the walls (outer envelope minus the inner void), and a roof where the
     *  tank is covered. 0 when the engine recorded no breakdown (a design saved before these fields existed). */
    val baseVolumeM3: Double = 0.0,
    val wallVolumeM3: Double = 0.0,
    val roofVolumeM3: Double = 0.0,
    /** Roof slab thickness, mm; 0 when the tank has no roof. The app uses the base thickness for it. */
    val roofThicknessMm: Double = 0.0,
    /** The 120 kg/m3 estimate the app printed as the quantity before the take-off, kept beside it as a record. */
    val steelEstimateKg: Double = 0.0,
    /** What the steel weight covers, when it does not cover every member (circular tanks). English twin of [steelBasisAr]. */
    val steelBasisEn: String = "",
    val steelBasisAr: String = "",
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
    val coverMm: Double = 0.0,
    /**
     * Steel for the top face of the base slab, where the engine designs one. The base carries two moments: the support
     * moment at the wall is hogging and its tension face is the top, the span moment is sagging and its tension face is
     * the bottom. Null when the engine designs a single layer, and a schedule must then say so rather than issue a
     * base with one mat.
     */
    val baseTopReinforcement: ReinforcementResult? = null,
    /**
     * The base's edge moment at the wall, kN.m/m, SIGNED: negative is hogging (tension at the top face). NaN when the
     * engine does not record one. The page prints it beside the midspan moment so a reader can see which one the top
     * mat was designed for.
     */
    val baseEdgeMomentKNm: Double = Double.NaN,
    /** The base's midspan moment, kN.m/m, signed the same way: negative is hogging across the span, positive sagging. */
    val baseMidspanMomentKNm: Double = Double.NaN,
    /**
     * The app's thickness sizing rule as a formula (English), e.g. "t_w = max(H/10, 250 mm)". Set when the engine sizes the
     * wall or base by an app rule rather than a code clause, so the page can print the rule it applied. Empty when the
     * engine states no basis.
     */
    val thicknessRule: String = "",
    /**
     * That rule evaluated for this tank (English), naming which branch governed, e.g.
     * "t_w = max(H/10 = 300, 250) = 300 mm (the H/10 rule governed)". Empty when the engine states no basis.
     */
    val thicknessBasis: String = ""
) : Parcelable {
    /** A supported check actually failed (outranks any incomplete assessment). */
    val hasFailedCheck: Boolean get() = safetyChecks.any { !it.isSafe && !it.notAssessed }
    /** False when any part of the tank is outside the sourced scope. [isSafe] alone does not say the tank is fully assessed. */
    val assessmentComplete: Boolean get() = safetyChecks.none { it.notAssessed }
}

/**
 * The tank steel estimate: one blanket ratio of steel per m3 of concrete, applied to the wall and base volume together.
 * It is an app estimate with no source behind it, and it is not a take-off from the designed bars.
 *
 * The bar schedule is the quantity wherever one is issued: the page, the PDF and the DXF print the schedule's total and
 * keep this number beside it as a record of what the engine assumed. A tank issues no schedule when its base has no
 * two-face model (a circular base) or when the engine records only one mat for it, and this estimate is then the only
 * steel figure, labelled as an estimate.
 */
object TankSteelEstimate {
    const val KG_PER_M3 = 120.0
    /** The sentence the page and the sheet print beside the number, so the basis travels with it. */
    val NOTE: String = "app estimate ${KG_PER_M3.toInt()} kg/m3 x concrete volume, not a take-off from the designed bars (this tank issues no bar schedule)"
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
