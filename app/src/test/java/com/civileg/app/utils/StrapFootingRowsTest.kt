package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The strap reactions row is the equilibrium statement of the design, so it must print the numbers it computed.
 *
 * The row printed `toInt()`, which truncates. For P1 = 800, P2 = 1200 kN, a 600 mm deep edge column and 4.5 m
 * centres the engine's own formula gives R1 = 800*4.5/(4.80-0.75) = 888.9 kN and R2 = 1111.1 kN; the row
 * showed "888, 1111", and the two printed numbers add to 1999, not the 2000 kN that was entered. That reads as
 * an arithmetic error on the one row that is supposed to show equilibrium.
 *
 * The inputs below are those numbers: one decimal each, and a second case that differs only in the digits the
 * truncation used to throw away.
 */
class StrapFootingRowsTest {

    @Test
    fun printsOneDecimalSoTheTwoReactionsAddToTheAppliedTotal() {
        val row = StrapFootingRows.reactions(888.9, 1111.1)
        assertEquals("R1 = 888.9 kN, R2 = 1111.1 kN", row)
    }

    @Test
    fun doesNotTruncate() {
        val row = StrapFootingRows.reactions(888.94, 1111.06)
        assertFalse("no truncated integer form: $row", row.contains("888,"))
        assertEquals("R1 = 888.9 kN, R2 = 1111.1 kN", row)
    }
}
