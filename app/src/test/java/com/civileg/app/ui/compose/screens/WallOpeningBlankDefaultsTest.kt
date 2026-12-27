// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The wall opening page opens blank, and a blank page cannot produce a design.
 *
 * A prefilled field is a number the user did not enter, and the design would run on it. The page used to
 * open with 3000/250/1000/2000/800/5000/25/360/20/25 in the required fields. Every required field now
 * carries the "enter a number" message at the field and the Calculate button stays disabled, so the only
 * design the page can produce is one the user entered.
 */
class WallOpeningBlankDefaultsTest {

    private fun validateAllBlank() = validateWallOpeningInputs(
        wallHeightMm = "",
        wallThicknessMm = "",
        openingWidthMm = "",
        openingHeightMm = "",
        openingFromBaseMm = "",
        wallLengthMm = "",
        fcu = "",
        fy = "",
        loadAboveOpeningKNm = "",
        openingOffsetLeftMm = "",
        coverMm = "",
        numberMessage = "enter a number",
        positiveMessage = "must be greater than 0",
        openingWidthMessage = "opening wider than the wall",
        openingHeightMessage = "opening above the wall"
    )

    @Test
    fun blankPageIsNotDesignable() {
        assertFalse(validateAllBlank().isValid)
    }

    @Test
    fun everyRequiredFieldNamesItselfAtTheField() {
        val errors = validateAllBlank().errors
        listOf(
            Field.WALL_HEIGHT,
            Field.WALL_THICKNESS,
            Field.WALL_LENGTH,
            Field.OPENING_WIDTH,
            Field.OPENING_HEIGHT,
            Field.OPENING_FROM_BASE,
            Field.FCU,
            Field.FY,
            Field.LOAD_ABOVE,
            Field.COVER
        ).forEach { field ->
            assertEquals("blank $field must be reported at the field", "enter a number", errors[field])
        }
    }

    @Test
    fun theCentredOffsetStaysOptional() {
        assertNull(validateAllBlank().errors[Field.OFFSET_LEFT])
    }
}
