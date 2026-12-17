package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP column sized its steel on the resultant moment about one axis and called that a biaxial check: the resultant
 * cannot see that the two components act on two different axes, and the axis it sizes on switches at the crossover.
 *
 * The section's two-axis capacity is ECP 203-2025 Eq 6-47 with Table 6-12-c, and it now runs on the simple page as well
 * as the advanced one, from one definition in EcpColumnRules.biaxialFactorEq647. It runs whenever both components are
 * non-zero, with no threshold deciding whether a moment counts.
 *
 * The case that proves the old check was blind: 400x400, fcu 25, fy 400, Pu 545 kN (about 0.3 Po), Mx = My = 100 kN.m.
 * The resultant is 141.4 kN.m against a uniaxial capacity of 144.4, so the single-axis check passes it, and Eq 6-47
 * gives 1.287, so the section is over its two-axis capacity.
 */
class EcpColumnBiaxialEq647Test {

    private val engine = ECPColumn()

    private fun design(mx: Double, my: Double) = engine.calculateReinforcement(
        fcu = 25.0, fy = 400.0, width = 400.0, depth = 400.0,
        axialLoad = 545.0, momentX = mx, momentY = my,
        loadCombination = LoadCombination.DEAD_LIVE, circular = false
    )

    private fun factor(r: com.civileg.app.domain.entities.ReinforcementResult): Double {
        val note = r.codeNotes.first { it.contains("Eq 6-47") }
        return Regex("=\\s*([0-9.]+) at Pu").find(note)!!.groupValues[1].toDouble()
    }

    @Test
    fun `the resultant passes a section that Eq 6-47 fails`() {
        val r = design(100.0, 100.0)
        val resultant = Math.hypot(100.0, 100.0)
        assertTrue("the resultant is inside the uniaxial capacity, so the old check passed this", resultant < 144.4)
        assertEquals("Eq 6-47 factor", 1.287, factor(r), 0.005)
        assertFalse("and the section is over its two-axis capacity", r.isSafe)
        assertTrue(
            "the reason names Eq 6-47 and both axes: ${r.warnings}",
            r.warnings.any { it.contains("Eq 6-47") && it.contains("Mux0") && it.contains("Muy0") }
        )
    }

    @Test
    fun `Mx = My = 150 at 0_3 Po is over capacity`() {
        val r = design(150.0, 150.0)
        assertEquals(1.148, factor(r), 0.005)
        assertFalse(r.isSafe)
    }

    @Test
    fun `raising either moment alone moves the verdict`() {
        val base = design(60.0, 60.0)
        assertTrue("the balanced pair is inside the contour at ${factor(base)}", base.isSafe)
        val raisedX = design(150.0, 60.0)
        val raisedY = design(60.0, 150.0)
        assertFalse("raising Mx alone fails it at ${factor(raisedX)}", raisedX.isSafe)
        assertFalse("raising My alone fails it at ${factor(raisedY)}", raisedY.isSafe)
        assertTrue("and the two axes are symmetric on a square section", Math.abs(factor(raisedX) - factor(raisedY)) < 1e-6)
    }
}
