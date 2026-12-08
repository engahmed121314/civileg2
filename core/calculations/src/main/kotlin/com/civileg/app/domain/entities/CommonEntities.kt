package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * نتائج التحقق من الترخيم (Deflection)
 */
@Parcelize
data class DeflectionCheckResult(
    val immediateDeflection: Double = 0.0,
    val longTermDeflection: Double = 0.0,
    val calculatedDeflection: Double = 0.0,
    val allowableDeflection: Double = 0.0,
    val ratio: Double = 0.0,
    val isSafe: Boolean = true,
    val message: String = "",
    val recommendation: String = "",
    val warnings: List<String> = emptyList()
) : Parcelable

/**
 * نتائج التحقق من القص (Shear)
 */
@Parcelize
data class ShearCheckResult(
    val appliedShear: Double = 0.0,
    val shearCapacity: Double = 0.0,
    val isSafe: Boolean = true,
    override val utilizationRatio: Double = 0.0,
    val criticalSection: Double = 0.0,
    val criticalPerimeter: Double = 0.0,
    val warnings: List<String> = emptyList(),
    /** false = the check could not be computed for this geometry (no verified method). isSafe is then true only in the sense
     *  that nothing failed; it is NOT a pass. Consumers must show NOT ASSESSED / preliminary, never PASS or FAIL. */
    val assessed: Boolean = true,
    val notAssessedReason: String? = null,
    /** TRUE when [utilizationRatio] is the engine's failure placeholder, not a measured ratio.
     *  Declared here, not only on the interface, so a shear check can set the state it reports. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With the marker: the real ratio when the engine could still form one, else null. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
    override val utilizationMarkerCheck: String? = null
) : Parcelable, UtilizationBearing

@Parcelize
data class StirrupZone(
    val name: String,
    val startLocation: Double, // mm
    val endLocation: Double,   // mm
    val spacing: Double,       // mm
    val numLegs: Int = 2,
    val diameter: Int = 8,
    val description: String = ""
) : Parcelable

/**
 * نتائج تسليح القص (للكمرات)
 */
@Parcelize
data class ShearReinforcementResult(
    val concreteShearCapacity: Double = 0.0,
    val requiredArea: Double = 0.0,
    val providedArea: Double = 0.0,
    val requiredShearReinforcement: Double = 0.0,
    val providedShearReinforcement: Double = 0.0,
    val stirrupDiameter: Double = 0.0,
    val stirrupSpacing: Double = 0.0,
    val numLegs: Int = 2,
    val zones: List<StirrupZone> = emptyList(),
    val isSafe: Boolean = true,
    val utilizationRatio: Double = 0.0,
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList()
) : Parcelable

/**
 * نتائج التحقق من عرض الشروخ (Crack Width)
 */
@Parcelize
data class CrackWidthCheckResult(
    val calculatedWidth: Double,
    val allowableWidth: Double,
    val isSafe: Boolean,
    val codeReference: String
) : Parcelable

/**
 * نتائج التحقق من طول التماسك (Development Length)
 */
@Parcelize
data class DevelopmentLengthCheckResult(
    val requiredLength: Double = 0.0,
    /** The anchorage the support actually gives, or null when no caller supplied one: the check was not made. */
    val availableLength: Double? = null,
    /** The verdict, or null when the available length is unknown. A check that did not run has no verdict. */
    val isSafe: Boolean? = null,
    val codeReference: String = "",
    /** Which model produced [requiredLength], in the code's own terms: ECP scales Ld by the bar end shape,
     *  SBC uses a separate hooked-bar length ldh. Two codes printing different numbers for the same beam is
     *  correct only if the row says which model each used. */
    val model: String = "",
    /** The bar end shape the length was computed for, named as the code's table names it. */
    val endShape: String = "",
    /** A condition the code attaches to this length that the app cannot check, stated rather than assumed. */
    val condition: String? = null
) : Parcelable

/**
 * The bar end shapes ECP 203-2025 Table 4-7 (printed 4-52) gives a factor for, in the table's own order.
 * A 135 degree hook and a loop are separate rows of that table and are not the same drawing.
 */
enum class BeamBarEnd(val label: String) {
    STRAIGHT("straight end"),
    HOOK_180("180 degree hook"),
    HOOK_90("90 degree hook"),
    HOOK_135("135 degree hook"),
    LOOP("loop");

    /** True for every end shape the table draws as a hook or a loop. */
    val isHooked: Boolean get() = this != STRAIGHT
}

/**
 * نتائج التحقق من الثقب (Punching Shear)
 */
@Parcelize
data class PunchingShearCheckResult(
    val appliedShear: Double = 0.0,
    val shearCapacity: Double = 0.0,
    val utilizationRatio: Double = 0.0,
    val isSafe: Boolean = true,
    val criticalPerimeter: Double = 0.0,
    val shearHeadsRequired: Boolean = false,
    val codeReference: String = "",
    val warnings: List<String> = emptyList()
) : Parcelable

/**
 * حسابات ما بعد الشد (Post Tension)
 */
@Parcelize
data class PostTensionCalculations(
    val prestressForce: Double = 0.0,
    val losses: PrestressLosses = PrestressLosses(),
    val equivalentLoad: Double = 0.0,
    val camber: Double = 0.0,
    val stressAtTransfer: Double = 0.0,
    val stressAtService: Double = 0.0,
    val isSafe: Boolean = true,
    /** Set when a number here could not be computed. While it is set, the fields above carry no result. */
    val notComputedReason: String? = null
) : Parcelable

@Parcelize
data class PrestressLosses(
    val elasticShortening: Double = 0.0,
    val creep: Double = 0.0,
    val shrinkage: Double = 0.0,
    val relaxation: Double = 0.0,
    val friction: Double = 0.0,
    val anchorage: Double = 0.0,
    val totalLoss: Double = 0.0,
    val totalLossPercentage: Double = 0.0,
    /** Set when the losses could not be computed. While it is set, the components above carry no result. */
    val notComputedReason: String? = null
) : Parcelable

/**
 * شروط التثبيت (Support Conditions)
 */
@Parcelize
enum class SupportCondition : Parcelable { 
    SIMPLY_SUPPORTED, 
    CONTINUOUS, 
    CANTILEVER,
    // Table 9.3.1.1 prints its own row for a member continuous at one end and simply supported at
    // the other (l/18.5 for beams). It was missing, so a propped beam was checked on the simply
    // supported row. Appended last so the existing ordinals, and anything that serialises them,
    // do not shift.
    ONE_END_CONTINUOUS
}

/**
 * موقع سيخ التسليح (Bar Location)
 */
@Parcelize
enum class BarLocation : Parcelable { 
    TOP, 
    BOTTOM, 
    SIDE 
}

/**
 * نوع طلاء الحديد (Coating Type)
 */
@Parcelize
enum class CoatingType : Parcelable { 
    UNCOATED, 
    EPOXY_COATED, 
    GALVANIZED 
}

/**
 * ملخص المشروع (Project Summary)
 */
@Parcelize
data class ProjectSummary(
    val totalConcrete: Double = 0.0,
    val totalSteel: Double = 0.0,
    val totalCost: Double = 0.0,
    val designCount: Int = 0,
    /** Designs whose saved totalCost is > 0. Designs without a cost estimate are not priced, not free. */
    val pricedDesignCount: Int = 0,
    /** Designs whose quantities are provisional; their steel is left out of totalSteel. */
    val provisionalDesignCount: Int = 0,
    val costEfficiencyIndex: Double = 1.0,
    val costBreakdown: Map<String, Double> = emptyMap(),
    /** Non-null = totals exclude withheld quantities/costs (e.g. flat-slab steel); show as a partial known subtotal, not a project total. */
    val partialCostNote: String? = null
) : Parcelable
