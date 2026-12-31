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
    /**
     * The clause the axial capacity above is formed at, as a sheet prints it. ECP fills it: Eq 4-12-a for a column with
     * separate ties, through EcpColumnRules.eq412aAxialCapacityClause, and Eq 4-12-b / 4-12-c for a spiral one. The
     * clause travels with the number, so a reader cannot take the capacity for one equation when it came from the other.
     *
     * Null, not empty, on an engine that forms that number without one equation of its code (ACI and SBC do) and on a
     * result saved before this field existed: a page prints the row when there is a clause and leaves it out otherwise.
     */
    val axialCapacityClause: String? = null,
    val momentCapacityX: Double,
    val momentCapacityY: Double,
    /**
     * Why the two moment-capacity fields carry no number, or null when they do. Set where the page's flexure model
     * cannot answer for the member - a column past ECP 4-2-1-2's K_max, whose block is deep because it is in
     * compression rather than because its steel is under-reinforced. The steel, the axial capacity and every check
     * stand: only these two numbers are withheld, and a surface prints this sentence beside the rows instead of a zero
     * or a dash.
     *
     * A pair, not one string with both languages in it: the card prints the reader's language only, so an Arabic page
     * does not carry an English paragraph above an Arabic one. The report reads the English half, the same way
     * [ReinforcementResult.warningsEn] is read.
     */
    val momentCapacityWithheldEn: String? = null,
    val momentCapacityWithheldAr: String? = null,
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
     * The member's own quantities, kg of steel and m3 of concrete, from ColumnSteelTakeoff. These are what a card or a
     * sheet prints: the per-metre fields above are rates, and a rate on a card reads as a quantity to anyone who does not
     * notice the unit. Zero on a result saved before this field existed, which prints no row rather than a zero one.
     */
    val steelKg: Double = 0.0,
    val concreteM3: Double = 0.0,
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
     * beta_dns the second-order check was run with, ACI 318 6.6.4.4.4: the ratio of the maximum factored sustained
     * axial load to the maximum factored axial load for the same combination. Null where the engine on this path forms
     * no magnifier. It travels with the result so a page or a report can print which value produced the delta - a
     * magnifier whose beta_dns a reader cannot see is a number with no visible input.
     */
    val betaDnsUsed: Double? = null,
    /**
     * The critical buckling load of 6.6.4.4.2 about each axis, in kN, when the engine forms one per axis. Null where it
     * forms none, and on a result saved before the field existed. A single value would hide the axis the check used,
     * which is the mistake these two fields exist to make impossible.
     */
    val criticalLoadXKn: Double? = null,
    val criticalLoadYKn: Double? = null,
    /**
     * The longitudinal steel ratio against the maximum that applies to this member, and the clause that sets it.
     * Null where the engine applies the cap inside its sizing and reports nothing, and on a result saved before
     * this field existed. ACI is the one that applies a cap and reports nothing: it coerces the area to 8 per
     * cent of Ag (ACI 10.6.1.1) inside the interaction and the axial capacity, so the capacity shown is computed
     * on less steel than the bars drawn. ECP reports it: 6-4-7 (ب) caps the longitudinal steel by position and
     * the card prints the ratio, the cap and the verdict beside the bars, so a section sized past the cap says so
     * where the bars are shown.
     */
    val longitudinalSteelCheck: SteelRatioCheck? = null,
    /**
     * The seismic confined zone the column's own code requires, or null when the column has no seismic case or the
     * engine on this path computes none. Absent, never zero: a zero-length zone would read as a design that needed
     * none. [SeismicConfinementZone.reference] names the clauses the numbers came from.
     */
    val seismicConfinementZone: SeismicConfinementZone? = null,
    /**
     * The chapter-18 rows the card and the report print, in the order the chapter states them. Empty means the engine
     * formed no chapter-18 verdict - which, after this field existed, never happens silently: a member the chapter does
     * not govern gets one row saying so, and a member it governs gets a row per clause, refused when it breaks one.
     */
    val chapter18Checks: List<SafetyCheckItem> = emptyList()
) : Parcelable

/**
 * The confined zone at each end of a seismic column: how long it is, the tie spacing inside it and beyond it, and the
 * number of ties it carries, with the clauses that give each number. One type for every code, because a drawing that
 * reads them needs the same four values whichever code designed the column.
 */
@Parcelize
data class SeismicConfinementZone(
    /** lo, mm: the length of the confined zone at each end. */
    val lengthMm: Double,
    /** The tie spacing inside the zone, mm. */
    val spacingInZoneMm: Double,
    /** Ties inside the zone at each end. */
    val tiesInZone: Int,
    /** The tie spacing beyond the zone, mm. */
    val spacingOutsideMm: Double,
    /** The clauses these numbers come from, in the code's own numbering. */
    val reference: String
) : Parcelable

/**
 * A longitudinal-steel ratio compared with a maximum, with the clause it is compared against.
 *
 * The row this carries has a verdict: [isSafe] is false when the provided ratio is over the limit, so a page that
 * shows it can fail. A row that only restated the limit would tell a reader nothing the sizing had not already
 * applied.
 */
@Parcelize
data class SteelRatioCheck(
    val ratioPercent: Double,
    val limitPercent: Double,
    val clause: String,
    val isSafe: Boolean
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
    /**
     * Minimum Asv/s (mm²/mm), or null when the governing clause's minimum is not an area ratio this engine computes.
     * ECP's column minimum is a link volume of 0.25% of the concrete (6-4-7 (ح)) whose measured length the print does
     * not state, so the ECP path reports null here and says so in its notes. Null is not zero: zero would read as a
     * computed minimum of nothing.
     */
    val minAsvPerS: Double?,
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
    val formula: String,
    // False when one axis had no capacity at this axial load, so interactionFactor is a placeholder and not a sum.
    // A surface then names the check that could not run instead of printing the number.
    val formed: Boolean = true,
    /** False when the check could not be evaluated; [note] then says why and [isSafe] carries no verdict. */
    val assessed: Boolean = true,
    val note: String? = null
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

