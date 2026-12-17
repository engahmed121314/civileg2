package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ReinforcementResult
import com.civileg.app.utils.DxfExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced column page's sheet, and the promise that it is the plain page's sheet.
 *
 * The two pages design through different engines and return different result classes, so the risk is not that
 * one of them draws badly - it is that they draw different sheets for the same column. Both now go through
 * [ColumnSheetSpec.build], and these tests hold the two ends of that: the numbers come from the design that
 * ran, and the same numbers produce the same sheet whichever page asked for it.
 */
class ColumnSheetSpecTest {

    private fun advanced(
        width: Double = 400.0,
        depth: Double = 600.0,
        barDia: Double = 16.0,
        barCount: Int = 8,
        tieDia: Double = 10.0,
        tieSpacing: Double = 200.0,
        type: ColumnType = ColumnType.Rectangular(width, depth)
    ): AdvancedColumnResult = AdvancedColumnResult(
        columnType = type,
        axialCapacity = 2500.0,
        momentCapacityX = 320.0,
        momentCapacityY = 210.0,
        slendernessRatio = 18.0,
        isSlender = false,
        effectiveLength = 3.0,
        reinforcementResult = ReinforcementResult(
            astRequired = 1400.0,
            astProvided = 1608.0,
            barDiameter = barDia,
            numberOfBars = barCount,
            tiesDiameter = tieDia,
            tiesSpacing = tieSpacing,
            isSafe = true,
            utilizationRatio = 0.87
        ),
        inventoryAnalysis = null,
        biaxialCheck = null,
        punchingCheck = null,
        warnings = emptyList(),
        codeNotes = emptyList()
    )

    /** The plain page's own spec for the same section: the numbers ColumnScreen hands its drawing. */
    private fun plain(width: Double = 400.0, depth: Double = 600.0): ColumnSheetSpec = ColumnSheetSpec(
        widthMm = width,
        depthMm = depth,
        coverMm = ColumnCover.mm(com.civileg.app.domain.entities.DesignCode.ECP),
        mainBarDiaMm = 16.0,
        mainBarCount = 8,
        tieDiaMm = 10.0,
        tieSpacingMm = 200.0,
        title = "COLUMN"
    )

    @Test
    fun `the advanced sheet carries the bars and ties the design selected`() {
        val spec = ColumnSheetSpec.ofAdvanced(
            advanced(), coverMm = 40.0, title = "COLUMN"
        )
        assertNotNull(spec)
        assertEquals(8, spec!!.mainBarCount)
        assertEquals(16.0, spec.mainBarDiaMm, 0.0)
        assertEquals(200.0, spec.tieSpacingMm, 0.0)
        val dxf = DxfExporter().renderToString(spec.build())
        // The sheet's own two lines, printed from the spec rather than from anything re-derived.
        assertTrue("the sheet does not print the design's main bars: $dxf", dxf.contains("MAIN 8"))
        assertTrue("the sheet does not print the design's tie spacing: $dxf", dxf.contains("200"))
    }

    @Test
    fun `the same section gives the same sheet from either page`() {
        val fromAdvanced = ColumnSheetSpec.ofAdvanced(advanced(), coverMm = 40.0, title = "COLUMN")
        val fromPlain = plain()
        assertEquals(
            "the two pages describe the same column differently, so they cannot draw the same sheet",
            fromPlain, fromAdvanced
        )
        assertEquals(
            "the two pages render different DXF for the same column",
            DxfExporter().renderToString(fromPlain.build()),
            DxfExporter().renderToString(fromAdvanced!!.build())
        )
    }

    /**
     * The DXF's printed text: the values of group code 1, which is where TEXT and MTEXT carry their text.
     *
     * A DXF is a strict sequence of (group code, value) pairs, so it is read that way rather than searched as one
     * string. Searching the whole file made this test fail on a coordinate: the writer prints geometry under codes
     * 10 and 20, a section drawn at 2000 mm prints the bare value "2000", and a regex for a year matched it. A
     * coordinate is not printed text, and an edition year can only ever appear in one.
     */
    private fun printedStrings(dxf: String): List<String> {
        val lines = dxf.lines().dropLastWhile { it.isBlank() }
        return (0 until lines.size - 1 step 2).filter { lines[it].trim() == "1" }.map { lines[it + 1] }
    }

    @Test
    fun `the sheet prints no Arabic and no edition year`() {
        val dxf = DxfExporter().renderToString(plain().build())
        val printed = printedStrings(dxf)
        // A test that read an empty list would pass and prove nothing.
        assertTrue("the sheet printed no text at all: $dxf", printed.any { it.isNotBlank() })
        assertFalse("the drawing prints Arabic: $printed", printed.any { s -> s.any { it.code in 0x0600..0x06FF } })
        assertFalse(
            "the drawing prints an edition year: $printed",
            printed.any { Regex("\\b(19|20)\\d\\d\\b").containsMatchIn(it) }
        )
    }

    @Test
    fun `a section the sheet cannot draw is not forced into a rectangle`() {
        val l = advanced(type = ColumnType.LShaped(600.0, 600.0, 200.0))
        assertNull(ColumnSheetSpec.ofAdvanced(l, coverMm = 40.0, title = "COLUMN"))
    }
}
