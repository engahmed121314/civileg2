package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.calculations.base.FootingDirection
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ACIFooting — ACI 318-19 footing design engine.
 * Covers: isolated footing, punching shear, reinforcement, combined footing,
 * InputGuard validation, edge cases, and safety checks.
 */
class ACIFootingTest {

    private lateinit var footing: ACIFooting

    @Before
    fun setup() {
        footing = ACIFooting()
    }

    companion object {
        private const val FCU = 25.0        // MPa
        private const val FY = 400.0        // MPa
        private const val COL_W = 300.0     // mm
        private const val COL_D = 300.0     // mm
        private const val AXIAL = 800.0     // kN
        private const val SBC = 200.0       // kPa
        private const val FOOTING_D = 500.0 // mm
    }

    // ══════════════════════════════════════════════════════════════════════
    // 2. Isolated Footing — happy path
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun designIsolatedFooting_validInputs_producesResult() {
        val result = footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            AXIAL / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        // ACIFooting.kt:52-57, 70-77, 93-96, 185-189: use the supplied service load 800/1.4 = 571.429 kN.
        // Net bearing = 200 - 25 x 0.5 = 187.5 kPa (above the 160 kPa floor); A_req = 3.047619 m2.
        // A square column gives aspect ratio 1: sqrt(A_req) = 1.74574 m, rounded UP to 1750 mm.
        // This method reports the supplied 500 mm thickness; it does not size it.
        assertEquals("width in mm", 1750.0, result.requiredWidth, 1e-6)
        assertEquals("length in mm", 1750.0, result.requiredLength, 1e-6)
        assertEquals("supplied thickness in mm", 500.0, result.requiredThickness, 1e-6)
    }

    @Test
    fun designIsolatedFooting_usesServiceLoadForBearing() {
        val result = footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            AXIAL / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        // ACIFooting.kt:96-109: q = 571.429 / (1.75 x 1.75) = 186.588921 kPa, not 800 / A.
        assertEquals("service bearing pressure in kPa", 186.589, result.soilPressure, 0.001)
        assertEquals("maximum pressure equals average for concentric load", 186.589, result.maxSoilPressure, 0.001)
    }

    @Test
    fun designIsolatedFooting_validInputs_footingLargerThanColumn() {
        val result = footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            AXIAL / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        assertTrue("Footing width must exceed column width",
            result.requiredWidth > COL_W)
        assertTrue("Footing length must exceed column depth",
            result.requiredLength > COL_D)
    }

    @Test
    fun designIsolatedFooting_higherLoad_largerFooting() {
        val resultLow = footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, 500.0, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            500.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        val resultHigh = footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, 2000.0, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            2000.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        val areaLow = resultLow.requiredWidth * resultLow.requiredLength
        val areaHigh = resultHigh.requiredWidth * resultHigh.requiredLength
        assertTrue("Higher load should require larger footing area", areaHigh > areaLow)
    }

    @Test
    fun designIsolatedFooting_reinforcementProvided() {
        val result = footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            AXIAL / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        // ACIFooting.kt:119-128, 153-158, 273, 293-343: q_u = 800/1.75^2; d = 500-75-10 = 415 mm.
        // The cantilever projects (1.75-0.30)/2 = 0.725 m: Mu = q_u x 0.725^2/2 = 68.653 kN.m/m.
        // Rn-rho with f'c = 20 MPa and phi = 0.90 gives 465.7 mm2/m; 0.002 x 1000 x 500 = 1000 governs.
        // D12 needs 9 bars, floor(1000/9) = 111 mm pitch, ceil(1000/111) = 10 bars, 1130.973 mm2/m.
        assertEquals("required steel in mm2/m", 1000.0, result.reinforcement.astRequired, 0.01)
        assertEquals("provided steel in mm2/m", 1130.973, result.reinforcement.astProvided, 0.01)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 3. Isolated Footing — InputGuard
    // ══════════════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun designIsolatedFooting_negativeFcu_throwsException() {
        footing.designIsolatedFooting(
            -25.0, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints()
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun designIsolatedFooting_zeroFy_throwsException() {
        footing.designIsolatedFooting(
            FCU, 0.0, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints()
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun designIsolatedFooting_zeroColumnWidth_throwsException() {
        footing.designIsolatedFooting(
            FCU, FY, 0.0, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints()
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun designIsolatedFooting_zeroSBC_throwsException() {
        footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, 0.0, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints()
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun designIsolatedFooting_zeroFootingDepth_throwsException() {
        footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, 0.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints()
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 4. Punching Shear
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun checkPunchingShear_validInputs_producesResult() {
        val result = footing.checkPunchingShear(
            FCU, COL_W, COL_D, 440.0, 500.0, LoadCombination.DEAD_LIVE
        )
        // Same section as the existing two punching verdict vectors below: b0 = 2960 mm and phiVn = 1441.6 kN.
        // Only the force changes; 500/1441.566 = 0.346845.
        assertEquals(2960.0, result.criticalPerimeter, 1e-6)
        assertEquals(1441.6, result.shearCapacity, 0.5)
        assertEquals(500.0, result.appliedShear, 1e-9)
        assertEquals(0.346845, result.utilizationRatio, 0.00001)
    }

    @Test
    fun checkPunchingShear_lowForce_isSafe() {
        val result = footing.checkPunchingShear(
            FCU, COL_W, COL_D, 440.0, 100.0, LoadCombination.DEAD_LIVE
        )
        // Hand check from the engine's own formula, ACI 22.6.5.2, f'c = 0.8 x 25 = 20 MPa,
        // b0 = 2(300 + 300) + 4 x 440 = 2960 mm, beta = 1:
        //   vc1 = 0.33 sqrt(20) = 1.4758, vc2 = 0.17 (1 + 2) sqrt(20) = 2.2808,
        //   vc3 = 0.083 (2 + 40 x 440 / 2960) sqrt(20) = 2.9495, so vn = 1.4758 MPa and
        //   phi Vn = 0.75 x 1.4758 x 2960 x 440 / 1000 = 1441.6 kN.
        // The capacity is pinned, not only the verdict: a capacity a thousand times too large still
        // makes this case safe, so "isSafe" alone cannot tell a right capacity from a wrong one.
        assertEquals(2960.0, result.criticalPerimeter, 1e-6)
        assertEquals(1441.6, result.shearCapacity, 0.5)
        assertEquals(100.0, result.appliedShear, 1e-9)
        assertEquals(0.0694, result.utilizationRatio, 1e-3)
        assertTrue("100 kN against 1441.6 kN must be safe", result.isSafe)
    }

    @Test
    fun checkPunchingShear_highForce_isUnsafeAtTheSameCapacity() {
        val result = footing.checkPunchingShear(
            FCU, COL_W, COL_D, 440.0, 5000.0, LoadCombination.DEAD_LIVE
        )
        // The same section and the same capacity as the low-force case: only the demand moves, so the
        // pair pins the capacity from both sides. 5000 / 1441.6 = 3.468. A capacity a thousand times
        // too small would still make this case unsafe, which is why the number is asserted here too.
        assertEquals(1441.6, result.shearCapacity, 0.5)
        assertEquals(5000.0, result.appliedShear, 1e-9)
        assertEquals(3.468, result.utilizationRatio, 1e-3)
        assertFalse("5000 kN against 1441.6 kN must be unsafe", result.isSafe)
    }

    @Test
    fun checkPunchingShear_largerDepth_higherCapacity() {
        val resultShallow = footing.checkPunchingShear(
            FCU, COL_W, COL_D, 300.0, 500.0, LoadCombination.DEAD_LIVE
        )
        val resultDeep = footing.checkPunchingShear(
            FCU, COL_W, COL_D, 500.0, 500.0, LoadCombination.DEAD_LIVE
        )
        assertTrue("Deeper effective depth should have higher punching capacity",
            resultDeep.shearCapacity > resultShallow.shearCapacity)
    }

    @Test(expected = IllegalArgumentException::class)
    fun checkPunchingShear_zeroFcu_throwsException() {
        footing.checkPunchingShear(0.0, COL_W, COL_D, 440.0, 500.0, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun checkPunchingShear_zeroColumnWidth_throwsException() {
        footing.checkPunchingShear(FCU, 0.0, COL_D, 440.0, 500.0, LoadCombination.DEAD_LIVE)
    }

    @Test(expected = IllegalArgumentException::class)
    fun checkPunchingShear_zeroEffectiveDepth_throwsException() {
        footing.checkPunchingShear(FCU, COL_W, COL_D, 0.0, 500.0, LoadCombination.DEAD_LIVE)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 5. Footing Reinforcement
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun calculateFootingReinforcement_validInputs_producesResult() {
        val result = footing.calculateFootingReinforcement(
            FCU, FY, 2000.0, 2000.0, 440.0, 100.0, FootingDirection.SHORT
        )
        // ACIFooting.kt:244-255, 293-343: the interface has no gross thickness and uses h = d = 440 mm.
        // For Mu = 100 kN.m/m, the Rn-rho solution needs 642.3 mm2/m. The minimum is 0.002 x 1000 x 440 = 880.
        // Eight D12 bars at 125 mm provide 8 x pi x 12^2/4 = 904.779 mm2/m.
        assertEquals("required steel in mm2/m", 880.0, result.astRequired, 0.01)
        assertEquals("provided steel in mm2/m", 904.779, result.astProvided, 0.01)
    }

    @Test
    fun calculateFootingReinforcement_largerMoment_moreReinforcement() {
        val resultLow = footing.calculateFootingReinforcement(
            FCU, FY, 2000.0, 2000.0, 440.0, 50.0, FootingDirection.SHORT
        )
        val resultHigh = footing.calculateFootingReinforcement(
            FCU, FY, 2000.0, 2000.0, 440.0, 1200.0, FootingDirection.SHORT
        )
        assertTrue("Higher moment should require more reinforcement",
            resultHigh.astRequired > resultLow.astRequired)
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateFootingReinforcement_zeroFcu_throwsException() {
        footing.calculateFootingReinforcement(
            0.0, FY, 2000.0, 2000.0, 440.0, 100.0, FootingDirection.SHORT
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun calculateFootingReinforcement_zeroEffectiveDepth_throwsException() {
        footing.calculateFootingReinforcement(
            FCU, FY, 2000.0, 2000.0, 0.0, 100.0, FootingDirection.SHORT
        )
    }

    /**
     * Golden vector (square, no moment): hand-computed per CLAUSE_LOG A-02/A-03/
     * A-05/F-01. P = 1500 kN factored, 400×400 column, qa = 200 kPa, h = 600 mm
     * (d = 515), DEAD_LIVE (factor 1.4): P_serv = 1071.43, netSBC = 185,
     * A = 5.79 m² → B = L = 2450 mm, q = 178.50 kPa, qf = 249.90,
     * Mu = 321.62 kN·m (131.27 kN·m/m) → strength 719.9 < min →
     * As = 0.0020×1000×600 = 1200 mm²/m; Vu = 469.9 ≤ φVc = 719.4 kN;
     * punching φVn = 2086.3 kN.
     */
    @Test
    fun designIsolatedFooting_goldenVector_squareNoMoment() {
        val result = footing.designIsolatedFooting(
            25.0, 400.0, 400.0, 400.0, 1500.0, 0.0, 0.0, 200.0, 600.0,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            1500.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        assertEquals(2450.0, result.requiredWidth, 1.0)
        assertEquals(2450.0, result.requiredLength, 1.0)
        assertEquals(178.50, result.soilPressure, 0.01)
        assertEquals(1200.0, result.reinforcement.astRequired, 0.5)
        assertEquals(2086.3, result.punchingShearCheck.shearCapacity, 1.0)
        assertTrue(result.punchingShearCheck.isSafe)
        assertTrue(result.isSafe)
    }

    // ══════════════════════════════════════════════════════════════════════
    // 6. Combined Footing
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun designCombinedFooting_validInputs_producesResult() {
        val result = footing.designCombinedFooting(
            FCU, FY, 600.0, 400.0, 4000.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, COL_W, COL_D, col2Width = 400.0, col2Depth = 400.0
        )
        // ACIFooting.kt:390-413: the working loads total (600+400)/1.4 = 714.286 kN.
        // The resultant is 400/1000 x 4000 = 1600 mm from column 1. The overhangs are 300/350 mm (300/400 mm columns).
        // L = 2 x max(1600+300, 4000-1600+350) = 5500 mm; the lighter column governs the length.
        // A_req = 714.286/200 = 3.571429 m2; B = 649.35 mm before rounding up to 650 mm.
        // q = 714.286/(5.5 x 0.65) = 199.800200 kPa.
        assertEquals("length including both columns, mm", 5500.0, result.requiredLength, 1e-6)
        assertEquals("width rounded up to 50 mm", 650.0, result.requiredWidth, 1e-6)
        assertEquals("service bearing pressure in kPa", 199.800, result.soilPressure, 0.001)
    }

    /**
     * Golden vector A (symmetric): hand-computed per CLAUSE_LOG A-05/CF batch.
     * P1 = P2 = 1400 kN factored, S = 3 m, qa = 200 kPa, h = 700 mm (d = 615),
     * 400×400 columns, DEAD_LIVE (factor 1.4) → P_work = 1000 kN each,
     * xR = 1500 mm, L = 3700 mm, B = 2750 mm, q = 196.56 kPa,
     * w = 756.757 kN/m, M+ = 805.00 kN·m at ξ* = 1.85 m, M− = −8.51 kN·m.
     */
    @Test
    fun designCombinedFooting_goldenVector_symmetric() {
        val result = footing.designCombinedFooting(
            30.0, 400.0, 1400.0, 1400.0, 3000.0, 200.0, 700.0,
            LoadCombination.DEAD_LIVE, 400.0, 400.0, 400.0, 400.0
        )
        assertEquals(3700.0, result.requiredLength, 1.0)
        assertEquals(2750.0, result.requiredWidth, 1.0)
        assertEquals(196.56, result.soilPressure, 0.01)
        assertEquals(result.soilPressure, result.maxSoilPressure, 1e-9)
        // Bottom steel: strength needs 1351 mm²/m but Table 7.6.1.1 min governs:
        // As,min = 0.0020 × 1000 × 700 = 1400 mm²/m
        assertEquals(1400.0, result.reinforcement.astRequired, 0.5)
        // Hogging exists (overhang cantilever) → top steel at the minimum
        assertNotNull(result.topReinforcement)
        assertEquals(1400.0, result.topReinforcement!!.astRequired, 0.5)
        // Two transverse strips, strength-governed: ρ = 0.002610 → 1604.9 mm²/m
        assertEquals(2, result.transverseReinforcement.size)
        assertEquals(1604.9, result.transverseReinforcement[0].astRequired, 1.0)
        assertEquals(1604.9, result.transverseReinforcement[1].astRequired, 1.0)
        // One-way shear: Vu = 518.4 kN ≤ φVc = 1056.4 kN; punching φVn = 3027.5 kN
        assertTrue(result.punchingShearCheck.isSafe)
        assertEquals(3027.5, result.punchingShearCheck.shearCapacity, 1.0)
        assertTrue(result.isSafe)
    }

    /**
     * Golden vector B (unequal loads, P1 ≫ P2): exercises CF-05 — the footing
     * must extend past the lightly loaded column. Hand-computed: xR = 1117.2 mm,
     * L = 2·max(xR + s1, S − xR + s2) = 5665.5 mm, B = 2450 mm,
     * w = 511.87 kN/m, M+ = 476.22 kN·m at ξ* = 3.907 m, M− = −549.68 kN·m at
     * column 1 left face, Vu_max = 627.9 kN ≤ φVc = 998.8 kN.
     */
    @Test
    fun designCombinedFooting_goldenVector_unequalLoads() {
        val result = footing.designCombinedFooting(
            25.0, 400.0, 2000.0, 900.0, 3600.0, 150.0, 800.0,
            LoadCombination.DEAD_LIVE, 500.0, 500.0, 400.0, 400.0
        )
        assertEquals(5665.5, result.requiredLength, 0.5)
        assertEquals(2450.0, result.requiredWidth, 1.0)
        assertEquals(149.23, result.soilPressure, 0.01)
        // Both bottom and top land on Table 7.6.1.1 min: 0.0020 × 1000 × 800
        assertEquals(1600.0, result.reinforcement.astRequired, 0.5)
        assertNotNull(result.topReinforcement)
        assertEquals(1600.0, result.topReinforcement!!.astRequired, 0.5)
        assertEquals(2, result.transverseReinforcement.size)
        assertTrue(result.isSafe)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designCombinedFooting_zeroDistance_throwsException() {
        footing.designCombinedFooting(
            FCU, FY, 600.0, 400.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, COL_W, COL_D
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun designCombinedFooting_zeroSBC_throwsException() {
        footing.designCombinedFooting(
            FCU, FY, 600.0, 400.0, 4000.0, 0.0, FOOTING_D,
            LoadCombination.DEAD_LIVE, COL_W, COL_D
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 7. Raft Foundation
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun designRaftFoundation_validInputs_producesResult() {
        val result = footing.designRaftFoundation(
            FCU, FY, 5000.0, 50.0, Pair(100.0, 100.0), SBC, 600.0
        )
        // ACIFooting.kt:545-556, 569-576: q = 5000/50 = 100 kPa. Square-equivalent side = sqrt(50) m.
        // The simplified mat check only sizes minimum steel: 0.002 x 1000 x 600 = 1200 mm2/m (:314-319).
        assertEquals("bearing pressure in kPa", 100.0, result.soilPressure, 1e-6)
        assertEquals("square-equivalent width in mm", 7071.068, result.requiredWidth, 0.001)
        assertEquals("square-equivalent length in mm", 7071.068, result.requiredLength, 0.001)
        assertEquals("minimum mat steel in mm2/m", 1200.0, result.reinforcement.astRequired, 0.01)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designRaftFoundation_zeroTotalArea_throwsException() {
        footing.designRaftFoundation(
            FCU, FY, 5000.0, 0.0, Pair(100.0, 100.0), SBC, 600.0
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun designRaftFoundation_zeroSBC_throwsException() {
        footing.designRaftFoundation(
            FCU, FY, 5000.0, 50.0, Pair(100.0, 100.0), 0.0, 600.0
        )
    }

    // ══════════════════════════════════════════════════════════════════════
    // 9. Code limits
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun minFootingThickness_is300mm() {
        assertEquals(300.0, footing.getMinFootingThickness(), 1e-6)
    }

    @Test
    fun minCover_is75mm() {
        assertEquals(75.0, footing.getMinCover(), 1e-6)
    }

    @Test
    fun punchingShearCapacity_convertsNewtonsToKilonewtons() {
        val cap = footing.getPunchingShearCapacity(FCU, 3000.0, 440.0)
        // ACIFooting.kt:586-591, direct helper: 0.75 x 0.33 x sqrt(0.8 x 25) x 3000 x 440 / 1000.
        assertEquals("punching capacity in kN", 1461.047, cap, 0.001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun punchingShearCapacity_zeroPerimeter_throwsException() {
        footing.getPunchingShearCapacity(FCU, 0.0, 440.0)
    }
}
