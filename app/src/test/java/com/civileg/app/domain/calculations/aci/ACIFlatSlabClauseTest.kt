package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test
import com.civileg.app.domain.calculations.noteValueAfter
import com.civileg.app.domain.calculations.fsT

/**
 * Hand checks (ACI 318-14 clause numbers, read from SBC 304-CR-2018) (ACI 318-14 clause numbers;
 * Default input: 6.0 x 7.5 m interior panel, h = 250, 400 x 400 column, f'c 30 entered directly (no 0.8 x fcu conversion on SBC / ACI), fy 400, LL 3, finish 2, cover 25.
 * d (22.6.2.1, average of two layers) = 250 - 25 - 12 = 213 mm. sqrt(f'c) = 5.477.
 */
class ACIFlatSlabClauseTest {
    private val engine = ACIFlatSlab()
    /** The edge/corner note's opening in the page language: the engine writes that note with fsT, so an English
     *  literal would not find it in the Arabic build and the lookup would throw instead of failing on a value. */
    private val edgeNotePrefix = fsT("الثقب عند عمود طرفي/ركني: ", "Punching at an edge/corner column:")
    private fun check(r: FlatSlabResult, name: String) = r.safetyChecks.first { it.name == name }

    @Test
    fun interior_punching_handCalc() {
        // Loads: the ACI case is the SBC one (label "ACI 318-14 evaluated from SBC 304-CR-18 text"): wu = 1.4 D + 1.7 L, SBC 304-CR-18 Table 5.3.1 b.
        //   D = 25 x 0.25 + 2 = 8.25 kN/m2 (25 kN/m3 is an app assumption, not printed); wu = 1.4 x 8.25 + 1.7 x 3 = 11.55 + 5.10 = 16.65 kN/m2.
        // Q = wu x 6 x 7.5 = 16.65 x 45 = 749.25 kN.
        // Section (22.6.4.1 a, d/2 from the column): b1 = b2 = 400 + 213 = 613 mm, bo = 4 x 613 = 2452 mm, bo d = 522,276 mm2.
        // vc, Table 22.6.5.2: min(0.33 sqrt(f'c) = 0.33 x 5.477 = 1.807; 0.17 (1 + 2/beta) sqrt(f'c) = 0.17 x 3 x 5.477 = 2.793;
        //   0.083 (2 + alpha_s d / bo) sqrt(f'c) = 0.083 x (2 + 40 x 213 / 2452 = 5.475) x 5.477 = 2.489) = 1.807 MPa.
        //   phi Vc = 0.75 x 1.807 x 522,276 = 707.8 kN (phi = 0.75, Table 21.2.1 b).
        // Moment transfer (8.10.7.2, equal spans): Msc = 0.035 x qLu x l2 x ln^2, qLu = 1.7 x 3 = 5.10.
        //   X: 0.035 x 5.10 x 7.5 x 5.6^2 = 41.98 kN.m; Y: 0.035 x 5.10 x 6.0 x 7.1^2 = 53.98 kN.m; sum 95.96 kN.m.
        // gamma_v = 1 - 1/(1 + 2/3 sqrt(b1/b2)) = 0.4 (8.4.4.2.2). J = d b1^3/6 + b1 d^3/6 + d b2 b1^2/2 = 8.177e9 + 0.987e9 + 24.532e9 = 3.3696e10 mm4 (R22.6.5.1).
        // Stress at the corner (absolute-value sum): v = 749.25e3 / 522,276 + 0.4 x 95.96e6 x 306.5 / 3.3696e10 = 1.4346 + 0.3491 = 1.7837 MPa
        //   -> equivalent Vu = 1.7837 x 522,276 = 931.6 kN > phi Vc = 707.8 kN: studs required.
        // Studs (22.6.8, Table 22.6.6.1: vc,stud = 0.25 sqrt(f'c) = 1.369 MPa): phi16 x 6 per line @ 155 mm: Av = 6 x 201.06 = 1206.4 mm2,
        //   vs = Av fyt / (s bo) = 1206.4 x 400 / (155 x 2452) = 1.270 MPa (>= 0.17 sqrt(f'c) = 0.931, 22.6.8.2).
        //   phi Vn = 0.75 x (1.369 + 1.270) x 522,276 = 1033.7 kN >= 931.6 kN. Cap 0.66 sqrt(f'c) = 3.615 MPa (Table 22.6.6.2) >= 1.784 MPa.
        // The numbers equal the SBC engine's because ACI uses the SBC load case and the same clauses.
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
        assertEquals(1033.7, s.limit, 1033.7 * 0.01)
        // The studs note belongs to the with-studs row: the two stresses in it are the studs that row's limit was
        // computed from, so the note is selected by its own prefix and its numbers are read as numbers.
        // The note is wrapped in a localized label by the engine ("Punching: ..." / the Arabic equivalent), so it does
        // not start with the stud callout, and the prefix is built with the engine's own helper: an English literal
        // here would not find the note in the Arabic build at all.
        val studsNote = r.codeNotes.first { it.startsWith(fsT("الثقب: مسامير phi16", "Punching: studs phi16")) }
        assertEquals(155.0, noteValueAfter(studsNote, "@ "), 0.5)   // the stud spacing the row was sized at, whole mm
        assertEquals(1.270, noteValueAfter(studsNote, "vs = "), 0.001)
        assertEquals(1.369, noteValueAfter(studsNote, "vc(studs) = "), 0.001)
        assertNull(r.notAssessedReason)
    }

    @Test
    fun interior_staticMoment_handCalc() {
        // SBC 304-CR-18 8.10.3.2 (ACI 318-14): Mo = wu l2 ln^2 / 8. wu = 16.65 kN/m2 (Table 5.3.1 b: 1.4 x 8.25 + 1.7 x 3, see the punching test).
        // X direction: ln = 6000 - 400 = 5600 mm (>= 0.65 x 6000 = 3900, 8.10.3.2.1), l2 = 7.5 m: Mo = 16.65 x 7.5 x 5.6^2 / 8 = 16.65 x 7.5 x 31.36 / 8 = 3916.0 / 8 = 489.5 kN.m.
        // Y direction: ln = 7500 - 400 = 7100 mm, l2 = 6.0 m: Mo = 16.65 x 6.0 x 7.1^2 / 8 = 16.65 x 6.0 x 50.41 / 8 = 629.5 kN.m.
        val r = engine.design(FlatSlabInput())
        assertEquals(489.5, r.panelMomentX, 489.5 * 0.005)
        assertEquals(629.5, r.panelMomentY, 629.5 * 0.005)
    }

    @Test
    fun edgeAndCorner_punching_notAssessed_numbersAsInformation() {
        // Edge column, edge section: walls 506.5 + 613 + 506.5 = 1626 mm, alpha_s = 30:
        // vc = min(1.807, 2.793, 0.083 (2 + 30 x 213/1626) x 5.477 = 2.696) = 1.807; phi Vc = 0.75 x 1.807 x 1626 x 213 = 469.4 kN (information only).
        // The moment-transfer sign convention is not fixed in the supplied text (0.3 Mo in absolute value): NOT ASSESSED, never a conservative FAIL.
        for (pt in listOf(PanelType.EDGE, PanelType.CORNER)) {
            val r = engine.design(FlatSlabInput(panelType = pt))
            assertTrue(r.safetyChecks.none { it.name.startsWith("Punching") })
            assertFalse(r.isSafe)
            assertNotNull(r.notAssessedReason)
            assertTrue(r.notAssessedReason!!.contains("edge/corner"))
            // Both fragments must come from the same note: two fragments sitting in two different notes satisfied the
            // old assertion while no single note said both.
            val naNote = r.codeNotes.first { it.startsWith(edgeNotePrefix) }
            assertTrue(naNote.contains("NOT ASSESSED"))
            assertTrue(naNote.contains("Information only"))
        }
        val e = engine.design(FlatSlabInput(panelType = PanelType.EDGE))
        // 469.4 as a number, on the edge/corner note: the old fragment "469." also accepts 469.0, 469.9 and 4690.
        // Tolerance 0.2 = the hand number's own precision (vc is quoted to three decimals, and 0.0005 of vc at
        // bo = 1626 mm and d = 213 mm is 0.13 kN) plus the print's one decimal (0.05 kN).
        val edgeNote = e.codeNotes.first { it.startsWith(edgeNotePrefix) }
        assertEquals(469.4, noteValueAfter(edgeNote, "phi Vc(concrete only)="), 0.2)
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
        // The label is provenance and two notes carry it on purpose: the code-reference note IS the label, and the load
        // note begins with it and a colon to say where the load case comes from. So the measure is one note equal to
        // the label, not one note containing it.
        val label = "ACI 318-14 evaluated from SBC 304-CR-18 text"
        assertEquals("exactly one note is the provenance label", 1, r.codeNotes.count { it == label })
        assertTrue("the load note starts with the label and a colon", r.codeNotes.any { it.startsWith("$label:") })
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
