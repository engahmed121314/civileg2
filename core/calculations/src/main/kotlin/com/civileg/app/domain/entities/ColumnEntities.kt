package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlin.math.PI

/**
 * جميع أنواع الأعمدة المدعومة
 */
sealed class ColumnType(val displayName: String, val codeReference: String) : Parcelable {
    
    @Parcelize
    data class Rectangular(
        val width: Double,      // mm
        val depth: Double       // mm
    ) : ColumnType("Rectangular Column", "ECP 203-4.2 / ACI 318-10.3")
    
    @Parcelize
    data class Circular(
        val diameter: Double    // mm
    ) : ColumnType("Circular Column", "ECP 203-4.2 / ACI 318-10.7")
    
    @Parcelize
    data class LShaped(
        val legWidth: Double,   // mm
        val legDepth: Double,   // mm
        val thickness: Double   // mm
    ) : ColumnType("L-Shaped Column", "ACI 318-10.3 / Special Section")
    
    @Parcelize
    data class TShaped(
        val flangeWidth: Double,
        val flangeThickness: Double,
        val webWidth: Double,
        val webDepth: Double
    ) : ColumnType("T-Shaped Column", "ACI 318-10.3 / Special Section")
    
    @Parcelize
    data class Composite(
        val steelArea: Double,      // mm²
        val concreteWidth: Double,  // mm
        val concreteDepth: Double   // mm
    ) : ColumnType("Composite Column", "AISC 360-I1 / ECP 205")
    
    @Parcelize
    data class Tubular(
        val outerDiameter: Double,
        val innerDiameter: Double
    ) : ColumnType("Tubular Column", "AISC 360 / Special Section")
    
    fun getGrossArea(): Double = when (this) {
        is Rectangular -> width * depth
        is Circular -> PI * diameter * diameter / 4
        is LShaped -> (legWidth * thickness) + (legDepth - thickness) * thickness
        is TShaped -> flangeWidth * flangeThickness + webWidth * webDepth
        is Composite -> concreteWidth * concreteDepth
        is Tubular -> PI * (outerDiameter * outerDiameter - innerDiameter * innerDiameter) / 4
    }
}

/**
 * أنواع الأسقف المتصلة بالعمود
 */
@Parcelize
enum class ConnectedSlabType(val displayName: String) : Parcelable {
    SOLID("Solid Slab / مصمتة"),
    FLAT("Flat Slab / مسطحة"),
    HORDI("Hordi Slab / هوردي")
}

/**
 * ظروف تثبيت الأعمدة
 */
@Parcelize
data class ColumnEndConditions(
    val topCondition: EndCondition,
    val bottomCondition: EndCondition
) : Parcelable

@Parcelize
enum class EndCondition(val displayName: String, val effectiveLengthFactor: Double) : Parcelable {
    FIXED("Fixed", 0.65),
    PINNED("Pinned/Hinged", 1.0),
    ROLLER("Roller", 1.0),
    FREE("Free", 2.0),
    PARTIAL_FIXED("Partially Fixed", 0.8)
}

/**
 * نتيجة تصميم متقدمة للأعمدة
 */
@Parcelize
data class AdvancedColumnResult(
    val columnType: ColumnType,
    val axialCapacity: Double,
    val momentCapacityX: Double,
    val momentCapacityY: Double,
    val slendernessRatio: Double,
    val isSlender: Boolean,
    val effectiveLength: Double,
    val reinforcementResult: ReinforcementResult,
    val inventoryAnalysis: InventoryAnalysisResult?,
    val biaxialCheck: BiaxialCheckResult?,
    val punchingCheck: PunchingCheckResult?,
    val warnings: List<String>,
    val codeNotes: List<String>,
    val steelWeightPerMeter: Double = 0.0,
    val concreteVolumePerMeter: Double = 0.0,
    /**
     * Second-order moment magnification, SBC 304-CR-18 6.6.4.5: the factor of 6.6.4.5.2 (the larger of the two axes),
     * the magnified design moments of 6.6.4.5.1, whether 6.2.6 holds (delta not above 1.4) and whether a finite factor
     * exists at all. Null delta means the engine on this path reports no second-order moment (ACI, ECP).
     */
    val secondOrderDelta: Double? = null,
    val secondOrderOk: Boolean = true,
    val secondOrderStable: Boolean = true,
    val designMomentX: Double? = null,
    val designMomentY: Double? = null,
    /**
     * The ECP 203-2025 6-4-5-2 second-order effect, which is an added moment and not a factor:
     * [secondOrderDeflectionMm] is the governing deflection delta of 6-37a/b in millimetres and [additionalMoment] is
     * Madd = Pu x delta of 6-36. Neither is [secondOrderDelta]: that field is SBC 304-CR-18 6.6.4.5.2's magnification
     * factor, a different quantity that happens to share a Greek letter, and a deflection must never be written into
     * it. Null on every path that does not use the additional-moment method.
     */
    val secondOrderDeflectionMm: Double? = null,
    val additionalMoment: Double? = null,
    /**
     * The Table 6-8 upper limit this page read the column against (ECP 203-2025 6-4-5-a), for the shape and the
     * bracing condition it used. Null when the path applies no ceiling. [withinSlendernessCeiling] is false when the
     * column is above that limit on any axis, which is the state in which the code gives no method for the column.
     */
    val slendernessCeiling: Double? = null,
    val withinSlendernessCeiling: Boolean = true,
    /**
     * The check rows this page can state as name / calculated / limit / pass. Empty when no ceiling was read, which is
     * the short-column case: a column below the Table 6-7 short limit has no ceiling to be read against.
     */
    val safetyChecks: List<SafetyCheckItem> = emptyList(),
    /**
     * The 6-4-5-b state as one sentence for the check card. It is a permission this page cannot establish, not a
     * comparison, so it prints as a note beside the rows and never as a calculated value against a limit.
     */
    val relaxationNote: String? = null
) : Parcelable

/**
 * Column shear design result — used by ECPColumn, ACIColumn, SBCColumn
 */
@Parcelize
data class ColumnShearDesignResult(
    val Vu: Double,                   // factored shear force (kN)
    val Vc: Double,                   // concrete shear capacity (kN)
    val phiVc: Double,                // ECP 203: equals Vc (no φ factor; kept for compat)
    val asvPerS: Double,              // required Asv/s (mm²/mm)
    val minAsvPerS: Double,           // minimum Asv/s (mm²/mm)
    val designAsvPerS: Double,        // design Asv/s = max(required, min) (mm²/mm)
    val stirrupDiameter: Double,      // selected stirrup dia (mm)
    val stirrupSpacing: Double,       // selected spacing (mm)
    val providedAsvPerS: Double,      // provided Asv/s (mm²/mm)
    val maxSpacing: Double,           // max allowed spacing (mm)
    val needsStirrups: Boolean,       // whether stirrups are required
    val isSafe: Boolean,
    val utilizationRatio: Double = 0.0,
    val codeNotes: List<String> = emptyList()
) : Parcelable

@Parcelize
data class BiaxialCheckResult(
    val mxRatio: Double,
    val myRatio: Double,
    val interactionFactor: Double,
    val isSafe: Boolean,
    val formula: String
) : Parcelable

@Parcelize
data class PunchingCheckResult(
    val appliedShear: Double,
    val capacity: Double,
    val isSafe: Boolean,
    val hasCap: Boolean,
    val criticalPerimeter: Double,
    /** False when the check could not be evaluated; [note] then says why and [isSafe] carries no verdict. */
    val assessed: Boolean = true,
    val note: String? = null
) : Parcelable

/**
 * Slenderness check result per ECP 203 §4-2-3
 */
@Parcelize
data class SlendernessCheckResult(
    val slendernessRatio: Double,       // λ = KL/r
    val threshold: Double,              // 15 (braced) or 10 (unbraced)
    val isShortColumn: Boolean,         // λ ≤ threshold
    val isBraced: Boolean,
    val recommendation: String
) : Parcelable
