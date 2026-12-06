package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * C-73 regression: base-plate anchor-bolt strengths.
 * AISC 360-16 Table J3.2, adopted basis: anchor-rod Fnt = 0.75×Fu (A325 620/830 ≈ 0.75,
 * A490 780/1040 = 0.75; consistent with AISC Design Guide 1), Fnv = 0.45×Fu
 * (Group A 372/830). Tension was φ×Fu×Ab (+33% over), shear was 0.4×Fu.
 * The 0.4×min(B,L) lever-arm estimate (no anchor-layout input) is now
 * disclosed on AnchorBoltResult.leverArm.
 *
 * ECP 205 LRFD 8.10.6 has since been read: for anchor bolts and threaded tie rods
 * fabricated from round steel bars, the shear and tensile strength of Eq. 8.2 and 8.5
 * is decreased by 15%. That reduction applies on the ECP basis only; the two tests
 * below stay on the AISC basis and the ECP values are checked beside them.
 * The ECP basis itself was read on 8-8/8-9/8-10: Eq 8.2 φv (0.6 Fub) As with φv = 0.60,
 * Eq 8.3 (0.5 Fub) for grades 4.8/5.8/6.8/10.9, Eq 8.5 φt (0.66 Fub) As with φt = 0.70,
 * both on the tensile stress area As — so the ECP path no longer rides on the AISC numbers.
 * Hand-computed (no compiler in the fix environment).
 */
class ECPBasePlateAnchorTest {

    private val designer = SteelBasePlateDesign()

    @Test
    fun `anchor tension uses Fnt 0_75 Fu`() {
        // M20, Fu = 800: φRn = 0.75 × 0.75×800 × 314.159 / 1000 = 141.37 kN
        assertEquals(141.37, designer.calculateBoltTensionCapacity(20.0, 800.0), 0.05)
    }

    @Test
    fun `anchor shear uses Fnv 0_45 Fu`() {
        // M20, Fu = 800: φRn = 0.75 × 0.45×800 × 314.159 / 1000 = 84.82 kN
        assertEquals(84.82, designer.calculateBoltShearCapacity(20.0, 800.0), 0.05)
    }

    @Test
    fun `ECP 8_10_6 decreases the round-bar strengths by 15 percent`() {
        // ECP 205 LRFD 8.5.4 Eq 8.5 on As (M20, As = 244.784): 0.70 × 0.66 × 800 × 244.784 × 0.85 / 1000 = 76.901 kN
        assertEquals(76.901, designer.calculateBoltTensionCapacity(20.0, 800.0, DesignCode.ECP), 0.05)
        // 8.5.2 Eq 8.2 on As, then 8.10.6: 0.60 × 0.60 × 800 × 244.784 × 0.85 / 1000 = 59.923 kN
        assertEquals(59.923, designer.calculateBoltShearCapacity(20.0, 800.0, DesignCode.ECP), 0.05)
    }

    @Test
    fun `the ECP path uses the tensile stress area, not the nominal body area`() {
        // M20 coarse pitch 2.5: As = π/4 (20 − 0.9382 × 2.5)² = 244.784 mm², against Ab = 314.159 mm²
        assertEquals(244.784, designer.calculateTensileStressArea(20.0), 0.01)
        // Fu 400, grade 4.6: 0.70 × 0.66 × 400 × 244.784 × 0.85 / 1000 = 38.451 kN
        assertEquals(38.451, designer.calculateBoltTensionCapacity(20.0, 400.0, DesignCode.ECP), 0.01)
        // and the AISC basis stays on Ab: 0.75 × 0.75 × 400 × 314.159 / 1000 = 70.686 kN
        assertEquals(70.686, designer.calculateBoltTensionCapacity(20.0, 400.0, DesignCode.ACI), 0.01)
    }

    @Test
    fun `ECP Eq 8_3 gives 0_5 Fub for grades 4_8, 5_8, 6_8 and 10_9`() {
        // grade 4.8, Fu 800, M20: 0.60 × 0.50 × 800 × 244.784 × 0.85 / 1000 = 49.936 kN
        assertEquals(49.936, designer.calculateBoltShearCapacity(20.0, 800.0, DesignCode.ECP, "4.8"), 0.01)
        // grade 4.6 keeps Eq 8.2: 0.60 × 0.60 × 800 × 244.784 × 0.85 / 1000 = 59.923 kN
        assertEquals(59.923, designer.calculateBoltShearCapacity(20.0, 800.0, DesignCode.ECP, "4.6"), 0.01)
    }
}
