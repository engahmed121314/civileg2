// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.StairResultGate

/**
 * The record of a stair the app refused to design: what the engineer entered, what stopped the run, and nothing that
 * could be read as a result.
 *
 * A refusal currently produces no page at all - `StairViewModel.exportToPdf` returns before it writes anything - so an
 * engineer whose stair the app declines has nothing to hand over. This is that page's content, kept apart from the PDF
 * writer so the content can be checked without a device: the banner, the engine's own reason, and the entered values.
 *
 * Three rules, and they are the conditions the page was approved under:
 * 1. It must not look like a design sheet: the banner comes first and the record carries no result tables.
 * 2. The reason is the engine's, verbatim, from the same `Case model support` row the results page prints - never
 *    reworded here, so the page and the screen cannot say different things about the same stop.
 * 3. It is never a route around [StairResultGate]: [of] returns null for any design-usable result, so a caller cannot
 *    turn a design into a "refusal record" and skip the design's own export path.
 */
object StairRefusalRecord {

    /** First thing on the page. */
    const val BANNER = "NO DESIGN"

    /** Under the banner, before any number. */
    const val NOTE = "Every number below was entered by the engineer, or derived before the run stopped. None of it is a design result."

    /** States what is absent, so a reader does not go looking for a thickness or a bar schedule. */
    const val ABSENT = "No design values were produced: no thickness, no reinforcement, no quantities, no cost."

    /** Where a printed number came from. Nothing on this page is a result, so there is no third value. */
    enum class Basis { ENTERED, DERIVED_BEFORE_STOP }

    data class Line(val label: String, val value: String, val basis: Basis)

    data class Record(val reason: String, val lines: List<Line>)

    /**
     * The record for [result], or null when the result is design-usable - a design has no refusal record, and this is
     * the only gate a caller needs to respect.
     */
    fun of(result: CalculatorEngine.StairResult): Record? {
        if (StairResultGate.isDesignUsable(result)) return null
        return Record(reason(result), lines(result))
    }

    /**
     * The engine's reason, exactly as the results page reads it: the `Case model support` row's own text, verbatim.
     * Only when that row carries no text does the record say what the status means, in the same words the page uses.
     */
    fun reason(result: CalculatorEngine.StairResult): String =
        result.safetyChecks
            .firstOrNull { it.notAssessed && it.name.contains("Case model support") }
            ?.reason?.takeIf { it.isNotBlank() }
            ?: if (result.calculationFailed) {
                "The calculation failed, so there is nothing to design."
            } else {
                "No analysis model for this case."
            }

    /** The entered values, then only the numbers the run produced before it stopped. */
    private fun lines(result: CalculatorEngine.StairResult): List<Line> {
        val out = ArrayList<Line>()
        out += Line("Stair type", result.type.displayNameEn, Basis.ENTERED)
        out += Line("Span", "${fmt(result.span)} m", Basis.ENTERED)
        out += Line("Riser", "${fmt(result.riser)} mm", Basis.ENTERED)
        out += Line("Tread", "${fmt(result.tread)} mm", Basis.ENTERED)
        out += Line("Stair width", "${fmt(result.stairWidthMm)} mm", Basis.ENTERED)
        out += Line("fcu", "${fmt(result.fcu)} MPa", Basis.ENTERED)
        out += Line("fy", "${fmt(result.fy)} MPa", Basis.ENTERED)
        if (result.analysisSpanM > 0.0) out += Line("Analysis span", "${fmt(result.analysisSpanM)} m", Basis.DERIVED_BEFORE_STOP)
        if (result.adoptedRunMm > 0.0) out += Line("Adopted run", "${fmt(result.adoptedRunMm)} mm", Basis.DERIVED_BEFORE_STOP)
        return out
    }

    /** Whole numbers print whole; anything else keeps two decimals. No thousands separators, no unit guessing. */
    private fun fmt(v: Double): String =
        if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.005) Math.round(v).toString()
        else String.format(java.util.Locale.US, "%.2f", v)
}
