package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.wallopenings.ECPWallOpening
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall opening DXF prints the design's own numbers.
 *
 * The sheet is built from [WallOpeningDesign.Result.inputs] and the result's bars, so every figure
 * below is a hand figure from the design this test runs (ECP, 6000 x 4200 x 200 wall, opening
 * 1200 x 1800 at 900 from the base and 1500 from the left, cover 30, fcu 30, fy 420, 40 kNm
 * above the opening) checked twice: once as the engine's field, once as the text on the sheet.
 * The geometry shares no value with the old screen fallbacks (3000 x 250, opening 1000 x 2000 at
 * 800, length 5000, cover 25, fcu 25, fy 360), so a sheet that fell back to one cannot pass here.
 */
class WallOpeningDxfSheetTest {

    private val designed = WallOpeningDesign.Inputs(
        wallHeightMm = 4200.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 1200.0,
        openingHeightMm = 1800.0,
        openingFromBaseMm = 900.0,
        wallLengthMm = 6000.0,
        fcu = 30.0,
        fy = 420.0,
        loadAboveOpeningKNm = 40.0,
        loadBasisConfirmed = true,
        openingOffsetFromLeftMm = 1500.0,
        coverMm = 30.0
    )

    private val result: WallOpeningDesign.Result = ECPWallOpening().design(designed)

    private val dxf: String by lazy {
        val inputs = result.inputs
        assertNotNull("the result must carry the inputs it ran on", inputs)
        DxfExporter().renderToString(
            WallOpeningDxfSheet.sheet(
                inputs = inputs!!,
                result = result,
                codeLabel = DesignCode.ECP.version,
                cubeStrength = true
            )
        )
    }

    private val texts: List<String> by lazy { DxfLayoutLint.parse(dxf).texts.map { it.text } }

    /** Whitespace collapsed, so the schedule's column padding is not what the test is asserting. */
    private fun row(mark: String): String =
        texts.first { it.trim().startsWith(mark) }.trim().replace(Regex("\\s+"), " ")

    @Test
    fun `the schedule prints the bars the engine designed`() {
        // The engine's own fields, as hand figures.
        assertEquals(2, result.headerBeamReinforcement.numberOfBars)
        assertEquals(12.0, result.headerBeamReinforcement.barDiameterMm, 0.0)
        val lintel = result.lintel
        assertNotNull("the ECP lintel is designed for this geometry", lintel)
        assertEquals(2, lintel!!.stirrupLegs)
        assertEquals(200.0, lintel.stirrupSpacingMm, 0.0)
        assertEquals(10.0, lintel.verticalMeshDiaMm, 0.0)
        assertEquals(170.0, lintel.verticalMeshSpacingMm, 0.0)
        assertEquals(8.0, lintel.horizontalMeshDiaMm, 0.0)
        assertEquals(150.0, lintel.horizontalMeshSpacingMm, 0.0)

        // The same numbers as the sheet prints them.
        assertEquals("L1 Lintel bottom bars T12 2", row("L1"))
        assertEquals("S1 Lintel stirrups T8 2 legs @ 200", row("S1"))
        assertEquals("W1 Wall vertical, each face T10 @ 170", row("W1"))
        assertEquals("W2 Wall horizontal, each face T8 @ 150", row("W2"))
    }

    @Test
    fun `the sheet prints the geometry it was designed from`() {
        for (dimension in listOf("6000", "1500", "1200", "4200", "900", "1800")) {
            assertTrue("the sheet must dimension $dimension mm, printed: $texts", texts.contains(dimension))
        }
        assertTrue(texts.contains("CLEAR COVER: 30 mm"))
    }

    @Test
    fun `the code, the strength and the verdict are stated`() {
        assertEquals("ECP 203-2025", DesignCode.ECP.version)
        assertTrue(texts.contains("CODE: ECP 203-2025"))
        // One number, its meaning from the code: cube strength on ECP, no conversion.
        assertTrue(texts.contains("STRENGTH: fcu = 30 MPa (cube), fy = 420 MPa"))
        // ECP writes fcu with no prime; the prime is the ACI cylinder strength.
        assertTrue(texts.none { it.contains("f'cu") })
        assertTrue(result.isSafe)
        assertTrue(texts.contains("VERDICT: SAFE"))
    }

    @Test
    fun `nothing on the sheet is non-ASCII and no verdict is a bare label`() {
        assertTrue("the DXF must be ASCII only", dxf.all { it.code < 128 })
        for (text in texts) {
            assertTrue("degree and superscript signs have no place in the DXF: $text", !text.contains("\u00b0") && !text.contains("\u00b2"))
            assertTrue("a check that did not run is never a bare label: $text", !text.contains("NOT ASSESSED"))
            assertTrue("no page reference on a sheet: $text", !text.contains("page", ignoreCase = true))
        }
    }

    @Test
    fun `the sheet passes the layout lint`() {
        val issues = DxfLayoutLint.lint(dxf)
        assertEquals(DxfLayoutLint.report("wall opening sheet", issues), 0, issues.size)
    }
}
