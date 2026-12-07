package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    // ── The anchor bolt count is an input, never a design result ───────────────
    // The eccentric path used to infer the count from the eccentricity (8 above 200 mm,
    // 6 above 100 mm, otherwise 4) and the pocket path hardcoded 4. Both are gone: the
    // count is typed by the engineer, and with no count entered the design refuses
    // instead of printing a plate check against a number nobody chose.

    private fun concentricInput(count: Int?) = SteelBasePlateDesign.ConcentricInput(
        Pu = 100.0, Mux = 0.0, Muy = 0.0, Vu = 50.0,
        bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0,
        numAnchorBolts = count
    )

    @Test
    fun `anchor bolt count is the entered input and moves the demand per bolt`() {
        val four = designer.designConcentricBasePlate(concentricInput(4), DesignCode.ECP)
        val eight = designer.designConcentricBasePlate(concentricInput(8), DesignCode.ECP)

        assertFalse(four.refused)
        assertFalse(eight.refused)
        assertEquals(4, four.anchorBolts.numberOfBolts)
        assertEquals(8, eight.anchorBolts.numberOfBolts)
        // Vu = 50 kN shared over the bolts: 12.5 kN per bolt at four, 6.25 at eight.
        assertEquals(12.5, four.anchorBolts.requiredShear, 0.01)
        assertEquals(6.25, eight.anchorBolts.requiredShear, 0.01)
    }

    @Test
    fun `no anchor bolt count refuses the concentric design and prints no plate`() {
        val r = designer.designConcentricBasePlate(concentricInput(null), DesignCode.ECP)

        assertTrue(r.refused)
        assertFalse(r.isSafe)
        assertEquals(0.0, r.plateWidth, 0.0)
        assertEquals(0.0, r.plateLength, 0.0)
        assertEquals(0.0, r.plateThickness, 0.0)
        assertEquals(0.0, r.utilizationRatio, 0.0)
        assertEquals(0, r.anchorBolts.numberOfBolts)
        assertTrue(r.warnings.any { it.contains("Anchor bolt count not entered") })
    }

    @Test
    fun `no anchor bolt count refuses the eccentric and pocket designs too`() {
        val ecc = designer.designEccentricBasePlate(
            SteelBasePlateDesign.EccentricInput(
                Pu = 100.0, Mux = 40.0, Muy = 0.0, Vu = 30.0,
                bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0,
                // null on purpose: this test is the refusal
                numAnchorBolts = null
            ), DesignCode.ECP
        )
        assertTrue(ecc.refused)
        assertEquals(0, ecc.anchorBolts.numberOfBolts)
        assertTrue(ecc.warnings.any { it.contains("Anchor bolt count not entered") })

        val pocket = designer.designPocketBasePlate(
            SteelBasePlateDesign.PocketInput(
                Pu = 100.0, Mux = 40.0, Muy = 0.0, Vu = 30.0,
                bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0,
                // null on purpose: this test is the refusal
                numAnchorBolts = null
            ), DesignCode.ECP
        )
        assertTrue(pocket.refused)
        assertEquals(0, pocket.anchorBolts.numberOfBolts)
    }
}
