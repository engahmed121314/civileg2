package com.civileg.app.utils

import com.civileg.app.domain.calculations.ecp.ECPCombinedFooting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined footing sheet is the design, not an arrangement of it.
 *
 * Golden case, the one the engine's hand check carries: P1 1500, P2 1800 kN, both columns 400 x 500, centres 4.0 m,
 * allowable 200 kPa, t 500, fcu 25, fy 360. It gives L 5.70 m, B 2.30 m, bottom 20 D14 across the width, transverse
 * 49 D14 along the length, top 22 D22, and a bottom spacing of (2300 - 2 x 75) / 19 = 113.2 mm.
 *
 * The sheet is fed from the counts the engine holds as numbers. The export used to parse them back out of the display
 * strings with a fallback of 8 D16 and 6 D12, and clamped both spacings into 100..250 mm, so a change of wording in a
 * designation string could have moved a quantity on the drawing. These tests fail if the sheet stops carrying the
 * engine's own counts.
 */
class CombinedFootingSheetCarriesTheDesignTest {
    private val r = ECPCombinedFooting().design(
        1500.0, 1800.0, 400.0, 500.0, 400.0, 500.0, 4000.0, 200.0, 500.0, 25.0, 360.0
    )

    /** Column centres from the footing's left edge, mm: the engine's col1X 0.6682 m and col2 at 4.0 m from it. */
    private fun sheet(topCount: Int = r.longTopBarCount, topDia: Double = r.longTopBarDia.toDouble()) =
        ElementDxfDrawings.combinedFootingSection(
            title = "COMBINED FOOTING",
            lengthMm = r.footingLength * 1000.0,
            thicknessMm = r.footingThickness,
            coverMm = ECPCombinedFooting.MIN_COVER,
            barDiaMm = r.longBottomBarDia.toDouble(),
            barSpacingMm = r.longBottomBarSpacing,
            columnWidthMm = 400.0,
            columnPositionsMm = listOf(668.0, 4668.0),
            widthMm = r.footingWidth * 1000.0,
            longBottomCount = r.longBottomBarCount,
            transCount = r.transBottomBarCount,
            transDiaMm = r.transBottomBarDia.toDouble(),
            topCount = topCount,
            topDiaMm = topDia,
            columnDepthMm = 500.0,
            soilPressureKpa = r.qMax
        )

    private fun region(d: DxfDrawable): String {
        val dxf = DxfExporter().renderToString(d)
        val s = dxf.indexOf("2\nENTITIES")
        return dxf.substring(s, dxf.indexOf("0\nENDSEC\n", s))
    }

    private fun count(dxf: String, entity: String): Int = Regex("\n0\n$entity\n").findAll(dxf).count()

    @Test fun theEngineHoldsTheCountsTheSheetDraws() {
        // Hand figures for the golden case: 20 + 49 + 22 bars.
        assertEquals(20, r.longBottomBarCount)
        assertEquals(14, r.longBottomBarDia)
        assertEquals(49, r.transBottomBarCount)
        assertEquals(22, r.longTopBarCount)
        assertEquals(22, r.longTopBarDia)
        // (2300 - 2 x 75) / 19, the layout number across the width, not a per-metre count and not a clamped spacing.
        assertEquals(113.2, r.longBottomBarSpacing, 0.1)
    }

    @Test fun theSheetDrawsThoseCountsAndNamesThemAsMarks() {
        val e = region(sheet())
        // One circle per bar: 20 in the cross-section, 49 in the elevation, 22 for the top mat.
        assertEquals(91, count(e, "CIRCLE"))
        assertTrue(e.contains("1 BOTTOM LONG. 20 x D14"))
        assertTrue(e.contains("2 TRANS. BOTTOM 49 x D14"))
        assertTrue(e.contains("3 TOP LONG. 22 x D22"))
        // Top bars cover to cover plus one 90 deg hook: 5700 - 2 x 75 = 5550 straight, 12 x 22 = 264 hook.
        assertTrue(e.contains("5550 + 264 HOOK"))
        // The pressure under the elevation is the engine's q (hand value 251.72 kPa), printed to one decimal.
        assertTrue(e.contains("q = 251.7 kPa UNIFORM"))
    }

    @Test fun aDesignWithNoTopMatDrawsNoTopBars() {
        val e = region(sheet(topCount = 0, topDia = 0.0))
        assertEquals(69, count(e, "CIRCLE"))
        assertFalse(e.contains("3 TOP LONG."))
        assertFalse(e.contains("HOOK"))
    }
}
