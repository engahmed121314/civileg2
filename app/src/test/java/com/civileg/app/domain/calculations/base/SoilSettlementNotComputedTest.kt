package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A settlement nobody computed must not read as a pass.
 *
 * The soil structure page returned a settlement result with two NaNs and isSafe = true, which is a row a future
 * consumer would read as "settled within limits". The type now carries the flag the pile result carries, refuses to
 * be built as safe while it was not computed, and keeps the NaNs rather than turning them into a settlement of zero.
 */
class SoilSettlementNotComputedTest {

    @Test
    fun `a not-computed settlement cannot be built as safe`() {
        val thrown = runCatching {
            SoilStructureInteraction.SettlementResult(Double.NaN, Double.NaN, isSafe = true, computed = false)
        }.exceptionOrNull()
        assertTrue("a not-computed settlement was allowed to report isSafe = true", thrown is IllegalArgumentException)
    }

    @Test
    fun `a not-computed settlement keeps its numbers unset and says it was not computed`() {
        val s = SoilStructureInteraction.SettlementResult(Double.NaN, Double.NaN, isSafe = false, computed = false)
        assertFalse(s.computed)
        assertFalse(s.isSafe)
        assertTrue(s.totalSettlementMm.isNaN())
        assertTrue(s.allowableSettlementMm.isNaN())
    }

    @Test
    fun `a computed settlement may report a verdict`() {
        val s = SoilStructureInteraction.SettlementResult(12.0, 25.0, isSafe = true, computed = true)
        assertTrue(s.computed)
        assertTrue(s.isSafe)
    }
}
