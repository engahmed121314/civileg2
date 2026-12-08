package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.shared.state.InputSnapshot
import com.civileg.app.shared.state.blocksResult
import com.civileg.app.viewmodel.WallOpeningRunInputs
import org.junit.Test

/**
 * Regression tests for wall-opening input validation.
 *
 * Bug being guarded: the screen used `toDoubleOrNull() ?: default`, so wrong or
 * impossible geometry (opening wider than the wall, opening poking above the wall)
 * silently produced a design for values the user never entered.
 */
class WallOpeningValidationTest {

    private fun validate(
        wallHeightMm: String = "3000",
        wallThicknessMm: String = "250",
        openingWidthMm: String = "1000",
        openingHeightMm: String = "2000",
        openingFromBaseMm: String = "800",
        wallLengthMm: String = "5000",
        fcu: String = "25",
        fy: String = "360",
        loadAboveOpeningKNm: String = "20",
        openingOffsetLeftMm: String = "",
        coverMm: String = "25"
    ) = validateWallOpeningInputs(
        wallHeightMm = wallHeightMm,
        wallThicknessMm = wallThicknessMm,
        openingWidthMm = openingWidthMm,
        openingHeightMm = openingHeightMm,
        openingFromBaseMm = openingFromBaseMm,
        wallLengthMm = wallLengthMm,
        fcu = fcu,
        fy = fy,
        loadAboveOpeningKNm = loadAboveOpeningKNm,
        openingOffsetLeftMm = openingOffsetLeftMm,
        coverMm = coverMm,
        numberMessage = "number",
        positiveMessage = "positive",
        openingWidthMessage = "width",
        openingHeightMessage = "height"
    )

    @Test
    fun `default values are accepted`() {
        val result = validate()

        assertTrue(result.isValid)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun `zero offset from base is allowed`() {
        val result = validate(openingFromBaseMm = "0")

        assertTrue(result.isValid)
        assertNull(result.errors[Field.OPENING_FROM_BASE])
    }

    @Test
    fun `non numeric input is rejected`() {
        val result = validate(openingWidthMm = "abc")

        assertFalse(result.isValid)
        assertEquals("number", result.errors[Field.OPENING_WIDTH])
    }

    @Test
    fun `non positive concrete strength is rejected`() {
        val result = validate(fcu = "0")

        assertFalse(result.isValid)
        assertEquals("positive", result.errors[Field.FCU])
    }

    @Test
    fun `opening wider than the wall is rejected`() {
        val result = validate(openingWidthMm = "6000", wallLengthMm = "5000")

        assertFalse(result.isValid)
        assertEquals("width", result.errors[Field.OPENING_WIDTH])
    }

    @Test
    fun `opening that does not fit inside the wall height is rejected`() {
        val result = validate(openingHeightMm = "2500", openingFromBaseMm = "800", wallHeightMm = "3000")

        assertFalse(result.isValid)
        assertEquals("height", result.errors[Field.OPENING_HEIGHT])
    }

    @Test
    fun `negative load above the opening is rejected`() {
        val result = validate(loadAboveOpeningKNm = "-5")

        assertFalse(result.isValid)
        assertEquals("positive", result.errors[Field.LOAD_ABOVE])
    }

    @Test
    fun `blank opening offset means centered and is valid`() {
        assertTrue(validate(openingOffsetLeftMm = "").isValid)
    }

    @Test
    fun `opening offset that pushes the opening past the wall end is rejected`() {
        val result = validate(openingOffsetLeftMm = "4500", openingWidthMm = "1000", wallLengthMm = "5000")
        assertEquals("width", result.errors[Field.OFFSET_LEFT])
    }

    @Test
    fun `zero load above the opening is allowed`() {
        assertTrue(validate(loadAboveOpeningKNm = "0").isValid)
    }

    // ── Stale-result invalidation (the input-change rule) ─────────────────

    private val base = WallOpeningDesign.Inputs(
        wallHeightMm = 3000.0, wallThicknessMm = 250.0, openingWidthMm = 1000.0,
        openingHeightMm = 2000.0, openingFromBaseMm = 800.0, wallLengthMm = 5000.0,
        fcu = 25.0, fy = 360.0, loadAboveOpeningKNm = 20.0,
        openingOffsetFromLeftMm = null, coverMm = 25.0,
        loadBasisConfirmed = true, stressState = WallOpeningDesign.WallStressState.UNSTATED
    )
    private val snapshot = WallOpeningRunInputs(inputs = base, code = DesignCode.ECP)

    @Test
    fun `unchanged inputs keep the result`() {
        assertFalse(InputSnapshot.of(snapshot).blocksResult(snapshot.copy(inputs = base.copy())))
    }

    @Test
    fun `editing any input invalidates the result`() {
        val edits = listOf(
            snapshot.copy(inputs = base.copy(wallHeightMm = 3100.0)),
            snapshot.copy(inputs = base.copy(wallThicknessMm = 300.0)),
            snapshot.copy(inputs = base.copy(openingWidthMm = 1200.0)),
            snapshot.copy(inputs = base.copy(openingHeightMm = 1800.0)),
            snapshot.copy(inputs = base.copy(openingFromBaseMm = 900.0)),
            snapshot.copy(inputs = base.copy(wallLengthMm = 4500.0)),
            snapshot.copy(inputs = base.copy(fcu = 30.0)),
            snapshot.copy(inputs = base.copy(fy = 400.0)),
            snapshot.copy(inputs = base.copy(loadAboveOpeningKNm = 50.0)),
            snapshot.copy(inputs = base.copy(openingOffsetFromLeftMm = 100.0)),
            snapshot.copy(inputs = base.copy(coverMm = 30.0)),
            snapshot.copy(inputs = base.copy(loadBasisConfirmed = false)),
            // The row that decides which table line governs the design was never in the old form-level snapshot,
            // so a run could outlive a change to it. It is part of the inputs, so it is part of the comparison.
            snapshot.copy(inputs = base.copy(stressState = WallOpeningDesign.WallStressState.WHOLLY_IN_COMPRESSION)),
            // The code picks the engine and is not a field of WallOpeningDesign.Inputs, so it is carried beside them.
            snapshot.copy(code = DesignCode.ACI)
        )
        edits.forEach { edited ->
            assertTrue("edit must invalidate: $edited",
                InputSnapshot.of(snapshot).blocksResult(edited))
        }
    }

    @Test
    fun `a result with no recorded snapshot cannot be shown to belong to these inputs`() {
        val none: InputSnapshot<WallOpeningRunInputs>? = null
        assertTrue(none.blocksResult(snapshot.copy(inputs = base.copy(fcu = 30.0))))
    }
}
