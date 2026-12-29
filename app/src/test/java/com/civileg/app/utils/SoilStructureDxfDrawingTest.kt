package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The soil-structure page's DXF sheet: the section, the plan, the contact pressure diagram, and the rows the sheet does
 * not hold stated in words rather than left blank.
 */
class SoilStructureDxfDrawingTest {

    private fun result(verdict: String = "SAFE") = SoilStructureInteraction.Result(
        bearing = SoilStructureInteraction.BearingResult(
            maxPressureKpa = 180.0, minPressureKpa = 120.0, averagePressureKpa = 150.0,
            allowablePressureKpa = 200.0, isSafe = true
        ),
        settlement = SoilStructureInteraction.SettlementResult(
            totalSettlementMm = 12.5, allowableSettlementMm = 25.0, isSafe = true
        ),
        stability = SoilStructureInteraction.StabilityResult(
            factorOfSafetyOverturning = 2.5, factorOfSafetySliding = 1.8, factorOfSafetyBearing = 1.1, isSafe = true
        ),
        maxSoilPressureKpa = 180.0, minSoilPressureKpa = 120.0, isSafe = true,
        bearingChecksPass = true, verdict = verdict
    )

    private fun render(waterTableM: Double? = 2.0, verdict: String = "SAFE"): String =
        DxfExporter().renderToString(
            SoilStructureDxfDrawing.build(
                foundationLengthMm = 3000.0, foundationWidthMm = 2000.0, foundationThicknessMm = 500.0,
                embedmentDepthMm = 1500.0, waterTableDepthM = waterTableM,
                result = result(verdict), columnWidthMm = 400.0, columnDepthMm = 600.0
            )
        )

    @Test
    fun `the sheet draws the section, the plan and the pressure diagram`() {
        val dxf = render()
        listOf("SECTION", "PLAN", "RESULTS", "STRUCTURE", "PRESSURE").forEach {
            assertTrue("missing $it", dxf.contains(it))
        }
        assertTrue("the length is dimensioned: L = 3000", dxf.contains("L = 3000"))
        assertTrue("the thickness is dimensioned: t = 500", dxf.contains("t = 500"))
        assertTrue("q_max is labelled", dxf.contains("q_max 180.0 kPa"))
        assertTrue("q_min is labelled", dxf.contains("q_min 120.0 kPa"))
        // The sheet prints no settlement figure: this page has no soil modulus input and no printed settlement
        // formula behind it, so the row says not computed rather than carrying a zero or a number nobody computed.
        // Written so it can fail: the old assertion demanded the 12.5 mm the commit removed, and a test that asks
        // for the defect cannot catch it.
        assertFalse("no millimetre settlement is printed", dxf.contains("12.5 mm"))
        assertFalse("and no NaN reaches the sheet", dxf.contains("NaN"))
        assertTrue("the row says it is not computed", dxf.contains("settlement  not computed"))
        assertTrue("and the note says why", dxf.contains("No settlement figure is printed"))
    }

    @Test
    fun `a water level that was not entered draws no line and says so`() {
        val dxf = render(waterTableM = null)
        assertFalse("no groundwater line is drawn", dxf.contains("GWT"))
        assertTrue("and the note names it", dxf.contains("No groundwater level was entered"))
    }

    @Test
    fun `an entered water level is drawn and labelled`() {
        assertTrue(render(waterTableM = 2.0).contains("GWT 2.00 m below ground"))
    }

    @Test
    fun `the sheet says no reinforcement is designed and the column is a stub`() {
        val dxf = render()
        assertTrue("the reinforcement row is stated, not left blank", dxf.contains("designs no reinforcement"))
        assertTrue("the absent cover is stated too", dxf.contains("No cover is drawn"))
        assertFalse("and no cover line is drawn at all", dxf.contains("COVER"))
        assertTrue("the column is a stub and says so", dxf.contains("COLUMN (stub"))
    }

    @Test
    fun `the verdict is printed as the page states it`() {
        assertTrue(render(verdict = "UNSAFE - bearing exceeded").contains("STATUS: UNSAFE - bearing exceeded"))
        assertTrue(render(verdict = "").contains("no verdict returned"))
    }

    @Test
    fun `dxf is ascii only`() {
        assertTrue(render().all { it.code < 128 })
    }

    /**
     * The water table is drawn across the footing it acts on, and not past both of its edges.
     *
     * It used to run from a quarter of the length before the toe to a quarter past the heel, which reads on the sheet as
     * groundwater under ground the drawing says nothing about: the section draws one footing, and a line that leaves it
     * at both ends describes a stratum nobody measured. The level is the reader's - the depth he entered, measured from
     * the ground line - and only the span is the drawing's.
     *
     * Read off the entity's own group codes rather than off the file's text: the exporter formats a coordinate by
     * trimming its zeros, so a string test for `-750.0` would pass on a sheet that still draws `-750`, which is the
     * quiet pass this case exists to remove.
     */
    @Test
    fun `the water table spans the footing and no more`() {
        val lines = render(waterTableM = 2.0).split("\n")
        // The entity's layer is group 8, written just before its geometry; the LINE's own coordinates are 10 and 11.
        val at = lines.indices.firstOrNull { lines[it].trim() == "8" && lines.getOrNull(it + 1)?.trim() == "WATER" }
        assertTrue("the sheet draws no WATER entity", at != null)
        fun code(c: String): String? {
            val i = lines.indices.firstOrNull { it > at!! && lines[it].trim() == c } ?: return null
            return lines.getOrNull(i + 1)?.trim()
        }
        assertEquals("the water line starts at the footing's toe", "0", code("10"))
        assertEquals("the water line ends at the footing's heel", "3000", code("11"))
    }
}
