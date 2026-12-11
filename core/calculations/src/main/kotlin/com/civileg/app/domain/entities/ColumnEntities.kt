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
/**
 * The confinement detail a column drawing and its bar schedule need, carried on the result so a drawing is not built from
 * a design it cannot see.
 *
 * SBC 304-CR-18: 18.7.5.1 gives lo, the length of the critical region at each end; 18.7.5.3 gives the hoop spacing inside
 * it; 18.7.5.5 gives the spacing beyond it; the development length is the longitudinal bar's, from the engine's own
 * clause. The engine computed all of these before this type existed and printed them on one card; the drawing, the bar
 * schedule and the quantity had no way to reach them.
 */
@Parcelize
data class ColumnConfinementDetail(
    val hingeZoneLengthMm: Double,
    val hoopSpacingInHingeZoneMm: Double,
    val hingeTieCount: Int,
    val hoopSpacingBeyondHingeZoneMm: Double,
    /**
     * Cross ties the confined length needs, or null where the path that formed the detail counts none. The live column
     * page has no cross-tie count of its own, and a zero here would print as "no cross ties required", which is a claim
     * that path never made.
     */
    val crossTiesRequired: Int?,
    val developmentLengthMm: Double
) : Parcelable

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
     * The longitudinal steel ratio against its limit: 10.6.1.1 in an ordinary column, 18.7.4.1 in a special moment
     * frame column. Null on the unstable-section return, where no design is formed and a ratio would be a number about
     * a section that was never designed.
     */
    val longitudinalRatioCheck: LongitudinalRatioCheck? = null,
    /**
     * The confinement design, when the design formed one: lo, the hoop spacing inside the critical region and beyond it,
     * the tie count, the cross ties and the longitudinal bar's development length. Null on a non-seismic design, which
     * computes no confinement, and on the unstable-section return.
     */
    val confinement: ColumnConfinementDetail? = null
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

/**
 * Longitudinal steel ratio against the limit that governs it, as a comparison with a failure state.
 *
 * SBC 304-CR-2018 10.6.1.1: "area of longitudinal reinforcement shall be at least 0.01Ag but shall not exceed 0.08Ag".
 * 18.7.4.1, under 18.7 Columns of special moment frames: "Area of longitudinal reinforcement, Ast, shall be at least
 * 0.01Ag and shall not exceed 0.06Ag." Neither clause is a table, so no table is named.
 *
 * This is the ratio the section is built at against the limit for the mode it is in, not a restatement of the 0.08 the
 * capacity helper applies on its own: that cap silently lowered the area it was given and reported nothing, so a column
 * at any ratio read as passing.
 */
@Parcelize
data class LongitudinalRatioCheck(
    val ratioPercent: Double,
    val minPercent: Double,
    val maxPercent: Double,
    val isSafe: Boolean,
    /** The clause that gives the limit for this mode, in the words of the print. */
    val clause: String
) : Parcelable {

    companion object {
        /** 10.6.1.1 and 18.7.4.1: at least 0.01Ag. */
        const val MIN_PERCENT = 1.0

        /** 10.6.1.1: not more than 0.08Ag. */
        const val MAX_PERCENT = 8.0

        /** 18.7.4.1: not more than 0.06Ag in a column of a special moment frame. */
        const val MAX_PERCENT_SPECIAL_MOMENT_FRAME = 6.0

        fun clauseFor(specialMomentFrame: Boolean): String = if (specialMomentFrame)
            "SBC 304-CR-2018 18.7.4.1 (column of a special moment frame): at least 0.01Ag and not more than 0.06Ag"
        else "SBC 304-CR-2018 10.6.1.1: at least 0.01Ag and not more than 0.08Ag"

        /**
         * The rule in one place: the ratio the section is built at, against the limit that governs it. A pure function of
         * the provided area, the gross area and the mode, so the comparison can be exercised at its boundary without a
         * section the engine can select - which is the band between 0.06 and 0.08, where seismic mode fails and ordinary
         * mode passes on the same ratio.
         */
        fun of(providedMm2: Double, grossAreaMm2: Double, specialMomentFrame: Boolean): LongitudinalRatioCheck {
            val ratioPercent = if (grossAreaMm2 > 0.0) providedMm2 / grossAreaMm2 * 100.0 else 0.0
            val maxPercent = if (specialMomentFrame) MAX_PERCENT_SPECIAL_MOMENT_FRAME else MAX_PERCENT
            return LongitudinalRatioCheck(
                ratioPercent = ratioPercent,
                minPercent = MIN_PERCENT,
                maxPercent = maxPercent,
                isSafe = ratioPercent >= MIN_PERCENT - 1e-9 && ratioPercent <= maxPercent + 1e-9,
                clause = clauseFor(specialMomentFrame)
            )
        }
    }
}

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
