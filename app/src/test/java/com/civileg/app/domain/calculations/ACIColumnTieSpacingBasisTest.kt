package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column's tie spacing is capped at the least of 16 db of the longitudinal bar, 48 db of the tie bar and the
 * smallest member dimension, and the engine then applies a flat 300 mm of its own. That 300 is stricter than the
 * clause, so it is kept, but it used to print as if it were a code value, and the maximum-spacing table that allows
 * 600 mm was named for it. That table is a beam table: it sits in the beam chapter with rows headed nonprestressed
 * beam and prestressed beam, and the column chapter sends tie detailing to the ties clause, which sets no 300 or
 * 600 mm limit at all.
 *
 * These tests pin the note that says so, on both code names the engine serves, because the sentence has to name the
 * code the page is on.
 */
class ACIColumnTieSpacingBasisTest {

    private fun notes(sbc: Boolean): String = ACIColumn(sbc = sbc)
        .calculateReinforcement(30.0, 420.0, 400.0, 400.0, 1500.0, 50.0, 0.0, LoadCombination.DEAD_LIVE)
        .codeNotes.joinToString("\n")

    @Test
    fun `the ACI note prints the clause terms and marks the 300 as the app's`() {
        val n = notes(sbc = false)
        assertTrue(n, n.contains("ACI 318 25.7.2.1: tie spacing"))
        assertTrue(n, n.contains("app's own 300 mm cap"))
        assertTrue(n, n.contains("not a code value"))
    }

    @Test
    fun `the SBC note names SBC 304, not ACI`() {
        val n = notes(sbc = true)
        assertTrue(n, n.contains("SBC 304 25.7.2.1: tie spacing"))
    }
}
