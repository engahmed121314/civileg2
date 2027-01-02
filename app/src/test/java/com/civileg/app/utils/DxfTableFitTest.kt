package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A ruled table's cells stay inside their own columns.
 *
 * The table proportions its columns with one measure and the sheet view draws with another, and the fit that decides a
 * cell's height used the first of them: on the beam sheet "Number of elements" was set at the full text height inside a
 * 1598.5 mm column while it drew 1692 mm wide, so the label crossed its right rule and landed 93.5 mm inside the next
 * column's text. A measure cannot catch its own error, so the height comes from the ink now ([DxfTableFit.INK_ADVANCE]),
 * and this test holds every cell of the office schedule to its column with headroom above that number.
 */
class DxfTableFitTest {

    /** The text height every schedule on these sheets is drawn at, and the table's width in model mm. */
    private val textHeight = 130.0
    private val tableWidth = 13600.0

    /**
     * The layout is checked with this advance, above the 0.723 measured on the beam artifact, so a modest change in the
     * renderer's paint is still inside the columns - and a fit that goes back to the allocation convention fails loudly.
     */
    private val guardAdvance = 0.74

    /** A beam's schedule as the sheet carries it: bar mark, size, shape, A to D, counts, lengths, weights. */
    private fun beamRows(): List<List<String>> = listOf(
        listOf("1", "16", "S1", "1200", "300", "0", "", "6", "", "6", "1500", "1.58", "14.22"),
        listOf("2", "12", "S2", "900", "250", "0", "", "4", "", "4", "1150", "0.89", "4.09"),
        listOf("3", "10", "L1", "600", "0", "0", "", "10", "", "10", "600", "0.62", "3.72"),
        listOf("4", "16", "S1", "1200", "300", "0", "", "2", "", "2", "1500", "1.58", "4.74")
    )

    private fun headersOf(columns: List<String>) = columns.map { it.split('\n') }

    /** Every line a column has to hold, header first, then every cell the rows put in it. */
    private fun linesIn(column: Int, headers: List<List<String>>, rows: List<List<String>>): List<String> =
        (headers[column] + rows.map { it.getOrElse(column) { "" } }).filter { it.isNotEmpty() }

    private fun assertColumnHoldsItsInk(label: String, headers: List<String>, rows: List<List<String>>) {
        val headerLines = headersOf(headers)
        val widths = DxfTableFit.columnWidths(headerLines, rows, textHeight, tableWidth)
        for (c in headers.indices) {
            val inset = DxfTableFit.inkInsetMm(textHeight)
            for (line in linesIn(c, headerLines, rows)) {
                val h = DxfTableFit.fitHeight(line, widths[c], textHeight)
                val ink = inset + line.length * h * guardAdvance
                assertTrue(
                    "$label column $c (${headers[c]}): \"$line\" draws ${"%.1f".format(ink)} mm inside a column of " +
                        "${"%.1f".format(widths[c])} mm at height ${"%.1f".format(h)}",
                    ink <= widths[c]
                )
            }
        }
    }

    @Test
    fun `the ink advance is the number the artifact measured`() {
        // 1692 mm for 18 characters at 130 mm on the beam page: 0.723. The layout below is checked with headroom above
        // it, but a constant set back down to the allocation convention would pass its own check and cross again.
        assertTrue(
            "INK_ADVANCE is ${DxfTableFit.INK_ADVANCE}, below the 0.723 a page artifact measured",
            DxfTableFit.INK_ADVANCE >= 0.72
        )
    }

    @Test
    fun `no cell of the office bar bending schedule draws past its own column`() {
        assertColumnHoldsItsInk("BBS", OfficeBbs.columns, beamRows())
        assertColumnHoldsItsInk("subtotal", OfficeBbs.subtotalColumns, listOf(
            listOf("16", "6000", "1.58", "9.48", "9.48"),
            listOf("12", "4600", "0.89", "4.09", "4.09"),
            listOf(OfficeBbs.TOTAL_LABEL, "", "", "", "13.57")
        ))
    }

    @Test
    fun `the header that crossed is set below the full text height now`() {
        val headers = headersOf(OfficeBbs.columns)
        val widths = DxfTableFit.columnWidths(headers, beamRows(), textHeight, tableWidth)
        val column = OfficeBbs.columns.indexOf("Number of elements")
        assertTrue("the schedule no longer has that column", column >= 0)
        val height = DxfTableFit.fitHeight("Number of elements", widths[column], textHeight)
        assertTrue(
            "the label is still drawn at the full ${textHeight} mm in a ${"%.1f".format(widths[column])} mm column: it " +
                "would cross its right rule again",
            height < textHeight
        )
        // And the convention it used to be fitted with would cross: at 0.62 the same string fits the column on paper,
        // which is the arithmetic that let it print 93.5 mm into the next column.
        val conventionHeight = minOf(textHeight, (widths[column] - textHeight * 0.9) / (18 * DxfTableFit.ALLOCATION_ADVANCE))
        val conventionInk = DxfTableFit.inkInsetMm(textHeight) + 18 * conventionHeight * DxfTableFit.INK_ADVANCE
        assertTrue(
            "the allocation convention no longer crosses, so this test has stopped guarding the defect: " +
                "${"%.1f".format(conventionInk)} mm in ${"%.1f".format(widths[column])} mm",
            conventionInk > widths[column]
        )
    }
}
