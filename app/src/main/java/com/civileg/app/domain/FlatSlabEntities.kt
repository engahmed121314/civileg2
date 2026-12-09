package com.civileg.app.domain

import com.civileg.app.domain.entities.CheckDirection
import com.civileg.app.domain.entities.UtilizationBearing

// ══════════════════════════════════════════════════════════════════
// ENUMS
// ══════════════════════════════════════════════════════════════════

enum class PanelType(val displayName: String) {
    INTERIOR("Interior Panel"),
    EDGE("Edge Panel"),
    CORNER("Corner Panel")
}

enum class DesignMethod(val displayName: String) {
    DDM("Direct Design Method"),
    EFM("Equivalent Frame Method")
}

// ══════════════════════════════════════════════════════════════════
// INPUT
// ══════════════════════════════════════════════════════════════════

data class FlatSlabInput(
    val panelType: PanelType = PanelType.INTERIOR,
    val designMethod: DesignMethod = DesignMethod.DDM,
    val lx: Double = 6000.0,           // mm (shorter span)
    val ly: Double = 7500.0,           // mm (longer span)
    val slabThickness: Double = 250.0, // mm
    val dropThickness: Double = 0.0,   // mm (0 = no drop)
    val dropSizeX: Double = 0.0,       // mm
    val dropSizeY: Double = 0.0,       // mm
    val columnWidth: Double = 400.0,   // mm
    val columnDepth: Double = 400.0,   // mm
    val fcu: Double = 30.0,            // MPa
    val fy: Double = 400.0,            // MPa
    val liveLoad: Double = 3.0,        // kN/m2
    val floorFinish: Double = 2.0,     // kN/m2
    val numberOfFloors: Int = 10,
    val clearCover: Double = 25.0,     // mm
    val storyHeight: Double = 3.0,     // m
    /** Clear distance in mm from the column face to the free edge, for the edge and corner outer punching section
     *  (ECP 203-2025 4-2-2-3 item 3-b, Fig 4-14). Null when it was not entered: the outline is then taken on the
     *  column face, the smallest outline and so the most stud rows. Last in the constructor so existing positional
     *  callers keep their meaning. */
    val edgeOffsetMm: Double? = null
)

// ══════════════════════════════════════════════════════════════════
// COMPLETE FLAT SLAB RESULT
// ══════════════════════════════════════════════════════════════════

data class FlatSlabResult(
    val isSafe: Boolean,
    override val utilizationRatio: Double,
    val totalDeadLoad: Double,
    val totalFactoredLoad: Double,
    val panelMomentX: Double,
    val panelMomentY: Double,
    val columnStripMomentPos: Double,
    val columnStripMomentNeg: Double,
    val middleStripMomentPos: Double,
    val middleStripMomentNeg: Double,
    val columnStripWidthX: Double,
    val columnStripWidthY: Double,
    val columnStripTopRebar: RebarResult,
    val columnStripBotRebar: RebarResult,
    val middleStripTopRebar: RebarResult,
    val middleStripBotRebar: RebarResult,
    val punchingShearOk: Boolean,
    val punchingShearVu: Double,
    val punchingShearVc: Double,
    val punchingPerimeter: Double,
    val punchingReinforcement: RebarResult?,
    val dropRequired: Boolean,
    val dropThickness: Double,
    val deflectionOk: Boolean,
    val deflection: Double,
    val allowableDeflection: Double,
    val concreteVolumePerPanel: Double,
    val steelWeightPerPanel: Double,
    val warnings: List<String> = emptyList(),
    /** English twin of [warnings], index-parallel; empty on a result that is not migrated (the export then prints [warnings]). */
    val warningsEn: List<String>? = emptyList(), // null when the row predates the field (a restored design)
    val codeNotes: List<String> = emptyList(),
    val safetyChecks: List<SafetyCheckItem> = emptyList(),
    val calculationSteps: List<com.civileg.app.domain.entities.CalculationStep> = emptyList(),
    /** Y-direction reinforcement (null for engines that design X only). */
    val columnStripTopRebarY: RebarResult? = null,
    val columnStripBotRebarY: RebarResult? = null,
    val middleStripTopRebarY: RebarResult? = null,
    val middleStripBotRebarY: RebarResult? = null,
    /** false = deflection was NOT ASSESSED; deflectionOk/deflection/allowableDeflection are then meaningless. */
    val deflectionAssessed: Boolean = true,
    /** Non-null = verdict is NOT ASSESSED (method not applicable and no known failure). isSafe is false then; show this text instead of PASS/FAIL. */
    val notAssessedReason: String? = null,
    /** English mirror of [notAssessedReason] for the English-only PDF report; null whenever the reason is null. */
    val notAssessedReasonEn: String? = null,
    /**
     * The engine's own phrase for what [utilizationRatio] belongs to: "Governing: <check>" when every check in the
     * design was assessed, "Largest assessed: <check>" when at least one check was not (e.g. "Governing: flexure,
     * Col-strip bottom (X)"). The screen row and the report row print this one string verbatim. Null on engines
     * that do not name a basis.
     */
    val utilizationBasis: String? = null,
    /** TRUE when [utilizationRatio] is the engine's failure placeholder, not a measured ratio.
     *  Declared here, not only on the interface, so a flat slab engine can set the state it reports. */
    override val utilizationIsFailureMarker: Boolean = false,
    /** With the marker: the real ratio when the engine could still form one, else null. */
    override val utilizationMeasuredRatio: Double? = null,
    /** With the marker: the failed or not-formed check by name with its clause, so an n/a is never anonymous. */
    override val utilizationMarkerCheck: String? = null
) : UtilizationBearing

/**
 * One reason this panel has no design, as the code or the input states it. [clause] is the clause that sets the limit,
 * and null when the refusal is the panel's own geometry rather than a code limit: an input error has no clause, and
 * inventing one would cite the code for something it does not say.
 */
data class FlatSlabRefusal(
    val limitAr: String,
    val limitEn: String,
    val clause: String?
)

/**
 * What a flat-slab engine returns. [Designed] is the only shape that carries numbers. When the panel is outside the
 * method's limits, or its geometry is inconsistent, the engine stops before the arithmetic and returns [OutOfScope],
 * so no surface holds a moment, a bar or a deflection that it could print for a panel that has no design.
 */
sealed interface FlatSlabOutcome {
    data class Designed(val result: FlatSlabResult) : FlatSlabOutcome

    data class OutOfScope(
        /** Why there is no design; never empty. */
        val refusals: List<FlatSlabRefusal>,
        /** What was formed before the gate: code, method, materials, loads, geometry. No method output. */
        val codeNotes: List<String>,
        val warnings: List<String> = emptyList(),
        val warningsEn: List<String> = emptyList()
    ) : FlatSlabOutcome

    /**
     * The design, for a caller that has established this is [Designed]. It throws on [OutOfScope], so a surface that
     * reaches for numbers without handling the refusal fails loudly instead of printing nothing or a zero.
     */
    val designed: FlatSlabResult get() = (this as Designed).result
}

data class SafetyCheckItem(
    val name: String,
    val calculated: Double,
    val limit: Double,
    val unit: String,
    val passed: Boolean,
    /** true = informational comparison row, not a code verdict: it must never count as PASS or FAIL
     *  in any banner, tally or status line. Keep passed=false on such rows so nothing reads them as a pass. */
    val informational: Boolean = false,
    /** Which way the row passes against [limit]: MINIMUM when the limit is a floor (a minimum thickness). */
    val direction: CheckDirection = CheckDirection.CAPACITY
)
