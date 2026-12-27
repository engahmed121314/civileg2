// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall opening page's Calculate button reads its numbers from the same parse that produced the messages, so a
 * field the page called valid can never be one the button fails to read.
 *
 * The page used to parse twice: validation trimmed the field, the button did not, and a field with a stray space
 * passed the check and then made the tap return silently. On a phone that is indistinguishable from the app hanging.
 */
class WallOpeningInputsTest {

    private fun validate(
        wallHeightMm: String = "3000",
        wallThicknessMm: String = "250",
        openingWidthMm: String = "1000",
        openingHeightMm: String = "800",
        openingFromBaseMm: String = "0",
        wallLengthMm: String = "5000",
        fcu: String = "25",
        fy: String = "360",
        loadAboveOpeningKNm: String = "20",
        openingOffsetLeftMm: String = "",
        coverMm: String = "25"
    ) = validateWallOpeningInputs(
        wallHeightMm = wallHeightMm, wallThicknessMm = wallThicknessMm, openingWidthMm = openingWidthMm,
        openingHeightMm = openingHeightMm, openingFromBaseMm = openingFromBaseMm, wallLengthMm = wallLengthMm,
        fcu = fcu, fy = fy, loadAboveOpeningKNm = loadAboveOpeningKNm,
        openingOffsetLeftMm = openingOffsetLeftMm, coverMm = coverMm,
        numberMessage = "enter a number", positiveMessage = "must be greater than 0",
        openingWidthMessage = "opening wider than the wall", openingHeightMessage = "opening above the wall"
    )

    @Test
    fun aValidFormCarriesEveryNumberTheButtonNeeds() {
        val v = validate()
        assertTrue("a filled form is valid: ${v.errors}", v.isValid)
        listOf(
            Field.WALL_HEIGHT, Field.WALL_THICKNESS, Field.WALL_LENGTH, Field.OPENING_WIDTH,
            Field.OPENING_HEIGHT, Field.OPENING_FROM_BASE, Field.FCU, Field.FY, Field.LOAD_ABOVE, Field.COVER
        ).forEach { assertEquals("$it must carry a value", true, v.values.containsKey(it)) }
        assertEquals(3000.0, v.values.getValue(Field.WALL_HEIGHT), 1e-9)
        assertEquals("zero is a legitimate offset from the base", 0.0, v.values.getValue(Field.OPENING_FROM_BASE), 1e-9)
    }

    @Test
    fun aFieldWithAStraySpaceIsReadNotDropped() {
        val v = validate(wallHeightMm = " 3000 ", openingWidthMm = "1000 ")
        assertTrue("whitespace is not a reason to refuse: ${v.errors}", v.isValid)
        assertEquals(3000.0, v.values.getValue(Field.WALL_HEIGHT), 1e-9)
        assertEquals(1000.0, v.values.getValue(Field.OPENING_WIDTH), 1e-9)
    }

    @Test
    fun anEmptyFieldIsNamedAndCarriesNoValue() {
        val v = validate(wallThicknessMm = "")
        assertFalse(v.isValid)
        assertEquals("enter a number", v.errors[Field.WALL_THICKNESS])
        assertNull("a field that did not parse must carry no number", v.values[Field.WALL_THICKNESS])
    }

    @Test
    fun theOptionalOffsetIsAbsentWhenBlankAndPresentWhenGiven() {
        assertNull(validate(openingOffsetLeftMm = "").values[Field.OFFSET_LEFT])
        assertEquals(500.0, validate(openingOffsetLeftMm = "500").values.getValue(Field.OFFSET_LEFT), 1e-9)
    }

    @Test
    fun anOffsetThatPushesTheOpeningOutOfTheWallIsNamedAndCarriesNoValue() {
        val v = validate(openingWidthMm = "1000", wallLengthMm = "5000", openingOffsetLeftMm = "4500")
        assertEquals("opening wider than the wall", v.errors[Field.OFFSET_LEFT])
        assertNull("the rejected offset must not be handed to the design", v.values[Field.OFFSET_LEFT])
    }
}
