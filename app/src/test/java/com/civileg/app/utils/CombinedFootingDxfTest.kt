package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Combined footing DXF carries the engine's bars. Hand count for the ECP golden case (L 5700, B 2300, t 500, cover 75):
 * bottom 20 D14 across the width (20 circles in the cross-section), transverse 49 D14 along the length (49 circles in the elevation),
 * top 22 D22 across the width (22 circles in the cross-section) = 91 CIRCLE entities in the drawing, and one more for each
 * mark the schedule panel carries (three with a top mat, two without). The captions print millimetres,
 * not a D prefix - "22 x 22 mm" - which is the form the sheet uses everywhere. The longitudinal bottom bars are one LINE in the elevation.
 */
class CombinedFootingDxfTest {
    private fun count(dxf: String, entity: String): Int = Regex("\n0\n$entity\n").findAll(dxf).count()

    private fun region(d: DxfDrawable): String {
        val dxf = DxfExporter().renderToString(d)
        val s = dxf.indexOf("2\nENTITIES")
        return dxf.substring(s, dxf.indexOf("0\nENDSEC\n", s))
    }

    @Test fun drawsTheEnginesCountsAndLabelsTheTopLengthWithHook() {
        val r = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0, topCount = 22, topDiaMm = 22.0,
                col2WidthMm = 400.0, col2DepthMm = 500.0, fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
            )
        )
        // 91 in the drawing + one circle per scheduled mark (1, 2, 3) in the panel.
        assertEquals(94, count(r, "CIRCLE"))
        assertTrue(r.contains("BAR SHAPES"))
        // L = 5700 - 2*75 = 5550 straight + 12*22 = 264 hook
        assertTrue(r.contains("5550 + 264 HOOK"))
        assertFalse(r.contains("NOT ASSESSED"))
    }

    @Test fun noTopMatMeansNoTopBarsAndNoTopNote() {
        val r = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0,
                col2WidthMm = 400.0, col2DepthMm = 500.0, fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
            )
        )
        // 69 in the drawing + the two marks the panel carries when the design holds no top mat.
        assertEquals(71, count(r, "CIRCLE"))
        assertFalse(r.contains("NOT ASSESSED"))
    }

    @Test fun planViewAddsBothColumnsAndTheMatsWithoutChangingTheCircleCount() {
        val r = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0, topCount = 22, topDiaMm = 22.0,
                columnDepthMm = 500.0,
                col2WidthMm = 400.0, col2DepthMm = 500.0, fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
            )
        )
        // Circles come only from the elevation and the cross-section; the plan uses lines and rectangles, and the
        // schedule panel adds one per mark (three here) on top of the drawing's 91.
        assertEquals(94, count(r, "CIRCLE"))
        assertTrue(r.contains("PLAN"))
        assertTrue(r.contains("TOP MAT (MARK 3): 22 x 22 mm"))
        // Plan adds 20 + 22 horizontal bar lines and 49 transverse lines on top of the elevation's lines.
        val without = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0, topCount = 22, topDiaMm = 22.0,
                col2WidthMm = 400.0, col2DepthMm = 500.0, fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
            )
        )
        assertTrue(count(r, "LINE") >= count(without, "LINE") + 20 + 22 + 49)
    }

    @Test fun aRecordWithNoSecondColumnDrawsOneColumnAndSaysSo() {
        val r = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0, topCount = 22, topDiaMm = 22.0,
                columnDepthMm = 500.0,
                fyMpa = 400.0, fcuMpa = 30.0, code = "SBC"
            )
        )
        // The sheet must not draw column 1 a second time, and it must say why the second column is missing.
        assertTrue(r.contains("COLUMN 2: SIZE NOT RECORDED"))
    }
}
