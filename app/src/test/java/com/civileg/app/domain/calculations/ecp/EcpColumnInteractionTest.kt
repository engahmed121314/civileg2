// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP steel engine's column path, at the level CalculatorEngine.designSteelMemberEcp calls it.
 *
 * A member carrying axial force and moment together is judged by the AISC H1 interaction, and the moment
 * in that equation is the chapter-F capacity the beam path prints: Mp for a compact section, the F3/F5
 * reduction for a noncompact or slender one, then lateral-torsional buckling over the unbraced length.
 *
 * The numbers: IPE 300 in St 37, 3 m, 500 kN and 100 kN.m. The two independent ratios are 0.73 (axial)
 * and 0.87 (flexure). A verdict taken from the larger of them reads safe at 0.87; H1-1a gives 1.50.
 */
class EcpColumnInteractionTest {

    // IPE 300 as the app's table prints it (SteelTables.ipeSections), in the engine's mm units.
    private val ipe300 = SteelDesignEngine.SectionProperties(
        name = "IPE 300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8356e4, Iy = 604e4, Zx = 628e3, Zy = 123e3, Sx = 557e3, Sy = 80.5e3,
        rx = 124.6, ry = 33.5, A = 5380.0, J = 397e3
    )

    // HEA 300 in St 52: the flange is noncompact at that grade (lambda_f 10.4 against lambda_p 9.2),
    // which is the case where the F3 reduction moves the column's moment capacity.
    private val hea300 = SteelDesignEngine.SectionProperties(
        name = "HEA 300", h = 290.0, b = 300.0, tw = 8.5, tf = 14.0,
        Ix = 1.826e8, Iy = 6.31e7, Zx = 1413e3, Zy = 640e3, Sx = 1260e3, Sy = 421e3,
        rx = 127.0, ry = 74.9, A = 11250.0, J = 1.58e6
    )

    private val engine = SteelDesignEngine()
    private val st37 = SteelDesignEngine.SteelGrade.ST37
    private val st52 = SteelDesignEngine.SteelGrade.ST52

    @Test
    fun `the interaction equation governs, not the larger of the two independent ratios`() {
        val axial = engine.checkColumnCompression(500.0, ipe300, st37, 1.0, 3000.0).axialCheck
        val flexure = engine.designBeam(100.0, 20.0, 0.0, 3000.0, ipe300, st37, 3000.0).momentCheck

        val combined = engine.checkColumnCombined(500.0, 100.0, 0.0, ipe300, st37, 1.0, 3000.0, 3000.0)
        val interaction = combined.flexuralCheck!!.utilizationRatio

        // The two ratios a max() verdict would have compared: both below 1.0, so that verdict reads safe.
        assertTrue("axial ratio ${axial.utilizationRatio} should be below 0.9", axial.utilizationRatio < 0.9)
        assertTrue("flexure ratio ${flexure.utilizationRatio} should be below 1.0", flexure.utilizationRatio < 1.0)

        // Pu/(phi Pn) = 0.728, 8/9 x Mux/(phi Mnx) = 8/9 x 0.9035 -> H1-1a = 1.531
        // (the flexure ratio is 100/110.68: Mn at Lb 3000 is 147.81 - 49.49 x (3000 - 1729.9)/3571.7
        //  = 130.21 by ECP 205 5.1.3.2 Eq 5.6, phiMn = 110.68; it read 0.871 against the AISC Lr.)
        assertEquals("H1-1a interaction", 1.531, interaction, 0.015)
        assertFalse("an interaction of ${interaction} is not a safe member", combined.isSafe)
        assertTrue(
            "the unsafe verdict must carry a warning",
            combined.warningsEn.any { it.contains("Interaction equation") }
        )
    }

    @Test
    fun `the unbraced length is the one the buckling is measured over`() {
        val braced = engine.checkColumnCombined(500.0, 100.0, 0.0, ipe300, st37, 1.0, 3000.0, 1500.0)
        val atEnds = engine.checkColumnCombined(500.0, 100.0, 0.0, ipe300, st37, 1.0, 3000.0, 3000.0)
        val unbraced = engine.checkColumnCombined(500.0, 100.0, 0.0, ipe300, st37, 1.0, 3000.0, 6000.0)

        val bracedRatio = braced.flexuralCheck!!.utilizationRatio
        val atEndsRatio = atEnds.flexuralCheck!!.utilizationRatio
        val unbracedRatio = unbraced.flexuralCheck!!.utilizationRatio

        // Same axial force and moment throughout: only the unbraced length moves, and it moves the verdict.
        assertTrue("Lb 1500 must be lighter than Lb 3000: $bracedRatio vs $atEndsRatio", bracedRatio < atEndsRatio)
        assertTrue("Lb 6000 must be heavier than Lb 3000: $unbracedRatio vs $atEndsRatio", unbracedRatio > atEndsRatio)
        // Lb 1500 is inside Lp, so the moment is the full Mp and the interaction is 0.728 + 8/9 x 0.796.
        assertEquals("Lb inside Lp", 1.436, bracedRatio, 0.015)
        // Lb 6000 is past Lr (5301.6): Eq 5.11 with Mcr from Eq 5.12 gives 83.09 kN.m, phiMn 70.63,
        // so 0.728 + 8/9 x (100/70.63) = 1.987.
        assertEquals("Lb past Lr", 1.987, unbracedRatio, 0.015)
    }

    @Test
    fun `the H1-1b branch uses the chapter-F moment when the axial ratio is below one fifth`() {
        val mp = st52.strength(14.0).fyMpa * hea300.Zx / 1e6
        val chapterF = engine.localBucklingMn(hea300, st52)
        assertTrue(
            "a noncompact flange must reduce the moment below Mp: $chapterF against $mp",
            chapterF < mp * 0.99
        )

        val pu = 300.0
        val mux = 200.0
        val axialRatio = engine.checkColumnCompression(pu, hea300, st52, 1.0, 3000.0).axialCheck.utilizationRatio
        val chapterFMomentRatio = engine.designBeam(mux, 0.0, 0.0, 3000.0, hea300, st52, 3000.0)
            .momentCheck.utilizationRatio
        val combined = engine.checkColumnCombined(pu, mux, 0.0, hea300, st52, 1.0, 3000.0, 3000.0)
        val interaction = combined.flexuralCheck!!.utilizationRatio

        // This pins the engine's current H1 arithmetic, not an independent ECP 205 verification:
        // the engine says ECP's adoption of H1 is unverified from the print, and CLAUSE_LOG.md records H1 as secondary-source only.
        assertTrue(
            "Pu/(φPn)=$axialRatio is below 0.20, so H1-1b applies and H1-1a does not",
            axialRatio < 0.20
        )
        // HEA 300 in St 52: Mp 464.2, lambda_f 10.41 against lambda_p 9.23 and lambda_r 17.91, so
        // Eq 5.16 gives 464.2 - (464.2 - 310.4) x 0.1359 = 443.3; Lp = 3273 mm is longer than the
        // 3000 mm unbraced length, so no 5.6 reduction. phiMnx = 0.85 x 443.3 = 376.8 and
        // Mux/phiMnx = 0.5308.
        assertEquals("H1-1b on the chapter-F moment", 0.554555, interaction, 1e-6)
        assertEquals(
            "H1-1b = Pu/(2φPn) + Mux/(φMnx), using the engine's chapter-F capacity",
            axialRatio / 2.0 + chapterFMomentRatio,
            interaction,
            1e-9
        )
    }
}
