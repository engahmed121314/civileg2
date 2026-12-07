package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.sbc.SBCJoistSlab
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A steel shortfall is a failed check, not a missing input: INCOMPLETE tells the engineer to supply
 * something, FAIL tells them the section does not work. The SBC joist caps the arrangement at 4 bars
 * of 12 mm = 452.4 mm2 per rib, so a demand above that area leaves the section under-reinforced while
 * geometry, shear, ductility and deflection all pass.
 *
 * Hand case (SBCJoistSlab reads span in metres): fcu 30 -> fc' 24, fy 420, rib width 150, rib spacing
 * 400, h 400, span 6.0 m, Mu 65 kN.m.
 *   d = 400 - 25 - 12/2 = 369 mm
 *   beff = min(400, 3 x 6000/4 + 150) = 400 mm (Table 6.3.2.1)
 *   Rn = 65e6 / (0.9 x 400 x 369^2) = 1.3260, m = 420 / (0.85 x 24) = 20.588,
 *   rho = (1 - sqrt(1 - 2 x 20.588 x 1.3260 / 420)) / 20.588 = 0.003267, As,req = 482.2 mm2, which is
 *   over the 452.4 cap, so the 4-bar cap binds. As,min = 0.0033333 x 150 x 369 = 184.5 mm2, so flexure
 *   governs and the shortfall is steel, not minimum steel.
 *   rho = 452.4 / (150 x 369) = 0.0082 < rho,max ~ 0.021, ductility passes
 *   Vc = 0.17 sqrt(24) x 150 x 369 / 1000 x 0.75 x 1.1 = 38.0 kN against Vu 20 kN, shear passes
 *   l/h = 6000/400 = 15 <= 16 for a simply supported rib at fy 420, deflection passes
 *   rib width 150 >= 100, h 400 <= 3.5 x 150 = 525, clear spacing 250 <= 750, geometry passes
 * At Mu 60 the same rib needs only 443.9 mm2, which the cap covers, so the premise would not bind and
 * the section would pass - the demand here has to clear the cap, not merely be large.
 */
class HordiSbcJoistProvidedSteelVerdictTest {
    private val ordinary = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS

    private fun joist(mu: Double = 65.0) = SBCJoistSlab().designHordiSlab(
        fcu = 30.0, fy = 420.0, ribWidth = 150.0, ribSpacing = 400.0,
        totalThickness = 400.0, toppingThickness = 70.0, span = 6.0,
        designMoment = mu, designShear = 20.0, loadCombination = LoadCombination.DEAD_LIVE,
        supportCondition = SlabSupportCondition.SIMPLY_SUPPORTED, loadingApplicability = ordinary,
        barBondClass = BarBondClass.DEFORMED)

    @Test
    fun `a steel shortfall under the 4-bar cap is a failed check, not a missing input`() {
        val r = joist()
        assertTrue("Premise: the 4-bar cap must bind here. Warnings: ${r.warnings}",
            r.warningsEn.orEmpty().any { it.contains("provided reinforcement") })
        assertFalse("the section is under-reinforced, so it cannot be SAFE", r.isSafe)
        assertTrue("a shortfall is FAIL, not INCOMPLETE", r.assessedFailure == true)
    }

    @Test
    fun `a demand the cap can meet is unaffected`() {
        val r = joist(mu = 20.0)
        assertFalse("Premise: the 4-bar cap must not bind at 20 kN.m. Warnings: ${r.warnings}",
            r.warningsEn.orEmpty().any { it.contains("provided reinforcement") })
        assertTrue(r.isSafe)
        assertFalse(r.assessedFailure == true)
    }
}
