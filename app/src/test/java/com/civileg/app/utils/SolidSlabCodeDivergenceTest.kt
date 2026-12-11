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
        // Both paths run SbcSolidSlab, so the main steel can differ only through the factored load:
        // ACI keeps 1.2D + 1.6L, the SBC pair is 1.4D + 1.7L, and the same panel needs more steel
        // under SBC. Equality to 1e-9 held only while both codes ran the reduced pair, so the old
        // assertion recorded the defect rather than the divergence it exists to guard.
        assertEquals(535.87, requiredSteel(aci), 0.05)
        assertEquals(606.58, requiredSteel(sbc), 0.05)
        assertTrue(
            "SBC needs more main steel than ACI: ${requiredSteel(sbc)} vs ${requiredSteel(aci)}",
            requiredSteel(sbc) > requiredSteel(aci)
        )
        // The label is carried once, inside the code-basis sentence that explains it. A standalone second copy used to
        // print the same sentence twice on the report, which read as two separate bases for one design.
        val explained = aci.suggestions.filter { it.contains("evaluated from the SBC 304-CR-18 text") }
        assertEquals("the ACI basis must be explained exactly once in the notes, got: $explained", 1, explained.size)
        assertTrue("the one copy must be the code-basis line that explains it, got: ${explained.first()}",
            explained.first().startsWith("Code basis:"))
        assertEquals("the standalone duplicate must be gone, got: ${aci.suggestions.filter { it.contains("ACI 318-14 evaluated from SBC 304-CR-18 text") }}",
            0, aci.suggestions.count { it.contains("ACI 318-14 evaluated from SBC 304-CR-18 text") })
        assertTrue("SBC must carry no ACI label at all, got: ${sbc.suggestions.filter { it.contains("evaluated from") }}",
            sbc.suggestions.none { it.contains("evaluated from SBC") })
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
        // ECP 203 3-2-1-1: Eq [3-1] 1.40D + 1.60L, and Eq [3-2] 1.50(D + L) only where the
        // live load is at most 75 per cent of the dead; this page designs on [3-1].
        // SBC 304-CR-18 Table 5.3.1: 1.4D + 1.7L. Footnote [1] permits the reduced
        // 1.2D + 1.6L pair only under an approved special inspection professional, which the page
        // does not ask for.
        // ACI 318 5.3.1: 1.2D + 1.6L.
        assertEquals("ECP", 1.4 * 6.0 + 1.6 * 3.0, twoWay(DesignCode.ECP).totalLoad, 1e-9)
        assertEquals("SBC", 1.4 * 6.0 + 1.7 * 3.0, twoWay(DesignCode.SBC).totalLoad, 1e-9)
        assertEquals("ACI", 1.2 * 6.0 + 1.6 * 3.0, twoWay(DesignCode.ACI).totalLoad, 1e-9)
    }

    @Test
    fun `two-way display moments follow each engine's own convention`() {
        // ECP: ratio = 1.25 -> ECP 203-2020 6-1-2-6-3 / Table 6-1 / Eq 6-8: alpha = 0.5*1.25 - 0.15 = 0.475, beta = 0.35/1.5625 = 0.224; simply supported span -> d = 8 (Eq 6-7a): short 0.475/8 = 0.059375, long 0.224/8 = 0.028.
        // SBC: Mx = wu lx^2/8 (strip, 8.2.1), My = 0.
        val wuEcp = 1.4 * 6.0 + 1.6 * 3.0
        val wuSbc = 1.4 * 6.0 + 1.7 * 3.0
        assertEquals("ECP Mx", 0.059375 * wuEcp * 16.0, twoWay(DesignCode.ECP).momentX, 1e-9)
        assertEquals("ECP My", 0.028 * wuEcp * 25.0, twoWay(DesignCode.ECP).momentY, 1e-9)
        assertEquals("SBC Mx", wuSbc * 16.0 / 8.0, twoWay(DesignCode.SBC).momentX, 1e-9)
        assertEquals("SBC My", 0.0, twoWay(DesignCode.SBC).momentY, 1e-9)
    }

    @Test
    fun `SBC two-way short strip steel matches the hand calculation`() {
        // wu = 1.4*6 + 1.7*3 = 13.5 kN/m2 (the SBC pair in CodeProvisions), Mx = 13.5*4^2/8 = 27 kN.m/m,
        // f'c = 24 (entered), d = 150 - 20 - 12/2 = 124 mm.
        // Rn = 27e6/(0.9*1000*124^2) = 1.9511, rho = 0.85*24/420*(1 - sqrt(1 - 2*1.9511/20.4)) = 0.004892,
        // As = 606.6 mm2/m (strain 0.0223 >= 0.005, phi 0.9).
        // As,min = 0.0018*1000*150 = 270 (Table 8.6.1.1) is below, so 606.6 governs. The old
        // expectation here was 535.87, which is the same formula at Mu = 24, i.e. the reduced pair.
        assertEquals(606.58, requiredSteel(twoWay(DesignCode.SBC)), 0.05)
    }

    @Test
    fun `deflection limits are code specific - ECP 2025 a-over-35 vs SBC span20`() {
        // ECP 203-2025 Eq 6-6a: simple edges, t,min = a/35 (short span 4 m)
        assertEquals("ECP a/35", 4000.0 / 35.0, twoWay(DesignCode.ECP).minThickness, 1e-9)
        assertEquals("SBC L/20", 200.0, twoWay(DesignCode.SBC).minThickness, 1e-9)
    }

    @Test
    fun `too-thin slab is never reported complete`() {
        // 4 m simply supported span: ECP 203-2025 needs >=114.3 mm (a/35): 100 mm FAILS.
        // SBC: Table 7.3.1.1 l/20 = 200 mm is an exemption from the deflection calculation (7.3.1.1), not a pass/fail limit,
        // so 100 mm is not a thickness failure and the deflection check stays NOT ASSESSED.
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
                if (code == DesignCode.ACI) {
                    // wu = 12.0, Mu = 24, d = 74: As = 996.0 mm2/m, which 12@100 (1131.0) covers, so every
                    // computed strength check passes and only the deflection check is missing.
                    assertEquals("$code assessment", CalculatorEngine.SlabAssessment.INCOMPLETE, r.assessment)
                } else {
                    // SBC at 100 mm: wu = 13.5, Mu = 27, d = 74, and the section needs As = 1207.4 mm2/m
                    // (phi 0.865 from a net tensile strain of 0.0046, above the 0.004 limit of 7.3.3.1, so
                    // the concrete section itself carries the moment). Twelve mm bars reach that area at
                    // 93.7 mm, below the 100 mm spacing floor in CalculatorEngine.designSlab, so the floor
                    // lifts them to 100 mm and 12@100 provides 1131.0 mm2/m, 6.3 per cent short.
                    // The FAIL that follows is the floor's, not the section's: 12@90 (1256.6) or 14@125
                    // (1231.5) both carry the moment and both clear every clear-spacing minimum. The
                    // spacing-floor row owns the remedy; when it lands this expectation becomes INCOMPLETE
                    // like ACI, which is what this panel reported while the SBC pair was 1.2D + 1.6L and
                    // the same section needed 996.0, covered by 12@100.
                    val flexure = r.safetyChecks.first { it.name.startsWith("Flexure (main)") }
                    assertFalse("$code: 12@100 does not carry Mu at 100 mm", flexure.isSafe)
                    assertEquals("$code required main steel", 1207.38, flexure.limit, 0.05)
                    assertTrue("$code provided main steel is below the required area", flexure.value < flexure.limit)
                    assertEquals("$code assessment", CalculatorEngine.SlabAssessment.FAIL, r.assessment)
                }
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
        assertEquals("SBC Mu = wu L^2/8", (1.4 * 6.0 + 1.7 * 3.0) * 9.0 / 8.0, sbc.momentX, 1e-9)
        // SBC transverse steel: As,min = 0.0018*1000*150 = 270 mm2/m (Table 7.6.1.1, fy 420) needs 12 mm at 113.1*1000/270 = 419 mm,
        // limited to min(4h, 300) = 300 mm (24.4.3.3)
        assertEquals("SBC secondary As,min", 270.0, sbc.safetyChecks.first { it.name.startsWith("Flexure (secondary)") }.limit, 1e-9)
        assertEquals("SBC secondary spacing", 300.0, sbc.reinforcementSecondary.spacing, 1e-9)
    }
}
