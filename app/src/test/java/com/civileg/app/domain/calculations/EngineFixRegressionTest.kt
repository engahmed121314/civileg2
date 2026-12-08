package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.aci.ACIDoublyReinforcedBeam
import com.civileg.app.domain.calculations.ecp.ECPDoublyReinforcedBeam
import com.civileg.app.domain.calculations.sbc.SBCDoublyReinforcedBeam
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for calculation-engine fixes (2026-10-14 audit).
 * Locks in: column axial-strength inversion (α limit), doubly-reinforced
 * K-method balance (dynamic K_bal instead of hardcoded 0.194 / R-mixing).
 */
class EngineFixRegressionTest {

    // ── ACI column: axial inversion must divide Pu by (φ·α), not φ ──
    @Test
    fun `ACI column axial design meets demand when As above minimum`() {
        val col = ACIColumn()
        val fcu = 25.0
        val fy = 400.0
        val b = 400.0
        val d = 400.0
        val Ag = b * d
        // f'c as entered, the convention the engine uses. The demand below is built from it, so it moves with the
        // convention instead of quietly disagreeing with the engine: 2161.9 kN here (it was 1812.7 kN at f'c = 20).
        val fcPrime = fcu

        // Demand chosen so the exact required steel = 2000 mm² (> 1% Ag = 1600 mm²)
        val asTarget = 2000.0
        val puN = (asTarget * (fy - 0.85 * fcPrime) + 0.85 * fcPrime * Ag) * 0.65 * 0.80
        val axialLoad = puN / 1000.0

        val res = col.calculateReinforcement(
            fcu = fcu, fy = fy, width = b, depth = d,
            axialLoad = axialLoad, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertTrue(
            "Provided steel ${res.astProvided} mm² must cover target $asTarget mm²",
            res.astProvided >= asTarget
        )
        assertTrue("Design must be safe (util=${res.utilizationRatio})", res.isSafe)
    }

    // ── SBC doubly-reinforced: ACI-style limit (strain compatibility, eps_t = 0.005, phi 0.9), no ECP gammas ──
    @Test
    fun `SBC doubly reinforced kBal is the tension-controlled limit`() {
        // Hand check: f'c taken as entered; a/d = beta1 x 0.375 = 0.85 x 0.375 = 0.31875;
        // K = phi x 0.85 x (a/d)(1 - a/2d) = 0.9 x 0.85 x 0.31875 x 0.840625 = 0.2050 (independent of fcu and fy)
        // K_bal = R_max(f'c = 25, fy 360) / 25 = 5.125 / 25; it is a ratio on the entered strength, so removing the
        // 0.8 factor raises it by exactly 1/0.8: 0.1640 / 0.8 = 0.2050.
        val kBal = SBCDoublyReinforcedBeam().calculateKBal(25.0, 360.0)
        assertEquals(0.2050, kBal, 0.0005)
    }

    @Test
    fun `SBC doubly reinforced adds compression steel only when K exceeds kBal`() {
        val eng = SBCDoublyReinforcedBeam()

        val singly = eng.design(mu = 120.0, b = 300.0, h = 450.0, fcu = 25.0, fy = 360.0)
        assertFalse("K < K_bal must be singly reinforced", singly.needsCompressionSteel)
        assertEquals(0.0, singly.asCompression, 1e-9)

        val doubly = eng.design(mu = 230.0, b = 300.0, h = 450.0, fcu = 25.0, fy = 360.0)
        assertTrue("K > K_bal must need compression steel", doubly.needsCompressionSteel)
        assertTrue("Compression steel area must be positive", doubly.asCompression > 0.0)
        assertTrue("Total steel must exceed balanced portion",
            doubly.asRequired > doubly.asTensionFromConcrete)
        // Hand values (SBC 304-CR-2018 22.2, Table 21.2.2): f'c 20. BeamRowFit (25.2.1/25.2.2): the 7+ bars
        // of 20 mm needed do not fit one row in 300 mm (7 x 20 + 6 x 26.7 = 300 mm of bars
        // and gaps, plus sides), so the design settles at 8 tension bars in two rows of 4: centroid 82.5 mm
        // from the tension face, d = 450 - 82.5 = 367.5, d' = 58, c = 0.375 d = 137.8, a = 117.1,
        // phi Mn,max = 0.9 x 0.85 x 20 x 300 x 117.1 x (367.5 - 58.6) = 166.1 kN.m; at c = 137.8 the
        // compression steel does not yield: fs' = 600 x (137.8 - 58)/137.8 = 347.5 MPa, net = 330.5;
        // As' = (230 - 166.10)e6 / (0.9 x 330.5 x 309.5) = 694.1 mm2;
        // As1 = 0.85 x 20 x 300 x 117.1 / 360 = 1659.5 mm2; As = 1659.5 + 694.1 x 330.5/360 = 2296.7 mm2.
        assertEquals(6.941, doubly.asCompression, 0.03)
        assertEquals(16.595, doubly.asTensionFromConcrete, 0.03)
        assertEquals(22.967, doubly.asRequired, 0.05)
        // singly: Mu 120 -> a = 74.07 mm, As = 0.85 x 20 x 300 x 74.07 / 360 = 1049.3 mm2
        assertEquals(10.493, singly.asRequired, 0.02)
    }

    // ── ECP doubly-reinforced: K vs kBal decision (was R vs R_bal) ──
    @Test
    fun `ECP doubly reinforced does not over-trigger compression steel`() {
        val eng = ECPDoublyReinforcedBeam()

        // K_bal from ECP 203-2025 Table 4-1 at fy 360: c_max/d = 0.42 (the 400 row, the next higher grade; the print
        // prescribes no interpolation), a/d = 0.8 x 0.42 = 0.336, K_bal = (0.67/1.5) x 0.336 x (1 - 0.168) = 0.1249.
        // d = 500 - 50 - 10 = 440 (one row). mu = 170: K = 170e6 / (25 x 300 x 440^2) = 0.117 < 0.1305: singly.
        val singly = eng.design(mu = 170.0, b = 300.0, h = 500.0, fcu = 25.0, fy = 360.0)
        assertFalse("K=0.117 < K_bal=0.1305 must be singly reinforced", singly.needsCompressionSteel)

        val doubly = eng.design(mu = 300.0, b = 300.0, h = 500.0, fcu = 25.0, fy = 360.0)
        assertTrue("K=0.207 > K_bal=0.1305 must need compression steel", doubly.needsCompressionSteel)
    }

    // ── ACI doubly-reinforced: lever arm from stress block, sane capacity ──
    @Test
    fun `ACI doubly reinforced produces safe utilization`() {
        val eng = ACIDoublyReinforcedBeam()
        val res = eng.design(mu = 450.0, b = 300.0, h = 550.0, fcPrime = 25.0, fy = 420.0)
        assertTrue("mu > phiMn must need compression steel", res.needsCompressionSteel)
        assertTrue("Compression steel must be positive", res.asCompression > 0.0)
        assertTrue("Design should be safe (util=${res.utilizationRatio})", res.isSafe)
    }
}
