package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import org.junit.Assert.assertFalse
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
        assertTrue(r.warnings.none { it.startsWith("NOT ASSESSED") })
        assertTrue(r.assessmentComplete)
        assertTrue(r.incompleteReasons.isEmpty())
    }

    @Test
    fun compactBeamHasNoNotAssessedWarning() {
        val r = SteelDesignEngine().designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 150.0, tf = 12.0)
        )
        assertTrue(r.warnings.none { it.startsWith("Not covered by this calculation") })
        assertTrue(r.assessmentComplete)
    }
}
