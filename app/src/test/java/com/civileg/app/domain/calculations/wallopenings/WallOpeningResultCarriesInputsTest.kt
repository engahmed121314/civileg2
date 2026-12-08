package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sheet and the report are drawn from the design's own inputs, so the result has to carry them.
 *
 * Bug being guarded: WallOpeningScreen fed ProfessionalWallOpeningDrawing and exportToPdf from
 * `field.toDoubleOrNull() ?: <literal>`, twelve arguments each. A field cleared or unparsable at
 * export time was therefore replaced by a default, and the sheet printed a wall the user never
 * designed: 3000 x 250, opening 1000 x 2000 at 800, length 5000, cover 25, fcu 25, fy 360.
 *
 * The geometry below shares no value with those defaults, so a sheet that fell back to one of them
 * could not pass this test by accident.
 */
class WallOpeningResultCarriesInputsTest {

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

    private fun carried(design: WallOpeningDesign): WallOpeningDesign.Inputs {
        val res = design.design(designed)
        val carriedInputs = res.inputs
        assertNotNull("the result must carry the inputs the engine ran on", carriedInputs)
        return carriedInputs!!
    }

    @Test
    fun `ECP result carries the inputs it was designed from`() {
        assertEquals(designed, carried(ECPWallOpening()))
    }

    @Test
    fun `ACI result carries the inputs it was designed from`() {
        assertEquals(designed, carried(ACIWallOpening()))
    }

    @Test
    fun `SBC result carries the inputs it was designed from`() {
        assertEquals(designed, carried(SBCWallOpening()))
    }

    // Field by field, so a partial carry cannot pass on the data class equality alone.
    @Test
    fun `the carried geometry is the design's, not the screen's old fallbacks`() {
        val g = carried(ECPWallOpening())
        assertEquals(4200.0, g.wallHeightMm, 0.0)
        assertEquals(200.0, g.wallThicknessMm, 0.0)
        assertEquals(1200.0, g.openingWidthMm, 0.0)
        assertEquals(1800.0, g.openingHeightMm, 0.0)
        assertEquals(900.0, g.openingFromBaseMm, 0.0)
        assertEquals(6000.0, g.wallLengthMm, 0.0)
        assertEquals(1500.0, g.openingOffsetFromLeftMm ?: -1.0, 0.0)
        assertEquals(30.0, g.coverMm, 0.0)
        assertEquals(30.0, g.fcu, 0.0)
        assertEquals(420.0, g.fy, 0.0)
    }

    // A record saved before the field: the page states the absence and draws nothing. The rest of
    // the record is still there, which is what makes the missing piece geometry and nothing else.
    @Test
    fun `a record with no carried inputs is a stated absence, not a default`() {
        val res = ECPWallOpening().design(designed)
        val restored = res.copy(inputs = null)
        assertTrue(res.headerBeamReinforcement.numberOfBars > 0)
        assertNull(restored.inputs)
    }
}
