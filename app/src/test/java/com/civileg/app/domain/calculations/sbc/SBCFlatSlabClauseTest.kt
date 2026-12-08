package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Hand checks against SBC 304-CR-2018 (ACI 318-14 clause numbers;
 * Default input: 6.0 x 7.5 m interior panel, h = 250, 400 x 400 column, f'c 30 entered directly (no 0.8 x fcu conversion on SBC / ACI), fy 400, LL 3, finish 2, cover 25.
 * d (22.6.2.1, average of two layers) = 250 - 25 - (12 + 14)/2 = 212 mm: the two column-strip top bars the design chose
 * (phi12 in X, phi14 in Y), not a nominal bar. sqrt(f'c) = 5.477.
 */
class SBCFlatSlabClauseTest {
    private val engine = SBCFlatSlab()
    private fun check(r: FlatSlabResult, name: String) = r.safetyChecks.first { it.name == name }

    @Test
    fun interior_punching_handCalc() {
        // wu = 1.4 (25 x 0.25 + 2) + 1.7 x 3 = 16.65 kN/m2 (Table 5.3.1 b)
        // Q = wu x 6 x 7.5 = 749.25 kN. Table 22.6.5.2: bo = 4 (400 + 212) = 2448 mm, beta = 1,
        // vc = min(0.33 x 5.477 = 1.807; 0.17 x 3 x 5.477 = 2.793; 0.083 (2 + 40 x 212/2448) x 5.477 = 2.484) = 1.807 MPa; phi Vc = 0.75 x 1.807 x 2448 x 212 = 703.5 kN.
        // Msc (8.10.7.2, equal spans) = 0.035 qLu l2 ln^2; gamma_v = 0.4 (square, 8.4.2.3.2 / 8.4.4.2.2); J of the 612 mm square perimeter = 3.3367e10 mm4;
        // corner stress = Vu/(bo d) + 0.4 (Mx + My) (306)/J -> equivalent Vu = 931.9 kN.
        val r = engine.design(FlatSlabInput())
        // Concrete only: Vu 931.9 > phi Vc 703.5, so studs are needed. The comparison is an informational row (never a verdict);
        // the verdict row is the with-studs one below.
        val conc = check(r, "Punching, concrete only (Table 22.6.5.2): studs required")
        assertEquals(931.9, conc.calculated, 931.9 * 0.01)
        assertEquals(703.5, conc.limit, 703.5 * 0.01)
        assertFalse(conc.passed)
        assertTrue(conc.informational)
        assertTrue(r.safetyChecks.none { it.name == "Punching Shear" })
        val s = check(r, "Punching shear with studs (22.6.6, 22.6.8)")
        assertTrue(s.passed)
        assertEquals(1027.9, s.limit, 1027.9 * 0.01)  // phi (vc,stud 0.25 x 5.477 = 1.369 + vs 1.272) x 2448 x 212; studs phi16 x 6 @ 155 (Table 8.7.7.1.2, 22.6.8.2)
        assertEquals(931.9, s.calculated, 931.9 * 0.01)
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
    fun edgeAndCorner_punching_notAssessed_numbersAsInformation() {
        // Edge column, edge section: d = 210 mm, from the edge panel's own chosen top bars (250 - 25 - 15); walls 505 + 610 + 505 = 1620 mm, alpha_s = 30:
        // vc = min(1.807, 2.793, 0.083 (2 + 30 x 210/1620) x 5.477 = 2.677) = 1.807; phi Vc = 0.75 x 1.8075 x 1620 x 210 = 461.2 kN (information only).
        // The moment-transfer sign convention is not fixed in the supplied text (0.3 Mo in absolute value): NOT ASSESSED, never a conservative FAIL.
        for (pt in listOf(PanelType.EDGE, PanelType.CORNER)) {
            val r = engine.design(FlatSlabInput(panelType = pt))
            assertTrue(r.safetyChecks.none { it.name.startsWith("Punching") })
            assertFalse(r.isSafe)
            assertNotNull(r.notAssessedReason)
            assertTrue(r.notAssessedReason!!.contains("edge/corner"))
            assertTrue(r.codeNotes.any { it.contains("NOT ASSESSED") && it.contains("Information only") })
        }
        val e = engine.design(FlatSlabInput(panelType = PanelType.EDGE))
        assertTrue(e.codeNotes.any { it.contains("phi Vc(concrete only)=461.") })
    }

    @Test
    fun dropPanel_outerSection_handCalc() {
        // 6 x 6 m, 2000 x 2000 x 100 drop (>= L/3 and >= h/4, 8.2.4). Outer section d/2 from the drop edge, slab d = 215 (both directions chose phi10):
        // bo = 4 (2000 + 215) = 8860 mm; vc = min(1.807, 2.793, 0.083 (2 + 40 x 215/8860) x 5.477 = 1.350) -> phi Vc = 0.75 x 1.3505 x 8860 x 215 = 1929.4 kN.
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 6000.0, dropThickness = 100.0, dropSizeX = 2000.0, dropSizeY = 2000.0))
        val c = check(r, "Punching outside drop panel")
        assertEquals(1929.4, c.limit, 1929.4 * 0.01)
        assertTrue(c.passed)
    }

    @Test
    fun ratioAbove2_notAssessed_whenNothingFails() {
        // 4 x 9 m panel ratio 2.25 > 2 (8.10.2.3); h = 300 passes Table 8.3.1.1 (ln/33.4 = 257 mm) and punching
        val r = engine.design(FlatSlabInput(lx = 4000.0, ly = 9000.0, slabThickness = 300.0))
        assertFalse(r.isSafe)
        assertNotNull(r.notAssessedReason)
    }

    @Test
    fun ratioAbove2_knownFailure_outranksNotAssessed() {
        // same panel, h = 250 < 257 mm minimum thickness: a known failure, so no "not assessed"
        val r = engine.design(FlatSlabInput(lx = 4000.0, ly = 9000.0, slabThickness = 250.0))
        assertFalse(check(r, "Min. Thickness").passed)
        assertNull(r.notAssessedReason)
    }
}
