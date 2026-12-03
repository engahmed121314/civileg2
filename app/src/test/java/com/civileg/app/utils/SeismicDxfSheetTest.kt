package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeismicDxfSheetTest {

    private fun input(status: String) = SeismicDxfInput(
        codeName = "ECP 201-2012",
        inputLines = listOf("Zone 3 (ag = 0.15 g), Class C, Ct 0.075", "W = 5000 kN, H = 15.0 m (5 x 3.0 m), I = 1.0, R = 5.0"),
        heightM = 15.0,
        floorForcesKn = listOf(16.4, 32.8, 49.2, 65.6, 82.0),
        storyShearsKn = listOf(246.0, 229.6, 196.8, 147.6, 82.0),
        momentsKnM = listOf(2706.0, 2656.8, 2460.0, 2017.2, 1230.0),
        baseShearKn = 246.0, periodS = 0.572, designSaG = 0.0492,
        spectrum = (1..50).map { i -> val t = i * 0.06; t to (if (t < 0.25) 0.1125 else 0.1125 * 0.25 / t) },
        statusLine = status, reference = "ECP 201-2012 Eq 8-13"
    )

    private fun count(dxf: String, entity: String) = Regex("\n0\n$entity\n").findAll(dxf).count()

    @Test fun sheetCarriesTheCalculatedNumbersAndAHonestStatus() {
        val dxf = DxfExporter().renderToString(SeismicDxfSheet.build(input(SeismicDxfSheet.statusLine(null, 15.0, null))))
        assertTrue(dxf.contains("V=246.0 kN"))
        assertTrue(dxf.contains("F5=82.0 kN"))
        assertTrue(dxf.contains("T1=0.572 s, Sd=0.0492 g"))
        assertTrue(dxf.contains("H = 15.0 m"))
        assertTrue(dxf.contains("STATUS: PRELIMINARY - NOT FULLY CHECKED"))
        assertTrue(dxf.contains("FLOOR SCHEDULE"))
        assertFalse(dxf.contains("PASS"))
        assertFalse(dxf.contains("NaN"))
        assertTrue(count(dxf, "TEXT") > 40)
        assertTrue(count(dxf, "LINE") > 20)
    }

    @Test fun statusLineNeverPassesAndFailsOnAKnownLimit() {
        assertTrue(SeismicDxfSheet.statusLine(false, 54.0, 50.0).startsWith("STATUS: FAIL - height 54.0 m exceeds the Table 12-1 limit of 50.0 m"))
        assertTrue(SeismicDxfSheet.statusLine(false, 54.0, -1.0).contains("not permitted"))
        assertTrue(SeismicDxfSheet.statusLine(true, 45.0, 50.0).startsWith("STATUS: PRELIMINARY"))
        assertTrue(SeismicDxfSheet.statusLine(null, 45.0, null).startsWith("STATUS: PRELIMINARY"))
    }

    @Test fun nonPositiveHeightIsRejectedNotDrawn() {
        var failed = false
        try { DxfExporter().renderToString(SeismicDxfSheet.build(input("x").copy(heightM = 0.0))) } catch (e: IllegalArgumentException) { failed = true }
        assertTrue(failed)
    }

    @Test fun emptyListsLeaveTheirPanelsOutInsteadOfInventingData() {
        val dxf = DxfExporter().renderToString(SeismicDxfSheet.build(input("s").copy(floorForcesKn = emptyList(), spectrum = emptyList())))
        assertFalse(dxf.contains("FLOOR SCHEDULE"))
        assertFalse(dxf.contains("RESPONSE SPECTRUM"))
        assertEquals(0, Regex("F[0-9]+=").findAll(dxf).count())
    }
}
