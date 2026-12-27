// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private val snapshot = WallOpeningInputSnapshot(
        wallHeightMm = "3000", wallThicknessMm = "250", openingWidthMm = "1000",
        openingHeightMm = "2000", openingFromBaseMm = "800", wallLengthMm = "5000",
        fcu = "25", fy = "360", loadAboveOpeningKNm = "20",
        openingOffsetLeftMm = "", coverMm = "25",
        codeName = "ECP", loadBasisConfirmed = true,
        stressState = WallOpeningDesign.WallStressState.UNSTATED
    )

    @Test
    fun `unchanged inputs keep the result`() {
        assertFalse(shouldInvalidateWallOpeningResult(true, snapshot, snapshot.copy()))
    }

    @Test
    fun `editing any input invalidates the result`() {
        val edits = listOf(
            snapshot.copy(wallHeightMm = "3100"),
            snapshot.copy(wallThicknessMm = "300"),
            snapshot.copy(openingWidthMm = "1200"),
            snapshot.copy(openingHeightMm = "1800"),
            snapshot.copy(openingFromBaseMm = "900"),
            snapshot.copy(wallLengthMm = "4500"),
            snapshot.copy(fcu = "30"),
            snapshot.copy(fy = "400"),
            snapshot.copy(loadAboveOpeningKNm = "50"),
            snapshot.copy(openingOffsetLeftMm = "100"),
            snapshot.copy(coverMm = "30"),
            snapshot.copy(codeName = "ACI"),
            snapshot.copy(loadBasisConfirmed = false),
            snapshot.copy(stressState = WallOpeningDesign.WallStressState.WHOLLY_IN_TENSION)
        )
        edits.forEach { edited ->
            assertTrue("edit must invalidate: $edited",
                shouldInvalidateWallOpeningResult(true, snapshot, edited))
        }
    }

    @Test
    fun `no result means nothing to invalidate`() {
        assertFalse(shouldInvalidateWallOpeningResult(false, snapshot, snapshot.copy(fcu = "30")))
    }

    @Test
    fun `result without a recorded snapshot is left alone`() {
        assertFalse(shouldInvalidateWallOpeningResult(true, null, snapshot.copy(fcu = "30")))
    }

    @Test
    fun `every table 6-14 stress row change invalidates the result`() {
        // The stress row picks the vertical mesh ratio, and the screen, the drawing and the PDF all print
        // that ratio. A result calculated for one row must not stay on screen after the row is changed.
        WallOpeningDesign.WallStressState.values().forEach { state ->
            if (state == snapshot.stressState) return@forEach
            assertTrue("stress state must invalidate: $state",
                shouldInvalidateWallOpeningResult(true, snapshot, snapshot.copy(stressState = state)))
        }
    }
}
