package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 *
 * The sheet prints the calc's numbers. Every figure asserted below is a hand figure from the inputs the block was
 * built with, read back out of the exported DXF text, and every total is checked against the sum of the rows above it.
 * No expected value is read out of the drawing that is being checked.
 */
class RebarSheetTest {

    private fun render(
        dev: ElementDxfDrawings.RebarDevBlock? = null,
        lap: ElementDxfDrawings.RebarLapBlock? = null,
        weight: ElementDxfDrawings.RebarWeightBlock? = null,
        schedule: List<ElementDxfDrawings.RebarScheduleRow> = emptyList(),
        totalBars: Int = 0,
        totalKg: Double = 0.0,
        crack: ElementDxfDrawings.RebarCrackBlock? = null
    ): String = DxfExporter().renderToString(
        ElementDxfDrawings.rebarSheet(
            "REBAR DETAILING", dev, lap, weight, schedule, "BEAM", totalBars, totalKg, crack,
            listOf("note one")
        )
    )

    private fun texts(dxf: String): List<String> = DxfLayoutLint.parse(dxf).texts.map { it.text }

    /** 500 mm basic x 1.3 top x 0.8 confinement x 1.0 excess = 520 mm modified. */
    private fun dev() = ElementDxfDrawings.RebarDevBlock(16.0, 500.0, 520.0, 1.3, 0.8, 1.0, "ECP 203")

    /** 500 mm basic x 1.4 lap modifier = 700 mm lap. */
    private fun lap() = ElementDxfDrawings.RebarLapBlock(16.0, 700.0, 500.0, 1.4, "TENSION", "ECP 203")

    @Test
    fun developmentLengthIsTheProductOfThePrintedModifiers() {
        val t = texts(render(dev = dev()))
        assertTrue(t.toString(), t.contains("D16"))
        assertTrue(t.toString(), t.contains("L_d = 520 mm"))
        assertTrue(t.toString(), t.contains("Basic L_d = 500 mm"))
        // The line that shows its work: 500 x 1.300 x 0.800 x 1.000 = 520.
        assertTrue(t.toString(), t.contains("Modified L_d = 500 x 1.300 x 0.800 x 1.000 = 520 mm"))
    }

    @Test
    fun lapLengthIsTheProductOfThePrintedModifier() {
        val t = texts(render(lap = lap()))
        assertTrue(t.toString(), t.contains("L_s = 700 mm"))
        assertTrue(t.toString(), t.contains("L_s = 500 x 1.400 = 700 mm"))
    }

    @Test
    fun weightBlockPrintsTheTakeoffItWasGiven() {
        // 16 mm bar at 1.578 kg/m over 12 m x 40 bars: 480.00 m and 757.44 kg.
        val t = texts(
            render(weight = ElementDxfDrawings.RebarWeightBlock(16.0, 12.0, 40, 1.578, 480.0, 757.44))
        )
        assertTrue(t.toString(), t.contains("Unit weight = 1.578 kg/m"))
        assertTrue(t.toString(), t.contains("Quantity = 40 bar(s), total length = 480.00 m"))
        assertTrue(t.toString(), t.contains("Total weight = 757.44 kg"))
        // The bar is dimensioned in mm on the sheet: 12 m is 12000 mm.
        assertTrue(t.toString(), t.contains("12000 mm"))
    }

    @Test
    fun schedulePrintsMetresAndTheTotalIsTheSumOfTheRows() {
        val rows = listOf(
            ElementDxfDrawings.RebarScheduleRow("B1", 16, 2, 6.0, 12.0, 120.0, "STRAIGHT"),
            ElementDxfDrawings.RebarScheduleRow("B2", 12, 4, 6.0, 24.0, 240.0, "STRAIGHT"),
            ElementDxfDrawings.RebarScheduleRow("B3", 10, 8, 3.0, 24.0, 60.0, "STRAIGHT")
        )
        // Hand sum of the rows above: 120 + 240 + 60 = 420 kg over 2 + 4 + 8 = 14 bars.
        val kg = rows.sumOf { it.totalWeightKg }
        val bars = rows.sumOf { it.count }
        assertEquals(420.0, kg, 1e-9)
        assertEquals(14, bars)
        val t = texts(render(schedule = rows, totalBars = bars, totalKg = kg))
        assertTrue(t.toString(), t.contains("6.00 m") && t.contains("12.00 m"))
        assertTrue(t.toString(), t.contains("420.0 kg"))
        assertTrue(t.toString(), t.contains("TOTAL"))
        // The schedule computes in metres. A millimetre reading here would be the wrong unit by a factor of 1000.
        assertFalse(t.toString(), t.contains("6000 mm"))
    }

    @Test
    fun crackBlockPrintsBothWidthsAndTheVerdict() {
        val t = texts(render(crack = ElementDxfDrawings.RebarCrackBlock(0.25, 0.30, 180.0, 150.0, 40.0, true)))
        assertTrue(t.toString(), t.contains("w_cr = 0.250 mm, limit = 0.300 mm: WITHIN THE LIMIT"))
        val over = texts(render(crack = ElementDxfDrawings.RebarCrackBlock(0.35, 0.30, 180.0, 150.0, 40.0, false)))
        assertTrue(over.toString(), over.contains("w_cr = 0.350 mm, limit = 0.300 mm: EXCEEDS THE LIMIT"))
    }

    @Test
    fun aBlockThatDidNotRunIsNotDrawn() {
        val t = texts(render(dev = dev()))
        assertTrue(t.toString(), t.any { it.startsWith("DEVELOPMENT LENGTH") })
        assertFalse(t.toString(), t.any { it.contains("LAP SPLICE") })
        assertFalse(t.toString(), t.any { it.contains("BAR WEIGHT") })
        assertFalse(t.toString(), t.any { it.contains("BAR SCHEDULE") })
        assertFalse(t.toString(), t.any { it.contains("CRACK WIDTH") })
    }

    @Test
    fun theWholeSheetLintsClean() {
        val dxf = render(
            dev = dev(), lap = lap(),
            weight = ElementDxfDrawings.RebarWeightBlock(16.0, 12.0, 40, 1.578, 480.0, 757.44),
            schedule = listOf(
                ElementDxfDrawings.RebarScheduleRow("B1", 16, 2, 6.0, 12.0, 120.0, "STRAIGHT"),
                ElementDxfDrawings.RebarScheduleRow("B2", 12, 4, 6.0, 24.0, 240.0, "STRAIGHT")
            ),
            totalBars = 6, totalKg = 360.0,
            crack = ElementDxfDrawings.RebarCrackBlock(0.25, 0.30, 180.0, 150.0, 40.0, true)
        )
        val issues = DxfLayoutLint.lint(dxf)
        assertTrue(DxfLayoutLint.report("rebar sheet", issues), issues.isEmpty())
    }
}
