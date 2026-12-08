package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two conditions the shorter lap hangs on, each on both sides of its own boundary.
 *
 * Table 25.5.2.1: Class A where As provided / As required is at least 2.0 and 50 per cent or less of the
 * bars are spliced within the required lap length. 10.7.5.2.1(a): the 0.83 where the tie effective area is
 * at least 0.0015 h s in both directions.
 */
class SpliceConditionTest {

    private fun tension(provided: Double?, required: Double?, percent: Double = 100.0) =
        SpliceCondition.tensionClass(
            SpliceCondition.Inputs(asProvidedMm2 = provided, asRequiredMm2 = required, percentSpliced = percent)
        )

    private fun tied(
        tieBar: Double? = 10.0, spacing: Double? = 150.0,
        first: SpliceCondition.Direction? = SpliceCondition.Direction(400.0, 4),
        second: SpliceCondition.Direction? = SpliceCondition.Direction(300.0, 2)
    ) = SpliceCondition.columnReduction(
        SpliceCondition.Inputs(
            tieBarMm = tieBar, tieSpacingMm = spacing,
            firstDirection = first, secondDirection = second
        )
    )

    // ── Table 25.5.2.1 ──

    @Test
    fun `a blank pair is Class B`() {
        assertEquals(SpliceCondition.CLASS_B, tension(null, null).spliceClass)
        assertEquals(SpliceCondition.CLASS_B, tension(2000.0, null).spliceClass)
        assertTrue(tension(null, null).basis.contains("not both entered"))
    }

    @Test
    fun `a ratio of exactly 2_0 at 50 per cent is Class A`() {
        val r = tension(2000.0, 1000.0, 50.0)
        assertEquals(SpliceCondition.CLASS_A, r.spliceClass)
        assertTrue(r.basis.contains("= 2.00"))
    }

    @Test
    fun `a ratio below 2_0 is Class B`() {
        assertEquals(SpliceCondition.CLASS_B, tension(1990.0, 1000.0, 50.0).spliceClass)
    }

    @Test
    fun `more than 50 per cent spliced is Class B at any ratio`() {
        assertEquals(SpliceCondition.CLASS_B, tension(4000.0, 1000.0, 50.1).spliceClass)
    }

    @Test
    fun `the basis carries the numbers that decided it`() {
        val r = tension(1500.0, 1000.0, 25.0)
        assertTrue(r.basis.contains("1.50"))
        assertTrue(r.basis.contains("25.0"))
        assertTrue(r.basis.contains("below 2.0"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a percentage above 100 is refused`() {
        tension(2000.0, 1000.0, 100.1)
    }

    // ── 10.7.5.2.1(a) ──

    @Test
    fun `both directions meeting 0_0015 h s take 0_83`() {
        val r = tied()
        // 4 legs of Dia 10 give 314.2 mm2 against 0.0015 x 400 x 150 = 90.0 mm2;
        // 2 legs give 157.1 mm2 against 0.0015 x 300 x 150 = 67.5 mm2.
        assertEquals(SpliceCondition.TIED_FACTOR, r.factor, 1e-9)
        assertTrue(r.taken)
        assertTrue(r.basis.contains("314.2"))
        assertTrue(r.basis.contains("90.0"))
    }

    @Test
    fun `one direction short of the area leaves the lap at full length`() {
        val r = tied(second = SpliceCondition.Direction(900.0, 2))
        // 2 legs give 157.1 mm2 against 0.0015 x 900 x 150 = 202.5 mm2.
        assertEquals(1.0, r.factor, 1e-9)
        assertFalse(r.taken)
        assertTrue(r.basis.contains("202.5"))
    }

    @Test
    fun `a missing direction is not assumed`() {
        val r = tied(second = null)
        assertEquals(1.0, r.factor, 1e-9)
        assertTrue(r.basis.contains("both directions"))
    }

    @Test
    fun `a spiral column is not given 0_75 without the 25_7_3 check`() {
        val r = SpliceCondition.columnReduction(
            SpliceCondition.Inputs(sectionForm = SpliceCondition.SectionForm.SPIRAL)
        )
        assertEquals(1.0, r.factor, 1e-9)
        assertFalse(r.taken)
        assertTrue(r.basis.contains("25.7.3"))
    }

    @Test
    fun `a spiral that satisfies 25_7_3 takes the 0_75`() {
        val r = SpliceCondition.columnReduction(
            SpliceCondition.Inputs(
                sectionForm = SpliceCondition.SectionForm.SPIRAL,
                spiral = SpiralConfinement.Inputs(400.0, 350.0, 10.0, 75.0, 420.0, 20.0, 30.0)
            )
        )
        assertEquals(SpliceCondition.SPIRAL_FACTOR, r.factor, 1e-9)
        assertTrue(r.taken)
        assertTrue(r.basis.contains("satisfy 25.7.3"))
    }

    @Test
    fun `a spiral that misses a clause leaves the lap at full length, with the numbers`() {
        val r = SpliceCondition.columnReduction(
            SpliceCondition.Inputs(
                sectionForm = SpliceCondition.SectionForm.SPIRAL,
                // Clear spacing 90 mm, above the 3 in of 25.7.3.1(b).
                spiral = SpiralConfinement.Inputs(400.0, 350.0, 10.0, 100.0, 420.0, 20.0, 30.0)
            )
        )
        assertEquals(1.0, r.factor, 1e-9)
        assertFalse(r.taken)
        assertTrue(r.basis.contains("76.2"))
    }

    @Test
    fun `no condition can lengthen the lap`() {
        assertTrue(SpliceCondition.TIED_FACTOR < 1.0)
        assertTrue(SpliceCondition.SPIRAL_FACTOR < 1.0)
        val blank = tension(null, null)
        assertEquals(SpliceCondition.CLASS_B, blank.spliceClass)
    }
}
