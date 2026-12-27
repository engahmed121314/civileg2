// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A rebar tool's tap names the field that is not a number instead of returning silently.
 *
 * The tools parsed their fields inside the button's call arguments, so a blank or mistyped box made the tap do nothing
 * while the form looked filled in. The message names the field by the label above it, which is what the reader is
 * looking at.
 */
class ToolFieldInputsTest {

    @Test
    fun aFilledFormHasNoUnreadableField() {
        assertNull(firstUnreadableField(listOf(
            ToolField("Diameter", "16"),
            ToolField("Length", "12"),
            ToolField("Quantity", "20", wholeNumber = true)
        )))
    }

    @Test
    fun theFirstUnreadableFieldIsNamed() {
        val bad = firstUnreadableField(listOf(
            ToolField("Diameter", "16"),
            ToolField("Length", ""),
            ToolField("Quantity", "twenty", wholeNumber = true)
        ))
        assertEquals("Length", bad?.label)
    }

    @Test
    fun aWholeNumberFieldRejectsADecimal() {
        val bad = firstUnreadableField(listOf(ToolField("Quantity", "2.5", wholeNumber = true)))
        assertEquals("Quantity", bad?.label)
    }

    @Test
    fun aStraySpaceIsNotAnUnreadableField() {
        assertNull(firstUnreadableField(listOf(
            ToolField("Diameter", " 16 "),
            ToolField("Quantity", " 20 ", wholeNumber = true)
        )))
    }
}
