package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.calculations.ecp.CombinedFootingResult

/**
 * The bar rows a combined footing sheet draws, read from the design's own result.
 *
 * The sheet used to recover them from the engine's designation strings with fallbacks (8 bars of 16 mm, 6 bars of
 * 12 mm), derive the spacings from the footing geometry at a hardcoded 75 mm cover, and clamp the result to
 * 100..250 mm. Every one of those is a number no design produced, and the ACI/SBC path added its own: a 150 mm
 * spacing when the result carried none, a floor of 2 bars, a floor of 5 transverse bars and the longitudinal diameter
 * standing in for a missing transverse one.
 *
 * [CombinedFootingResult] says of its designation strings that "nothing may read a bar back out of them", and it
 * carries the counts, diameters and spacings as fields for exactly this. Where a result holds no bars for a row, the
 * row is [Row.none]: the sheet draws no bar and prints the row's zeros instead of a bar nobody designed. That is the
 * strap footing's convention - numBars = 0 when the row is not placeable, with the reason carried as a note.
 *
 * The one number this file does compute is the bar count across a width from a per-metre design: an engine that gives
 * bars per metre and a spacing has not chosen a whole-width count, and the count is the number of spaces across the
 * CLEAR width plus one - floor((width - 2 cover) / spacing) + 1 - which is the same expression the sheet draws with and
 * the isolated path reports. It used to be ceil(width / spacing), which counted spaces over the full width and rounded
 * them up: long wherever the fraction was small, short wherever the cover mattered. A result that gives neither a
 * spacing nor a count yields [Row.none].
 */
object CombinedFootingSheetBars {

    /** One row of bars: the count the design selected, its diameter (mm) and the layout spacing (mm). */
    data class Row(val count: Int, val diaMm: Double, val spacingMm: Double) {
        /** True when the design holds bars for this row. False = draw none and print zeros. */
        val placeable: Boolean get() = count > 0 && diaMm > 0.0
    }

    val none = Row(0, 0.0, 0.0)

    /** The three rows a combined footing sheet draws, each from the design. */
    data class Rows(val longitudinal: Row, val transverse: Row, val top: Row) {
        companion object {
            val none = Rows(CombinedFootingSheetBars.none, CombinedFootingSheetBars.none, CombinedFootingSheetBars.none)
        }
    }

    /**
     * ECP: the fields the engine states. The designation strings are not read, and nothing is derived from the footing
     * geometry: the selector already placed these bars and recorded the count, the diameter and the spacing.
     */
    fun forEcp(r: CombinedFootingResult): Rows = Rows(
        longitudinal = Row(r.longBottomBarCount, r.longBottomBarDia.toDouble(), r.longBottomBarSpacing),
        transverse = Row(r.transBottomBarCount, r.transBottomBarDia.toDouble(), r.transBottomBarSpacing),
        top = Row(r.longTopBarCount, r.longTopBarDia.toDouble(), r.longTopBarSpacing)
    )

    /**
     * ACI/SBC: the mapped result. A longitudinal count is the width divided by the spacing the engine designed; a
     * transverse row is the governing designed column strip, and when no strip is placeable the row is none rather
     * than the longitudinal bars standing in for it.
     */
    fun forDesign(r: FootingDesignResult, coverMm: Double): Rows {
        val long = r.reinforcement
        val longRow = Row(
            count = countAcross(r.requiredWidth, long.spacing, long.numberOfBars, coverMm),
            diaMm = long.barDiameter,
            spacingMm = long.spacing
        )
        val strip = r.transverseReinforcement
            .filter { it.barDiameter > 0.0 && it.spacing > 0.0 }
            .maxByOrNull { it.astProvided }
        val transRow = if (strip == null) none else Row(
            count = countAcross(r.requiredLength, strip.spacing, strip.numberOfBars, coverMm),
            diaMm = strip.barDiameter,
            spacingMm = strip.spacing
        )
        val top = r.topReinforcement
        val topRow = if (top == null) none else Row(
            count = countAcross(r.requiredWidth, top.spacing, top.numberOfBars, coverMm),
            diaMm = top.barDiameter,
            spacingMm = top.spacing
        )
        return Rows(longitudinal = longRow, transverse = transRow, top = topRow)
    }

    /**
     * The row's own bar count when the engine states one, because that is the number the selector placed; otherwise the
     * count the spacing implies across the width, for an engine that reports bars per metre and no count; otherwise
     * nothing. A stated count is never recomputed from the spacing: on a row spread with covers at both ends the two
     * differ by one, and the design's own number is the one to print.
     */
    private fun countAcross(widthMm: Double, spacingMm: Double, statedCount: Int, coverMm: Double): Int = when {
        statedCount > 0 -> statedCount
        // A count across a width is the number of SPACES across the clear width plus one, and the clear width is the
        // dimension less a cover at each face. This fallback counted spaces across the full width and rounded UP, so it
        // was long by one wherever the fraction was small and short wherever the cover mattered - a quantity the report
        // prices and a bank reads. It is the same expression the isolated path and the sheet now use.
        widthMm > 0.0 && spacingMm > 0.0 && coverMm > 0.0 ->
            com.civileg.app.domain.calculations.base.BarRunCount.across(
                widthMm - 2.0 * coverMm, spacingMm, atLeast = 1)
        else -> 0
    }
}
