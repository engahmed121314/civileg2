// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.ColumnPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced column page preselects INTERIOR, and the position feeds two numbers: the punching alpha (4 interior, 3
 * edge, 2 corner, ECP 203 Eq 4-46-a) and the maximum longitudinal steel (4, 5 or 6 per cent of Ag, 6-4-7 (أ)).
 *
 * INTERIOR is the most favourable of the three on the alpha, so a corner column left at the default was passed on the
 * largest punching capacity in the code, on a number nobody entered. The page now starts with nothing selected and
 * refuses the design until the engineer says where the column sits; there is no default in either direction.
 */
class ColumnPositionRequiredTest {

    @Test
    fun `a column with no position entered is refused and the refusal names what is missing`() {
        val failure = runCatching { requireColumnPosition(null) }.exceptionOrNull()
        assertTrue("no position must refuse the design", failure != null)
        val message = failure!!.message.orEmpty()
        assertTrue("the refusal names the input: $message", message.contains("Column position"))
        assertTrue("and says the alpha moves with it: $message", message.contains("alpha"))
        assertTrue("and the steel ceiling moves with it: $message", message.contains("steel"))
        assertTrue("and that nothing is assumed: $message", message.contains("No position is assumed"))
        assertTrue("and the Arabic half is there for the reader: $message", message.contains("موضع العمود"))
    }

    @Test
    fun `every position the engineer can pick is accepted unchanged`() {
        ColumnPosition.entries.forEach { chosen ->
            assertEquals("the page must not substitute a position for the one chosen", chosen, requireColumnPosition(chosen))
        }
    }

    @Test
    fun `the three positions carry the three punching factors and the interior one is the largest`() {
        assertEquals(4.0, ColumnPosition.INTERIOR.ecpAlpha, 1e-9)
        assertEquals(3.0, ColumnPosition.EDGE.ecpAlpha, 1e-9)
        assertEquals(2.0, ColumnPosition.CORNER.ecpAlpha, 1e-9)
        assertTrue(
            "the default that was removed was the largest capacity, which is why it could not stand",
            ColumnPosition.INTERIOR.ecpAlpha > ColumnPosition.CORNER.ecpAlpha
        )
    }
}
