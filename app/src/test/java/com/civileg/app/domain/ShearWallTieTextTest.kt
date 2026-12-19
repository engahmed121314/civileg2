package com.civileg.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * One wording for the boundary-element tie, shared by the result card, the calculation step and the DXF sheet.
 *
 * The tie has three states and only one of them is a value: a spacing with a diameter is the computed s0, and the
 * other two are not spacings at all - an emptied diameter field means no s0 was computed, and a spacing without a
 * diameter is the engine's upper bound with the 24 x tie diameter term of 6-8-2-3-2 left out.
 *
 * Neither of those is printed. A bound presented as a spacing is a number a reader will use as a spacing, and a
 * sentence announcing what the app did without is the app showing him its internals. So the helper answers null and
 * every surface skips its row, which is also what stops the page and the sheet from describing the same tie two ways.
 */
class ShearWallTieTextTest {

    @Test
    fun `both entered prints the diameter at the spacing`() {
        assertEquals("\u03a612 @ 100 mm", ShearWallTieText.of(12.0, 100.0))
    }

    @Test
    fun `no diameter prints nothing at all`() {
        assertNull("an emptied field is not a value to print", ShearWallTieText.of(null, null))
    }

    @Test
    fun `a spacing without a diameter is a bound and is not printed`() {
        assertNull("a bound is not a spacing, so it is not printed", ShearWallTieText.of(null, 150.0))
    }

    @Test
    fun `a diameter without a spacing prints nothing`() {
        assertNull(ShearWallTieText.of(12.0, null))
    }
}
