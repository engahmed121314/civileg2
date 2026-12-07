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
        // 141.37 × 0.85 = 120.16 kN, 84.82 × 0.85 = 72.10 kN
        assertEquals(120.16, designer.calculateBoltTensionCapacity(20.0, 800.0, DesignCode.ECP), 0.05)
        assertEquals(72.10, designer.calculateBoltShearCapacity(20.0, 800.0, DesignCode.ECP), 0.05)
    }

    @Test
    fun boltGradeAnchorKeepsTheFullStrengthOnEcp() {
        // 8.10.6 sends bolts of different grades to 8.5.2 and 8.5.4 with no reduction; the 15% decrease is for
        // threaded parts fabricated from round steel bars. The fabrication is an input, so both bases are reachable.
        assertEquals(
            141.37,
            designer.calculateBoltTensionCapacity(20.0, 800.0, DesignCode.ECP, SteelBasePlateDesign.AnchorFabrication.BOLT_GRADE),
            0.05
        )
        assertEquals(
            84.82,
            designer.calculateBoltShearCapacity(20.0, 800.0, DesignCode.ECP, SteelBasePlateDesign.AnchorFabrication.BOLT_GRADE),
            0.05
        )
        assertEquals(
            120.16,
            designer.calculateBoltTensionCapacity(20.0, 800.0, DesignCode.ECP, SteelBasePlateDesign.AnchorFabrication.THREADED_ROUND_BAR),
            0.05
        )
    }
}
