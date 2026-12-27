// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * The two texts a plan band prints for its reinforcement: the label on its own, and the bar callout beside it.
 *
 * The sheet's glyph check (tools/ci/check-sheet-glyphs.py, and SheetGlyphsTest here) reads every text that carries
 * "@" as a bar callout and requires it to be count, diameter, spacing - 5Ø12 @ 200 mm - and nothing else. A label in
 * front of the bars, "B1 BOTTOM 5Ø12 @ 200 mm", fails that check on every sheet that prints it. So the label is its
 * own text and the callout carries only the three numbers, which is the shape the office's own sheets print.
 *
 * The count is the band's own, and it is the number the row schedules: a callout with no count ("Ø12 @ 200 mm") is a
 * spacing, not the bars a band holds, and the check rejects it too.
 */
object SheetBarCallout {

    /**
     * Count, diameter, spacing. The diameter is the drawn glyph (Ø), not the schedule's grade letter: the letter is
     * the bar mark's business, and a callout is read at a glance on the plan.
     *
     * The spacing prints in whole millimetres because that is the shape the check accepts and what the office draws;
     * a fractional spacing is rounded here and the schedule keeps the exact value.
     */
    fun of(count: Int, diaMm: Double, spacingMm: Double): String {
        val dia = Math.round(diaMm).toInt()
        // Floor, never round: a printed spacing must not be larger than the design needs, so 142.857 prints 142.
        val spacing = Math.floor(spacingMm).toInt()
        return when {
            count > 0 && spacing > 0 -> "$count\u00D8$dia @ $spacing mm"
            count > 0 -> "$count\u00D8$dia"
            // No count in the row: a bare "Ø12 @ 200 mm" carries "@" without a count and fails the check, so the
            // spacing stays off the callout and the schedule is what states it.
            else -> "\u00D8$dia"
        }
    }

    /**
     * The bars a drawn run contains, by the same arithmetic the drawing loop places them with: a run from cover to
     * cover, one bar at each end, so floor((extent - 2 cover) / spacing) + 1. This is the count on the sheet, not a
     * number invented to fill a callout - the loop that draws the bars steps exactly this way.
     */
    fun runCount(extentMm: Double, coverMm: Double, spacingMm: Double): Int {
        if (spacingMm <= 0.0) return 0
        val clear = extentMm - 2.0 * coverMm
        if (clear < 0.0) return 0
        return (Math.floor(clear / spacingMm) + 1.0).toInt()
    }

    /**
     * The shape for a text that is not a callout: the count and the diameter, with the spacing stated in words. Used
     * where the row is a note or a label rather than the one callout the sheet's check reads, so the string carries
     * the numbers without claiming the callout shape and without an "@" the check would read as one.
     */
    fun spacingText(count: Int, diaMm: Double, spacingMm: Double): String {
        val dia = Math.round(diaMm).toInt()
        // Floor, never round: a printed spacing must not be larger than the design needs, so 142.857 prints 142.
        val spacing = Math.floor(spacingMm).toInt()
        return when {
            count > 0 && spacing > 0 -> "$count\u00D8$dia, SPACING $spacing mm"
            count > 0 -> "$count\u00D8$dia"
            spacing > 0 -> "\u00D8$dia, SPACING $spacing mm"
            else -> "\u00D8$dia"
        }
    }

    /** The label the callout sits beside: no diameter sign and no "@", so the check reads it as a label. */
    fun label(tag: String, face: String): String =
        listOf(tag.trim(), face.trim()).filter { it.isNotEmpty() }.joinToString(" ")
}
