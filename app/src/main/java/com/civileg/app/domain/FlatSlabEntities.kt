package com.civileg.app.domain

import com.civileg.app.domain.entities.CheckDirection
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.UtilizationBearing

// ══════════════════════════════════════════════════════════════════
// ENUMS
// ══════════════════════════════════════════════════════════════════

enum class PanelType(val displayName: String) {
    INTERIOR("Interior Panel"),
    EDGE("Edge Panel"),
    CORNER("Corner Panel")
}

/**
 * How the flat slab is analysed. The constant names are the persisted identity and do not change; the printed
 * name depends on the code, because the two codes give the same procedure different names - see [displayNameFor].
 */
enum class DesignMethod(private val displayName: String) {
    DDM("Direct Design Method"),
    EFM("Equivalent Frame Method");

    /**
     * The method's name as the selected code's print gives it. ECP 203 6-2-5-5 is titled
     * "التحليل الفرضي (Empirical analysis)"; ACI and SBC 8.10 is the Direct Design Method. One
     * name for both codes printed an ECP result under the other code's method, so the name is asked for with the
     * code rather than read off the constant.
     */
    fun displayNameFor(code: DesignCode): String = when {
        code != DesignCode.ECP -> displayName
        this == DDM -> "Empirical analysis (ECP 203 6-2-5-5)"
        else -> "Equivalent frame method (ECP 203 6-2-5-4)"
    }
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
    val edgeOffsetMm: Double? = null,
    /** Continuous spans in each direction, counted through this panel (SBC 304 8.10.2.1, ACI 318 8.10.2.1): the
     *  direct design method needs at least three in each direction. The default keeps every existing caller inside
     *  the limit, so nothing that used to design silently becomes a refusal. */
    val spansX: Int = 3,
    val spansY: Int = 3,
    /** Centre-to-centre length in mm of the span next to this panel on each side, or null when the panel ends the
     *  run on that side. Null is an answer, not a zero: there is no adjacent span to compare (8.10.2.2), and a zero
     *  here would compare against zero and pass every panel. */
    val prevSpanX: Double? = null,
    val nextSpanX: Double? = null,
    val prevSpanY: Double? = null,
    val nextSpanY: Double? = null,
    /** Column offset in mm from either axis of the panel centreline (8.10.2.4). The limit is 10 percent of the span
     *  in the direction of offset. */
    val columnOffsetX: Double = 0.0,
    val columnOffsetY: Double = 0.0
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
