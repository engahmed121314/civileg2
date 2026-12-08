package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second mesh layer sits at cover + dia1 + dia2/2, and the correction that made it so is at most half a bar
 * diameter: on 18 and 16 bars with 70 mm cover it moves the line from 97 mm to 96 mm. No render can show a millimetre
 * on a 600 mm section, so the number is asserted from the exported text rather than photographed.
 *
 * The bars are passed in rather than designed here on purpose: a design that lands on two different diameters sits on
 * a narrow fcu window, and a test on the edge of a window fails on a change of rounding. This asserts the geometry the
 * sheet draws. The design that does separate the two directions is recorded here, because a case is worth keeping
 * next to the assertion it belongs to. Predicted from the design's own arithmetic, not yet confirmed on a device:
 *
 *   colWidth 300, colLength 600, fcu 37, fy 360, soilCapacity 150, axialLoad 1260, axialServiceLoad 840
 *
 *   plan 2050 x 3150 mm; mark 1 = 29 bars of dia 18 at 111 mm; mark 2 = 21 bars of dia 16 at 100 mm.
 *
 * That case holds from fcu 36.25, where the short direction's spacing steps from 125 to 111, up to fcu 37.84, where
 * the long direction's minimum steel passes the 100 mm spacing floor and it steps to 18 as well. Below 35.36 both
 * directions are 16; above 37.84 both are 18 and the two marks differ only in count. The offset asserted below does
 * not depend on any of that: it is geometry, and it holds for any pair of diameters.
 */
class FootingSheetSecondLayerOffsetTest {

    private val dxf: String by lazy {
        DxfExporter().renderToString(
            ElementDxfDrawings.footingSheet(
                title = "FOOTING Isolated", widthMm = 2000.0, lengthMm = 3100.0, thicknessMm = 600.0, coverMm = 70.0,
                barDiaMm = 18.0, barSpacingMm = 125.0,
                columnWidthMm = 300.0, columnDepthMm = 600.0,
                fyMpa = 360.0, fcuMpa = 40.0, code = "ECP", soilPressureKpa = 135.0, codeLabel = "ECP",
                barDiaMmMark2 = 16.0, barSpacingMmMark2 = 100.0
            )
        )
    }

    /** The y value (DXF group code [yGroup]) of every [type] entity on [layer]. */
    private fun entityYs(type: String, layer: String, yGroup: String): List<Double> =
        dxf.split("\n$type\n")
            .filter { it.contains("\n8\n$layer\n") }
            .mapNotNull { chunk ->
                val marker = "\n$yGroup\n"
                val at = chunk.indexOf(marker)
                if (at < 0) null else chunk.substring(at + marker.length).substringBefore('\n').toDoubleOrNull()
            }

    @Test
    fun theSecondLayerSitsAtCoverPlusBothRadii() {
        // Mark 2 in section is drawn as circles on the REBAR layer: cover 70 + dia1 18 + dia2/2 8 = 96 mm.
        val secondLayer = entityYs("CIRCLE", "REBAR", "20")
        assertTrue("mark 2 bars must be drawn as circles on the REBAR layer: $secondLayer", secondLayer.isNotEmpty())
        assertTrue("the second layer centre is 96 mm: $secondLayer", secondLayer.any { Math.abs(it - 96.0) < 0.01 })
        assertFalse(
            "the old formula, cover + 1.5 * dia1 = 97 mm, must not be what is drawn: $secondLayer",
            secondLayer.any { Math.abs(it - 97.0) < 0.01 }
        )
    }

    @Test
    fun theSecondLayerIsStrictlyAboveTheFirst() {
        // Mark 1 in section is a line on 0_REBAR_BOTTOM at cover + dia1/2 = 79 mm.
        val firstLayer = entityYs("LINE", "0_REBAR_BOTTOM", "20")
        assertTrue("mark 1 bars must be drawn on 0_REBAR_BOTTOM: $firstLayer", firstLayer.isNotEmpty())
        val first = firstLayer.firstOrNull { Math.abs(it - 79.0) < 0.01 }
        val second = entityYs("CIRCLE", "REBAR", "20").firstOrNull { Math.abs(it - 96.0) < 0.01 }
        assertTrue("the first layer centre is cover + dia1/2 = 79 mm: $firstLayer", first != null)
        assertTrue("the second layer centre is 96 mm", second != null)
        assertTrue("the second layer (${second}) must sit above the first (${first})", second!! > first!!)
        assertEquals("the layers are (dia1 + dia2) / 2 = 17 mm apart", 17.0, second - first, 0.01)
    }
}
