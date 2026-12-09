package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * ECP column steel through the live path: CalculatorEngine.designColumn -> ECPColumn.calculateReinforcement.
 * This is the path the column page runs. The dead engine that used to carry the only numeric pin on this rule
 * is deleted in the same commit, and this test is the pin that replaces it.
 *
 * Hand case: 300 x 300, fcu 25, fy 420, Pu 1000 kN entered as the design axial, in-plane Mu 90 kN.m.
 * e = 90 mm is above e_min = max(0.05 t, 20 mm) = 20 mm, so the section is bent and the interaction is built at
 * the ECP 203-2025 3-2-1-2 Eq 3-16-a/b factors for bending with axial compression, not the flat 3-15 values:
 * e/t = 0.30, brace = 7/6 - 0.30/3, gamma_c = 1.600, gamma_s = 1.2267. At those factors 2655 mm2 - the flat
 * 1.5 / 1.15 answer - no longer carries the demand.
 * Self-weight is switched off so the entered Pu is the design axial the case is written on.
 *
 * The required area is the first 0.05 % Ag (45 mm2) step of the diagram search whose capacity at Pu carries the
 * 90 kN.m demand: 2970 mm2 gives 90.03 kN.m and covers it, one step below (2925 mm2) gives 88.70 kN.m and does not.
 * 300 x 300 cannot place 2970 mm2 - the most that fits at 70 mm clear spacing is 8 D20 = 2513 mm2 - and the
 * engine returns the area it needs rather than cutting the requirement down to what fits. The fit is a separate,
 * reported check (ColumnBarFit, called by the page), never a silent cap on the steel.
 */
class ColumnEcpSteelRequirementTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun handCase() = engine.designColumn(
        width = 300.0, depth = 300.0, pu = 1000.0, mx = 90.0, my = 0.0, fcu = 25.0, fy = 420.0,
        code = DesignCode.ECP, clearHeight = 3000.0, autoIncludeSelfWeight = false
    )

    private fun factors(puKn: Double) = EcpColumnRules.bendingWithAxialFactors(puKn * 1000.0, 90e6, 300.0)

    /** Uniaxial capacity at the design e of the hand case, built at the Eq 3-16 factors that e produces. */
    private fun capacity(areaMm2: Double, puKn: Double): Double {
        val f = factors(puKn)
        return ECPColumn().uniaxialMomentCapacity(25.0, 420.0, 300.0, 300.0, areaMm2, puKn, f.gammaC, f.gammaS)
    }

    @Test fun `required steel is the first 0_05 percent step that carries the demand at the Eq 3-16 factors`() {
        val r = handCase()
        assertEquals(1000.0, r.pu, 1e-9)
        val f = factors(r.pu)
        assertTrue("Eq 3-16 applies at e/t = 0.30", f.applied)
        assertEquals(1.600, f.gammaC, 1e-9)
        assertEquals(1.2267, f.gammaS, 1e-4)
        assertEquals(2970.0, r.astRequiredMm2, 1.0)
        assertTrue(
            "the required ${r.astRequiredMm2} mm2 must carry the 90 kN.m demand, it gives ${capacity(r.astRequiredMm2, r.pu)} kN.m",
            capacity(r.astRequiredMm2, r.pu) >= 90.0
        )
        assertTrue(
            "one 45 mm2 step below the requirement must not carry it, ${capacity(r.astRequiredMm2 - 45.0, r.pu)} kN.m",
            capacity(r.astRequiredMm2 - 45.0, r.pu) < 90.0
        )
    }

    @Test fun `provided steel is never below required and carries the demand`() {
        val r = handCase()
        assertTrue("provided ${r.reinforcementArea} is below required ${r.astRequiredMm2}", r.reinforcementArea >= r.astRequiredMm2 - 1e-6)
        val barArea = PI * r.reinforcement.diameter.toDouble() * r.reinforcement.diameter.toDouble() / 4.0
        assertEquals("the provided area is the bars it reports", r.reinforcement.numBars * barArea, r.reinforcementArea, 1.0)
        assertTrue("the provided steel carries the demand, ${capacity(r.reinforcementArea, r.pu)} kN.m", capacity(r.reinforcementArea, r.pu) >= 90.0)
    }

    @Test fun `a section too small for its steel reports the fit instead of truncating the requirement`() {
        val r = handCase()
        val fit = ColumnBarFit.economic(
            ColumnBarFit.Input(
                code = ColumnBarFit.Code.ECP, widthMm = 300.0, depthMm = 300.0, circular = false,
                coverMm = 40.0, tieDiaMm = 10.0, asRequiredMm2 = r.astRequiredMm2
            )
        )
        assertNull("300 x 300 cannot place ${r.astRequiredMm2} mm2", fit.fit)
        assertTrue(fit.reason, fit.reason.contains("2513"))
        assertTrue(
            "the requirement is returned, not cut down to the 2513 mm2 that fits",
            r.reinforcementArea >= r.astRequiredMm2 - 1e-6
        )
    }

    @Test fun `the bars it reports never break the steel maximum the search is bounded by`() {
        val r = handCase()
        val maxSteel = EcpColumnRules.maxSteelRule(null, null).ratio * 300.0 * 300.0
        assertTrue(
            "reported ${r.reinforcementArea} mm2 must stay within the $maxSteel mm2 maximum, or the page reads a ratio failure for a bar count nobody could build",
            r.reinforcementArea <= maxSteel + 1e-9
        )
        assertTrue(
            "the reason it is unsafe is the fit, and the fit is reported: ${r.warnings}",
            r.warnings.any { it.contains("bar-count limit") }
        )
        assertFalse(
            "no warning may claim the provided steel breaks a maximum the search was never allowed to exceed: ${r.warnings}",
            r.warnings.any { it.contains("% limit") }
        )
    }
}
