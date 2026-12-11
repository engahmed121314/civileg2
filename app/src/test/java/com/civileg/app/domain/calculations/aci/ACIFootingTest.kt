package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.calculations.base.FootingDesign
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
    // 1. Instance & interface
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun aciFootingInstanceCreatedSuccessfully() {
        assertNotNull(footing)
    }

    @Test
    fun aciFootingImplementsFootingDesign() {
        assertTrue(footing is FootingDesign)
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
        assertNotNull(result)
        assertTrue("Width must be positive", result.requiredWidth > 0)
        assertTrue("Length must be positive", result.requiredLength > 0)
        assertTrue("Thickness must be positive", result.requiredThickness > 0)
    }

    @Test
    fun designIsolatedFooting_validInputs_soilPressurePositive() {
        val result = footing.designIsolatedFooting(
            FCU, FY, COL_W, COL_D, AXIAL, 0.0, 0.0, SBC, FOOTING_D,
            LoadCombination.DEAD_LIVE, BoundaryConstraints(),
            AXIAL / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ACI)
        )
        assertTrue("Soil pressure must be positive", result.soilPressure > 0)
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
        assertTrue("Required reinforcement must be positive",
            result.reinforcement.astRequired > 0)
        assertTrue("Provided reinforcement must be positive",
            result.reinforcement.astProvided > 0)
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
        assertNotNull(result)
        assertTrue("Shear capacity must be positive", result.shearCapacity > 0)
    }

    @Test
    fun checkPunchingShear_lowForce_isSafe() {
        val result = footing.checkPunchingShear(
            FCU, COL_W, COL_D, 440.0, 100.0, LoadCombination.DEAD_LIVE
        )
        // Hand check from the engine's own formula, ACI 22.6.5.2, f'c = 25 MPa,
        // b0 = 2(300 + 300) + 4 x 440 = 2960 mm, beta = 1:
        //   f'c = 25, the strength entered and used as entered (it was read as 0.8 x 25 = 20 before):
        //   vc1 = 0.33 sqrt(25) = 1.6500, vc2 = 0.17 (1 + 2) sqrt(25) = 2.5500,
        //   vc3 = 0.083 (2 + 40 x 440 / 2960) sqrt(25) = 3.2982, so vn = 1.6500 MPa and
        //   every capacity rises by 1/sqrt(0.8) = 1.1180 over the 1441.6 kN it was before.
        //   phi Vn = 0.75 x 1.6500 x 2960 x 440 / 1000 = 1611.7 kN.
        // The capacity is pinned, not only the verdict: a capacity a thousand times too large still
        // makes this case safe, so "isSafe" alone cannot tell a right capacity from a wrong one.
        assertEquals(2960.0, result.criticalPerimeter, 1e-6)
        assertEquals(1611.7, result.shearCapacity, 0.5)
        assertEquals(100.0, result.appliedShear, 1e-9)
        assertEquals(0.0621, result.utilizationRatio, 1e-3)
        assertTrue("100 kN against 1611.7 kN must be safe", result.isSafe)
    }

    @Test
    fun checkPunchingShear_highForce_isUnsafeAtTheSameCapacity() {
        val result = footing.checkPunchingShear(
            FCU, COL_W, COL_D, 440.0, 5000.0, LoadCombination.DEAD_LIVE
        )
        // The same section and the same capacity as the low-force case: only the demand moves, so the
        // pair pins the capacity from both sides. 5000 / 1611.7 = 3.102. A capacity a thousand times
        // too small would still make this case unsafe, which is why the number is asserted here too.
        assertEquals(1611.7, result.shearCapacity, 0.5)
        assertEquals(5000.0, result.appliedShear, 1e-9)
        assertEquals(3.102, result.utilizationRatio, 1e-3)
        assertFalse("5000 kN against 1611.7 kN must be unsafe", result.isSafe)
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
        assertNotNull(result)
        assertTrue("Required As must be positive", result.astRequired > 0)
        assertTrue("Provided As must be positive", result.astProvided > 0)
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
     * As = 0.0020×1000×600 = 1200 mm²/m; Vu = 469.9 ≤ φVc = 804.3 kN;
     * punching φVn = 2332.6 kN (both at f'c = 25 MPa, the strength the page asks for
     * under ACI and uses as entered: b0 = 2(400+400) + 4×515 = 3660 mm, vc1 = 0.33√25
     * = 1.650 governs against vc2 = 2.550 and vc3 = 3.166, φVn = 0.75 × 1.650 × 3660 ×
     * 515/1000. On the old 0.8×25 = 20 MPa basis the same section gave 2086.3 kN.)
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
        assertEquals(2332.6, result.punchingShearCheck.shearCapacity, 1.0)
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
            LoadCombination.DEAD_LIVE, COL_W, COL_D
        )
        assertNotNull(result)
        assertTrue("Width must be positive", result.requiredWidth > 0)
        assertTrue("Length must be positive", result.requiredLength > 0)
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
        // Two transverse strips, strength-governed. The strip is steel-governed, so the concrete
        // strength moves it only slightly: at f'c = 30 the same moment needs 1596.2 mm²/m, where the
        // old 0.8×30 = 24 MPa basis needed 1604.9. Derived from the old value rather than re-taken:
        // a = 1604.9×400/(0.85×24×1000) = 31.47 mm, Mn = 1604.9×400×(615 − 15.73) = 384.71 kN·m,
        // Mu = 0.9 Mn; at f'c = 30, a = 0.0156863 As and 384.71e6 = 400 As (615 − 0.0078431 As),
        // so 3.13725 As² − 246000 As + 384.71e6 = 0 and As = 1596.2 mm²/m (ρ = 0.002596).
        assertEquals(2, result.transverseReinforcement.size)
        assertEquals(1596.2, result.transverseReinforcement[0].astRequired, 1.0)
        assertEquals(1596.2, result.transverseReinforcement[1].astRequired, 1.0)
        // One-way shear: Vu = 518.4 kN ≤ φVc = 1181.1 kN; punching φVn = 3384.8 kN. Both scale by
        // sqrt(30/24) = 1.1180 from the old basis: b0 = 2(400+400) + 4×615 = 4060 mm, vn = 0.33√30
        // = 1.8075 MPa, φVn = 0.75 × 1.8075 × 4060 × 615/1000.
        assertTrue(result.punchingShearCheck.isSafe)
        assertEquals(3384.8, result.punchingShearCheck.shearCapacity, 1.0)
        assertTrue(result.isSafe)
    }

    /**
     * Golden vector B (unequal loads, P1 ≫ P2): exercises CF-05 — the footing
     * must extend past the lightly loaded column. Hand-computed: xR = 1117.2 mm,
     * L = 2·max(xR + s1, S − xR + s2) = 5665.5 mm, B = 2450 mm,
     * w = 511.87 kN/m, M+ = 476.22 kN·m at ξ* = 3.907 m, M− = −549.68 kN·m at
     * column 1 left face, Vu_max = 627.9 kN ≤ φVc = 1116.7 kN (f'c = 25 used as entered;
     * 998.8 kN was the same section on the old 0.8×25 = 20 MPa basis, 1/sqrt(0.8) lower).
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
        assertNotNull(result)
        assertTrue("Soil pressure must be positive", result.soilPressure > 0)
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
    fun punchingShearCapacity_validInputs_returnsPositive() {
        val cap = footing.getPunchingShearCapacity(FCU, 3000.0, 440.0)
        assertTrue("Punching shear capacity must be positive", cap > 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun punchingShearCapacity_zeroPerimeter_throwsException() {
        footing.getPunchingShearCapacity(FCU, 0.0, 440.0)
    }
}
