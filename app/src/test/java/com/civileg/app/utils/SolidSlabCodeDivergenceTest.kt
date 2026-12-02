package com.civileg.app.utils

import com.civileg.app.domain.calculations.utils.*
import com.civileg.app.domain.entities.*
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test
import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * Regression guard for CalculatorEngine.designSlab (solid panels): ECP, SBC 304-CR-2018, and the ACI NOT ASSESSED state.
 *
 * The old inline path applied ECP's 1.4D+1.6L factored load and an ECP-style 0.87·fy lever
 * arm to every code, so ACI and SBC returned ECP numbers byte-for-byte — the 2026-10 parity
 * probe found the solid slab to be one of only two elements that were identical for all three
 * codes. designSlab now delegates to CalculationFactory.getSlabDesign(code) (γs K-method with
 * fcu for ECP vs φ=0.9 Rn-ρ with 0.8·fcu for ACI/SBC, plus per-code ρmin, max bar spacing and
 * deflection limits) and only maps the engine result onto SlabResult.
 */
class SolidSlabCodeDivergenceTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** ECP, ACI (from SBC 304 text, labelled) and SBC. */
    private val designCodes = listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)

    /** Strength entered on the page: fcu for ECP, f'c (cylinder) for SBC and ACI. f'c 24 N/mm2 is used so the SBC hand values below hold. */
    private fun strength(code: DesignCode) = if (code == DesignCode.ECP) 30.0 else 24.0

    /** 4.0 x 5.0 m panel, two-way (ly/lx = 1.25 <= 2), 6+3 kN/m2, fy 420. */
    private fun twoWay(code: DesignCode, ts: Double = 150.0) = engine.designSlab(
        lx = 4.0, ly = 5.0, deadLoad = 6.0, liveLoad = 3.0,
        fcu = strength(code), fy = 420.0, ts = ts, preferredDiameter = 12,
        code = code, type = CalculatorEngine.SlabType.SOLID
    )

    /** 3.0 x 8.0 m strip, one-way (ly/lx = 2.67 > 2). */
    private fun oneWay(code: DesignCode) = engine.designSlab(
        lx = 3.0, ly = 8.0, deadLoad = 6.0, liveLoad = 3.0,
        fcu = strength(code), fy = 420.0, ts = 150.0, preferredDiameter = 12,
        code = code, type = CalculatorEngine.SlabType.SOLID
    )

    /** The code-required main steel (mm2/m) as reported by the "Flexure (main)" check row. */
    private fun requiredSteel(r: CalculatorEngine.SlabResult): Double =
        r.safetyChecks.first { it.name.startsWith("Flexure (main)") }.limit

    @Test
    fun `ACI is evaluated from the SBC text and carries the label`() {
        val aci = twoWay(DesignCode.ACI)
        val sbc = twoWay(DesignCode.SBC)
        assertEquals(requiredSteel(sbc), requiredSteel(aci), 1e-9)
        assertEquals("ACI 318-14 evaluated from SBC 304-CR-18 text", aci.suggestions.first())
        assertTrue(sbc.suggestions.none { it.startsWith("ACI 318-14 evaluated") })
    }

    @Test
    fun `every designed code returns a complete two-way result`() {
        for (code in designCodes) {
            val r = twoWay(code)
            assertEquals("code is echoed back", code, r.code)
            assertTrue("$code momentX finite and > 0", r.momentX.isFinite() && r.momentX > 0.0)
            // ECP: coefficient method has a long-direction moment. SBC: 8.2.1 strip design, short strips carry the full load, long direction As,min only (no moment designed).
            if (code == DesignCode.ECP) assertTrue("$code momentY finite and > 0 (two-way)", r.momentY.isFinite() && r.momentY > 0.0)
            else assertEquals("$code momentY = 0 (strip design)", 0.0, r.momentY, 0.0)
            assertTrue("$code totalLoad > 0", r.totalLoad > 0.0)
            assertTrue("$code minThickness > 0", r.minThickness > 0.0)
            assertTrue("$code main steel placed", r.reinforcementMain.spacing > 0.0)
            assertTrue("$code secondary steel placed", r.reinforcementSecondary.spacing > 0.0)
            assertEquals("preferred bar diameter kept for main steel", 12, r.reinforcementMain.diameter)
            assertEquals("preferred bar diameter kept for secondary steel", 12, r.reinforcementSecondary.diameter)
            assertTrue("$code concrete volume > 0", r.concreteVolume > 0.0)
            assertTrue("$code steel weight > 0", r.steelWeight > 0.0)
            assertTrue("$code utilization > 0", r.utilizationRatio > 0.0)
            assertTrue("$code has at least 4 safety checks", r.safetyChecks.size >= 4)
        }
    }

    @Test
    fun `factored panel load is code specific`() {
        // ECP 203 2-3-1: 1.4D + 1.6L | SBC 304 5.3: 1.2D + 1.6L
        assertEquals("ECP", 1.4 * 6.0 + 1.6 * 3.0, twoWay(DesignCode.ECP).totalLoad, 1e-9)
        assertEquals("SBC", 1.2 * 6.0 + 1.6 * 3.0, twoWay(DesignCode.SBC).totalLoad, 1e-9)
        assertEquals("ACI", 1.2 * 6.0 + 1.6 * 3.0, twoWay(DesignCode.ACI).totalLoad, 1e-9)
    }

    @Test
    fun `two-way display moments follow each engine's own convention`() {
        // ECP: ratio = 1.25 -> ECP 203-2020 6-1-2-6-3 / Table 6-1 / Eq 6-8: alpha = 0.5*1.25 - 0.15 = 0.475, beta = 0.35/1.5625 = 0.224; simply supported span -> d = 8 (Eq 6-7a): short 0.475/8 = 0.059375, long 0.224/8 = 0.028.
        // SBC: Mx = wu lx^2/8 (strip, 8.2.1), My = 0.
        val wuEcp = 1.4 * 6.0 + 1.6 * 3.0
        val wuSbc = 1.2 * 6.0 + 1.6 * 3.0
        assertEquals("ECP Mx", 0.059375 * wuEcp * 16.0, twoWay(DesignCode.ECP).momentX, 1e-9)
        assertEquals("ECP My", 0.028 * wuEcp * 25.0, twoWay(DesignCode.ECP).momentY, 1e-9)
        assertEquals("SBC Mx", wuSbc * 16.0 / 8.0, twoWay(DesignCode.SBC).momentX, 1e-9)
        assertEquals("SBC My", 0.0, twoWay(DesignCode.SBC).momentY, 1e-9)
    }

    @Test
    fun `SBC two-way short strip steel matches the hand calculation`() {
        // wu = 1.2*6 + 1.6*3 = 12.0 kN/m2, Mx = 12*4^2/8 = 24 kN.m/m, f'c = 24 (entered), d = 150 - 20 - 12/2 = 124 mm.
        // Rn = 24e6/(0.9*1000*124^2) = 1.7344, rho = 0.85*24/420*(1 - sqrt(1 - 2*1.7344/20.4)) = 0.004321, As = 535.9 mm2/m (strain 0.0257 >= 0.005, phi 0.9).
        // As,min = 0.0018*1000*150 = 270 (Table 8.6.1.1) is below, so 535.9 governs.
        assertEquals(535.87, requiredSteel(twoWay(DesignCode.SBC)), 0.05)
    }

    @Test
<<<<<<< HEAD
    fun `deflection limits are code specific - ECP 2025 a-over-35 vs SBC span20`() {
        // ECP 203-2025 Eq 6-6a: simple edges, t,min = a/35 (short span 4 m)
=======
    fun `SBC and ACI share the ACI 318-14 minimum steel table`() {
        // SBC 304-CR-18 adopted ACI 318-14: Table 7.6.1.1 (SBC) is the ACI 318-14
        // Table 9.6.1.1 text, so both codes demand the SAME minimum steel (C-4/C-8;
        // the old premise "SBC 304 §8.4: 0.25√fc'/fy" was the pre-fix wrong value).
        // The divergence that remains real is ECP vs the ACI-format codes.
        val aci = twoWay(DesignCode.ACI)
        val sbc = twoWay(DesignCode.SBC)
        assertEquals("SBC and ACI min steel come from the same table",
            requiredSteel(aci), requiredSteel(sbc), 1e-9)
    }

    @Test
    fun `deflection limits are code specific - ECP 2025 a-over-35 vs ACI-SBC span20`() {
        // ECP 203-2025 Eq 6-6a (p.6-7): simple edges, t,min = a/35 (short span 4 m)
>>>>>>> origin/master
        assertEquals("ECP a/35", 4000.0 / 35.0, twoWay(DesignCode.ECP).minThickness, 1e-9)
        assertEquals("SBC L/20", 200.0, twoWay(DesignCode.SBC).minThickness, 1e-9)
    }

    @Test
    fun `too-thin slab is never reported complete`() {
        // 4 m simply supported span: ECP 203-2025 needs >=114.3 mm (a/35): 100 mm FAILS.
        // SBC: Table 7.3.1.1 l/20 = 200 mm is an exemption from the deflection calculation (7.3.1.1), not a pass/fail limit,
        // so 100 mm is not a numeric failure (strength: d = 74, As = 996 mm2/m, strain 0.0062, phi Vc = 46.2 kN/m vs Vu = 24) but the result is INCOMPLETE (deflection NOT ASSESSED).
        for (code in designCodes) {
            val r = twoWay(code, ts = 100.0)
            assertFalse("$code: a 100 mm slab over 4 m is never a complete verdict", r.verdictComplete)
            if (code == DesignCode.ECP) {
                assertFalse("$code: 100 mm over a 4 m span is below the code minimum", r.isSafe)
                val thickness = r.safetyChecks.first { it.name.contains("Thickness", ignoreCase = true) }
                assertFalse("$code min-thickness row must be flagged", thickness.isSafe)
                assertEquals("$code reported thickness", 100.0, thickness.value, 1e-9)
                assertTrue("$code required thickness", thickness.limit >= 114.0)
            } else {
                val defl = r.safetyChecks.first { it.name.startsWith("Deflection") }
                assertTrue("$code deflection NOT ASSESSED", defl.notAssessed)
                assertEquals("$code assessment", CalculatorEngine.SlabAssessment.INCOMPLETE, r.assessment)
            }
        }
    }

    @Test
    fun `adequately thick two-way slab passes every computed check`() {
        for (code in designCodes) {
            val r = twoWay(code, ts = 250.0)
            if (code == DesignCode.ECP) {
                val thickness = r.safetyChecks.first { it.name.contains("Thickness", ignoreCase = true) }
                assertTrue("$code: 250 mm above the minimum", thickness.isSafe)
            }
            assertTrue("$code 250 mm panel must pass every computed check", r.isSafe)
        }
    }

    @Test
    fun `one-way strip uses L over 8 and code specific temperature steel`() {
        val ecp = oneWay(DesignCode.ECP)
        val sbc = oneWay(DesignCode.SBC)
        assertEquals("one-way strip has no long-span moment", 0.0, ecp.momentY, 0.0)
        assertEquals("ECP Mu = wu L^2/8", (1.4 * 6.0 + 1.6 * 3.0) * 9.0 / 8.0, ecp.momentX, 1e-9)
        assertEquals("SBC Mu = wu L^2/8", (1.2 * 6.0 + 1.6 * 3.0) * 9.0 / 8.0, sbc.momentX, 1e-9)
        // SBC transverse steel: As,min = 0.0018*1000*150 = 270 mm2/m (Table 7.6.1.1, fy 420) needs 12 mm at 113.1*1000/270 = 419 mm,
        // limited to min(4h, 300) = 300 mm (24.4.3.3)
        assertEquals("SBC secondary As,min", 270.0, sbc.safetyChecks.first { it.name.startsWith("Flexure (secondary)") }.limit, 1e-9)
        assertEquals("SBC secondary spacing", 300.0, sbc.reinforcementSecondary.spacing, 1e-9)
    }
}
