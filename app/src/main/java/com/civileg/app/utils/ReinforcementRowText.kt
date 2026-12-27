// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.entities.ReinforcementResult

/**
 * The reinforcement row the strip and raft pages print, on the sheet and on the screen.
 *
 * A row that carries a spacing prints a bar callout: the count, the diameter with the app's own Ø, and the spacing in
 * millimetres - "5Ø16 @ 200 mm". It used to print "D16 @ 200 mm/m": the schedule's D where the app prints Ø, and a
 * spacing written as a rate, so a spacing of 200 mm was reported for every metre of something the row never named.
 *
 * The count is the row's own wherever it has one, and the row's per-metre count where it does not - the same number
 * [ReinforcementResult.barString] prints for that row either way, so the row cannot print one count in one column and
 * another beside it.
 *
 * The shape is a callout rather than a note because the sheet's glyph check (tools/ci/check-sheet-glyphs.py) reads
 * every text on the page that carries a diameter sign: it has to parse as count, diameter and spacing, or as a bare bar
 * mark. The note shape the DXF subtitle uses - "Ø16, SPACING 200 mm" - is reported as a diameter sign in a text that
 * is neither, so a row that states its spacing in millimetres has to carry its count as well.
 *
 * A row with no spacing prints [ReinforcementResult.barString] untouched. That string already carries its own unit -
 * "5Ø16" a count, a refusal its reason, "not designed" a row with neither - so nothing is appended to it; appending a
 * per-metre printed "5Ø16 /m" and "not designed /m".
 */
fun ReinforcementResult.sheetRow(): String {
    if (spacing <= 0.0) return barString
    // The row's own count first: a row that carries both a count and a spacing must not print one number in the count
    // column and a different one beside the spacing. Only a row with no count takes the per-metre count, which is what
    // barString prints for it as well.
    val count = if (numberOfBars > 0) numberOfBars else (1000.0 / spacing).toInt()
    // A spacing wider than a metre leaves no whole count to print, so the row keeps its own bar string rather than a
    // callout carrying a count this page made up. No footing row the engines design is that wide today.
    return if (count >= 1) SheetBarCallout.of(count, barDiameter, spacing) else barString
}
