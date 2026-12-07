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
    val warnings: List<String> = emptyList(),
    /** false = the deflection of this member was not calculated: the deemed-to-satisfy table did not
     *  reach it and no number was produced. [isSafe] is then true only in the sense that nothing failed;
     *  it is NOT a pass. Consumers show the reason, never a pass and never a failure.
     *  Default TRUE so every result written before this field existed keeps the meaning it had: a false
     *  default would silently turn correctly calculated deflections into incomplete ones. */
    val assessed: Boolean = true,
    /** Why the deflection was not calculated, English side - the sheet and the PDF print this.
     *  NULL when [assessed]. Carried as two projections rather than a pair object because this type
     *  lives in the core module and the app's [Warn] lives in the app module. */
    val notAssessedReason: String? = null,
    /** The same reason in Arabic, for the page. NULL when [assessed]. */
    val notAssessedReasonAr: String? = null
) : Parcelable

/**
 * نتائج التحقق من القص (Shear)
 */
@Parcelize
data class ShearCheckResult(
    val appliedShear: Double = 0.0,
    val shearCapacity: Double = 0.0,
    val isSafe: Boolean = true,
    val utilizationRatio: Double = 0.0,
    val criticalSection: Double = 0.0,
    val criticalPerimeter: Double = 0.0,
    val warnings: List<String> = emptyList(),
    /** false = the check could not be computed for this geometry (no verified method). isSafe is then true only in the sense
     *  that nothing failed; it is NOT a pass. Consumers show the reason and the third state, never PASS or FAIL, and
     *  never a label standing in for the calculation: the reason says which input or which check is missing. */
    val assessed: Boolean = true,
    val notAssessedReason: String? = null
) : Parcelable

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
    val calculatedWidth: Double = 0.0,
    val allowableWidth: Double = 0.0,
    val isSafe: Boolean = true,
    val codeReference: String = ""
) : Parcelable

/**
 * نتائج التحقق من طول التماسك (Development Length)
 */
@Parcelize
data class DevelopmentLengthCheckResult(
    val requiredLength: Double = 0.0,
    val availableLength: Double = 0.0,
    val isSafe: Boolean = true,
    val codeReference: String = ""
) : Parcelable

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
