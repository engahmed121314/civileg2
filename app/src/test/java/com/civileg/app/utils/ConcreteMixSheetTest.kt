package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The concrete mix sheet, checked against the numbers it is drawn from.
 *
 * The expectations are hand figures from the fixture: 400 / 180 / 700 / 1100 kg per m3, so the bars stand in the
 * ratios 400:180:700:1100 against the tallest, and the batch column is the same four masses at 0.05 m3.
 *
 * The rule this file holds as well as the numbers: every value on the sheet says where it came from. The w/c here is
 * 0.432, which is not a row of the table (the rows are 0.45 at 35 MPa and 0.42 at 40 MPa), so the sheet must say it is
 * the app's interpolation and not a tabulated value - the case where the nearest row would look most plausible.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class ConcreteMixSheetTest {

    private val masses = listOf(400.0, 180.0, 700.0, 1100.0)
    private val target = 30.0
    private val required = 38.5
    private val wc = 0.432

    private fun sheet(
        slumpEntered: Boolean = true,
        admixture: Double = 0.0,
        wcBracket: ElementDxfDrawings.MixTableBracket? = ElementDxfDrawings.MixTableBracket(35.0, 0.45, 40.0, 0.42),
        wcLimitedTo: Double? = null,
        cementRaisedTo: Double? = null,
        waterBeforeLimit: Double? = null,
        coarseTabulated: Boolean = true,
        notes: List<String> = emptyList()
    ) = ElementDxfDrawings.concreteMixSheet(
        title = "CONCRETE MIX DESIGN",
        codeLabel = "ACI 211.1",
        targetStrengthMpa = target,
        requiredStrengthMpa = required,
        waterCementRatio = wc,
        effectiveWcRatio = wc,
        wcBracket = wcBracket,
        wcLimitedByExposureTo = wcLimitedTo,
        cementRaisedToExposureMinimum = cementRaisedTo,
        waterContentBeforeLimit = waterBeforeLimit,
        coarseSizeTabulated = coarseTabulated,
        cementContent = masses[0], waterContent = masses[1],
        fineAggContent = masses[2], coarseAggContent = masses[3],
        airContentPct = 2.0, admixtureContent = admixture, unitWeight = 2380.0,
        mixRatio = "1 : 1.75 : 2.75",
        cementTypeLabel = "Ordinary Portland Cement", exposureLabel = "Severe",
        slumpMm = 100.0, slumpEntered = slumpEntered,
        batch = ElementDxfDrawings.ConcreteMixBatch(
            batchSizeM3 = 0.05,
            cement = 20.0, water = 9.0, fineAgg = 35.0, coarseAgg = 55.0,
            admixture = admixture * 0.05, waterCorrection = 0.0
        ),
        notes = notes
    )

    private fun render(s: DxfDrawable = sheet()): String = DxfExporter().renderToString(s)

    private fun texts(dxf: String): List<String> = DxfLayoutLint.parse(dxf).texts.map { it.text }

    private fun bars(dxf: String): List<DxfLayoutLint.Poly> =
        DxfLayoutLint.parse(dxf).polys
            .filter { it.layer == OfficeLayers.nameOf("BUILDING") && it.pts.size == 4 }
            .sortedBy { it.pts.minOf { p -> p.first } }

    private fun near(a: Double, e: Double, tol: Double) = assertTrue("expected $e, got $a", abs(a - e) <= tol)

    // ── The proportions ──────────────────────────────────────────────────────

    @Test
    fun `one bar per constituent, its height in proportion to the mass`() {
        val b = bars(render())
        assertEquals("four constituents", 4, b.size)
        val tallest = b[3].box.y1 - b[3].box.y0
        masses.forEachIndexed { i, mass ->
            val h = b[i].box.y1 - b[i].box.y0
            // 400/1100, 180/1100, 700/1100 and 1100/1100 of the tallest bar.
            near(h / tallest, mass / masses[3], 1e-6)
        }
    }

    @Test
    fun `each bar carries its mass and its share of the total`() {
        val t = texts(render())
        // Total 2380 kg: 16.8, 7.6, 29.4 and 46.2 per cent.
        listOf("400.0", "180.0", "700.0", "1100.0").forEach { assertTrue("mass $it", t.contains(it)) }
        listOf("16.8 %", "7.6 %", "29.4 %", "46.2 %").forEach { assertTrue("share $it", t.contains(it)) }
        assertTrue(t.contains("PROPORTIONS BY MASS, kg per m3 OF CONCRETE"))
    }

    @Test
    fun `the batch column is the calculation's trial batch`() {
        val t = texts(render())
        assertTrue(t.contains("kg PER 0.05 m3"))
        // 0.05 m3 of 400 / 180 / 700 / 1100 kg is 20.0 / 9.0 / 35.0 / 55.0 kg.
        listOf("20.0", "9.0", "35.0", "55.0").forEach { assertTrue("batch $it", t.contains(it)) }
        assertTrue(t.contains("TOTAL"))
    }

    // ── Whose numbers these are ──────────────────────────────────────────────

    @Test
    fun `the sheet names the code whose tables were applied`() {
        assertTrue(texts(render()).contains("MIX DESIGN PER ACI 211.1"))
    }

    @Test
    fun `a w-c between two table rows is printed as the app's interpolation`() {
        val t = texts(render())
        assertTrue(t.contains("W/C 0.432 INTERPOLATED BETWEEN 0.45 AT 35.0 MPa AND 0.42 AT 40.0 MPa"))
        assertTrue(t.contains("THE TABLE STATES NO W/C FOR f'cr = 38.5 MPa: THIS IS THE APP'S INTERPOLATION"))
    }

    @Test
    fun `a w-c on a table row is printed as the row`() {
        val t = texts(render(sheet(wcBracket = null)))
        assertTrue(t.contains("W/C 0.432 FROM THE TABLE ROW FOR f'cr = 38.5 MPa"))
        assertTrue(t.none { it.startsWith("THE TABLE STATES NO W/C") })
    }

    @Test
    fun `a limit the app applied is printed with the value it replaced`() {
        val t = texts(
            render(
                sheet(
                    wcLimitedTo = 0.45,
                    cementRaisedTo = 350.0,
                    waterBeforeLimit = 255.3,
                    coarseTabulated = false
                )
            )
        )
        assertTrue(t.contains("THE EXPOSURE LIMITED THE W/C TO 0.450"))
        assertTrue(t.contains("CEMENT 400.0 kg/m3 RAISED BY THE EXPOSURE TO ITS MINIMUM 350.0 kg/m3"))
        assertTrue(t.contains("WATER 180.0 kg/m3 LIMITED FROM 255.3 kg/m3 BY THE APP'S 130.0..230.0 RANGE"))
        assertTrue(t.contains("COARSE AGGREGATE VOLUME FRACTION INTERPOLATED BETWEEN TWO TABULATED SIZES"))
    }

    @Test
    fun `an entered slump and a calculated one are told apart`() {
        assertTrue(texts(render()).contains("SLUMP 100.0 mm ENTERED"))
        assertTrue(texts(render(sheet(slumpEntered = false))).contains("SLUMP 100.0 mm SET BY THE CALCULATION, NOT ENTERED"))
    }

    @Test
    fun `the air content is printed as the table's, not as entered or measured`() {
        val t = texts(render())
        assertTrue(t.contains("AIR 2.0 % FROM THE CODE'S TABLE FOR THE AGGREGATE SIZE, NOT ENTERED OR MEASURED"))
        assertTrue(t.contains("EXPOSURE Severe ENTERED   CEMENT TYPE Ordinary Portland Cement ENTERED"))
        assertTrue(t.contains("f'c TARGET 30.0 MPa ENTERED   f'cr REQUIRED 38.5 MPa COMPUTED"))
    }

    @Test
    fun `the sheet says what the mix is not`() {
        val t = texts(render())
        assertTrue(t.contains("THE PROPORTIONS ARE THE CODE'S TABLE ENTRIES APPLIED TO THE ENTERED"))
        assertTrue(t.contains("MATERIALS BY THE ABSOLUTE VOLUME METHOD, NOT A TRIAL-MIX RESULT."))
        assertTrue(t.contains("THE BATCH QUANTITIES ARE FOR THE BATCH SIZE SHOWN, NOT AN ORDER"))
        assertTrue(t.contains("QUANTITY AND NOT A YIELD ALLOWANCE."))
    }

    @Test
    fun `an admixture row appears only when there is one, and says the unit is not stated`() {
        assertTrue(texts(render()).none { it.startsWith("ADMIXTURE") })
        val t = texts(render(sheet(admixture = 8.0)))
        assertTrue(t.contains("ADMIXTURE 8.0 kg/m3 OR L/m3: THE CALCULATION DOES NOT STATE WHICH"))
    }

    @Test
    fun `the notes the page passes are printed under the sheet`() {
        val dxf = render(sheet(notes = listOf("REVIEW ONLY - NOT A BATCHING INSTRUCTION")))
        assertTrue(texts(dxf).contains("REVIEW ONLY - NOT A BATCHING INSTRUCTION"))
    }
}
