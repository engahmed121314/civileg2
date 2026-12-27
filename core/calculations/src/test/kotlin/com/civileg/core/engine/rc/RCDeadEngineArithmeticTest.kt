package com.civileg.core.engine.rc

import com.civileg.app.domain.calculations.ecp.EcpMinSteel
import com.civileg.core.engine.exceptions.OverReinforcedException
import com.civileg.core.engine.rc.aci.ACI318Engine
import com.civileg.core.engine.rc.ecp.ECP203Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the arithmetic of the two RC engines that no screen reaches yet: ECP203Engine and ACI318Engine.
 *
 * Both were wrong in the same direction. ECP203Engine put the steel partial factor inside the discriminant and left
 * out the 0.67 concrete stress factor, so it sized roughly half the steel the formula gives and never reached its own
 * K,max for a moment it should have refused. ACI318Engine sized once at phi = 0.90 and only checked the strain against
 * the yield strain, so a section in the transition zone was checked at a strength factor it does not have.
 *
 * Every number below is recomputed in the test from the formula the code is meant to implement, not copied from the
 * code's output: a test that reads its expectation off the implementation cannot fail on the implementation.
 */
class RCDeadEngineArithmeticTest {

    private val tolerance = 1e-6

    // ------------------------------------------------------------------ ECP 203

    /**
     * The worked case in ECP203Engine's own comment: fcu 25, fy 400, b 400, d 500, Mu 180 kN.m.
     *
     * K = 180e6 / (25 * 400 * 500^2) = 0.0720
     * kz = 1 - sqrt(1 - 2 * 0.0720 * 1.5 / 0.67) = 0.17683
     * As = 0.17683 * 0.67 * 25 * 400 * 500 / (1.5 * (400 / 1.15)) = 1135.5 mm2
     *
     * The line this replaces returned 617.6 mm2 for the same section - 46 per cent of the steel the formula gives.
     */
    @Test
    fun ecp203_sizes_the_section_the_formula_gives() {
        val mu = 180.0
        val fcu = 25.0
        val fy = 400.0
        val b = 400.0
        val d = 500.0

        val result = ECP203Engine.designBeamFlexure(
            ECP203Engine.BeamFlexureInput(
                muKnM = mu,
                fcuMpa = fcu,
                fyMpa = fy,
                widthMm = b,
                depthMm = d,
                coverMm = 40.0,
                barDiameterMm = 16.0,
                stirrupDiameterMm = 8.0
            )
        )

        val expectedK = mu * 1e6 / (fcu * b * d * d)
        val expectedKz = 1.0 - Math.sqrt(1.0 - 2.0 * expectedK * 1.5 / 0.67)
        val expectedAs = expectedKz * 0.67 * fcu * b * d / (1.5 * (fy / 1.15))

        assertEquals(0.0720, expectedK, 1e-4)
        assertEquals(0.17683, expectedKz, 1e-5)
        assertEquals(1135.4, expectedAs, 0.5)

        assertEquals(expectedK, result.ru, expectedK * tolerance)
        assertEquals(expectedAs, result.asRequiredMm2, expectedAs * tolerance)
        assertTrue("the section has to hold the steel the formula asks for", result.isSafe)
    }

    /**
     * Mu 200 on the same section is K = 0.1280, above K,max = 0.126 for fy 400 (Table 4-1). The old arithmetic never
     * got there: it divided the moment by a different denominator, so a moment this section cannot carry came back
     * with a bar count and a green tick instead of a refusal.
     */
    @Test(expected = OverReinforcedException::class)
    fun ecp203_refuses_a_moment_above_kMax() {
        ECP203Engine.designBeamFlexure(
            ECP203Engine.BeamFlexureInput(
                muKnM = 200.0,
                fcuMpa = 25.0,
                fyMpa = 400.0,
                widthMm = 250.0,
                depthMm = 500.0,
                coverMm = 40.0,
                barDiameterMm = 16.0,
                stirrupDiameterMm = 8.0
            )
        )
    }

    /**
     * A light moment. The calculated area is below the Eq 4-9 threshold, so the minimum is 1.3x the CALCULATED area
     * capped at that threshold - not the threshold itself, and not 1.3x the threshold. Here the 0.15 per cent floor
     * is the binding minimum, so the floor is what the answer has to be.
     */
    @Test
    fun ecp203_minimum_steel_is_the_floor_when_the_relief_is_under_it() {
        val mu = 20.0
        val fcu = 30.0
        val fy = 400.0
        val b = 300.0
        val d = 550.0

        val result = ECP203Engine.designBeamFlexure(
            ECP203Engine.BeamFlexureInput(
                muKnM = mu,
                fcuMpa = fcu,
                fyMpa = fy,
                widthMm = b,
                depthMm = d,
                coverMm = 40.0,
                barDiameterMm = 16.0,
                stirrupDiameterMm = 8.0
            )
        )

        val calculated = mu * 1e6 * 1.15 / (d * fy)
        val expected = EcpMinSteel.minimumArea(calculated, b, d, d, fcu, fy)

        assertEquals(0.0015 * b * d, expected, 1e-6)
        assertEquals(expected, result.asRequiredMm2, expected * tolerance)
    }

    // ------------------------------------------------------------------ ACI 318

    /**
     * phi is a function of the strain the section actually has, and the result has to be sized with the phi it
     * reports. The old code sized once at 0.90 and returned 0.90 for every section.
     *
     * A transition-zone section cannot be built in one layer at practical bar sizes - the steel ratio that puts eps_t
     * between eps_y and 0.005 does not space in a single row - so the interpolation is pinned directly and the
     * consistency of phi with the returned moment is pinned on a section the engine will size.
     */
    @Test
    fun aci318_phi_follows_the_strain() {
        assertEquals(0.65, ACI318Engine.calculatePhiFlexure(0.0021, 420.0), 1e-12)
        assertEquals(0.81379, ACI318Engine.calculatePhiFlexure(0.004, 420.0), 1e-5)
        assertEquals(0.90, ACI318Engine.calculatePhiFlexure(0.005, 420.0), 1e-12)
        assertEquals(0.90, ACI318Engine.calculatePhiFlexure(0.008, 420.0), 1e-12)
        assertTrue(
            "a section in the transition zone is weaker than the 0.90 the old code reported",
            ACI318Engine.calculatePhiFlexure(0.004, 420.0) < 0.90
        )

        val mu = 200.0
        val fy = 420.0
        val d = 550.0
        val result = ACI318Engine.designBeamFlexure(
            ACI318Engine.ACIBeamFlexureInput(
                muKnM = mu,
                fcPrimeMpa = 30.0,
                fyMpa = fy,
                widthMm = 350.0,
                depthMm = d,
                coverMm = 40.0,
                barDiameterMm = 16.0,
                stirrupDiameterMm = 10.0
            )
        )

        assertEquals(
            ACI318Engine.calculatePhiFlexure(result.tensionStrainEpsilonT, fy),
            result.phiFactor,
            1e-12
        )
        assertEquals(result.phiFactor * result.nominalMomentMnKnM, result.designMomentPhiMnKnM, 1e-6)
        assertTrue("phi Mn has to carry Mu", result.designMomentPhiMnKnM >= mu - 1e-6)

        // The nominal moment has to be the one that steel actually gives: Mn = As fy (d - a/2), a = As fy / (0.85 f'c b).
        val a = result.asProvidedMm2 * fy / (0.85 * 30.0 * 350.0)
        val mn = result.asProvidedMm2 * fy * (d - a / 2.0) / 1e6
        assertEquals(mn, result.nominalMomentMnKnM, mn * 1e-9)
        assertTrue("the section has to hold the bars it asks for", result.isSafe)
    }

    /**
     * eps_t between the yield strain (0.0021 at fy 420) and 0.004. ACI 318M-19 21.2.2 requires a tension-controlled
     * section for the strength reduction factor to apply; below 0.004 the section is in the transition zone and the
     * engine has to refuse it rather than return a bar count. The old check was eps_t < eps_y, which passed this
     * section through.
     */
    @Test(expected = OverReinforcedException::class)
    fun aci318_refuses_a_section_below_the_minimum_tension_strain() {
        ACI318Engine.designBeamFlexure(
            ACI318Engine.ACIBeamFlexureInput(
                muKnM = 560.0,
                fcPrimeMpa = 30.0,
                fyMpa = 420.0,
                widthMm = 300.0,
                depthMm = 550.0,
                coverMm = 40.0,
                barDiameterMm = 16.0,
                stirrupDiameterMm = 10.0
            )
        )
    }
}
