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

    // ── ECP 205 8.5.2 and 8.5.4 on the stress area, against AISC Table J3.2 on the gross area ──
    // The engine used the AISC coefficients on the gross area for every code. Under ECP the code
    // gives its own: 8.5.4 a Eq. 8.5 tension 0.70 × 0.66 Fub × As, 8.5.2 Eq. 8.2 or 8.3 shear
    // 0.60 × (0.6 or 0.5) Fub × As, both on the tensile stress area and both reduced 15 per cent by
    // 8.10.6 for a rod threaded from round bar. Both bases are now computed and both are printed.

    @Test
    fun `ECP tension is 0_70 x 0_66 Fub on the stress area, not the AISC coefficients`() {
        // M20 grade 4.6, Fub = 400 MPa: As = π/4 (20 − 0.9382×2.5)² = 244.79 mm²
        // 8.5.4 a: 0.70 × 0.66 × 400 × 244.79 / 1000 = 45.24 kN, then 8.10.6 −15% = 38.45 kN
        assertEquals(244.79, designer.tensileStressArea(20.0), 0.1)
        assertEquals(
            38.45,
            designer.calculateBoltTensionCapacityEcp(20.0, 400.0, SteelBasePlateDesign.Companion.BoltGrade.GRADE_4_6),
            0.1
        )
        // The AISC basis it replaced, on the gross area: 0.75 × 0.75 × 400 × 314.16 = 70.69 kN.
        assertEquals(70.69, designer.calculateBoltTensionCapacity(20.0, 400.0), 0.1)
    }

    @Test
    fun `ECP shear uses 0_6 Fub As for 4_6 and 0_5 Fub As for 10_9`() {
        // 4.6: 0.60 × 0.60 × 400 × 244.79 / 1000 = 35.25 kN, × 0.85 = 29.96 kN
        assertEquals(
            29.96,
            designer.calculateBoltShearCapacityEcp(20.0, 400.0, SteelBasePlateDesign.Companion.BoltGrade.GRADE_4_6),
            0.1
        )
        // 10.9, Eq. 8.3: 0.60 × 0.50 × 1000 × 244.79 / 1000 = 73.44 kN, × 0.85 = 62.42 kN
        assertEquals(
            62.42,
            designer.calculateBoltShearCapacityEcp(20.0, 1000.0, SteelBasePlateDesign.Companion.BoltGrade.GRADE_10_9),
            0.1
        )
    }

    @Test
    fun `8_5_4 b prints no tension capacity for grades 8_8 and 10_9`() {
        assertEquals(
            0.0,
            designer.calculateBoltTensionCapacityEcp(20.0, 800.0, SteelBasePlateDesign.Companion.BoltGrade.GRADE_8_8),
            0.0
        )
        assertEquals(
            0.0,
            designer.calculateBoltTensionCapacityEcp(20.0, 1000.0, SteelBasePlateDesign.Companion.BoltGrade.GRADE_10_9),
            0.0
        )
        assertTrue(designer.ecpTensionGradeAllowed(SteelBasePlateDesign.Companion.BoltGrade.GRADE_4_6))
    }

    @Test
    fun `the design prints both bases with their clauses and checks on the ECP one`() {
        val r = designer.designConcentricBasePlate(concentricInput(4), DesignCode.ECP)

        // The check runs on the ECP value: M20 grade 4.6 tension = 38.45 kN, not the AISC 70.69 kN.
        assertEquals(38.45, r.anchorBolts.tensionCapacity, 0.1)
        assertTrue(r.codeNotes.any { it.contains("8.5.4") && it.contains("J3.2") })
        assertTrue(r.codeNotes.any { it.contains("8.5.2") && it.contains("J3.2") })
        assertTrue(r.codeNotes.any { it.contains("8.10.6") })
    }

    // ── ECP 205 8.5.5, Eq. 8.6: the interaction is circular, not the AISC linear sum ──

    @Test
    fun `8_5_5 is circular and passes a combination the linear sum fails`() {
        // Rut 20 kN over 38.45 kN, Ruv 15 kN over 29.96 kN.
        // Linear (AISC J3-3a): 0.520 + 0.501 = 1.021, fails.
        // Circular (ECP Eq. 8.6): 0.520² + 0.501² = 0.521, passes.
        val linear = 20.0 / 38.45 + 15.0 / 29.96
        val circular = designer.ecpInteractionRatio(20.0, 38.45, 15.0, 29.96)
        assertTrue(linear > 1.0)
        assertTrue(circular < 1.0)
        assertEquals(0.521, circular, 0.01)
    }

    @Test
    fun `8_5_5 forms no ratio when a capacity is zero`() {
        assertTrue(designer.ecpInteractionRatio(10.0, 0.0, 10.0, 29.96).isInfinite())
        assertTrue(designer.ecpInteractionRatio(0.0, 0.0, 0.0, 29.96).isInfinite())
    }

    @Test
    fun `the ECP verdict carries Eq 8_6 and the note names both forms`() {
        val r = designer.designConcentricBasePlate(concentricInput(4), DesignCode.ECP)
        assertEquals("ECP 205 LRFD 8.5.5 Eq. 8.6", r.anchorBolts.interactionBasis)
        assertTrue(r.codeNotes.any { it.contains("8.6") && it.contains("J3-3a") })
    }

    @Test
    fun `no anchor bolt count refuses the eccentric and pocket designs too`() {
        val ecc = designer.designEccentricBasePlate(
            SteelBasePlateDesign.EccentricInput(
                Pu = 100.0, Mux = 40.0, Muy = 0.0, Vu = 30.0,
                bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0
            ), DesignCode.ECP
        )
        assertTrue(ecc.refused)
        assertEquals(0, ecc.anchorBolts.numberOfBolts)
        assertTrue(ecc.warnings.any { it.contains("Anchor bolt count not entered") })

        val pocket = designer.designPocketBasePlate(
            SteelBasePlateDesign.PocketInput(
                Pu = 100.0, Mux = 40.0, Muy = 0.0, Vu = 30.0,
                bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0
            ), DesignCode.ECP
        )
        assertTrue(pocket.refused)
        assertEquals(0, pocket.anchorBolts.numberOfBolts)
    }
}
