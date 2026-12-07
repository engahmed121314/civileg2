package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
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
        // 0.4/420 = 0.000952, below the 0.10% floor, so the floor governs: 0.0010 * 300 = 0.3 mm²/mm
        assertEquals(0.3, r.requiredSteelPerSpacingMm2PerMm, 1e-6)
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
        assertEquals(0.4 / 240.0 * 300.0, r.minimumSteelPerSpacingMm2PerMm, 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a tension axial force is refused rather than designed as compression`() {
        EcpColumnShear.design(
            shearKn = 100.0, axialKn = -10.0, widthMm = b, effectiveDepthMm = d, grossAreaMm2 = ag, fcuMpa = fcu, fyMpa = fy
        )
    }
}
