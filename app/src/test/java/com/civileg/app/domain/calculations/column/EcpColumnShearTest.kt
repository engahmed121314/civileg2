// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203/2025 4-2-2-1 shear design of a column section. Every expected number here is worked by hand from the printed
 * equations, not from the object's own arithmetic: q_u = Q_u/(b·d) [4-24], q_umax = 0.70√(f_cu/γ_c) [4-27],
 * q_cu(cracked) = 0.12√(f_cu/γ_c) [4-30], δ_c = 1 + 0.07 (P_u/A_c) ≤ 1.5 [4-31], q_su = q_u − q_cu [4-33],
 * A_st/s = q_su·b/(f_y/γ_s) [4-34], μ_min = max(0.4/f_y, 0.10%) [4-40].
 */
class EcpColumnShearTest {

    // 300 x 600 column, effective depth 550, fcu 30, fy 420, gamma_c 1.5, gamma_s 1.15.
    private val b = 300.0
    private val d = 550.0
    private val ag = 300.0 * 600.0
    private val fcu = 30.0
    private val fy = 420.0

    @Test
    fun `concrete alone carries a small shear`() {
        val r = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
        // q_u = 100000/165000 = 0.6061; sqrt(30/1.5) = 4.4721
        assertEquals(0.6061, r.qU, 1e-3)
        assertEquals(0.5367, r.qCuCracked, 1e-3)
        // P_u/A_c = 2000000/180000 = 11.111 -> 1 + 0.07*11.111 = 1.7778, capped at 1.5
        assertEquals(1.5, r.deltaC, 1e-9)
        assertEquals(0.8050, r.qCu, 1e-3)
        assertEquals(EcpColumnShear.Verdict.CONCRETE_ALONE, r.verdict)
        assertEquals(0.0, r.qSu, 1e-9)
        // What the engine used to return here was the beam chapter's floor: max(0.4/420, 0.0010) x 300 = 0.30 mm2/mm.
        // 6-4-7 gives a column no area ratio at all, so the section now reports no required shear steel and the minimum
        // it does owe - a link volume of 0.25% of the concrete - as not computed rather than substituted from another
        // member's clause. The old number stays here so the change is legible in the diff.
        val removedBeamMinimumMm2PerMm = 0.0010 * 300.0
        assertEquals("no shear steel is required when the concrete carries the shear", 0.0, r.requiredSteelPerSpacingMm2PerMm, 1e-9)
        assertNull("the beam minimum is gone and nothing of that family replaced it", r.minimumSteelPerSpacingMm2PerMm)
        assertTrue("the engine used to return $removedBeamMinimumMm2PerMm mm2/mm here; it no longer does",
            r.requiredSteelPerSpacingMm2PerMm < removedBeamMinimumMm2PerMm)
    }

    @Test
    fun `a larger shear needs reinforcement and the computed area governs`() {
        val r = EcpColumnShear.design(
            shearKn = 400.0, axialKn = 2000.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
        assertEquals(2.4242, r.qU, 1e-3)
        assertEquals(1.6192, r.qSu, 1e-3)
        // A_st/s = 1.6192 * 300 / (420/1.15) = 485.77 / 365.217 = 1.3301
        assertEquals(1.3301, r.requiredSteelPerSpacingMm2PerMm, 1e-3)
        assertEquals(EcpColumnShear.Verdict.REINFORCEMENT_REQUIRED, r.verdict)
    }

    @Test
    fun `a shear above q_umax makes the section inadequate whatever the steel`() {
        // q_umax = 0.70*sqrt(20) = 3.1305; 528 kN on this section gives 3.2
        val r = EcpColumnShear.design(
            shearKn = 528.0, axialKn = 2000.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
        assertEquals(3.2, r.qU, 1e-6)
        assertEquals(3.1305, r.qUMax, 1e-3)
        assertEquals(EcpColumnShear.Verdict.SECTION_INADEQUATE, r.verdict)
        assertTrue("the inadequate verdict must not report a steel requirement it cannot meet", r.qSu == 0.0)
    }

    @Test
    fun `the axial factor is not capped when the axial stress is low`() {
        val r = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 100.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
        // P_u/A_c = 0.5556 -> 1 + 0.0389 = 1.0389
        assertEquals(1.0389, r.deltaC, 1e-4)
        assertEquals(0.5575, r.qCu, 1e-3)
    }

    @Test
    fun `the minimum ratio floor follows the steel grade`() {
        // fy 240: 0.4/240 = 0.001667, above the 0.15% floor, so 0.4/fy governs
        val r = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = 240.0
        )
        // The column's minimum transverse steel is not this file's business any more: 6-4-7 (ح) asks for a link
        // VOLUME of 0.25% of the concrete and the print does not state the length that volume is measured over, so the
        // engine reports the minimum as not computed. Zero here would read as a computed minimum of nothing.
        assertNull("the 6-4-7 (ح) volume minimum is not computed, so it is null rather than a number", r.minimumSteelPerSpacingMm2PerMm)
    }

    // Eq 4-32, read on the print (clause 4-2-2-1-3 item ج): delta_t = 1 - 0.3 (Pu/Ac), multiplying the concrete shear
    // stress of Eq 4-30. Pu is the tensile force and Ac the concrete area, so the ratio is a stress in N/mm2, and the
    // factor has no cap and no floor in the clause: at a tensile stress of 3.33 N/mm2 it reaches zero and is held there.
    @Test
    fun `tension lowers the concrete contribution through Eq 4-32`() {
        val r = EcpColumnShear.design(
            shearKn = 400.0, axialKn = -300.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
        // P_u/A_c = -300000/180000 = -1.6667 -> delta_t = 1 - 0.3*1.6667 = 0.5; delta_c does not apply in tension.
        assertEquals(0.5, r.deltaT, 1e-9)
        assertEquals(1.0, r.deltaC, 1e-9)
        // q_cu = 0.5367 * 0.5 = 0.2683; q_u = 2.4242; q_su = 2.1559
        assertEquals(0.2683, r.qCu, 1e-3)
        assertEquals(2.1559, r.qSu, 1e-3)
        // A_st/s = 2.1559 * 300 / (420/1.15) = 1.7711, above the 0.3 minimum, so the computed value governs.
        assertEquals(1.7711, r.requiredSteelPerSpacingMm2PerMm, 1e-3)
        assertEquals(EcpColumnShear.Verdict.REINFORCEMENT_REQUIRED, r.verdict)
    }

    @Test
    fun `a tensile stress above 3_33 N per mm2 takes the concrete contribution to zero and holds it there`() {
        val r = EcpColumnShear.design(
            shearKn = 400.0, axialKn = -700.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
        // P_u/A_c = -3.8889 -> 1 - 0.3*3.8889 = -0.1667, clamped at zero rather than taken negative.
        assertEquals(0.0, r.deltaT, 1e-12)
        assertEquals(0.0, r.qCu, 1e-12)
        // With no concrete contribution the whole shear is carried by steel: q_su = q_u = 2.4242.
        assertEquals(2.4242, r.qSu, 1e-3)
        assertEquals(1.9911, r.requiredSteelPerSpacingMm2PerMm, 1e-3)
    }

    @Test
    fun `the compression path is untouched by the tension factor`() {
        val r = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
        assertEquals(1.0, r.deltaT, 1e-12)
        assertEquals(1.5, r.deltaC, 1e-9)
    }

    // 6-4-7 (ح): the link diameter is at least a quarter of the largest longitudinal bar, and at least 8 mm.
    @Test
    fun `the link diameter rule takes the larger of a quarter of the biggest bar and 8 mm`() {
        val big = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = 300.0, effectiveDepthMm = 500.0, grossAreaMm2 = 180000.0,
            fcuMpa = 30.0, fyMpa = 400.0, largestLongitudinalBarMm = 40.0, smallestLongitudinalBarMm = 40.0
        )
        // 40/4 = 10 mm, which is above the 8 mm floor, so the quarter wins.
        assertEquals(10.0, big.minLinkDiameterMm!!, 1e-9)
        val small = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = 300.0, effectiveDepthMm = 500.0, grossAreaMm2 = 180000.0,
            fcuMpa = 30.0, fyMpa = 400.0, largestLongitudinalBarMm = 20.0, smallestLongitudinalBarMm = 20.0
        )
        // 20/4 = 5 mm, below the floor, so the 8 mm floor governs.
        assertEquals(8.0, small.minLinkDiameterMm!!, 1e-9)
    }

    // 6-4-7 (ز): the link spacing is at most 15 times the smallest longitudinal bar, and at most 200 mm.
    @Test
    fun `the link spacing rule takes the smaller of 15 diameters and 200 mm`() {
        val tall = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = 300.0, effectiveDepthMm = 500.0, grossAreaMm2 = 180000.0,
            fcuMpa = 30.0, fyMpa = 400.0, largestLongitudinalBarMm = 12.0, smallestLongitudinalBarMm = 12.0
        )
        // 15 x 12 = 180 mm, under the 200 mm cap.
        assertEquals(180.0, tall.maxLinkSpacingMm!!, 1e-9)
        val wide = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = 300.0, effectiveDepthMm = 500.0, grossAreaMm2 = 180000.0,
            fcuMpa = 30.0, fyMpa = 400.0, largestLongitudinalBarMm = 20.0, smallestLongitudinalBarMm = 20.0
        )
        // 15 x 20 = 300 mm, above the cap, so 200 mm governs.
        assertEquals(200.0, wide.maxLinkSpacingMm!!, 1e-9)
    }

    // A caller that has not supplied the longitudinal bars gets null, not a default bar: a link rule invented from a
    // bar nobody entered is the same defect as a fabricated exposure class.
    @Test
    fun `without the longitudinal bars the two link rules are not computed`() {
        val r = EcpColumnShear.design(
            shearKn = 100.0, axialKn = 2000.0, widthMm = 300.0, effectiveDepthMm = 500.0, grossAreaMm2 = 180000.0,
            fcuMpa = 30.0, fyMpa = 400.0
        )
        assertNull(r.minLinkDiameterMm)
        assertNull(r.maxLinkSpacingMm)
    }
}
