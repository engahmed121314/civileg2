// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SectionProperties
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The lateral-torsional buckling check is no longer stored on the beam result, and the warning it drives is
 * the only thing that reads it. This test pins that warning on both sides at the same unbraced length, so the
 * field cannot be dropped by accident without a sentence disappearing from the page, and so the warning
 * cannot start firing on a beam that passes.
 *
 * IPE300, St 37, span 6.0 m, Lb = 2.0 m, Vu = 60 kN, w_LL = 8 kN/m. The moment check already reduces the
 * nominal capacity by the same LTB capacity for the same Lb with the same Cb of 1.0, so the warning follows
 * the moment check exactly: Mu 160 kN.m fails and warns, Mu 80 kN.m passes and stays quiet.
 */
class ECPSteelLtbWarningTest {
    private val engine = SteelDesignEngine()

    private val ipe300 = SectionProperties(
        name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
        Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
        A = 5381.0, J = 20.1e4
    )

    private fun beam(mu: Double, lb: Double) =
        engine.designBeam(mu, 60.0, 8.0, 6000.0, ipe300, SteelGrade.ST37, lb)

    private fun warnsLtb(warningsEn: List<String>) =
        warningsEn.any { it.startsWith("Lateral-torsional buckling") }

    @Test
    fun `a failing moment check with an unbraced length warns about LTB`() {
        val r = beam(160.0, 2000.0)
        assertFalse(r.momentCheck.isSafe)
        assertTrue(r.warningsEn.toString(), warnsLtb(r.warningsEn))
        // The same member braced: it still fails on moment, but there is no LTB to report.
        assertFalse(warnsLtb(beam(160.0, 0.0).warningsEn))
    }

    @Test
    fun `a passing moment check with the same unbraced length stays quiet`() {
        val r = beam(80.0, 2000.0)
        assertTrue(r.momentCheck.isSafe)
        assertFalse(r.warningsEn.toString(), warnsLtb(r.warningsEn))
    }
}
