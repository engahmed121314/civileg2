// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Hand checks (ACI 318-14 clause numbers, read from SBC 304-CR-2018) (ACI 318-14 clause numbers;
 * Default input: 6.0 x 7.5 m interior panel, h = 250, 400 x 400 column, f'c 30 entered directly (no 0.8 x fcu conversion on SBC / ACI), fy 400, LL 3, finish 2, cover 25.
 * d (22.6.2.1, average of two layers) = 250 - 25 - 12 = 213 mm. sqrt(f'c) = 5.477.
 */
class ACIFlatSlabClauseTest {
    private val engine = ACIFlatSlab()
    private fun check(r: FlatSlabResult, name: String) = r.safetyChecks.first { it.name == name }

    @Test
    fun interior_punching_handCalc() {
        // Loads: the page's own ACI pair, wu = 1.2 D + 1.6 L (ACI 318 5.3.1), not the SBC one.
        //   D = 25 x 0.25 + 2 = 8.25 kN/m2 (25 kN/m3 is an app assumption, not printed); wu = 1.2 x 8.25 + 1.6 x 3 = 9.90 + 4.80 = 14.70 kN/m2.
        // Q = wu x 6 x 7.5 = 14.70 x 45 = 661.5 kN.
        // Section (22.6.4.1 a, d/2 from the column): b1 = b2 = 400 + 213 = 613 mm, bo = 4 x 613 = 2452 mm, bo d = 522,276 mm2.
        // vc, Table 22.6.5.2: min(0.33 sqrt(f'c) = 0.33 x 5.477 = 1.807; 0.17 (1 + 2/beta) sqrt(f'c) = 0.17 x 3 x 5.477 = 2.793;
        //   0.083 (2 + alpha_s d / bo) sqrt(f'c) = 0.083 x (2 + 40 x 213 / 2452 = 5.475) x 5.477 = 2.489) = 1.807 MPa.
        //   phi Vc = 0.75 x 1.807 x 522,276 = 707.8 kN (phi = 0.75, Table 21.2.1 b). It does not move with the load.
        // Moment transfer (8.10.7.2, equal spans): Msc = 0.035 x qLu x l2 x ln^2, qLu = 1.6 x 3 = 4.80.
        //   X: 0.035 x 4.80 x 7.5 x 5.6^2 = 39.51 kN.m; Y: 0.035 x 4.80 x 6.0 x 7.1^2 = 50.81 kN.m; sum 90.33 kN.m.
        // gamma_v = 1 - 1/(1 + 2/3 sqrt(b1/b2)) = 0.4 (8.4.4.2.2). J = d b1^3/6 + b1 d^3/6 + d b2 b1^2/2 = 8.177e9 + 0.987e9 + 24.532e9 = 3.3696e10 mm4 (R22.6.5.1).
        // Stress at the corner (absolute-value sum): v = 661.5e3 / 522,276 + 0.4 x 90.33e6 x 306.5 / 3.3696e10 = 1.2666 + 0.3286 = 1.5952 MPa
        //   -> equivalent Vu = 1.5952 x 522,276 = 833.1 kN > phi Vc = 707.8 kN: studs still required.
        // Studs (22.6.8, Table 22.6.6.1: vc,stud = 0.25 sqrt(f'c) = 1.369 MPa). The layout is the lightest that carries the
        // demand: vs,req = 1.5952 / 0.75 - 1.369 = 0.758 MPa, which phi 12 at 0.714 does not reach and phi 14 does.
        //   phi14 x 6 per line @ 155 mm: Av = 6 x 153.94 = 923.6 mm2,
        //   vs = Av fyt / (s bo) = 923.6 x 400 / (155 x 2452) = 0.972 MPa (>= 0.17 sqrt(f'c) = 0.931, 22.6.8.2).
        //   phi Vn = 0.75 x (1.369 + 0.972) x 522,276 = 917.1 kN >= 833.1 kN. Cap 0.66 sqrt(f'c) = 3.615 MPa (Table 22.6.6.2) >= 1.595 MPa.
        // The numbers no longer equal the SBC engine's: SBC 304-CR-18 Table 5.3.1 keeps 1.4 D + 1.7 L on the same clauses.
        val r = engine.design(FlatSlabInput())
        // Concrete only: Vu 833.1 > phi Vc 707.8, so studs are needed. The comparison is an informational row (never a verdict);
        // the verdict row is the with-studs one below.
        val conc = check(r, "Punching, concrete only (Table 22.6.5.2): studs required")
        assertEquals(833.14, conc.calculated, 833.14 * 0.01)
        assertEquals(707.8, conc.limit, 707.8 * 0.01)
        assertFalse(conc.passed)
        assertTrue(conc.informational)
        assertTrue(r.safetyChecks.none { it.name == "Punching Shear" })
        val s = check(r, "Punching shear with studs (22.6.6, 22.6.8)")
        assertTrue(s.passed)
        assertEquals(917.14, s.limit, 917.14 * 0.01)
        assertTrue(r.codeNotes.any { it.contains("studs phi") })
        assertNull(r.notAssessedReason)
    }

    /**
     * The studs branch keeps its own witness: the 3.0 kN/m2 case above now sits where the concrete alone is over the
     * limit by less than the old load case was, so this one shows a load the concrete cannot carry and the studs can.
     *
     * wu = 1.2 x 8.25 + 1.6 x 4.0 = 9.90 + 6.40 = 16.30 kN/m2; Q = 16.30 x 45 = 733.5 kN; qLu = 1.6 x 4.0 = 6.40.
     * Msc X = 0.035 x 6.40 x 7.5 x 5.6^2 = 52.68, Y = 0.035 x 6.40 x 6.0 x 7.1^2 = 67.75, sum 120.44 kN.m.
     * v = 733.5e3 / 522,276 + 0.4 x 120.44e6 x 306.5 / 3.3696e10 = 1.4044 + 0.4382 = 1.8426 MPa -> Vu = 962.3 kN.
     * 962.3 > phi Vc 707.8, so studs are required; 962.3 <= phi Vn 1033.7 (phi16 x 6 @ 155, vs = 1.270), so the studs carry it.
     */
    @Test
    fun aHeavierLiveLoadStillNeedsStudsAndTheStudsCarryIt() {
        val r = engine.design(FlatSlabInput(liveLoad = 4.0))
        val conc = check(r, "Punching, concrete only (Table 22.6.5.2): studs required")
        assertEquals(962.3, conc.calculated, 962.3 * 0.01)
        assertFalse(conc.passed)
        val s = check(r, "Punching shear with studs (22.6.6, 22.6.8)")
        assertTrue(s.passed)
        assertEquals(1033.7, s.limit, 1033.7 * 0.01)
    }

    @Test
    fun interior_staticMoment_handCalc() {
        // 8.10.3.2 (ACI 318-14): Mo = wu l2 ln^2 / 8. wu = 14.70 kN/m2 (ACI 318 5.3.1: 1.2 x 8.25 + 1.6 x 3.0, see the punching test).
        // X direction: ln = 6000 - 400 = 5600 mm (>= 0.65 x 6000 = 3900, 8.10.3.2.1), l2 = 7.5 m: Mo = 14.70 x 7.5 x 5.6^2 / 8 = 14.70 x 7.5 x 31.36 / 8 = 3457.4 / 8 = 432.2 kN.m.
        // Y direction: ln = 7500 - 400 = 7100 mm, l2 = 6.0 m: Mo = 14.70 x 6.0 x 7.1^2 / 8 = 14.70 x 6.0 x 50.41 / 8 = 555.8 kN.m.
        val r = engine.design(FlatSlabInput())
        assertEquals(432.2, r.panelMomentX, 432.2 * 0.005)
        assertEquals(555.8, r.panelMomentY, 555.8 * 0.005)
    }

    @Test
    fun edgeAndCorner_punching_notAssessed_numbersAsInformation() {
        // Edge column, edge section: walls 506.5 + 613 + 506.5 = 1626 mm, alpha_s = 30:
        // vc = min(1.807, 2.793, 0.083 (2 + 30 x 213/1626) x 5.477 = 2.696) = 1.807; phi Vc = 0.75 x 1.807 x 1626 x 213 = 469.4 kN (information only).
        // The moment-transfer sign convention is not fixed in the supplied text (0.3 Mo in absolute value), so the
        // check is not made: the note names it and gives that reason, and never a verdict word in front of it.
        for (pt in listOf(PanelType.EDGE, PanelType.CORNER)) {
            val r = engine.design(FlatSlabInput(panelType = pt))
            // none {} is true of an empty list: an edge or corner panel is still designed, so the panel moments and
            // the reinforcement rows have to be there before the absence of a punching row means anything.
            assertTrue("$pt must emit its other rows: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
            assertTrue(r.safetyChecks.none { it.name.startsWith("Punching") })
            assertFalse(r.isSafe)
            assertNotNull(r.notAssessedReason)
            assertTrue(r.notAssessedReason!!.contains("edge/corner"))
            // The note names the check that did not run and the reason it could not be formed, with no status word in
            // front of it. The information-only numbers beside it are unchanged, so that half still prints.
            val note = r.codeNotes.first { it.contains("Punching at an edge/corner column") }
            assertTrue("$pt: the note must name the check that did not run: $note", note.contains("was not made"))
            assertTrue("$pt: the note must give the reason: $note", note.contains("not fixed in the supplied"))
            assertTrue("$pt: the information-only numbers stay: $note", note.contains("Information only"))
            assertFalse("$pt: no verdict word in front of the note: $note", note.contains("NOT ASSESSED"))
            // And the reason sentence behind the card carries no prefix either.
            assertFalse("$pt: the reason must not carry the old prefix: ${r.notAssessedReason}",
                r.notAssessedReason!!.startsWith("Not assessed"))
        }
        val e = engine.design(FlatSlabInput(panelType = PanelType.EDGE))
        assertTrue(e.codeNotes.any { it.contains("phi Vc(concrete only)=469.") })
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
    fun aciLabel_isVisibleInNotes() {
        val r = engine.design(FlatSlabInput())
        assertTrue(r.codeNotes.any { it.contains("ACI 318 evaluated from SBC 304 text") })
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
