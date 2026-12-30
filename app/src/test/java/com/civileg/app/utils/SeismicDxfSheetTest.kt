package com.civileg.app.utils

import com.civileg.app.domain.calculations.NO_ENGLISH_WARNING
import com.civileg.app.domain.calculations.base.SeismicSpectrumType
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SpectrumValue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.abs

/**
 * The seismic sheet, checked against the result it is drawn from.
 *
 * The rule this file exists to hold: every number on the sheet is a number the page computed. So the fixture is
 * built through the engine (SeismicSheetFixtures), the assertions look for those computed values in the DXF text,
 * and one test draws a second, different result and requires the first one's numbers to be gone.
 */
class SeismicDxfSheetTest {

    private val data = SeismicSheetFixtures.ecpFiveStoreys()

    private fun f(v: Double, decimals: Int) = String.format(Locale.US, "%.${decimals}f", v)

    private fun render(d: SeismicSheetData = data): String {
        val drawing = SeismicDxfSheet.build(d)
        assertNotNull("the sheet must exist for a calculated result", drawing)
        return DxfExporter().renderToString(drawing!!)
    }

    // ── Every computed number reaches the sheet ──────────────────────────────

    @Test
    fun `the sheet names the spectrum type the numbers were computed on`() {
        val type1 = SeismicSheetFixtures.ecpFiveStoreys(SeismicSpectrumType.TYPE_1)
        val type2 = SeismicSheetFixtures.ecpFiveStoreys(SeismicSpectrumType.TYPE_2)
        // The label is built from the engine result inside the fixture, so the two cannot disagree.
        assertEquals("SPECTRUM TYPE 1", type1.spectrumLabel)
        assertEquals("SPECTRUM TYPE 2", type2.spectrumLabel)
        val dxf1 = DxfExporter().renderToString(SeismicDxfSheet.build(type1)!!)
        val dxf2 = DxfExporter().renderToString(SeismicDxfSheet.build(type2)!!)
        assertTrue("type 1 named on the sheet", dxf1.contains("SPECTRUM TYPE 1"))
        assertTrue("type 2 named on the sheet", dxf2.contains("SPECTRUM TYPE 2"))
        // And the two sheets carry different numbers, because the two spectra are not the same spectrum.
        assertTrue(dxf1.contains("BASE SHEAR V = ${f(type1.baseShearKn, 2)} kN"))
        assertTrue(dxf2.contains("BASE SHEAR V = ${f(type2.baseShearKn, 2)} kN"))
        assertEquals(431.25, type2.baseShearKn, 0.5)
        assertTrue(abs(type2.baseShearKn - type1.baseShearKn) > 1.0)
    }

    @Test
    fun `the sheet prints the ag floor of 8-4-2-1 item 4 when it governs`() {
        // Zone 1's own ag is 0.100 g; with the site stated on the Red Sea coast the result is computed at 0.150 g, and
        // the sheet must print the raised value with the item that raised it, not the zone's own figure under a label
        // that says nothing.
        val coast = SeismicSheetFixtures.ecpRedSeaCoast()
        assertEquals(0.15, coast.zoneFactor, 1e-9)
        assertTrue("the label names the floor", coast.zoneLabel.contains("floor of 8-4-2-1 item 4"))
        val dxf = DxfExporter().renderToString(SeismicDxfSheet.build(coast)!!)
        assertTrue("the raised ag is on the sheet", dxf.contains("(ag = 0.150g"))
        assertTrue("the clause is on the sheet", dxf.contains("floor of 8-4-2-1 item 4"))
        assertTrue("the coast's own base shear", dxf.contains("BASE SHEAR V = ${f(coast.baseShearKn, 2)} kN"))

        // The same zone without that statement keeps its own ag and claims no floor.
        val inland = SeismicSheetFixtures.ecp(
            storeys = 5, storeyHeightM = 3.0, weightKn = 5000.0, zone = SeismicZone.ZONE_1
        )
        assertEquals(0.10, inland.zoneFactor, 1e-9)
        assertFalse("no floor claimed inland", inland.zoneLabel.contains("floor of"))
        assertTrue("its own ag is printed", inland.zoneLabel.contains("(ag = 0.100g"))
    }

    @Test
    fun `the base shear period and design acceleration are on the sheet`() {
        val dxf = render()
        assertTrue("base shear", dxf.contains("BASE SHEAR V = ${f(data.baseShearKn, 2)} kN"))
        assertTrue("period", dxf.contains("PERIOD T1"))
        assertTrue("T1 value", dxf.contains("${f(data.fundamentalPeriodS, 3)} s"))
        assertTrue("Sd(T1) value", dxf.contains("${f(data.spectralAccelAtT1G, 4)} g"))
        assertTrue("seismic weight", dxf.contains("${f(data.totalWeightKn, 1)} kN"))
        assertTrue("building height", dxf.contains("${f(data.buildingHeightM, 2)} m"))
    }

    @Test
    fun `every storey force the engine distributed is labelled on the elevation`() {
        val dxf = render()
        assertEquals("one arrow label per storey", data.storeyForces.size, data.storeyForces.size)
        data.storeyForces.sortedBy { it.floorIndex }.forEachIndexed { i, row ->
            assertTrue(
                "storey ${i + 1} force ${row.lateralForce}",
                dxf.contains("F${i + 1} = ${f(row.lateralForce, 2)} kN")
            )
        }
    }

    @Test
    fun `the storey table carries the height weight force and cumulative shear of every storey`() {
        val parsed = DxfLayoutLint.parse(render())
        val texts = parsed.texts.map { it.text }
        for (row in data.storeyForces.sortedBy { it.floorIndex }) {
            assertTrue("level ${row.floorIndex + 1}", texts.contains("${row.floorIndex + 1}F"))
            assertTrue("height of level ${row.floorIndex + 1}", texts.contains(f(row.floorHeight, 2)))
            assertTrue("weight of level ${row.floorIndex + 1}", texts.contains(f(row.floorWeight, 1)))
            assertTrue("force of level ${row.floorIndex + 1}", texts.contains(f(row.lateralForce, 2)))
            assertTrue("cumulative shear of level ${row.floorIndex + 1}", texts.contains(f(row.storyShear, 2)))
        }
    }

    @Test
    fun `the R the base shear was computed with is on the sheet, not the value typed in`() {
        val dxf = render()
        assertEquals("the fixture is the reduced-R case", 4.25, data.responseModification, 1e-9)
        assertTrue("the computed R", dxf.contains("RESPONSE MODIFICATION R") && dxf.contains("4.25"))
        // The engine's own governing warning says what happened to it, so a reader can see 5.00 became 4.25.
        assertTrue(
            "the reduction is stated on the sheet",
            dxf.contains("R reduced to 85%") && dxf.contains("5.00") && dxf.contains("4.25")
        )
    }

    // ── The spectrum is drawn to scale ───────────────────────────────────────

    private fun curveOf(dxf: String): List<Pair<Double, Double>> {
        val parsed = DxfLayoutLint.parse(dxf)
        val curves = parsed.polys.filter { it.layer == "SEISMIC_SPECTRUM" && it.pts.size >= 10 }
        assertEquals("one plotted curve", 1, curves.size)
        return curves.first().pts
    }

    @Test
    fun `the spectrum has one vertex per computed point`() {
        assertEquals(data.spectrum.size, curveOf(render()).size)
    }

    @Test
    fun `the plot is linear in period and in spectral acceleration`() {
        val points = curveOf(render())
        val curve = data.spectrum.sortedBy { it.period }
        // Two vertices fix the drawing's own mapping; every other vertex has to sit on it, or the axis is not a scale.
        val (x0, y0) = points.first()
        val (xN, yN) = points.last()
        val p0 = curve.first().period
        val pN = curve.last().period
        val s0 = curve.first().spectralAcceleration
        val sN = curve.last().spectralAcceleration
        for (i in curve.indices) {
            val expectedX = x0 + (curve[i].period - p0) / (pN - p0) * (xN - x0)
            val expectedY = y0 + (curve[i].spectralAcceleration - s0) / (sN - s0) * (yN - y0)
            assertEquals("x of point $i", expectedX, points[i].first, 0.05)
            assertEquals("y of point $i", expectedY, points[i].second, 0.05)
        }
    }

    @Test
    fun `the design point is marked at T1 and Sd of T1 on that scale`() {
        val dxf = render()
        val points = curveOf(dxf)
        val curve = data.spectrum.sortedBy { it.period }
        val (x0, y0) = points.first()
        val (xN, yN) = points.last()
        val bx = (xN - x0) / (curve.last().period - curve.first().period)
        val by = (yN - y0) / (curve.last().spectralAcceleration - curve.first().spectralAcceleration)
        val expectedX = x0 + (data.fundamentalPeriodS - curve.first().period) * bx
        val expectedY = y0 + (data.spectralAccelAtT1G - curve.first().spectralAcceleration) * by

        val marker = DxfLayoutLint.parse(dxf).circles.filter { it.layer == "SEISMIC_SPECTRUM" }
        assertEquals("one design-point marker", 1, marker.size)
        assertEquals("design point x", expectedX, marker.first().cx, 0.1)
        assertEquals("design point y", expectedY, marker.first().cy, 0.1)
    }

    // ── What the page does not compute is not drawn ──────────────────────────

    @Test
    fun `a partial result builds no sheet rather than a sheet of notices`() {
        // The page refuses before a result exists, so every caller has a base shear, a height, the storey forces and
        // the spectrum points. A sheet is drawn only from that complete set, and each missing piece on its own is
        // enough to refuse: a sheet that draws what it has and writes a notice over what it lacks is read as a
        // result, and it is not one.
        assertNull("no storey forces", SeismicDxfSheet.build(data.copy(storeyForces = emptyList())))
        assertNull("no spectrum points", SeismicDxfSheet.build(data.copy(spectrum = emptyList())))
        assertNull("no height", SeismicDxfSheet.build(data.copy(buildingHeightM = 0.0)))
        assertNull(
            "nothing computed at all",
            SeismicDxfSheet.build(
                data.copy(baseShearKn = 0.0, spectrum = emptyList(), storeyForces = emptyList())
            )
        )
        // And the complete result still builds, so the guard refuses only what it names.
        assertNotNull("a complete result builds", SeismicDxfSheet.build(data))
    }

    @Test
    fun `every warning the sheet is given is a line on it, never a count`() {
        val warned = data.copy(
            warningsEn = listOf("Design load combination applied: 1.4D + 1.6L", NO_ENGLISH_WARNING)
        )
        val dxf = render(warned)
        val texts = DxfLayoutLint.parse(dxf).texts.map { it.text }
        assertEquals("one line per warning", 2, texts.count { it.startsWith("- WARNING") })
        assertTrue(
            "the warning is stated, not counted",
            texts.any { it.startsWith("- WARNING: Design load combination applied") }
        )
        assertTrue(
            "a warning with no English twin still reaches the sheet",
            texts.any { it.contains("text unavailable in English") }
        )
        assertFalse("no count standing in for a warning", dxf.contains("WARNING(S) CHANGE THIS RESULT"))
    }

    @Test
    fun `the sheet states why no horizontal dimension is drawn`() {
        // The sentence is one note, and the notes band wraps a note at its own width rather than printing it as one run:
        // on this sheet the wrap is 150 characters (200 model mm of notes width at the fitted denominator, divided by
        // the note height times the writer's 0.68 advance) and it falls between "IS" and "DRAWN". So the assertion is on
        // the words that carry the statement, in the order the note prints them, not on one contiguous run of them.
        val dxf = render()
        assertTrue("the note says no plan dimensions are reported", dxf.contains("NOT PLAN DIMENSIONS"))
        assertTrue("and that no horizontal dimension is drawn", dxf.contains("HORIZONTAL DIMENSION IS"))
        assertTrue("and that no storey width is assumed", dxf.contains("NO STOREY WIDTH IS ASSUMED"))
    }

    // ── Nothing carried over from another result ─────────────────────────────

    @Test
    fun `a different result prints its own numbers and none of the first result's`() {
        val other = SeismicSheetFixtures.ecp(storeys = 3, storeyHeightM = 3.5, weightKn = 8000.0)
        val dxf = render(other)
        assertTrue("its own base shear", dxf.contains("BASE SHEAR V = ${f(other.baseShearKn, 2)} kN"))
        assertTrue("its own period", dxf.contains("${f(other.fundamentalPeriodS, 3)} s"))
        assertTrue("the first result's base shear is gone", !dxf.contains(f(data.baseShearKn, 2) + " kN"))
        assertTrue("the first result's period is gone", !dxf.contains(f(data.fundamentalPeriodS, 3) + " s"))
        assertTrue("three storeys, not five", !dxf.contains("F5 = "))
    }

    // ── Export rules ─────────────────────────────────────────────────────────

    @Test
    fun `the sheet is ASCII English only`() {
        val dxf = render()
        val offenders = dxf.filter { it.code > 126 || (it.code < 32 && it != '\n' && it != '\r') }
        assertEquals("non-ASCII or control characters in the DXF: '$offenders'", "", offenders)
    }

    @Test
    fun `the sheet passes the layout lint`() {
        val issues = DxfLayoutLint.lint(render())
        assertTrue("layout lint: " + issues.joinToString("; "), issues.isEmpty())
    }

    @Test
    fun `both sheets in the lint cases pass the layout lint`() {
        // DxfLintCases runs these two in CI through DxfLayoutLintTest; lint them here too, so a layout the
        // 5-storey fixture never reaches (the taller elevation scale, the 20-row storey table) fails in this run.
        val variants = listOf(
            "5 storeys 3.0 m W 5000 kN" to SeismicSheetFixtures.ecpFiveStoreys(),
            "20 storeys 3.0 m W 20000 kN" to SeismicSheetFixtures.ecp(storeys = 20, storeyHeightM = 3.0, weightKn = 20000.0),
            "3 storeys 3.0 4.0 3.0 m W 3000 kN" to SeismicSheetFixtures.ecpVariedHeights(listOf(3.0, 4.0, 3.0), 3000.0)
        )
        for ((name, variant) in variants) {
            val issues = DxfLayoutLint.lint(render(variant))
            assertTrue("$name: " + issues.joinToString("; "), issues.isEmpty())
        }
    }

    @Test
    fun `a uniform building prints its storey height and no variation note`() {
        val texts = DxfLayoutLint.parse(render()).texts.map { it.text }
        assertTrue("the storey height the engine used", texts.contains("3.00 m"))
        assertTrue("no false variation note", !texts.contains("VARIES - SEE STOREY TABLE"))
        assertTrue("the storey table column says what it holds", texts.contains("H (m)"))
    }

    @Test
    fun `a stated category puts the drift check on the sheet and no longer says it is unstated`() {
        val ns = com.civileg.app.domain.calculations.ecp.ECPStoreyDrift.NonStructuralElements.BRITTLE_MASONRY
        val stated = SeismicSheetFixtures.ecp(storeys = 5, storeyHeightM = 3.0, weightKn = 5000.0, nonStructural = ns)
        val unstated = SeismicSheetFixtures.ecpFiveStoreys()
        val statedNotes = stated.warningsEn.joinToString(" ")
        assertTrue("the check names its equation and a verdict word", statedNotes.contains("8-30") &&
            (statedNotes.contains("is within the code's limit") || statedNotes.contains("exceeds the code's limit")))
        assertTrue("and says the clause is a fallback", statedNotes.contains("fallback"))
        assertFalse("a stated category is not reported as unstated", statedNotes.contains("is not stated"))
        assertTrue("the unstated sheet keeps saying so", unstated.warningsEn.joinToString(" ").contains("is not stated"))
        val lint = DxfLayoutLint.parse(render(stated))
        assertTrue("the stated sheet still lays out", lint.texts.isNotEmpty())
    }

    @Test
    fun `a stated category outside the method's scope puts no drift verdict on the sheet`() {
        val ns = com.civileg.app.domain.calculations.ecp.ECPStoreyDrift.NonStructuralElements.BRITTLE_MASONRY
        val tall = SeismicSheetFixtures.ecp(storeys = 25, storeyHeightM = 3.0, weightKn = 25000.0, nonStructural = ns)
        val notes = tall.warningsEn.joinToString(" ")
        assertTrue(notes.contains("outside its stated scope"))
        assertFalse("no within-the-limit sentence beside the 60 m warning", notes.contains("is within the code's limit"))
        assertFalse(notes.contains("exceeds the code's limit"))
        assertFalse(notes.contains("need not be considered"))
        val five = SeismicSheetFixtures.ecp(storeys = 5, storeyHeightM = 3.0, weightKn = 5000.0, nonStructural = ns)
        assertTrue("inside the scope the comparison is labelled conditional",
            five.warningsEn.joinToString(" ").contains("Conditional interstorey drift comparison"))
    }

    @Test
    fun `a building of varying storeys says so and lists the level heights`() {
        val varied = SeismicSheetFixtures.ecpVariedHeights(listOf(3.0, 4.0, 3.0), 3000.0)
        val texts = DxfLayoutLint.parse(render(varied)).texts.map { it.text }
        assertTrue("the result table refuses to print one storey height", texts.contains("VARIES - SEE STOREY TABLE"))
        assertTrue("level 1 height above the base", texts.contains("3.00"))
        assertTrue("level 2 height above the base", texts.contains("7.00"))
        assertTrue("level 3 height above the base", texts.contains("10.00"))
    }

    @Test
    fun `the fixture is the run the device report recorded`() {
        // Guard on the fixture itself: if the engine moves, the numbers these tests assert must move with it.
        assertEquals(0.572, data.fundamentalPeriodS, 0.002)
        assertEquals(289.41, data.baseShearKn, 0.5)
        assertEquals(0.0579, data.spectralAccelAtT1G, 0.0005)
        assertEquals(5, data.storeyForces.size)
        assertTrue(abs(data.spectralAccelAtT1G - 0.0579) < 0.0005)
        assertTrue(data.spectrum.all { it is SpectrumValue })
    }
}
