// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.FootingResult

/**
 * The rows of a combined footing that the design does not hold, and the sentence each artefact prints in their place.
 *
 * A row that draws nothing and prints nothing reads as an omission: the sheet shows marks 1 and 2, the table has two
 * lines, and nothing says the design carries no hogging steel. The strap footing already answers this for its own top
 * row (StrapFootingViewModel.kt:136-137, StrapFootingScreen.kt:275-276). These are the same sentences for the two rows a
 * combined footing can lack, stated once here so the page, the screen drawing and the exported sheet cannot drift.
 *
 * English, because the drawing, the sheet and the DXF are English-only (ADR-005/009). The page prints its own localized
 * twin from strings.xml, and maps each row to it by [Row].
 *
 * No number appears in either sentence: it names the row that is missing, never a count, a diameter or a spacing, because
 * the design states none of those for it.
 */
object FootingRowNotes {

    /** The row a sentence speaks about. The page maps it to its own resource; nothing keys on the text. */
    enum class Row(val sentence: String) {
        /** No longitudinal top (hogging) row: ECP combined designs with no hogging moment state no top steel at all. */
        LONGITUDINAL_TOP("The design holds no longitudinal top row: no top bars are drawn or priced."),
        /** No transverse bottom row: the result carries no such row, so nothing is drawn or priced for it. */
        TRANSVERSE_BOTTOM("The design states no transverse bottom row: none is drawn or priced.")
    }

    /**
     * The rows this design does not hold, in the sheet's mark order. Empty for a design that holds both, and for every
     * result that is not a combined footing: an isolated pad has no top row by design and its sheet prints no marks, so
     * a sentence there would name a row the design was never asked for.
     */
    fun missing(r: FootingResult): List<Row> {
        // A refusal is not a design: nothing behind it is drawn, scheduled, priced or saved, so no row is "missing"
        // from it and no sentence is owed for one. This is the guard the refusalEn contract asks for and did not have.
        if (r.refusalEn != null) return emptyList()
        if (!r.isCombined) return emptyList()
        val out = ArrayList<Row>(2)
        // A count with no diameter is not a row: the result used to answer 16 mm for that state, which is the size the sheet
        // would have printed. The row is read through the one accessor the schedule and the drawings read.
        if (r.topRowStated == null) out.add(Row.LONGITUDINAL_TOP)
        val t = r.transverseBottom
        if (t == null || !t.placeable || t.numBars <= 0) out.add(Row.TRANSVERSE_BOTTOM)
        return out
    }

    /** The English sentences, for the drawing, the sheet and the DXF. */
    fun forResult(r: FootingResult): List<String> = missing(r).map { it.sentence }
}
