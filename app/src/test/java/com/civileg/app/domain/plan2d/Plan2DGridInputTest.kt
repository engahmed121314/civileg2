// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What the engineer typed into a grid field is read as the bays it states, in the digits and separators his own
 * keyboard produces.
 *
 * The plan's axes are his numbers, so a field that refuses them is a plan he cannot enter. This page used to split
 * the field on an ASCII comma and read each piece with `toDoubleOrNull`, which refuses the Arabic comma and
 * Arabic-Indic digits: on a page drawn in Arabic, `٥٠٠٠،٥٠٠٠` came back as "spans must be positive numbers". The
 * reading is now the app's one reading of a typed number, [com.civileg.app.utils.NumericText], plus the list
 * separator.
 *
 * The refusals are tested as carefully as the readings, because a bay that is silently dropped or silently read as
 * zero shortens the grid by a bay and every dimension and area downstream is then measured against a grid nobody
 * entered.
 */
class Plan2DGridInputTest {

    private fun spans(raw: String): List<Double> =
        (Plan2DGridInput.read(raw) as Plan2DGridInput.Read.Ok).spansMm

    @Test
    fun `one bay per number, in the order typed`() {
        assertEquals(listOf(5000.0, 5000.0, 6000.0), spans("5000,5000,6000"))
    }

    @Test
    fun `a single bay is a grid of one bay`() {
        assertEquals(listOf(6200.0), spans("6200"))
    }

    @Test
    fun `the Arabic comma separates bays the way a comma does`() {
        assertEquals(listOf(5000.0, 4000.0), spans("\u0665\u0660\u0660\u0660\u060C\u0664\u0660\u0660\u0660"))
    }

    @Test
    fun `Arabic-Indic digits read as their Latin value`() {
        assertEquals(listOf(5000.0, 5000.0), spans("\u0665\u0660\u0660\u0660,\u0665\u0660\u0660\u0660"))
    }

    @Test
    fun `the Arabic decimal separator marks the decimal position`() {
        assertEquals(listOf(5500.5, 4000.0), spans("\u0665\u0665\u0660\u0660\u066B\u0665,4000"))
    }

    @Test
    fun `a semicolon separates bays too`() {
        assertEquals(listOf(5000.0, 4000.0), spans("5000;4000"))
    }

    @Test
    fun `spaces around a bay are not part of it`() {
        assertEquals(listOf(5000.0, 4000.0), spans(" 5000 , 4000 "))
    }

    @Test
    fun `a trailing separator does not add a bay`() {
        assertEquals(listOf(5000.0, 4000.0), spans("5000,4000,"))
    }

    @Test
    fun `an empty field is empty, not malformed`() {
        assertEquals(Plan2DGridInput.Read.Blank, Plan2DGridInput.read(""))
        assertEquals(Plan2DGridInput.Read.Blank, Plan2DGridInput.read("  ,  "))
    }

    @Test
    fun `a bay that is not a number is named`() {
        assertEquals(Plan2DGridInput.Read.NotANumber("abc"), Plan2DGridInput.read("5000,abc"))
    }

    @Test
    fun `a zero bay is refused and named, never dropped`() {
        assertEquals(Plan2DGridInput.Read.NotPositive("0"), Plan2DGridInput.read("5000,0"))
    }

    @Test
    fun `a negative bay is refused`() {
        assertEquals(Plan2DGridInput.Read.NotPositive("-2000"), Plan2DGridInput.read("-2000"))
    }

    @Test
    fun `a grouped number in a comma list is refused rather than read as two bays`() {
        // "5,000" is a comma list of two pieces, and the second piece is zero. Reading it as 5000 would be the app
        // guessing which of his commas is a thousands separator; reading it as two bays of 5 mm and 0 mm would be a
        // grid he never entered. It is refused, and the field says so.
        assertEquals(Plan2DGridInput.Read.NotPositive("000"), Plan2DGridInput.read("5,000"))
    }
}
