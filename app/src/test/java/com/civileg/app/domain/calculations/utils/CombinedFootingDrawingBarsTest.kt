package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.CombinedFootingResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The combined footing drawing fallback used to read its bar count and diameter back out of the designation string with
 * a digit regex, and print 8 dia 16 and 6 dia 12 when the wording did not parse. The design holds the counts and
 * diameters the engine selected, so the drawing takes them from there. These tests hold it to that, and hold the two
 * defaults out.
 */
class CombinedFootingDrawingBarsTest {

    private fun result(
        longBottomBars: String = "13\u03A616",
        longTopBars: String = "10\u03A616",
        transBottomBars: String = "20\u03A616",
        bottomCount: Int = 13,
        bottomDia: Int = 16,
        bottomSpacing: Double = 0.0,
        topCount: Int = 10,
        topDia: Int = 16,
        transCount: Int = 20,
        transDia: Int = 16,
        longTopAs: Double = 12.0
    ) = CombinedFootingResult(
        footingLength = 6.0,
        footingWidth = 2.0,
        footingThickness = 600.0,
        effectiveDepth = 525.0,
        qMax = 150.0,
        qMin = 60.0,
        centroidFromCol1 = 3.0,
        longBottomAs = 26.0,
        longTopAs = longTopAs,
        longBottomBars = longBottomBars,
        longTopBars = longTopBars,
        transBottomAs = 20.0,
        transBottomBars = transBottomBars,
        oneWayShearVu = 100.0,
        oneWayShearVc = 200.0,
        oneWayShearSafe = true,
        punchingCol1Safe = true,
        punchingCol2Safe = true,
        concreteVolume = 7.2,
        steelWeight = 500.0,
        isSafe = true,
        warnings = emptyList(),
        longBottomBarCount = bottomCount,
        longBottomBarDia = bottomDia,
        longBottomBarSpacing = bottomSpacing,
        longTopBarCount = topCount,
        longTopBarDia = topDia,
        transBottomBarCount = transCount,
        transBottomBarDia = transDia
    )

    @Test
    fun `the drawing takes its bars from the design, not from the designation string`() {
        val drawn = CombinedFootingDrawingBars.of(result(), 75.0)
        assertEquals(13, drawn.longBottom!!.count)
        assertEquals(16.0, drawn.longBottom!!.diaMm, 1e-9)
        assertEquals(20, drawn.transBottom!!.count)
        assertEquals(10, drawn.longTop!!.count)

        // Any other way of writing the designation: the bars are design data, so nothing moves.
        val reworded = CombinedFootingDrawingBars.of(
            result(
                longBottomBars = "16mm bars, 13 no, @150",
                longTopBars = "10 bars of 16 mm",
                transBottomBars = "T16 - 20"
            ),
            75.0
        )
        assertEquals(drawn, reworded)
    }

    @Test
    fun `a record with no selected bars draws nothing, not the old 8 dia 16 and 6 dia 12`() {
        val drawn = CombinedFootingDrawingBars.of(
            result(
                bottomCount = 0, bottomDia = 0,
                topCount = 0, topDia = 0,
                transCount = 0, transDia = 0,
                longTopAs = 0.0
            ),
            75.0
        )
        assertNull(drawn.longBottom)
        assertNull(drawn.transBottom)
        assertNull(drawn.longTop)
    }

    @Test
    fun `spacing is the design's layout, over the dimension each group is spread across`() {
        val drawn = CombinedFootingDrawingBars.of(result(bottomSpacing = 154.0), 75.0)
        // The engine's own layout number when the result carries one.
        assertEquals(154.0, drawn.longBottom!!.spacingMm, 1e-9)
        // Transverse bars are spread along the length: (6000 - 2 x 75) / (20 - 1).
        assertEquals(5850.0 / 19.0, drawn.transBottom!!.spacingMm, 1e-9)
        // The top mat is spread across the width: (2000 - 2 x 75) / (10 - 1).
        assertEquals(1850.0 / 9.0, drawn.longTop!!.spacingMm, 1e-9)
    }

    @Test
    fun `a longitudinal group with no layout number falls back to its count over the width`() {
        val drawn = CombinedFootingDrawingBars.of(result(bottomCount = 13, bottomSpacing = 0.0), 75.0)
        assertEquals(1850.0 / 12.0, drawn.longBottom!!.spacingMm, 1e-9)
    }

    @Test
    fun `a design with no top mat draws none even when a count is left on the record`() {
        val drawn = CombinedFootingDrawingBars.of(result(longTopAs = 0.0, topCount = 10, topDia = 16), 75.0)
        assertNull(drawn.longTop)
    }
}
