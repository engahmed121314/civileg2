package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column page sized steel from one resultant moment on one uniaxial diagram at the in-plane geometry. For a column
 * whose minor axis is slender that is not a design of the column: the minor axis needs its own second-order moment and
 * a check with both moments acting together, and the page forms neither. It now refuses instead, and a refusal carries
 * nothing that can be drawn, exported or billed.
 *
 * The three sections are the ones the minor-axis row measured. With alpha1 = alpha2 = 10 the braced He of Eq 6-33 is
 * the clear height, so lambda_b is He/b directly.
 */
class ColumnMinorAxisRefusalTest {

    private val engine = testCalculatorEngine()

    private data class Case(
        val name: String,
        val width: Double,
        val depth: Double,
        val fcu: Double,
        val fy: Double,
        val pu: Double,
        val mx: Double,
        val clearHeightMm: Double,
        val expectedLambda: Double
    )

    private val cases = listOf(
        Case("A 300x600", 300.0, 600.0, 30.0, 420.0, 2000.0, 150.0, 5000.0, 5000.0 / 300.0),
        Case("B 250x500", 250.0, 500.0, 25.0, 400.0, 900.0, 80.0, 4200.0, 4200.0 / 250.0),
        Case("C 400x800", 400.0, 800.0, 30.0, 420.0, 3500.0, 400.0, 6800.0, 6800.0 / 400.0)
    )

    private fun design(c: Case) = engine.designColumn(
        width = c.width, depth = c.depth, pu = c.pu, mx = c.mx, my = 0.0,
        fcu = c.fcu, fy = c.fy, code = DesignCode.ECP,
        clearHeight = c.clearHeightMm, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
    )

    @Test
    fun `a column slender about its minor axis is refused, not designed on its in-plane moment`() {
        for (c in cases) {
            val r = design(c)
            val where = c.name
            val refusal = r.refusal
            assertNotNull("refused: " + where, refusal)
            assertNotNull("the refusal has its Arabic twin: " + where, r.refusalAr)
            assertTrue(
                "the refusal names the clause, the ratio and the limit: " + where,
                refusal!!.contains("6-4-4") && refusal.contains("Table 6-7") &&
                    refusal.contains("%.2f".format(c.expectedLambda)) &&
                    refusal.contains("%.0f".format(15.0))
            )
            assertEquals("the lambda it was refused at: " + where, c.expectedLambda, r.slenderness, 0.01)
            assertTrue("the band is the slender one: " + where, r.isSlender)
        }
    }

    @Test
    fun `a refusal carries no steel, no bar layout, no checks and no quantities`() {
        for (c in cases) {
            val r = design(c)
            val where = c.name
            assertEquals("no bars: " + where, 0, r.reinforcement.numBars)
            assertEquals("no steel weight on the bar layout: " + where, 0.0, r.reinforcement.weightKg, 0.0)
            assertTrue("no check rows at all: " + where, r.safetyChecks.isEmpty())
            assertEquals("no steel weight: " + where, 0.0, r.steelWeight, 0.0)
            assertEquals("no concrete volume: " + where, 0.0, r.concreteVolume, 0.0)
            assertEquals("no cost: " + where, 0.0, r.cost, 0.0)
            assertEquals("no capacity: " + where, 0.0, r.axialCapacity, 0.0)
            assertFalse("and it is not a pass: " + where, r.isSafe)
        }
    }

    @Test
    fun `a column whose minor axis is short is still designed`() {
        // The same 300x600 with He_b = 4500 is lambda_b = 15.0, at the Table 6-7 limit and not above it: designed as
        // before, with steel. This is the boundary the refusal must not cross.
        val short = Case("300x600 at the limit", 300.0, 600.0, 30.0, 420.0, 2000.0, 150.0, 4500.0, 15.0)
        val r = design(short)
        assertEquals("not refused", null, r.refusal)
        assertTrue("steel is issued", r.reinforcement.numBars > 0)
        assertFalse("no check rows", r.safetyChecks.isEmpty())
    }
}
