// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The member editor saves a steel member only when its buckling length parses to a positive number, and every other
 * state is the missing-input state the design refuses on.
 */
class SteelBucklingLengthTest {

    @Test
    fun aTypedLengthIsTaken() {
        assertEquals(1500.0, steelBucklingLengthMm("1500")!!, 0.0)
        assertEquals(2000.0, steelBucklingLengthMm("  2000 ")!!, 0.0)
        assertEquals(3250.5, steelBucklingLengthMm("3250.5")!!, 0.0)
    }

    @Test
    fun aBlankFieldIsNotALength() {
        assertNull(steelBucklingLengthMm(""))
        assertNull(steelBucklingLengthMm("   "))
    }

    @Test
    fun zeroAndNegativesAreNotALength() {
        assertNull(steelBucklingLengthMm("0"))
        assertNull(steelBucklingLengthMm("-1500"))
    }

    @Test
    fun textIsNotALength() {
        assertNull(steelBucklingLengthMm("abc"))
        assertNull(steelBucklingLengthMm("1,500"))
    }
}
