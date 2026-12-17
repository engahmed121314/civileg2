package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 4-2-2-1-6(d)(2): the concrete-only basis of Eq 4-29 is allowed for a buried beam or a
 * hollow slab, and only when the depth does not exceed max(250 mm, 2.5 x flange thickness, half the web
 * width). The live beam path took the concrete-only branch on every shallow demand with no depth gate,
 * so a 900 mm deep beam was excused by the concrete alone and got the minimum stirrups without the
 * clause ever being asked.
 *
 * The case below fails on the old behaviour: it asserts the warning that names the clause, the limit
 * and the depth, and the old code printed no such warning on this path.
 */
class ECPBeamConcreteOnlyTest {

    private val beam = ECPBeam()

    private fun shear(b: Double, d: Double, h: Double, vuKn: Double) =
        beam.calculateShearReinforcement(
            fcu = 30.0, fy = 400.0, width = b, effectiveDepth = d,
            designShear = vuKn, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, totalDepthMm = h
        )

    @Test
    fun `a 900 mm deep beam is not excused by the concrete-only basis`() {
        // fcu 30: q_cu(uncracked) = 0.16 sqrt(20) = 0.715542 MPa, so the uncracked capacity of
        // 300 x 850 is 182.46 kN and 90 kN is below it - the old code took the concrete-only branch.
        // The depth limit is max(250, 2.5 x 0, 300/2) = 250 mm, and 900 is over it.
        val r = shear(b = 300.0, d = 850.0, h = 900.0, vuKn = 90.0)
        assertTrue("no warning names the clause: " + r.warnings,
            r.warnings.any { it.contains("4-2-2-1-6(d)(2)") && it.contains("250") && it.contains("900") })
        assertFalse("the concrete-only minimum message is still claimed: " + r.warnings,
            r.warnings.any { it.startsWith("Shear reinforcement at minimum per code") })
        // The minimum web steel of item (a) still governs the number: 0.4/400 = 0.001 x 300 x 1000 = 300 mm2/m,
        // below the printed 5D8/m floor of 251.33 - so 300 mm2/m.
        assertEquals(300.0, r.requiredShearReinforcement, 0.5)
    }

    @Test
    fun `within the depth limit the page keeps the minimum branch`() {
        // A 600 mm wide, 200 mm deep section: limit = max(250, 0, 300) = 300 mm, and 200 is within it, so the
        // concrete-only branch is taken as before and no depth warning is printed.
        val r = shear(b = 600.0, d = 200.0, h = 200.0, vuKn = 50.0)
        assertFalse("the depth warning fired inside the limit: " + r.warnings,
            r.warnings.any { it.contains("4-2-2-1-6(d)(2)") })
        assertTrue("the minimum branch is not reported: " + r.warnings,
            r.warnings.any { it.startsWith("Shear reinforcement at minimum per code") })
    }
}
