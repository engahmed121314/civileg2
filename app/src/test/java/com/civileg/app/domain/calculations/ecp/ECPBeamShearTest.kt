package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Golden vectors for CLAUSE_LOG E-BS-1 (2026-11-21): ECP 203-2020 beam shear.
 * Every expected value below is hand-computed from the printed code:
 *  q_cu(uncracked) = 0.16√(fcu/γc)  Eq.[4-29] printed 4-19
 *  q_cu(cracked)   = 0.12√(fcu/γc)  Eq.[4-30] printed 4-20
 *  q_su = q_u − q_cu(cracked)       Eq.[4-33] printed 4-20
 *  μ_st = q_su/(fy/γs)              Eq.[4-34] printed 4-21
 *  μ_min = 0.4/fy, floors 0.15%/0.10%  Eq.[4-40] + §4-2-2-1-6(أ) printed 4-22
 *  ≥4 legs & ≤250 mm leg gap for b ≥ 400  §4-2-2-1-6(ب) printed 4-22
 *  fy(web) ≤ 420 MPa                §4-2-2-1-6(هـ) printed 4-22
 *  s ≤ 200 mm                       §4-2-2-1-6(و) printed 4-22
 *  q_umax = 0.70√(fcu/γc) ≤ 4.4 MPa Eq.[4-27] printed 4-17
 * γc = 1.5, γs = 1.15.
 */
class ECPBeamShearTest {

    private val beam = ECPBeam()

    private fun shear(fcu: Double, fy: Double, b: Double, d: Double, vuKn: Double) =
        beam.calculateShearReinforcement(
            fcu = fcu, fy = fy, width = b, effectiveDepth = d,
            designShear = vuKn, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )

    /** fcu=30: q_unc = 0.16√20 = 0.715542; q_cr = 0.12√20 = 0.536656 */
    @Test
    fun `stirrup design - fcu30 b250 d550 Vu200 fy400`() {
        val r = shear(30.0, 400.0, 250.0, 550.0, 200.0)
        // concrete-only capacity = 0.715542×250×550/1000 = 98.387 kN < 200 → stirrups
        assertEquals(98.387, r.concreteShearCapacity, 0.01)
        // excess = 200000 − 0.536656×250×550 = 126209.8 N
        // fyd = 400/1.15 = 347.826; req = 126209.8/(347.826×550)×1000 = 659.73 mm²/m
        assertEquals(659.73, r.requiredShearReinforcement, 0.5)
        assertEquals(2, r.numLegs)
        assertEquals(10.0, r.stirrupDiameter, 0.001)
        // 2-leg Ø10 = 157.0796 mm² → s = 157.0796×1000/659.73 = 238.1 → capped 200
        assertEquals(200.0, r.stirrupSpacing, 0.001)
        assertEquals(785.398, r.providedShearReinforcement, 0.5)
        assertTrue(r.isSafe)
    }

    @Test
    fun `below uncracked threshold - minimum reinforcement only`() {
        val r = shear(30.0, 400.0, 250.0, 550.0, 90.0)
        // 90 kN ≤ 98.387 kN → min: μ_min = 0.4/400 = 0.001 → 0.001×250×1000 = 250 mm²/m, and the printed
        // floor 5Ø8/m = 5 × 50.27 = 251.33 mm²/m governs because it is the greater of the two.
        assertEquals(251.33, r.requiredShearReinforcement, 0.01)
        assertEquals(200.0, r.stirrupSpacing, 0.001)
    }

    @Test
    fun `a beam deeper than the concrete-only limit is not told the concrete carries the shear`() {
        // ECP 203 §6-1-2-2-4(د) limits the concrete-only case to a height of max(250 mm, b/2) on a rectangular
        // section. 900 mm against b 250 gives a limit of 250 mm, so this beam is outside it and the minimum-links
        // sentence would be a claim the clause does not support. fcu 30, b 250, d 830: the uncracked capacity is
        // 0.7155 x 250 x 830 / 1000 = 148.5 kN, and Vu 130 kN sits under it - which is exactly the case the old
        // branch called "minimum per code".
        val deep = beam.calculateShearReinforcement(
            fcu = 30.0, fy = 400.0, width = 250.0, effectiveDepth = 830.0,
            designShear = 130.0, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, totalDepthMm = 900.0
        )
        assertTrue(
            "the result must say the concrete-only case does not apply, in one line: ${deep.warnings}",
            deep.warnings.any { it == "Links designed, not minimum" }
        )
        assertTrue(
            "and must not claim the reinforcement is only the code minimum: ${deep.warnings}",
            deep.warnings.none { it == "Shear reinforcement at minimum per code" }
        )
        assertTrue(
            "the note must name the clause and the limit: ${deep.codeNotes}",
            deep.codeNotes.any { it.contains("6-1-2-2-4(د)") && it.contains("250") }
        )
        // The same beam inside the limit keeps the old sentence: 200 mm deep is under 250.
        val shallow = beam.calculateShearReinforcement(
            fcu = 30.0, fy = 400.0, width = 250.0, effectiveDepth = 180.0,
            designShear = 20.0, axialLoad = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, totalDepthMm = 200.0
        )
        assertTrue(
            "inside the limit the minimum-links sentence still applies: ${shallow.warnings}",
            shallow.warnings.any { it == "Shear reinforcement at minimum per code" }
        )
    }

    @Test
    fun `wide beam b450 gets 4 legs - b450 d700 Vu500 fy360`() {
        val r = shear(30.0, 360.0, 450.0, 700.0, 500.0)
        // §4-2-2-1-6(ب): b ≥ 400 → ≥ 4 legs
        assertEquals(4, r.numLegs)
        // excess = 500000 − 0.536656×450×700 = 330953.4 N
        // fyd = 360/1.15 = 313.043; req = 330953.4/(313.043×700)×1000 = 1510.30 mm²/m
        assertEquals(1510.30, r.requiredShearReinforcement, 0.5)
        // 4-leg Ø10 = 314.159 mm² → s = 208.0 → 200
        assertEquals(200.0, r.stirrupSpacing, 0.001)
        assertEquals(1570.796, r.providedShearReinforcement, 0.5)
    }

    @Test
    fun `fy600 capped at 420 for web steel`() {
        val r = shear(30.0, 600.0, 250.0, 550.0, 200.0)
        // fyd = 420/1.15 = 365.217; req = 126209.8/(365.217×550)×1000 = 628.32 mm²/m
        assertEquals(628.32, r.requiredShearReinforcement, 0.5)
    }

    @Test
    fun `mild steel 240 min ratio is 0_4 over fy not flat 0_15pct`() {
        val r = shear(30.0, 240.0, 250.0, 550.0, 90.0)
        // μ_min = max(0.4/240, 0.0015) = 0.0016667 → 416.67 mm²/m
        assertEquals(416.67, r.requiredShearReinforcement, 0.05)
    }

    @Test
    fun `q_umax absolute cap 4_4 MPa active at fcu60`() {
        val r = shear(60.0, 400.0, 250.0, 550.0, 600.0)
        // 0.70√(60/1.5) = 4.427 > 4.4 → max capacity = 4.4×250×550/1000 = 605.0 kN
        // utilization = 600/605 = 0.99174
        assertEquals(0.99174, r.utilizationRatio, 0.0005)
        assertTrue(r.isSafe)
    }
}
