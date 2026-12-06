package com.civileg.app.domain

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
    val storyHeight: Double = 3.0      // m
)

// ══════════════════════════════════════════════════════════════════
// COMPLETE FLAT SLAB RESULT
// ══════════════════════════════════════════════════════════════════

data class FlatSlabResult(
    val isSafe: Boolean,
    val utilizationRatio: Double,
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
    /**
     * The ECP 203-2025 6-2-5-7-2 waiver decision, stated in one line: whether it is taken, what the clause requires,
     * and which condition the page has no input for. Null where the selected code has no such clause (ACI, SBC).
     */
    val momentTransferWaiver: String? = null,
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
    val utilizationBasis: String? = null
)

/**
 * The state a flat slab result holds, read off the result itself and never chosen to read like one: a reason on the
 * result means a required check was not assessed (INCOMPLETE); otherwise a design whose checks passed is COMPLETE and
 * a design with a failed check is FAIL. Every surface prints this word, so the sheet, the drawing header and the report
 * cannot describe the same design two ways. The names match the persisted assessment key (DesignRepository).
 */
enum class FlatSlabState { COMPLETE, INCOMPLETE, FAIL }

val FlatSlabResult.assessment: FlatSlabState
    get() = when {
        notAssessedReason != null -> FlatSlabState.INCOMPLETE
        isSafe -> FlatSlabState.COMPLETE
        else -> FlatSlabState.FAIL
    }

data class SafetyCheckItem(
    val name: String,
    val calculated: Double,
    val limit: Double,
    val unit: String,
    val passed: Boolean,
    /** true = informational comparison row, not a code verdict: it must never count as PASS or FAIL
     *  in any banner, tally or status line. Keep passed=false on such rows so nothing reads them as a pass. */
    val informational: Boolean = false
)
