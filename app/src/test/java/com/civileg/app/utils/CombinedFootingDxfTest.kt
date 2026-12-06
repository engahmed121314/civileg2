package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Combined footing DXF carries the engine's bars. Hand count for the ECP golden case (L 5700, B 2300, t 500, cover 75):
 * bottom 20 D14 across the width (20 circles in the cross-section), transverse 49 D14 along the length (49 circles in the elevation),
 * top 22 D22 across the width (22 circles in the cross-section) = 91 CIRCLE entities. The longitudinal bottom bars are one LINE in the elevation.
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
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0, topCount = 22, topDiaMm = 22.0
            )
        )
        assertEquals(91, count(r, "CIRCLE"))
        // L = 5700 - 2*75 = 5550 straight + 12*22 = 264 hook. Read as a text entity: the mark note carrying this
        // length is wrapped to the sheet width, so the line is longer than the value, but the value has to be in a
        // printed text and not in a coordinate or a line of the drawing.
        val texts = dxfTexts(r)
        assertTrue(
            "no printed text carries the top length 5550 + 264 HOOK. Texts: ${texts.map { it.value }}",
            texts.printedContaining("5550 + 264 HOOK")
        )
        assertFalse(r.contains("NOT ASSESSED"))
    }

    @Test fun noTopMatMeansNoTopBarsAndNoTopNote() {
        val r = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0
            )
        )
        assertEquals(69, count(r, "CIRCLE"))
        assertFalse(r.contains("NOT ASSESSED"))
    }

    @Test fun planViewAddsBothColumnsAndTheMatsWithoutChangingTheCircleCount() {
        val r = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0, topCount = 22, topDiaMm = 22.0,
                columnDepthMm = 500.0
            )
        )
        // Circles come only from the elevation and the cross-section; the plan uses lines and rectangles.
        assertEquals(91, count(r, "CIRCLE"))
        assertTrue(r.contains("PLAN"))
        // The count is the engine's 22. The label continues with the layer the mat is shown on, so the fragment is
        // matched inside a text entity rather than against the whole file.
        assertTrue(
            "no printed text carries the top mat count. Texts: ${dxfTexts(r).map { it.value }}",
            dxfTexts(r).printedContaining("TOP MAT (MARK 3): 22 x D22")
        )
        // Plan adds 20 + 22 horizontal bar lines and 49 transverse lines on top of the elevation's lines.
        val without = region(
            ElementDxfDrawings.combinedFootingSection(
                "COMBINED", 5700.0, 500.0, 75.0, 14.0, 150.0, 400.0, listOf(668.0, 4668.0),
                widthMm = 2300.0, longBottomCount = 20, transCount = 49, transDiaMm = 14.0, topCount = 22, topDiaMm = 22.0
            )
        )
        assertTrue(count(r, "LINE") >= count(without, "LINE") + 20 + 22 + 49)
    }
}
