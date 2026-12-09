package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column page sizes its steel from one uniaxial diagram at the resultant of Mx and My. That is a sizing rule and
 * not a check of the two moments acting together, which for ECP is Eq 6-47 with Table 6-12-c at the steel the page
 * chose. Where that check fails the section does not carry the two moments, so the page refuses instead of printing a
 * verdict with steel behind it: no steel, no bar layout, no check rows, no capacity and no quantities.
 *
 * The failing case is one the page designs today - 300x300, Pu 600 kN, Mx 40 and My 40 kN.m, He 2500 - sized at
 * 8D12 = 905 mm2, where Eq 6-47 at that steel and at the page's own design Pu is 1.107. The same section with 25 and
 * 25 kN.m is 0.647 and is still designed, and the three sections the minor-axis row measured are designed at a short
 * He, where they are 0.787, 0.612 and 0.932. Those five numbers are the boundary this refusal must not cross, on both
 * sides of it.
 *
 * Every factor below is the page's own: it is Eq 6-47 at the steel the page sized and at the axial load the page
 * designed for, which is [CalculatorEngine.ColumnResult.appliedAxial] - the entered Pu plus the column's own weight -
 * and not the entered Pu.
 */
class ColumnBiaxialRefusalTest {

    private val engine = testCalculatorEngine()
    private val advanced = ECPAdvancedColumn()

    private fun design(w: Double, d: Double, fcu: Double, fy: Double, pu: Double, mx: Double, my: Double, he: Double) =
        engine.designColumn(
            width = w, depth = d, pu = pu, mx = mx, my = my, fcu = fcu, fy = fy,
            code = DesignCode.ECP, clearHeight = he, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )

    /** Eq 6-47 at a given steel, the same call the page makes, so the numbers below are the page's own. */
    private fun eq647(w: Double, d: Double, fcu: Double, fy: Double, pu: Double, mx: Double, my: Double, ast: Double) =
        advanced.checkBiaxialAtActualSteel(ColumnType.Rectangular(w, d), pu, mx, my, fcu, fy, ast)

    @Test
    fun `a column whose two moments do not fit the steel it sized is refused`() {
        val r = design(300.0, 300.0, 30.0, 420.0, 600.0, 40.0, 40.0, 2500.0)
        val refusal = r.refusal
        assertNotNull("refused", refusal)
        assertNotNull("with its Arabic twin", r.refusalAr)
        assertTrue("names the clause: " + refusal, refusal!!.contains("6-47"))
        assertTrue("names the column: " + refusal, refusal.contains("300 x 300 mm"))
        assertTrue("names the factor it failed at: " + refusal, refusal.contains("1.107"))
        assertEquals("no bars", 0, r.reinforcement.numBars)
        assertTrue("no check rows", r.safetyChecks.isEmpty())
        assertEquals("no steel weight", 0.0, r.steelWeight, 0.0)
        assertEquals("no concrete volume", 0.0, r.concreteVolume, 0.0)
        assertEquals("no capacity", 0.0, r.axialCapacity, 0.0)
        assertFalse("and it is not a pass", r.isSafe)
    }

    @Test
    fun `the same section with the moments it does carry is still designed`() {
        val r = design(300.0, 300.0, 30.0, 420.0, 600.0, 25.0, 25.0, 2500.0)
        assertNull("not refused", r.refusal)
        assertTrue("steel is issued", r.reinforcement.numBars > 0)
        assertFalse("check rows are printed", r.safetyChecks.isEmpty())
        val factor = eq647(300.0, 300.0, 30.0, 420.0, r.appliedAxial, 25.0, 25.0, r.reinforcement.area).interactionFactor
        assertEquals("and Eq 6-47 at that steel passes at this factor", 0.647, factor, 0.001)
    }

    @Test
    fun `the three sections the minor-axis row measured are designed when they are short`() {
        // The same sections at an He below the Table 6-7 limit. Refusal one does not apply, and Eq 6-47 at the steel
        // the page sizes passes for all three, so the refusal must not fire on any of them.
        val cases = listOf(
            doubleArrayOf(300.0, 600.0, 30.0, 420.0, 2000.0, 150.0, 0.0, 3000.0, 0.787),
            doubleArrayOf(250.0, 500.0, 25.0, 400.0, 900.0, 80.0, 0.0, 2500.0, 0.612),
            doubleArrayOf(400.0, 800.0, 30.0, 420.0, 3500.0, 400.0, 0.0, 4000.0, 0.932)
        )
        for (c in cases) {
            val where = "%.0f x %.0f at He %.0f".format(c[0], c[1], c[7])
            val r = design(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7])
            assertNull("not refused: " + where, r.refusal)
            assertTrue("steel is issued: " + where, r.reinforcement.numBars > 0)
            assertFalse("check rows are printed: " + where, r.safetyChecks.isEmpty())
            val factor = eq647(c[0], c[1], c[2], c[3], r.appliedAxial, c[5], c[6], r.reinforcement.area).interactionFactor
            assertEquals("Eq 6-47 at the sized steel: " + where, c[8], factor, 0.001)
        }
    }
}
