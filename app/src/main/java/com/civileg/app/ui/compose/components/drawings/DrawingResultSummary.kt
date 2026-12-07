package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.GenericSafetyCheck

/** A sheet's verdict, in the three states the app has. See [DrawingResultSummary.sheetStatus]. */
enum class SheetStatus(val text: String) {
    FAIL("FAIL"),
    PRELIMINARY("PRELIMINARY"),
    PASS("PASS")
}

/**
 * Comprehensive summary of calculation results that drawings can render.
 * Bridges the architectural gap where drawings received only geometric primitives
 * and could not display safetyChecks, utilizationRatio, material quantities, or code notes.
 *
 * Every Professional*Drawing composable should accept an optional `resultSummary`
 * parameter of this type. Call sites should populate it from their *Result data class.
 *
 * Enhanced (Round 4) with:
 * - Punching shear ratio and status
 * - Deflection ratio and status
 * - Axial load ratio for columns
 * - Crack width for serviceability checks
 * - Formwork area for BOQ integration
 */
/**
 * What [DrawingResultSummary.steelWeight] actually is.
 *
 * A title block reads as fact and is where a price gets quoted from, so the figure is printed only with the
 * basis it was computed on. [UNKNOWN] prints nothing: an unlabelled figure is the defect this enum exists to
 * stop, and a basis nobody can source gets no line at all.
 */
enum class SteelBasis {
    /** Sum of designed bars for this member. */
    TAKE_OFF,
    /** Designed stem main bars, per metre run; the whole-wall total is the bar schedule. */
    STEM_BARS_PER_M,
    /** A kg/m3 ratio times the concrete volume: not designed bars. */
    RATIO_NOT_DESIGNED,
    /** One panel's take-off on a sheet that does not say how many panels there are. */
    PER_PANEL,
    /** Nothing sourced: print no steel line. */
    UNKNOWN
}

/**
 * What [DrawingResultSummary.concreteVolume] actually is.
 *
 * Same rule as [SteelBasis]: a volume printed as a total when it is one panel's volume is a concrete order
 * twenty times short on a twenty-panel job, so the figure goes out with its basis or not at all.
 */
enum class ConcreteBasis {
    /** The volume of the member or element this sheet draws. */
    TAKE_OFF,
    /** One panel's volume on a sheet that does not say how many panels there are. */
    PER_PANEL,
    /** Nothing sourced: print no concrete line. */
    UNKNOWN
}

data class DrawingResultSummary(
    val isSafe: Boolean = true,
    val utilizationRatio: Double = 0.0,
    val concreteVolume: Double = 0.0,       // m³
    val concreteBasis: ConcreteBasis = ConcreteBasis.UNKNOWN, // what concreteVolume is; UNKNOWN prints no line
    val steelWeight: Double = 0.0,          // kg
    val steelBasis: SteelBasis = SteelBasis.UNKNOWN, // what steelWeight is; UNKNOWN prints no line
    val safetyChecks: List<GenericSafetyCheck> = emptyList(),
    val codeNotes: List<String> = emptyList(),
    val designCodeLabel: String = "",        // e.g. "ECP 203", "ACI 318", "SBC 304"
    // ── Round 4 additions ──
    val punchingShearRatio: Double = 0.0,   // V_ed / V_rd (should be ≤ 1.0)
    val deflectionRatio: Double = 0.0,      // actual / allowable (should be ≤ 1.0)
    val axialLoadRatio: Double = 0.0,       // P_u / φP_n for columns (should be ≤ 1.0)
    val crackWidth: Double = 0.0,           // mm (serviceability check)
    val codeAcceptanceComplete: Boolean = true,
    val formworkArea: Double = 0.0,         // m² (for BOQ/costing)
    /** When set, the drawing strip shows this instead of the generic "UTIL" percentage (a single named check, or n/a). */
    val utilizationText: String? = null,
    /** A listed check actually failed. Independent of [codeAcceptanceComplete]: a failure outranks an incomplete assessment on the label. */
    val listedChecksFailed: Boolean = false
) {
    /**
     * The title block's steel line, with its basis, or null when the sheet must print no steel.
     *
     * Null is a deliberate answer: a ratio or a per-panel figure printed as a total is indistinguishable
     * from a take-off, and a title block is the one place on the sheet a price gets quoted from.
     */
    /** The title block's concrete line, with its basis, or null when the sheet must print none. */
    val concreteStripText: String? get() = when (concreteBasis) {
        ConcreteBasis.TAKE_OFF ->
            String.format(java.util.Locale.US, "CONC: %.2f m3 (TAKE-OFF)", concreteVolume)
        ConcreteBasis.PER_PANEL ->
            String.format(java.util.Locale.US, "CONC: %.2f m3 (PER PANEL)", concreteVolume)
        ConcreteBasis.UNKNOWN -> null
    }

    val steelStripText: String? get() = when (steelBasis) {
        SteelBasis.TAKE_OFF ->
            String.format(java.util.Locale.US, "STEEL: %.1f kg (TAKE-OFF)", steelWeight)
        SteelBasis.STEM_BARS_PER_M ->
            String.format(java.util.Locale.US, "STEEL: %.1f kg/m (STEM BARS/m, WALL TOTAL IN SCHEDULE)", steelWeight)
        SteelBasis.RATIO_NOT_DESIGNED ->
            if (concreteVolume > 0.0) String.format(java.util.Locale.US, "STEEL: RATIO %.0f kg/m3, NOT DESIGNED", steelWeight / concreteVolume) else null
        SteelBasis.PER_PANEL ->
            String.format(java.util.Locale.US, "STEEL: %.1f kg (PER PANEL)", steelWeight)
        SteelBasis.UNKNOWN -> null
    }

    /** Formatted utilization percentage, e.g. "65.3%" */
    val utilizationPercent: String get() = "%.1f%%".format(utilizationRatio * 100.0)

    /** True when the code review is incomplete or any listed check has no result: the badge can never read PASS. */
    val acceptanceIncomplete: Boolean get() = !codeAcceptanceComplete || safetyChecks.any { it.notAssessed }

    /**
     * The sheet's one three-way state. Precedence is a listed failure, then an incomplete assessment, then safe:
     * a failed check outranks a gap, and a gap can never read PASS.
     *
     * PRELIMINARY is not a failure. It says the assessment is incomplete, and it is painted amber, not red, so a
     * reader is not told a sheet failed when nothing failed.
     */
    val sheetStatus: SheetStatus
        get() = when {
            listedChecksFailed -> SheetStatus.FAIL
            acceptanceIncomplete -> SheetStatus.PRELIMINARY
            isSafe -> SheetStatus.PASS
            else -> SheetStatus.FAIL
        }

    /** The word printed for [sheetStatus]. One mapping, so no surface can print a word of its own. */
    val safetyLabel: String get() = sheetStatus.text

    /** Number of failed safety checks */
    val failedCheckCount: Int get() = safetyChecks.count { !it.passed && !it.notAssessed && !it.informational }
    val notAssessedCheckCount: Int get() = safetyChecks.count { it.notAssessed }

    /** Formatted punching shear status */
    val punchingShearStatus: String get() = when {
        punchingShearRatio <= 0.0 -> "N/A"
        punchingShearRatio <= 1.0 -> "OK (%.2f)".format(punchingShearRatio)
        else -> "FAIL (%.2f)".format(punchingShearRatio)
    }

    /** Formatted deflection status */
    val deflectionStatus: String get() = when {
        deflectionRatio <= 0.0 -> "N/A"
        deflectionRatio <= 1.0 -> "OK (%.2f)".format(deflectionRatio)
        else -> "FAIL (%.2f)".format(deflectionRatio)
    }

    /** Formatted axial load ratio status (for columns) */
    val axialLoadStatus: String get() = when {
        axialLoadRatio <= 0.0 -> "N/A"
        axialLoadRatio <= 1.0 -> "OK (%.2f)".format(axialLoadRatio)
        else -> "OVERSTRESSED (%.2f)".format(axialLoadRatio)
    }

    /** Formatted crack width status */
    val crackWidthStatus: String get() = when {
        crackWidth <= 0.0 -> "N/A"
        crackWidth <= 0.3 -> "OK (%.2f mm)".format(crackWidth)
        else -> "EXCESSIVE (%.2f mm)".format(crackWidth)
    }
}
