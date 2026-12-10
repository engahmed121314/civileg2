package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.GenericSafetyCheck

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
data class DrawingResultSummary(
    val isSafe: Boolean = true,
    val utilizationRatio: Double = 0.0,
    val concreteVolume: Double = 0.0,       // m³
    val steelWeight: Double = 0.0,          // kg
    /**
     * The sentence that says what [steelWeight] is, taken from the element's own basis object (BeamSteelBasis.NOTE and
     * its siblings). That is the same object the BOQ row takes its sentence from, so the sheet and the BOQ cannot
     * describe one figure two ways. Null means no basis was recorded for the figure.
     */
    val steelBasis: String? = null,
    /**
     * True only when [steelWeight] is a figure a reader may take as a quantity: the design's own bar weight, in the
     * shape its basis sentence describes. False for a ratio estimate (the tank's kg per m3) and for a figure no
     * sentence describes (a per-metre figure where the sentence describes a whole-member total). False prints no
     * steel figure at all: a number with a hedge is worse than no number.
     */
    val steelIsQuantity: Boolean = false,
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
     * The title block's steel row, or null when the figure may not be printed as a quantity. One place decides, so the
     * three title-block layouts cannot disagree about whether a steel figure is issued.
     */
    val steelLine: String? get() = if (steelIsQuantity) String.format(java.util.Locale.US, "STEEL: %.1f kg", steelWeight) else null

    /**
     * The basis sentence, wrapped for the sheet: the words that say what the number is. Empty when no figure is issued.
     *
     * The sheet prints these lines in the same box as the figure, directly under it, so the number and the sentence
     * that qualifies it are read together; a note in a separate block leaves the reader matching one to the other.
     */
    val steelBasisLines: List<String>
        get() {
            val basis = steelBasis ?: return emptyList()
            if (!steelIsQuantity) return emptyList()
            return wrapNote("BASIS: $basis", SHEET_BLOCK_CHARS)
        }

    /** Formatted utilization percentage, e.g. "65.3%" */
    val utilizationPercent: String get() = "%.1f%%".format(utilizationRatio * 100.0)

    /** True when the code review is incomplete or any listed check has no result: the badge can never read PASS. */
    val acceptanceIncomplete: Boolean get() = !codeAcceptanceComplete || safetyChecks.any { it.notAssessed }

    /** PASS/FAIL label for safety status */
    val safetyLabel: String get() = if (listedChecksFailed) "FAIL" else if (acceptanceIncomplete) "UNVERIFIED" else if (isSafe) "PASS" else "FAIL"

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

/** Rows in the result summary strip (one short text line per row), when every row is drawn. */
const val SUMMARY_STRIP_ROWS = 6

/** Rows the stacked strip actually occupies for this summary: the steel row exists only when the figure may be printed. */
fun stackedSummaryStripRows(summary: DrawingResultSummary): Int =
    SUMMARY_STRIP_ROWS - (if (summary.steelLine == null) 1 else 0)

/**
 * The measured sheet block's lines, in draw order, each with whether it is the bold status row. Public so a test can
 * read the block's text without rendering the sheet, and so the sheet and the test cannot disagree about what it says.
 *
 * The steel row is added only when [DrawingResultSummary.steelLine] exists: a figure whose basis is an indicative ratio,
 * or a different quantity from the one its sentence describes, is not printed at all.
 */
fun sheetBlockLines(
    summary: DrawingResultSummary?,
    drawingTitle: String,
    designCode: String,
    /**
     * The project this sheet names, or null when none was saved. Defaulted so the callers that assert the block's
     * numbers do not have to name a project; the drawing passes the saved one. The line is emitted here and only
     * here, so no drawing can print a project the helper did not produce.
     */
    projectName: String? = null
): List<Pair<String, Boolean>> {
    val us = java.util.Locale.US
    val lines = mutableListOf<Pair<String, Boolean>>() // text, bold/status row
    if (summary != null) {
        val status = if (summary.listedChecksFailed) "UNSAFE" else if (summary.acceptanceIncomplete) "UNVERIFIED" else if (summary.isSafe) "SAFE" else "UNSAFE"
        // Nov 29 rule: a check that is not computed is not counted or named on the sheet; the plain note carries it.
        val total = summary.safetyChecks.size - summary.notAssessedCheckCount
        val passed = total - summary.failedCheckCount
        lines += "STATUS: $status" to true
        lines += (if (total == 0) "CHECKS: N/A"
            else if (!summary.codeAcceptanceComplete) "CHECKS: $passed/$total PASS (LISTED ONLY)" else "CHECKS: $passed/$total PASS") to false
        lines += (summary.utilizationText ?: String.format(us, "UTIL: %.1f%%", summary.utilizationRatio * 100.0)) to false
        lines += String.format(us, "CONC: %.2f m3", summary.concreteVolume) to false
        summary.steelLine?.let { lines += it to false }
        summary.steelBasisLines.forEach { lines += it to false }
    }
    // The title stands alone: the application name in front of it named the software in the project's place, and a
    // reader could not tell the project had never been entered. The project prints on its own line, from the name
    // the user saved, or not at all.
    lines += drawingTitle to true
    if (!projectName.isNullOrBlank()) lines += "PROJECT: $projectName" to false
    if (designCode.isNotBlank()) lines += "CODE: $designCode" to false
    lines += "SCALE: NTS" to false
    return lines
}

/** Characters per line in the measured sheet block at the small annotation size. */
internal const val SHEET_BLOCK_CHARS = 46

/** Greedy word wrap by character count (pure, unit-tested). */
internal fun wrapNote(text: String, maxChars: Int): List<String> {
    val out = mutableListOf<String>()
    var cur = StringBuilder()
    for (word in text.split(' ')) {
        if (cur.isNotEmpty() && cur.length + 1 + word.length > maxChars) { out.add(cur.toString()); cur = StringBuilder() }
        if (cur.isNotEmpty()) cur.append(' ')
        cur.append(word)
    }
    if (cur.isNotEmpty()) out.add(cur.toString())
    return out
}
