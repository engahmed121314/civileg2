package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.RawValue

/**
 * جميع أنواع البلاطات الخرسانية المدعومة في التطبيق
 */
sealed class SlabType(val displayName: String, val codeReference: String) : Parcelable {
    
    @Parcelize
    data class Solid(
        val thickness: Double,
        val shortSpan: Double,
        val longSpan: Double,
        val supportConditions: @RawValue SlabSupportConditions
    ) : SlabType("Solid Slab", "ECP 203-6.2 / ACI 318-8.3")
    
    @Parcelize
    data class OneWay(
        val thickness: Double,
        val span: Double,
        val width: Double,
        /** Support condition of the span ends; read by the SBC one-way engine only. */
        val endCondition: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED,
        /**
         * SBC 304-CR-18 6.5.1(d): at least two spans. Read by the SBC one-way engine only, and only where the user
         * marked the span CONTINUOUS. Null means the page did not state it, and Table 6.5.2's coefficients are then
         * refused - a single span the page cannot show to be continuous is designed as a single span.
         */
        val atLeastTwoSpans: Boolean? = null,
        /**
         * SBC 304-CR-18 6.5.1(e): the longer of two adjacent spans does not exceed the shorter by more than 20 per
         * cent. Read by the SBC one-way engine only. Null means not stated, and Table 6.5.2 is refused.
         */
        val adjacentSpansWithin20Percent: Boolean? = null
    ) : SlabType("One-Way Slab", "ECP 203-6.2.1 / ACI 318-8.3.1")
    
    @Parcelize
    data class TwoWay(
        val thickness: Double,
        val shortSpan: Double,
        val longSpan: Double,
        val supportConditions: @RawValue SlabSupportConditions,
        val dropPanel: Boolean = false,
        val columnCapital: Boolean = false
    ) : SlabType("Two-Way Slab", "ECP 203-6.2.2 / ACI 318-8.4")
    
    @Parcelize
    data class Hordi(
        val totalThickness: Double,
        val ribWidth: Double,
        val ribSpacing: Double,
        val blockWidth: Double,
        val blockHeight: Double,
        val span: Double,
        val supportConditions: @RawValue SlabSupportConditions
    ) : SlabType("Hollow Block (Hordi) Slab", "ECP 203-6.4 / SBC 304-9.8")
    
    @Parcelize
    data class Waffle(
        val totalThickness: Double,
        val ribWidth: Double,
        val ribDepth: Double,
        val ribSpacing: Double,
        val shortSpan: Double,
        val longSpan: Double,
        val supportConditions: @RawValue SlabSupportConditions,
        /** Optional positive strip moment kNm/m and adopted web section data. All three or none. */
        val analysisMomentKnMPerM: Double? = null,
        val adoptedEffectiveDepthMm: Double? = null,
        val adoptedSteelAreaMm2PerRib: Double? = null,
        /** Optional factored shear kN per metre of width, at the same section as [analysisMomentKnMPerM]: the demand
         *  row (a) of Table 22.5.5.1 needs both. Without it the rib shear check of 8.8.1.5 cannot run. */
        val analysisShearKnPerM: Double? = null
    ) : SlabType("Waffle Slab", "ACI 318-8.4 / ECP 203-6.4")
    
    @Parcelize
    data class PostTensioned(
        val thickness: Double,
        val shortSpan: Double,
        val longSpan: Double,
        val tendonType: TendonType,
        /** Effective prestress force after losses, kN per metre of width. */
        val prestressForce: Double,
        /** Tendon distance below the section centroid at midspan, mm. */
        val eccentricity: Double,
        val supportConditions: @RawValue SlabSupportConditions,
        /** Tendon area, mm2 per metre. Null when not entered: ultimate flexure is then NOT ASSESSED. */
        val tendonAreaMm2PerM: Double? = null,
        /** Tendon ultimate strength fpu, MPa. Null when not entered. */
        val tendonStrengthMpa: Double? = null
    ) : SlabType("Post-Tensioned Slab", "ACI 318 / SBC 304")

    @Parcelize
    data class FlatPlate(
        val thickness: Double,
        val panelLength: Double,
        val panelWidth: Double,
        val columnSize: Double
    ) : SlabType("Flat Plate", "ACI 318-8.4 / ECP 203-6.5")

    @Parcelize
    data class FlatSlab(
        val thickness: Double,
        val dropPanelThickness: Double,
        val dropPanelSize: Double,
        val panelLength: Double,
        val panelWidth: Double,
        val columnSize: Double
    ) : SlabType("Flat Slab with Drop Panels", "ACI 318-8.4 / ECP 203-6.5")

    @Parcelize
    data class Precast(
        val thickness: Double,
        val width: Double,
        val length: Double,
        val toppingThickness: Double,
        val prestressType: PrestressType,
        /** Which entered dimension the plank spans between bearings; the other one is the loaded width. An entered fact, not an assumption. */
        val spanDirection: PrecastSpanDirection = PrecastSpanDirection.LENGTH
    ) : SlabType("Precast Slab", "ACI 318 / SBC 304")
}

@Parcelize
enum class TendonType(val displayName: String) : Parcelable { BONDED("Bonded"), UNBONDED("Unbonded"), EXTERNAL("External") }

@Parcelize
enum class PrestressType(val displayName: String) : Parcelable { PRETENSIONED("Pretensioned"), POSTTENSIONED("Post-tensioned") }

@Parcelize
enum class PrecastSpanDirection(val displayName: String) : Parcelable {
    LENGTH("Spans the length, loaded over the width"),
    WIDTH("Spans the width, loaded over the length")
}

@Parcelize
data class SlabSupportConditions(
    val edgeA: EdgeCondition,
    val edgeB: EdgeCondition,
    val edgeC: EdgeCondition,
    val edgeD: EdgeCondition
) : Parcelable

@Parcelize
enum class EdgeCondition : Parcelable { FIXED, SIMPLY_SUPPORTED, FREE, CONTINUOUS }

@Parcelize
data class SlabDesignResult(
    val requiredReinforcement: Double,
    val providedReinforcement: Double,
    val barDiameter: Double,
    val barSpacing: Double,
    val minThickness: Double,
    val shearCapacity: Double,
    val isSafe: Boolean,
    override val utilizationRatio: Double,
    val warnings: List<String> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    /** Machine-readable qualification: false when an input material property
     * (bar surface/bond class) was not declared and the result rests on a
     * conservative estimate. A false value blocks engineering acceptance even
     * when every numeric check passed. Default FALSE (fail-closed): an engine
     * that omits this field has NOT assessed bond class and must not read as
     * assessed; engines that evaluate it set the value explicitly. */
    val bondClassAssessed: Boolean = false,
    /** The caller's selected bar surface/bond class, carried for traceability
     * through solved inputs, results and persisted outputs. NULL marks results
     * that predate this contract (legacy payloads); UNKNOWN marks an explicit
     * non-declaration. A non-null value is the SELECTION, not an assessment:
     * engines that do not consume it still carry it with assessed=false. */
    val barBondClass: BarBondClass? = null,
    /** Deflection/serviceability qualification: TRUE when the engine evaluated a span/depth ratio
     * (a deemed-to-satisfy table applied to this member). FALSE when the check did not run because an
     * input is missing or the table does not reach the member. It says the ratio was computed, not that
     * the code accepts it: that distinction is [serviceabilityCodeAcceptance]. */
    val serviceabilityAssessed: Boolean = false,
    /** TRUE when the deflection check that ran is a code acceptance for this member. FALSE when the
     * ratio came from applying a table that does not cover it - the SBC 304-CR 2018 and ACI 318M-14
     * beam table applied to a joist - which is an approximation and keeps the verdict INCOMPLETE.
     * NULL on payloads that predate the field: a legacy result recorded only whether the check was
     * assessed, and its verdict must keep the meaning it had when it was written, so a recorded
     * failure can never be downgraded to an unassessed check by reopening it. */
    val serviceabilityCodeAcceptance: Boolean? = null,
    /** Structured: TRUE when an actually assessed check failed (flexure, shear, geometry,
     * adopted steel, or a declared deflection check). FALSE when every assessed check passed
     * (missing inputs may still block acceptance). NULL = the engine did not report it (legacy). */
    val assessedFailure: Boolean? = null,
    /** TRUE when utilizationRatio holds the engine's fixed marker value (2.0) instead of a measured
     * ratio: the result failed a check that has no ratio (for example a bar layout that does not fit
     * the rib) or a ratio could not be formed. The numeric value is unchanged for existing consumers;
     * displays must show "n/a" for it, not a percentage. Default FALSE: every other result carries a
     * measured ratio. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With utilizationIsFailureMarker: the real max(shear, steel-area) ratio when the engine could
     * form one (a genuine overload still reads as its percentage), else null. NULL elsewhere. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With utilizationIsFailureMarker: the failed check by name with its clause or reference, so the
     * n/a display is never anonymous. NULL when no marker or the engine could not name one. */
    override val utilizationMarkerCheck: String? = null,
    /** Secondary/distribution reinforcement perpendicular to the main steel of a
     * one-way slab, ECP 203-2025 6-2-1-2-3 item 7: not less than
     * 1/5 of the main steel and not fewer than 4 bars/m. 0.0 when not applicable
     * (two-way strips: both directions are main steel) or not implemented. */
    val secondaryReinforcement: Double = 0.0,
    val secondaryBarDiameter: Double = 0.0,
    val secondaryBarSpacing: Double = 0.0,
    /** English twin of [warnings], index-parallel; empty when the engine is not migrated (the sheet then prints [warnings]). */
    val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
    /** Warnings that mean an input or condition is missing, so they can never be read as a failed
     *  check. The engine that produced the result fills this list; readers classify from it and never
     *  from warning text. NULL on payloads that predate the field. */
    val missingInputWarnings: List<String>? = null,
    /** The checks that failed, named by the engine that ran them, filled whenever the engine sets
     *  [assessedFailure]. A verdict reads this and never a warning list, so a failed check cannot lose
     *  its reason by also appearing among the missing-input warnings. NULL on payloads that predate
     *  the field; readers then fall back to the warning list. */
    val failedCheckReasons: List<String>? = null,
    /** The topping mesh an engine actually designed, in square millimetres per metre of width IN EACH
     * DIRECTION (a mesh is two layers crossing, so the weight counts it twice). NULL when the engine
     * designs no topping mesh - the ECP and ACI hordi engines do not - so a weight that needs it can
     * tell "no mesh designed" from "a mesh of zero area", and neither is a number invented here. */
    val toppingMeshAreaPerMetre: Double? = null,
) : Parcelable, UtilizationBearing {
    /** Engineering acceptance: the numeric aggregate AND every qualification
     * dimension. Derived, never stored — it cannot drift from its components
     * and legacy payloads can never carry it. FALSE for all current results
     * because serviceability is unassessed. */
    val engineeringAcceptance: Boolean
        get() = isSafe && bondClassAssessed && serviceabilityAssessed && barBondClass != null && barBondClass != BarBondClass.UNKNOWN
}

@Parcelize
data class AdvancedSlabResult(
    val slabType: SlabType,
    val flexureResult: SlabDesignResult,
    val shearCheck: ShearCheckResult,
    /** The deflection check is optional. NULL means it did not run: no row, no verdict, and it never holds the
     *  result back, because an optional check the user did not ask for is not a missing input. */
    val deflectionCheck: DeflectionCheckResult?,
    val punchingShearCheck: PunchingShearCheckResult?,
    val reinforcementLayout: ReinforcementLayout,
    val concreteVolume: Double,
    val formworkArea: Double,
    val inventoryAnalysis: InventoryAnalysisResult?,
    val postTensionCalculations: PostTensionCalculations?,
    val warnings: List<String>,
    /** English twin of [warnings], index-parallel; empty when the engine is not migrated (the sheet then prints [warnings]). */
    val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
    val codeNotes: List<String>,
    val waffleReview: WaffleCodeReview? = null,
    /** The second punching section, at d/2 outside a drop panel. NULL when the kind has no drop, or when the page could not form the section (the refusal then travels in missingInputWarnings). */
    val punchingOutsideDropCheck: PunchingShearCheckResult? = null,
    /** True when [concreteVolume] and [formworkArea] are per metre of width: a strip page whose inputs are a span
     *  and a section, with no panel width entered. Every label must then say "/m of width". */
    val perMetreOfWidth: Boolean = false,
    /** Why this result is not a complete assessment, in the words the page prints; null when it is complete.
     *  A result whose own checks did not all run says so on itself, so a consumer never has to infer incompleteness
     *  from a zero, from [flexureResult.assessedFailure], or from a phrase buried in [codeNotes]. Last in the
     *  constructor so every existing caller keeps its meaning. */
    val notAssessedReason: String? = null,
    /** English mirror of [notAssessedReason] for the English export; null whenever the reason is null. */
    val notAssessedReasonEn: String? = null,
    /** False when [concreteVolume] and [formworkArea] are not quantities at all: nothing was taken off, and the zeros
     *  are the shape of the fields rather than a measured nil. A reader then says so instead of inferring it from a
     *  zero, which cannot tell "no take-off was issued" from "the take-off found nothing". Appended last so every
     *  existing caller keeps its meaning. */
    val quantitiesComputed: Boolean = true
) : Parcelable

@Parcelize
data class ReinforcementLayout(
    val topBars: BarLayout,
    val bottomBars: BarLayout,
    val distributionBars: BarLayout?,
    val additionalBars: List<BarLayout>
) : Parcelable

@Parcelize
data class BarLayout(
    val diameter: Double,
    val spacing: Double,
    val direction: BarDirection,
    val length: Double,
    val numberOfBars: Int
) : Parcelable

@Parcelize
enum class BarDirection : Parcelable { SHORT, LONG, BOTH, DIAGONAL }

/** Sourced partial two-way-joist review, never a complete panel design or fabrication schedule. */
@Parcelize
data class WaffleReviewCheck(val name: String, val actual: Double, val limit: Double, val unit: String, val passed: Boolean, val source: String) : Parcelable

@Parcelize
data class WaffleSectionReview(
    val momentPerRibKnM: Double,
    val effectiveDepthMm: Double,
    val steelAreaMm2: Double,
    val beta1: Double,
    val compressionBlockMm: Double,
    val neutralAxisMm: Double,
    val tensileStrain: Double,
    val phi: Double,
    val phiMnKnM: Double,
    val passed: Boolean
) : Parcelable

@Parcelize
data class WaffleCodeReview(
    val referenceLabel: String,
    val geometryChecks: List<WaffleReviewCheck>,
    val toppingTemperatureMinimumMm2PerM: Double,
    val toppingTemperatureMaxSpacingMm: Double,
    val section: WaffleSectionReview? = null,
    val notes: List<String> = emptyList()
) : Parcelable {
    val hasFailure: Boolean get() = geometryChecks.any { !it.passed } || section?.passed == false
    val assessment: String get() = if (hasFailure) "FAIL" else "INCOMPLETE"
}
