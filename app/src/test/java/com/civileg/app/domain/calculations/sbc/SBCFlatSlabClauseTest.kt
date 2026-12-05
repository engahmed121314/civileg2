package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Hand checks against SBC 304-CR-2018 (ACI 318-14 clause numbers;
 * Default input: 6.0 x 7.5 m interior panel, h = 250, 400 x 400 column, f'c 30 entered directly (no 0.8 x fcu conversion on SBC / ACI), fy 400, LL 3, finish 2, cover 25.
 * d (22.6.2.1, average of two layers) = 250 - 25 - 12 = 213 mm. sqrt(f'c) = 5.477.
 */
class SBCFlatSlabClauseTest {
    private val engine = SBCFlatSlab()
    private fun check(r: FlatSlabResult, name: String) = r.safetyChecks.first { it.name == name }

    @Test
    fun interior_punching_handCalc() {
        // wu = 1.4 (25 x 0.25 + 2) + 1.7 x 3 = 16.65 kN/m2 (Table 5.3.1 b)
        // Q = wu x 6 x 7.5 = 749.25 kN. Table 22.6.5.2: bo = 4 (400 + 213) = 2452 mm, beta = 1,
        // vc = min(0.33 x 5.477 = 1.807; 0.17 x 3 x 5.477 = 2.793; 0.083 (2 + 40 x 213/2452) x 5.477 = 2.489) = 1.807 MPa; phi Vc = 0.75 x 1.807 x 2452 x 213 = 707.8 kN.
        // Msc (8.10.7.2, equal spans) = 0.035 qLu l2 ln^2; gamma_v = 0.4 (square, 8.4.2.3.2 / 8.4.4.2.2); J of the 613 mm square perimeter = 3.37e10 mm4;
        // corner stress = Vu/(bo d) + 0.4 (Mx + My) (306.5)/J -> equivalent Vu = 931.6 kN.
        val r = engine.design(FlatSlabInput())
        // Concrete only: Vu 931.6 > phi Vc 707.8, so studs are needed. The comparison is an informational row (never a verdict);
        // the verdict row is the with-studs one below.
        val conc = check(r, "Punching, concrete only (Table 22.6.5.2): studs required")
        assertEquals(931.6, conc.calculated, 931.6 * 0.01)
        assertEquals(707.8, conc.limit, 707.8 * 0.01)
        assertFalse(conc.passed)
        assertTrue(conc.informational)
        assertTrue(r.safetyChecks.none { it.name == "Punching Shear" })
        val s = check(r, "Punching shear with studs (22.6.6, 22.6.8)")
        assertTrue(s.passed)
        assertEquals(1033.7, s.limit, 1033.7 * 0.01)  // phi (vc,stud 0.25 x 5.477 = 1.369 + vs 1.270) x 2452 x 213; studs phi16 x 6 @ 155 (Table 8.7.7.1.2, 22.6.8.2)
        assertEquals(931.6, s.calculated, 931.6 * 0.01)
        assertTrue(r.codeNotes.any { it.contains("studs phi") })
        assertNull(r.notAssessedReason)
    }

    @Test
    fun interior_staticMoment_handCalc() {
        // Mo = wu l2 ln^2 / 8, ln = 7500 - 400 ... X span: ln = 6000 - 400 = 5600 (>= 0.65 x 6000), l2 = 7.5 (8.10.3.2)
        val r = engine.design(FlatSlabInput())
        assertEquals(489.5, r.panelMomentX, 489.5 * 0.005)
    }

    @Test
    fun edgeAndCorner_punching_handCalc() {
        // 8.4.4.2.1 / 8.4.4.2.2 / 8.4.4.2.3: vu = vug + gamma_v Msc, the transfer stress varies linearly about the centroid
        // of the critical section, and the maximum is taken at the section corners.
        // Edge column, edge section (d/2 from the column faces): 506.5 + 613 + 506.5 = 1626 mm, alpha_s = 30:
        //   vc = min(0.33 x 5.477 = 1.807, 0.17 x 3 x 5.477 = 2.793, 0.083 (2 + 30 x 213/1626) x 5.477 = 2.696) = 1.807 MPa,
        //   phi Vc = 0.75 x 1.807 x 1626 x 213 = 469.5 kN.
        //   Vu = 0.5 x 16.65 x 6.0 x 7.5 = 374.6 kN, vug = 374.6e3 / (1626 x 213) = 1.0817 MPa.
        //   Msc X = 0.3 Mo = 0.3 x 489.5 = 146.9 kN.m, Msc Y = 0.07 x 0.5 qLu l2 ln^2 = 54.0 kN.m (8.10.7.2), each plus the
        //   eccentricity Vu x g with g = 148.7 mm (centroid of the edge section, 8.4.4.2.2): 202.6 and 54.0 kN.m.
        //   Max corner stress = 1.0817 + transfer = 2.823 MPa -> equivalent Vu = 2.823 x 346,338 = 977.7 kN > phi Vc.
        //   Studs cannot rescue it: the outer section d/2 beyond the first stud line still carries 0.96 MPa of gravity
        //   stress against 0.75 x 0.17 sqrt(f'c) = 0.70 MPa (Table 22.6.6.1 d), so the row stays a FAIL.
        val e = engine.design(FlatSlabInput(panelType = PanelType.EDGE))
        val ec = check(e, "Punching Shear")
        assertEquals(1626.0, e.punchingPerimeter, 1.0)
        assertEquals(977.7, ec.calculated, 977.7 * 0.02)
        assertEquals(469.5, ec.limit, 469.5 * 0.01)
        assertFalse(ec.passed)
        assertFalse(e.punchingShearOk)
        assertNull(e.notAssessedReason)
        assertTrue(e.codeNotes.none { it.contains("NOT ASSESSED") })
        assertTrue(e.codeNotes.any { it.contains("phi Vc(concrete only)=469.") })

        // Corner column, corner section: bo = 506.5 + 506.5 = 1013 mm, alpha_s = 20, vc = 1.807 MPa,
        //   phi Vc = 0.75 x 1.807 x 1013 x 213 = 292.5 kN.
        //   Vu = 0.25 x 16.65 x 45 = 187.3 kN, vug = 0.8681 MPa; Msc X = 0.3 x 489.5 = 146.9, Msc Y = 0.3 x 629.5 = 188.8 kN.m,
        //   g = 179.9 mm in both directions: max corner stress = 8.904 MPa -> equivalent Vu = 1921 kN, above the stud
        //   ceiling 0.66 sqrt(f'c) = 3.615 MPa (Table 22.6.6.2), so the section fails and studs are not allowed.
        val c = engine.design(FlatSlabInput(panelType = PanelType.CORNER))
        val cc = check(c, "Punching Shear")
        assertEquals(1013.0, c.punchingPerimeter, 1.0)
        assertEquals(1921.0, cc.calculated, 1921.0 * 0.02)
        assertEquals(292.5, cc.limit, 292.5 * 0.01)
        assertFalse(cc.passed)
        assertFalse(c.punchingShearOk)
        assertNull(c.notAssessedReason)
        assertTrue(c.codeNotes.none { it.contains("NOT ASSESSED") })
    }

    @Test
    fun dropPanel_outerSection_handCalc() {
        // 6 x 6 m, 2000 x 2000 x 100 drop (>= L/3 and >= h/4, 8.2.4). Outer section d/2 from the drop edge, slab d = 213:
        // bo = 4 (2000 + 213) = 8852 mm; vc = min(1.807, 2.793, 0.083 (2 + 40 x 213/8852) x 5.477 = 1.347) -> phi Vc = 0.75 x 1.347 x 8852 x 213 = 1905 kN.
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 6000.0, dropThickness = 100.0, dropSizeX = 2000.0, dropSizeY = 2000.0))
        val c = check(r, "Punching outside drop panel")
        assertEquals(1905.0, c.limit, 1905.0 * 0.01)
        assertTrue(c.passed)
    }

    @Test
    fun ratioAbove2_isAFailingApplicabilityCheck() {
        // 4 x 9 m panel, ratio 2.25 > 2 (8.10.2.3): the applicability row fails with the ratio against the 2.0 limit, the
        // strip flexure and deflection rows are absent for a panel the method does not cover, and no status word is printed.
        val r = engine.design(FlatSlabInput(lx = 4000.0, ly = 9000.0, slabThickness = 300.0))
        val ddm = check(r, "DDM applicability, panel ratio (8.10.2.3)")
        assertEquals(2.25, ddm.calculated, 0.01)
        assertEquals(2.0, ddm.limit, 0.0)
        assertFalse(ddm.passed)
        assertTrue(check(r, "DDM applicability, live/dead (8.10.2.6)").passed)
        assertTrue(r.safetyChecks.none { it.name.startsWith("Col-strip") || it.name.startsWith("Mid-strip") })
        assertTrue(r.safetyChecks.none { it.name.startsWith("Live deflection") })
        assertFalse(r.deflectionAssessed)
        assertFalse(r.isSafe)
        assertNull(r.notAssessedReason)
    }

    @Test
    fun ratioAbove2_knownFailure_isAlsoListed() {
        // same panel, h = 250 < 257 mm minimum thickness: the thickness row fails as well, and there is still no status word
        val r = engine.design(FlatSlabInput(lx = 4000.0, ly = 9000.0, slabThickness = 250.0))
        assertFalse(check(r, "Min. Thickness").passed)
        assertNull(r.notAssessedReason)
    }
}
