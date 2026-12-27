// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One wording for the boundary-element tie, shared by the result card, the calculation step and the DXF sheet.
 *
 * The tie has three states and two of them are not values: a spacing with a diameter is the computed s0, an emptied
 * diameter field means the engine refused to compute one, and a spacing without a diameter is an upper bound. The
 * page and the sheet have to say the same thing about all three, because a sheet that printed a bound as though it
 * were a computed pitch would be reporting a value the engine never produced.
 */
class ShearWallTieTextTest {

    @Test
    fun `both entered prints the diameter at the spacing`() {
        assertEquals("\u03a612 @ 100 mm", ShearWallTieText.of(12.0, 100.0))
    }

    @Test
    fun `emptied diameter says it was not computed`() {
        val text = ShearWallTieText.of(null, null)
        assertTrue(text, text.startsWith("not computed"))
        assertTrue(text, text.contains("diameter"))
    }

    @Test
    fun `spacing without a diameter is printed as a bound`() {
        val text = ShearWallTieText.of(null, 150.0)
        assertTrue(text, text.startsWith("150 mm"))
        assertTrue("a bare pitch must not be printed as a value: $text", text.contains("bound"))
        assertTrue(text, text.contains("diameter"))
    }

    @Test
    fun `no state prints a spacing without saying what it is`() {
        listOf(ShearWallTieText.of(12.0, 100.0), ShearWallTieText.of(null, null), ShearWallTieText.of(null, 150.0))
            .forEach { assertTrue(it, it.isNotBlank()) }
        // The bound state is the only one whose number is not a computed value, and it is the only one that must
        // carry the word: this pins that the label cannot be dropped in a later edit.
        assertTrue(ShearWallTieText.of(null, 150.0).contains("bound"))
        assertTrue(!ShearWallTieText.of(12.0, 100.0).contains("bound"))
    }
}
