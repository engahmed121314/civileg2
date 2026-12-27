// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.calculations.fsT

/**
 * The column moments of ECP 203 6-2-5-5 item هـ, read once so the card, the report and the sheet cannot disagree.
 *
 * The clause has the designer hand the column a moment out of the column-strip negative moment, and then divides that
 * moment between the columns above and below the slab in proportion to their stiffness without stating a rule for the
 * division. The engine forms the total each column takes and forms no split, so every surface here prints the totals
 * the engine formed. The card shows the two numbers and nothing else; the sentence that says what they are and what
 * is not made sits behind AppCollapsedNotes, closed, and on the sheet and in the PDF. A code that forms no column
 * moment leaves both fields null, and then no surface prints a row for it: absent, never a zero.
 */
object FlatSlabColumnMoments {

    /** True when the engine formed a column moment at either support (ECP forms them; SBC and ACI leave both null). */
    fun formed(res: FlatSlabResult): Boolean =
        res.columnMomentInterior != null || res.columnMomentExterior != null

    /** The interior column's moment in kN.m, or null when the engine formed none. */
    fun interior(res: FlatSlabResult): String? = res.columnMomentInterior?.let { kNm(it) }

    /** The exterior column's moment in kN.m, or null when the engine formed none. */
    fun exterior(res: FlatSlabResult): String? = res.columnMomentExterior?.let { kNm(it) }

    /** The collapsed control's title: the clause the two numbers come from. */
    fun title(): String = fsT(
        "\u0639\u0632\u0648\u0645 \u0627\u0644\u0623\u0639\u0645\u062f\u0629 (\u200e6-2-5-5\u200e \u0627\u0644\u0628\u0646\u062f \u0647\u0640)",
        "Column moments (6-2-5-5 item \u0647\u0640)"
    )

    /** The one line the control shows while closed: what the numbers are, and what is not made. */
    fun summary(): String = fsT(
        "\u0625\u062c\u0645\u0627\u0644\u064a \u0643\u0644 \u0639\u0645\u0648\u062f\u061b \u0627\u0644\u062a\u0642\u0633\u064a\u0645 \u0639\u0644\u0649 \u0627\u0644\u0639\u0644\u0648\u064a \u0648\u0627\u0644\u0633\u0641\u0644\u064a \u063a\u064a\u0631 \u0645\u062d\u0633\u0648\u0628",
        "Each column's total; the upper and lower split is not computed"
    )

    /** The full statement behind the control, and the note the PDF and the sheet carry. */
    fun note(): String = fsT(
        "\u0627\u0644\u0628\u0646\u062f \u0647\u0640 \u0645\u0646 \u200e6-2-5-5\u200e: \u0647\u0630\u0627\u0646 \u0627\u0644\u0639\u0632\u0645\u0627\u0646 \u0647\u0645\u0627 \u0645\u0627 \u064a\u0623\u062e\u0630\u0647 \u0627\u0644\u0639\u0645\u0648\u062f \u0627\u0644\u062f\u0627\u062e\u0644\u064a \u0648\u0627\u0644\u0639\u0645\u0648\u062f \u0627\u0644\u062e\u0627\u0631\u062c\u064a \u0645\u0646 \u0627\u0644\u0639\u0632\u0645 \u0627\u0644\u0633\u0627\u0644\u0628 \u0641\u064a \u0634\u0631\u064a\u062d\u0629 \u0627\u0644\u0639\u0645\u0648\u062f \u0643\u0645\u0627 \u0648\u0631\u062f \u0641\u064a \u062c\u062f\u0648\u0644 \u200e6-5\u200e. \u0648\u064a\u0642\u0633\u0645 \u0627\u0644\u0628\u0646\u062f \u0643\u0644 \u0639\u0632\u0645 \u0628\u064a\u0646 \u0627\u0644\u0639\u0645\u0648\u062f\u064a\u0646 \u0627\u0644\u0639\u0644\u0648\u064a \u0648\u0627\u0644\u0633\u0641\u0644\u064a \u0628\u0646\u0633\u0628 \u0643\u0632\u0627\u0632\u062a\u0647\u0645\u0627 \u0648\u0644\u0627 \u064a\u0630\u0643\u0631 \u0642\u0627\u0639\u062f\u0629 \u0644\u0647\u0630\u0627 \u0627\u0644\u062a\u0642\u0633\u064a\u0645\u060c \u0641\u0627\u0644\u062a\u0642\u0633\u064a\u0645 \u063a\u064a\u0631 \u0645\u062d\u0633\u0648\u0628 \u0647\u0646\u0627",
        "6-2-5-5 item \u0647\u0640: these are the moments the interior and the exterior column take out of the column-strip negative moment, as given in Table 6-5. The clause divides each of them between the columns above and below in proportion to their stiffness and states no rule for the division, so the split is not computed here"
    )

    /**
     * The label of a report row: the clause, the table the share comes from, and the fact that the figure is the
     * column's total. The label carries the qualification because the report prints label and value as one row, so a
     * number never reaches the page without saying the upper and lower split was not made.
     */
    fun labelEn(interior: Boolean): String =
        "Col Moment - " + (if (interior) "Interior" else "Exterior") +
            " (6-2-5-5-e, Table 6-5; total, upper/lower split not made)"

    /**
     * The two lines the sheet prints in its design notes, or null when the engine formed no column moment. ASCII,
     * because the DXF is ASCII only, and the item letter is the Latin one this project uses for the print's Arabic
     * letters (أ ب ج د هـ و = a b c d e f).
     */
    fun sheetLines(res: FlatSlabResult): List<String>? {
        val i = interior(res) ?: return null
        val e = exterior(res) ?: return null
        return listOf(
            "COLUMN MOMENTS (6-2-5-5-e, TABLE 6-5): INTERIOR $i, EXTERIOR $e",
            "COLUMN MOMENTS ARE TOTALS, NOT SPLIT UPPER/LOWER: THE CLAUSE GIVES NO RULE FOR THE DIVISION"
        )
    }

    private fun kNm(value: Double): String = "%.1f kN.m".format(value)
}
