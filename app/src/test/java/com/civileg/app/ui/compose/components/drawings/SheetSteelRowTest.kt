package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The title block's steel row, read from the same function the sheet draws from.
 *
 * The rule under test: a figure prints only when the summary says it is a quantity and carries the sentence that
 * describes it. A ratio estimate, or a figure whose sentence describes a different quantity, prints nothing.
 */
class SheetSteelRowTest {

    private fun summary(
        weight: Double,
        basis: String?,
        isQuantity: Boolean
    ) = DrawingResultSummary(
        isSafe = true,
        concreteVolume = 10.0,
        steelWeight = weight,
        steelBasis = basis,
        steelIsQuantity = isQuantity,
        designCodeLabel = "ECP 203"
    )

    @Test
    fun `a quantity prints the figure with its basis`() {
        val s = summary(180.0, "designed bar weight", true)
        assertEquals("STEEL: 180.0 kg", s.steelLine)
        val block = sheetBlockLines(s, "Beam Detail", "ECP 203")
        assertTrue("the block carries the row: $block", block.any { it.first == "STEEL: 180.0 kg" })
        // STATUS, CHECKS, UTIL, CONC, STEEL, the one wrapped BASIS line, then the title, CODE and SCALE rows.
        assertEquals(9, block.size)
        assertEquals("BASIS: designed bar weight", block[5].first)
    }

    @Test
    fun `an indicative ratio prints nothing`() {
        // The tank's figure is kg per m3 x concrete volume: a real number, but not a take-off.
        val s = summary(1200.0, "indicative ratio, not designed bars", false)
        assertNull(s.steelLine)
        val block = sheetBlockLines(s, "Tank Detail", "ECP 203")
        // Guarded, not vacuous: the exact line count on the next line fails if the block is empty, so the none{}
        // above cannot pass for the empty reason.
        assertTrue("no steel row: $block", block.none { it.first.startsWith("STEEL:") })
        assertEquals(7, block.size)
    }

    @Test
    fun `a figure with no basis prints nothing`() {
        assertNull(summary(500.0, null, false).steelLine)
        // A flag set without a sentence is a number with nothing to say what it is: still nothing.
        assertNull(summary(500.0, null, false).steelBasis)
    }

    @Test
    fun `the basis sentence sits directly under the figure`() {
        val basis = "stem main bars per metre run x wall length, not the bar schedule total (no schedule could be built)"
        val s = summary(1234.5, basis, true)
        val block = sheetBlockLines(s, "Retaining Wall", "ECP 203")
        val steelAt = block.indexOfFirst { it.first == "STEEL: 1234.5 kg" }
        assertTrue("the figure is on the block: $block", steelAt >= 0)
        val basisLines = block.drop(steelAt + 1).map { it.first }.take(s.steelBasisLines.size)
        assertTrue("the basis starts on the line after the figure: $block", basisLines.first().startsWith("BASIS: "))
        assertEquals(basis, basisLines.joinToString(" ").removePrefix("BASIS: "))
        assertTrue("the basis must wrap to at least one line: $basisLines", basisLines.isNotEmpty())
        assertTrue("every wrapped line fits the block: $basisLines", basisLines.all { it.length <= SHEET_BLOCK_CHARS })
    }

    @Test
    fun `the stacked strip loses the steel row rather than leaving a gap`() {
        assertEquals(SUMMARY_STRIP_ROWS, stackedSummaryStripRows(summary(180.0, "designed bar weight", true)))
        assertEquals(SUMMARY_STRIP_ROWS - 1, stackedSummaryStripRows(summary(1200.0, "ratio", false)))
    }

    @Test
    fun `no summary still draws a block`() {
        val block = sheetBlockLines(null, "Beam Detail", "")
        assertEquals(listOf("CivilEG - Beam Detail" to true, "SCALE: NTS" to false), block)
        assertFalse(block.any { it.first.startsWith("STEEL:") })
    }
}
