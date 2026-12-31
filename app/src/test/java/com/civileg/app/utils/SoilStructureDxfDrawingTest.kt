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

    private fun result(verdictEn: String = "SAFE") = SoilStructureInteraction.Result(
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
        bearingChecksPass = true, verdictEn = verdictEn
    )

    private fun render(waterTableM: Double? = 2.0, verdictEn: String = "SAFE"): String =
        DxfExporter().renderToString(
            SoilStructureDxfDrawing.build(
                foundationLengthMm = 3000.0, foundationWidthMm = 2000.0, foundationThicknessMm = 500.0,
                embedmentDepthMm = 1500.0, waterTableDepthM = waterTableM,
                result = result(verdictEn), columnWidthMm = 400.0, columnDepthMm = 600.0
            )
        )

    @Test
    fun `the sheet prints the English verdict, never the Arabic one`() {
        // The sheet is English throughout. A result that carries both verdicts - which is what the engine returns -
        // must put the English sentence on it: the Arabic one was printed here until the export guard refused it,
        // and the guard only sees literals, so the runtime sentence needs its own assertion. The Arabic below is
        // written as itself, not as an escape: it is a test source, where the guard allows the character, and hiding
        // it behind escapes would be the very thing the export rule forbids.
        val both = SoilStructureInteraction.Result(
            bearing = SoilStructureInteraction.BearingResult(
                maxPressureKpa = 180.0, minPressureKpa = 120.0, averagePressureKpa = 150.0,
                allowablePressureKpa = 200.0, isSafe = true
            ),
            settlement = SoilStructureInteraction.SettlementResult(
                totalSettlementMm = Double.NaN, allowableSettlementMm = Double.NaN, isSafe = false
            ),
            stability = SoilStructureInteraction.StabilityResult(
                factorOfSafetyOverturning = 2.5, factorOfSafetySliding = 1.8, factorOfSafetyBearing = 1.1, isSafe = false
            ),
            maxSoilPressureKpa = 180.0, minSoilPressureKpa = 120.0, isSafe = false,
            bearingChecksPass = true,
            verdict = "تحقق فحص ضغط التربة",
            verdictEn = "The soil pressure and no-tension checks passed only; overall stability is incomplete"
        )
        val dxf = DxfExporter().renderToString(
            SoilStructureDxfDrawing.build(
                foundationLengthMm = 3000.0, foundationWidthMm = 2000.0, foundationThicknessMm = 500.0,
                embedmentDepthMm = 1500.0, waterTableDepthM = 2.0,
                result = both, columnWidthMm = 400.0, columnDepthMm = 600.0
            )
        )
        assertTrue("the sheet carries the English verdict: missing from the DXF",
            dxf.contains("overall stability is incomplete"))
        assertTrue("the sheet must not carry the Arabic verdict", !dxf.contains("تحقق"))
    }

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
        assertTrue(render(verdictEn = "UNSAFE - bearing exceeded").contains("STATUS: UNSAFE - bearing exceeded"))
        assertTrue(render(verdictEn = "").contains("no verdict returned"))
    }

    /**
     * The verdict is on the sheet once. It used to be printed twice - as the last row of the results block and again as
     * the first line of the notes - the same sentence twice on one page. Counted, not merely present: the case above
     * asks whether the string is there, which it was and would have stayed with the duplicate on the sheet.
     */
    @Test
    fun `the verdict is printed once, in the results block`() {
        val dxf = render(verdictEn = "UNSAFE - bearing exceeded")
        val count = Regex("STATUS: UNSAFE - bearing exceeded").findAll(dxf).count()
        assertTrue("the verdict is on the sheet exactly once, and it is on it $count times", count == 1)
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

    /** One LINE entity, by the group codes the file states for it. */
    private data class DxfLine(val layer: String, val y1: Double, val y2: Double)

    /**
     * The file's LINE entities, read by group code rather than by searching the text: a coordinate the exporter writes is
     * formatted by trimming its zeros, so a substring is not the entity's own number.
     */
    private fun String.lineEntities(): List<DxfLine> {
        val rows = lines()
        val out = ArrayList<DxfLine>()
        var i = 0
        while (i + 1 < rows.size) {
            if (rows[i].trim() == "0" && rows[i + 1].trim() == "LINE") {
                val codes = HashMap<String, String>()
                i += 2
                while (i + 1 < rows.size && rows[i].trim() != "0") {
                    codes[rows[i].trim()] = rows[i + 1].trim()
                    i += 2
                }
                val y1 = codes["20"]?.toDoubleOrNull()
                val y2 = codes["21"]?.toDoubleOrNull()
                if (y1 != null && y2 != null) out.add(DxfLine(codes["8"] ?: "", y1, y2))
            } else i++
        }
        return out
    }

    /**
     * The groundwater line has to land inside ground. The section claims an embedment and, until this case, drew no
     * ground for it - so a level below the base was drawn under the whole section with nothing around it, and the paper
     * fit shrank the drawing to make room for it. The fixture puts the water table at 2.00 m against a 1.50 m embedment,
     * which is the case that was wrong: the lowest ground line must reach the water line, not stop above it.
     */
    @Test
    fun `the ground is drawn down to the water table, so the line lands inside it`() {
        val lines = render(waterTableM = 2.0).lineEntities()
        val water = lines.filter { it.layer == "WATER" }
        assertTrue("the sheet draws the water table", water.isNotEmpty())
        val waterY = water.minOf { minOf(it.y1, it.y2) }
        val groundLowest = lines.filter { it.layer == "GROUND" }.minOf { minOf(it.y1, it.y2) }
        assertTrue(
            "the lowest ground line ($groundLowest) has to reach the water table ($waterY) instead of stopping above it",
            groundLowest <= waterY
        )
    }

    /**
     * The body is the ground the section already claims, so it does not depend on a water level being entered: with no
     * level, the ground still goes down to the embedment - 1400 at the ground line less the 1500 entered.
     */
    @Test
    fun `the ground body reaches the embedment with no water level entered`() {
        val lines = render(waterTableM = null).lineEntities()
        assertTrue("no water line", lines.none { it.layer == "WATER" })
        val groundLowest = lines.filter { it.layer == "GROUND" }.minOf { minOf(it.y1, it.y2) }
        assertTrue("the ground reaches the embedment (-100), not the ticks at 810: $groundLowest", groundLowest <= -100.0)
    }
}
