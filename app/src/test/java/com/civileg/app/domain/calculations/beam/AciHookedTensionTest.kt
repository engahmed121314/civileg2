package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI 318M-14 25.4.3.1: a standard hook in tension develops the greatest of the formula, 8db and 150 mm, with the
 * Table 25.4.3.2 factors. The cover factor is the one that fires on a top mat inside a column cage, and the confining
 * factor is the one a top mat usually cannot claim, so both are tested at the boundary rather than in the middle.
 */
class AciHookedTensionTest {

    private fun ldh(
        fc: Double = 30.0, fy: Double = 420.0, db: Double = 16.0,
        sideCover: Double = 40.0, coverBeyond: Double = 40.0,
        ties: Boolean = false, epoxy: Double = 1.0, lambda: Double = 1.0
    ) = RcDevelopmentLength.aciHookedTension(
        fcPrimeMpa = fc, fyMpa = fy, dbMm = db, sideCoverMm = sideCover,
        coverBeyondHookMm = coverBeyond, confinedByTies = ties, epoxyFactor = epoxy, lightweightFactor = lambda
    )

    @Test
    fun `the formula is the 25_4_3_1 expression`() {
        val r = ldh(fc = 30.0, fy = 420.0, db = 16.0, sideCover = 40.0, coverBeyond = 40.0)
        // 0.24 x 420 x 1.0 x 1.0 x 1.0 / (1.0 x sqrt(30)) x 16 = 294.4 mm
        assertEquals("formula length", 0.24 * 420.0 / Math.sqrt(30.0) * 16.0, r.formulaLength, 0.01)
        assertEquals("the formula governs here", r.formulaLength, r.length, 1e-9)
    }

    @Test
    fun `the cover factor fires only when both covers are there`() {
        val plain = ldh(sideCover = 40.0, coverBeyond = 40.0)
        val covered = ldh(sideCover = 65.0, coverBeyond = 50.0)
        val halfCovered = ldh(sideCover = 65.0, coverBeyond = 49.0)
        assertEquals("psi_c 0.7 cuts the formula by 30 per cent", 0.7 * plain.formulaLength, covered.formulaLength, 0.01)
        assertEquals(
            "one cover short is the full factor: 25.4.3.2 asks for both",
            plain.formulaLength, halfCovered.formulaLength, 0.01
        )
    }

    @Test
    fun `the confining factor and the minimums`() {
        val tied = ldh(ties = true)
        val untied = ldh(ties = false)
        assertEquals("psi_r 0.8", 0.8 * untied.formulaLength, tied.formulaLength, 0.01)

        // A small bar on a strong section: the formula falls under 8db, so the minimum governs.
        val small = ldh(fc = 60.0, fy = 420.0, db = 10.0)
        assertTrue("8db governs a small bar: ${small.length}", small.length >= 8.0 * 10.0 - 1e-9)
        assertEquals("and it is the greater of 8db and 150", maxOf(8.0 * 10.0, 150.0), small.length, 1e-9)
    }

    @Test
    fun `the epoxy and lightweight factors lengthen the bar`() {
        val plain = ldh()
        assertEquals("psi_e 1.2", 1.2 * plain.formulaLength, ldh(epoxy = 1.2).formulaLength, 0.01)
        assertEquals("lambda 0.75 divides", plain.formulaLength / 0.75, ldh(lambda = 0.75).formulaLength, 0.01)
    }
}
