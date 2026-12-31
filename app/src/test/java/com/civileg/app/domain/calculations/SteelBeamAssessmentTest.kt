package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local-buckling assessment of steel beams. The classification limits are ECP 205 Table 2.12a and
 * Table 2.12c; the flexural capacity carries the flange and web reductions (F3-1/F3-2
 * interpolation for a noncompact flange, F5 with Rpg for a slender web, still the engine's adopted
 * AISC forms), so a noncompact or slender section is fully assessed and no warning is raised for it.
 */
class SteelBeamAssessmentTest {

    private fun section(b: Double, tf: Double) = SteelDesignEngine.SectionProperties(
        name = "test", h = 300.0, b = b, tw = 7.0, tf = tf,
        Ix = 8.0e7, Iy = 6.0e6, Zx = 6.0e5, Zy = 1.0e5, Sx = 5.0e5, Sy = 8.0e4,
        rx = 120.0, ry = 40.0, A = 5000.0, J = 1.0e5
    )

    @Test
    fun noncompactFlangeBeamIsFullyAssessed() {
        // b=200, tf=8 → λf = (200 - 7) / 16 = 12.0625, between λpf = 10.9089 and λrf = 21.1640
        // (ECP 205 Table 2.12c, rolled, compression and bending with the tip in compression):
        // NONCOMPACT, designed by the F3-1 interpolation implemented in C-65..C-68, no NOT ASSESSED flag.
        // The print's λrf is 21.1640 where the AISC limit this test used before was 29.5804, so the old
        // b = 400 section (λf = 24.5625) is slender under the print; the case is re-formed with b = 200.
        val r = SteelDesignEngine().designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 200.0, tf = 8.0)
        )
        // The classification is what proves the assessment ran: "no NOT ASSESSED warning" is true of an engine that
        // returned no warnings at all. lambda_f = (200 - 7) / (2 x 8) = 12.0625. St 37 at a governing thickness of
        // 8 mm is in the t <= 40 mm band of ECP 205 Table 1.1, 2.40 t/cm2, so lambda_pf = 16.9 / sqrt(2.40) = 10.9089
        // and lambda_rf = 50 sqrt(0.43) / sqrt(2.40) = 21.1640: 12.0625 sits between them.
        // The web, (300 - 16) / 7 = 40.57, is below lambda_pw = 81.9782, so the section is Noncompact and the
        // reported utilization is lambda_f / lambda_pf = 1.1058.
        assertEquals("Noncompact (غير مدمج)", r.localBucklingCheck!!.classification)
        assertEquals(1.1058, r.localBucklingCheck!!.utilizationRatio, 1e-4)
        assertTrue(r.warnings.none { it.startsWith("NOT ASSESSED") })
    }

    @Test
    fun slenderFlangeIsNamedSlenderAndRefused() {
        // b=400, tf=8 → lambda_f = 24.5625 > lambda_rf = 21.1640, slender under ECP 205 Table 2.12c.
        // The AISC limit of 29.5804 called the same section noncompact, which is the difference the table makes.
        // The class is reported and the capacity is not: a slender capacity is not implemented. The refusal names
        // the cell that refused the section (Table 2.12c) and numbers no clause, because we do not hold ECP 205
        // and a clause number on the card has to be one somebody read on a page.
        val r = SteelDesignEngine().designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 400.0, tf = 8.0)
        )
        assertEquals("Slender (نحيف)", r.localBucklingCheck!!.classification)
        assertEquals("Not assessed (لم يُفحص)", r.momentCheck.classification)
        assertTrue(r.warningsEn.any { it.contains("ECP 205 Table 2.12c") })
        assertTrue(r.warningsEn.none { it.contains("5.1.3.3") })
    }

    @Test
    fun compactBeamHasNoNotAssessedWarning() {
        val r = SteelDesignEngine().designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 150.0, tf = 12.0)
        )
        // lambda_f = (150 - 7) / (2 x 12) = 5.9583, below lambda_pf = 10.9089, and the same compact web, so the
        // section is Compact and the utilization is the flange ratio 5.9583 / 10.9089 = 0.5462.
        assertEquals("Compact (مدمج)", r.localBucklingCheck!!.classification)
        assertEquals(0.5462, r.localBucklingCheck!!.utilizationRatio, 1e-4)
        assertTrue(r.warnings.none { it.startsWith("Not covered by this calculation") })
    }
}
