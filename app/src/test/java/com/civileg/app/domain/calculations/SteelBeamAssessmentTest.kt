package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local-buckling assessment of steel beams. The flexural capacity carries the flange and web
 * reductions (F3-1/F3-2 interpolation for a noncompact flange, F5 with Rpg for a slender web;
 * adopted basis AISC 360-16, printed pp.16.1-49 and 16.1-55), so a noncompact or slender
 * section is fully assessed and no warning is raised for it.
 */
class SteelBeamAssessmentTest {

    private fun section(b: Double, tf: Double) = SteelDesignEngine.SectionProperties(
        name = "test", h = 300.0, b = b, tw = 7.0, tf = tf,
        Ix = 8.0e7, Iy = 6.0e6, Zx = 6.0e5, Zy = 1.0e5, Sx = 5.0e5, Sy = 8.0e4,
        rx = 120.0, ry = 40.0, A = 5000.0, J = 1.0e5
    )

    @Test
    fun noncompactFlangeBeamIsFullyAssessed() {
        // b=400, tf=8 → λf ≈ 24.6, between λpf = 10.97 and λrf = 28.87
        // (Table B4.1b case 10, printed 16.1-18): NONCOMPACT, designed by the
        // F3-1 interpolation implemented in C-65..C-68 — no NOT ASSESSED flag.
        val r = SteelDesignEngine().designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 400.0, tf = 8.0)
        )
        // The classification is what proves the assessment ran: "no NOT ASSESSED warning" is true of an engine that
        // returned no warnings at all. lambda_f = (400 - 7) / (2 x 8) = 24.5625. St 37 at a governing thickness of
        // 8 mm is in the t <= 40 mm band of ECP 205 Table 1.1, 2.40 t/cm2 x 98.0665 = 235.36 MPa, so
        // lambda_pf = 0.38 x sqrt(205939 / 235.36) = 11.2405 and lambda_rf = 29.5804: 24.5625 sits between them.
        // The web, (300 - 16) / 7 = 40.57, is below lambda_pw = 111.22, so the section is Noncompact and the
        // reported utilization is lambda_f / lambda_pf = 2.1852.
        assertEquals("Noncompact (غير مدمج)", r.localBucklingCheck!!.classification)
        assertEquals(2.1852, r.localBucklingCheck!!.utilizationRatio, 1e-4)
        assertTrue(r.warnings.none { it.startsWith("NOT ASSESSED") })
    }

    @Test
    fun compactBeamHasNoNotAssessedWarning() {
        val r = SteelDesignEngine().designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 150.0, tf = 12.0)
        )
        // lambda_f = (150 - 7) / (2 x 12) = 5.9583, below lambda_pf = 11.2405, and the same compact web, so the
        // section is Compact and the utilization is the flange ratio 5.9583 / 11.2405 = 0.5301.
        assertEquals("Compact (مدمج)", r.localBucklingCheck!!.classification)
        assertEquals(0.5301, r.localBucklingCheck!!.utilizationRatio, 1e-4)
        assertTrue(r.warnings.none { it.startsWith("Not covered by this calculation") })
    }
}
