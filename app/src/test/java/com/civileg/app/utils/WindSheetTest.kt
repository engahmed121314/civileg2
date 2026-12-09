package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wind sheet carries every number the page's canvas carried, and it is the only drawing the page has: the screen,
 * the PDF and the exported DXF file all render this one DxfDrawable.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 *
 * Hand figures for the first case: a 15000 x 20000 mm face, five 4.0 m storeys, net pressures 0.72 / 0.86 / 0.94 /
 * 1.01 / 1.06 kN/m2, leeward -0.61 kN/m2, internal 0.24 kN/m2. The engine's own sum for that profile is
 * V = 15 x 4.0 x (0.72+0.85) + ... = 530.4 kN and M = 5503.2 kN.m, so the printed base shear and the arrows agree.
 * Second case: two storeys in suction, where the 27.1.5.1 minimum of 0.8 x 10 x 6 = 48.0 kN governs V.
 */
class WindSheetTest {

    private fun region(d: DxfDrawable): String {
        val dxf = DxfExporter().renderToString(d)
        val s = dxf.indexOf("2\nENTITIES")
        return dxf.substring(s, dxf.indexOf("0\nENDSEC\n", s))
    }

    private fun sheet() = ElementDxfDrawings.windSheet(
        title = "WIND LOAD (SBC 301)",
        widthMm = 15000.0,
        heightMm = 20000.0,
        floors = listOf(
            ElementDxfDrawings.WindFloor(4000.0, 22.4, 0.31, 0.72),
            ElementDxfDrawings.WindFloor(8000.0, 25.1, 0.39, 0.86),
            ElementDxfDrawings.WindFloor(12000.0, 26.8, 0.44, 0.94),
            ElementDxfDrawings.WindFloor(16000.0, 28.1, 0.48, 1.01),
            ElementDxfDrawings.WindFloor(20000.0, 29.2, 0.52, 1.06)
        ),
        windwardKnM2 = 1.06,
        leewardKnM2 = -0.61,
        internalKnM2 = 0.24,
        baseShearKn = 530.4,
        overturningKnM = 5503.2,
        basicSpeedMs = 30.0,
        exposure = "SUBURBAN",
        gustFactor = 0.85,
        notes = listOf("Review only.")
    )

    @Test
    fun printsTheSevenItemsTheCanvasPrinted() {
        val r = region(sheet())
        // 1: the net pressure at every floor, two decimals.
        listOf("0.72", "0.86", "0.94", "1.01", "1.06").forEach { assertTrue("net pressure $it is missing", r.contains(it)) }
        // 2: the floor tags.
        listOf("F1", "F2", "F3", "F4", "F5").forEach { assertTrue("floor tag $it is missing", r.contains(it)) }
        // 3: H in metres over the roof.
        assertTrue(r.contains("H = 20.00 m"))
        // 6: the wind direction.
        assertTrue(r.contains("WIND"))
        // 5: the lee face's suction with its value.
        assertTrue(r.contains("LEEWARD -0.61 kN/m2"))
        // 7: the base shear and the overturning moment.
        assertTrue(r.contains("V = 530.4 kN"))
        assertTrue(r.contains("M = 5503.2 kN.m"))
        // 4 and 5: eleven arrows - five windward, five leeward and the wind direction - three lines each (the shaft
        // and the two head lines), all on the annotation layer.
        assertEquals(33, Regex("A-TEXT").findAll(r).count())
    }

    @Test
    fun theTableCarriesTheEngineProfileAtTwoDecimals() {
        val r = region(sheet())
        listOf("FLOOR", "z (m)", "Vz (m/s)", "qz (kN/m2)", "NET (kN/m2)").forEach {
            assertTrue("table header $it is missing", r.contains(it))
        }
        // z and qz at two decimals, Vz at one: the table prints the calc profile, it does not recalculate it.
        listOf("4.00", "8.00", "12.00", "16.00", "20.00").forEach { assertTrue("z $it is missing", r.contains(it)) }
        listOf("22.4", "25.1", "26.8", "28.1", "29.2").forEach { assertTrue("Vz $it is missing", r.contains(it)) }
        listOf("0.31", "0.39", "0.44", "0.48", "0.52").forEach { assertTrue("qz $it is missing", r.contains(it)) }
    }

    @Test
    fun aSuctionNetPressureKeepsItsSign() {
        val r = region(
            ElementDxfDrawings.windSheet(
                title = "WIND LOAD (SBC 301)",
                widthMm = 10000.0,
                heightMm = 6000.0,
                floors = listOf(
                    ElementDxfDrawings.WindFloor(3000.0, 24.0, 0.35, -0.35),
                    ElementDxfDrawings.WindFloor(6000.0, 26.0, 0.41, -0.42)
                ),
                windwardKnM2 = -0.35,
                leewardKnM2 = -0.61,
                internalKnM2 = 0.24,
                baseShearKn = 48.0,
                overturningKnM = 138.6,
                basicSpeedMs = 30.0,
                exposure = "OPEN",
                gustFactor = 0.85,
                notes = listOf("Review only.")
            )
        )
        assertTrue("-0.35 is missing", r.contains("-0.35"))
        assertTrue("-0.42 is missing", r.contains("-0.42"))
    }

    @Test
    fun bothFacesShareOneArrowScale() {
        val parsed = DxfLayoutLint.parse(DxfExporter().renderToString(sheet()))
        // An arrow's shaft is its only horizontal line on the annotation layer; the two head lines are not horizontal.
        val shafts = parsed.lines
            .filter { it.layer == "A-TEXT" && kotlin.math.abs(it.y1 - it.y2) < 1e-9 }
            .map { Triple(it.y1, minOf(it.x1, it.x2), kotlin.math.abs(it.x2 - it.x1)) }
        // Two shafts share each storey's mid-height: the windward one, left of the face, and the lee one, right of it.
        val pairs = shafts.groupBy { it.first }.values.filter { it.size == 2 }.sortedBy { it.first().first }
        assertEquals(5, pairs.size)
        val net = listOf(0.72, 0.86, 0.94, 1.01, 1.06)
        val leeAbs = 0.61
        pairs.forEachIndexed { i, pair ->
            val windward = pair.minByOrNull { it.second }!!.third
            val lee = pair.maxByOrNull { it.second }!!.third
            // One scale means length over pressure is one number on both faces. The canvas scaled the lee arrows to
            // 0.7 of the windward maximum, which makes the second ratio 30 per cent smaller and fails here.
            val scale = windward / net[i]
            assertEquals(scale, lee / leeAbs, scale * 1e-3)
        }
        // And the largest pressure on the sheet is the one drawn at full length.
        val widest = shafts.maxOf { it.third }
        assertEquals(15000.0 * 0.18, widest, 1.0)
    }
}
