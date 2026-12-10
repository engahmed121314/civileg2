package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 6-6 is the ground truth and nothing here derives it: these tests pin the eleven printed pairs, then check the
 * relations that catch a row typed the wrong way round. A constant ratio between alpha and beta is NOT one of them -
 * the two columns are different equivalent-load integrations and their ratio runs from 0.750 to 0.818 across the table.
 */
class EcpSlabDistributionTest {

    private fun value(c: EcpSlabDistribution.Coefficient): Double {
        assertTrue("expected a value, got $c", c is EcpSlabDistribution.Coefficient.Value)
        return (c as EcpSlabDistribution.Coefficient.Value).value
    }

    private fun refused(c: EcpSlabDistribution.Coefficient): EcpSlabDistribution.Coefficient.Refused {
        assertTrue("expected a refusal, got $c", c is EcpSlabDistribution.Coefficient.Refused)
        return c as EcpSlabDistribution.Coefficient.Refused
    }

    // ── The printed table ────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the eleven printed pairs are carried exactly`() {
        val expected = listOf(
            1.0 to (0.667 to 0.500),
            1.1 to (0.725 to 0.554),
            1.2 to (0.769 to 0.582),
            1.3 to (0.803 to 0.615),
            1.4 to (0.830 to 0.642),
            1.5 to (0.853 to 0.667),
            1.6 to (0.870 to 0.688),
            1.7 to (0.885 to 0.706),
            1.8 to (0.897 to 0.722),
            1.9 to (0.908 to 0.737),
            2.0 to (0.917 to 0.750)
        )
        assertEquals(expected.size, EcpSlabDistribution.table66.size)
        expected.forEachIndexed { i, (arg, pair) ->
            val row = EcpSlabDistribution.table66[i]
            assertEquals("argument of row $i", arg, row.argument, 0.0)
            assertEquals("alpha of row $i", pair.first, row.alpha, 0.0)
            assertEquals("beta of row $i", pair.second, row.beta, 0.0)
        }
    }

    @Test
    fun `alpha and beta both increase strictly with the argument`() {
        EcpSlabDistribution.table66.zipWithNext { a, b ->
            assertTrue("alpha must rise from ${a.argument} to ${b.argument}", b.alpha > a.alpha)
            assertTrue("beta must rise from ${a.argument} to ${b.argument}", b.beta > a.beta)
        }
    }

    @Test
    fun `each column stays inside its printed range`() {
        EcpSlabDistribution.table66.forEach { row ->
            assertTrue("alpha at ${row.argument}", row.alpha in 0.667..0.917)
            assertTrue("beta at ${row.argument}", row.beta in 0.500..0.750)
        }
    }

    @Test
    fun `beta is below alpha at every argument`() {
        EcpSlabDistribution.table66.forEach { row ->
            assertTrue("beta must stay under alpha at ${row.argument}", row.beta < row.alpha)
        }
    }

    /**
     * The two cells that sit off the smooth progression of their own column - beta at 1.1, where the increments run
     * +0.054 then +0.028, and alpha at 1.5. Both were read again glyph by glyph and print as carried here. Pinned so a
     * future correction has to be a visible change rather than a quiet one; the printed column is the authority.
     */
    @Test
    fun `the two printed cells that sit off the smooth progression are pinned`() {
        assertEquals(0.554, value(EcpSlabDistribution.beta(1.1)), 0.0)
        assertEquals(0.853, value(EcpSlabDistribution.alpha(1.5)), 0.0)
    }

    // ── Interpolation and refusal ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a printed argument returns its printed coefficient without interpolating`() {
        val a = EcpSlabDistribution.alpha(1.0) as EcpSlabDistribution.Coefficient.Value
        assertEquals(0.667, a.value, 0.0)
        assertEquals(1.0, a.lower.argument, 0.0)
        assertEquals(1.0, a.upper.argument, 0.0)
        assertEquals(0.750, value(EcpSlabDistribution.beta(2.0)), 0.0)
    }

    @Test
    fun `an argument between rows interpolates linearly and names the rows it used`() {
        val a = EcpSlabDistribution.alpha(1.05) as EcpSlabDistribution.Coefficient.Value
        assertEquals(0.667 + 0.5 * (0.725 - 0.667), a.value, 1e-12)
        assertEquals(1.0, a.lower.argument, 0.0)
        assertEquals(1.1, a.upper.argument, 0.0)
        val b = EcpSlabDistribution.beta(1.05) as EcpSlabDistribution.Coefficient.Value
        assertEquals(0.500 + 0.5 * (0.554 - 0.500), b.value, 1e-12)
    }

    @Test
    fun `an argument below the table is refused and carries the range`() {
        val r = refused(EcpSlabDistribution.alpha(0.99))
        assertEquals(0.99, r.argument, 0.0)
        assertEquals(1.0, r.minArgument, 0.0)
        assertEquals(2.0, r.maxArgument, 0.0)
        refused(EcpSlabDistribution.beta(0.5))
    }

    @Test
    fun `an argument above the table is refused and carries the range`() {
        val r = refused(EcpSlabDistribution.alpha(2.01))
        assertEquals(2.01, r.argument, 0.0)
        assertEquals(1.0, r.minArgument, 0.0)
        assertEquals(2.0, r.maxArgument, 0.0)
        refused(EcpSlabDistribution.beta(2.5))
    }

    @Test
    fun `the bounds themselves are inside the table and not refused`() {
        assertEquals(0.667, value(EcpSlabDistribution.alpha(1.0)), 0.0)
        assertEquals(0.917, value(EcpSlabDistribution.alpha(2.0)), 0.0)
        assertEquals(0.500, value(EcpSlabDistribution.beta(1.0)), 0.0)
        assertEquals(0.750, value(EcpSlabDistribution.beta(2.0)), 0.0)
    }

    @Test
    fun `a value that is not a number is refused rather than compared`() {
        refused(EcpSlabDistribution.alpha(Double.NaN))
        refused(EcpSlabDistribution.beta(Double.POSITIVE_INFINITY))
    }

    @Test
    fun `the argument is the span over twice the 45 degree dimension`() {
        assertEquals(2.0, EcpSlabDistribution.argument(6.0, 1.5)!!, 1e-12)
        assertEquals(1.0, EcpSlabDistribution.argument(4.0, 2.0)!!, 1e-12)
        assertNull(EcpSlabDistribution.argument(6.0, 0.0))
        assertNull(EcpSlabDistribution.argument(0.0, 1.0))
        assertNull(EcpSlabDistribution.argument(Double.NaN, 1.0))
        assertNotNull(EcpSlabDistribution.argument(6.0, 1.5))
    }
}
