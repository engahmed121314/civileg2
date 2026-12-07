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
        assertTrue(r.codeNotes.any { it.contains("studs phi") })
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
            assertTrue(r.codeNotes.any { it.contains("NOT ASSESSED") && it.contains("Information only") })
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
        assertTrue(r.codeNotes.any { it.contains("ACI 318-14 evaluated from SBC 304-CR-18 text") })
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

    // ═══════════════════════════════════════════════════════════════
    // Headline utilisation: a demand/capacity margin, not the bar fit
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun headline_isCapacityMargin_notTheBarFitRatio() {
        // The bar-fit ratio on this panel is 1500/1508 = 0.995, just under 1.0 by construction, so it used to be the
        // headline on every passing ACI/SBC panel. The headline is the largest demand/capacity member instead:
        // punching 931.6/1033.7 = 0.901, with minimum thickness 212/250 = 0.850 behind it.
        val r = engine.design(FlatSlabInput())
        assertTrue(r.isSafe)
        assertEquals(931.6 / 1033.7, r.utilizationRatio, 0.005)
        assertEquals("Governing: punching shear", r.utilizationBasis)
        val barFit = r.safetyChecks.first { it.name == "Col-strip bottom (X)" }.let { it.calculated / it.limit }
        assertTrue("the bar-fit ratio stays above the headline", barFit > r.utilizationRatio)
        assertTrue(
            "every member must be printed with its own basis",
            r.codeNotes.any { it.contains("As,req 1500 / As,prov 1508") && it.contains("(Governing: punching shear)") }
        )
        assertTrue(
            "the note must say why flexure is out of the headline",
            r.codeNotes.any { it.contains("flexure is not in the headline: it is a bar-fit ratio, not a capacity margin") }
        )
    }

    @Test
    fun headline_flexureJoinsTheComparisonWhenItFails() {
        // 8 m panel, 200 mm, 20 kN/m2 live: As,req > As,prov, so the bar-fit ratio is a real fail and enters the same
        // max. Punching is far larger here, which is the point: a flexure shortfall is never dropped, it competes.
        val r = engine.design(FlatSlabInput(lx = 8000.0, ly = 8000.0, slabThickness = 200.0, liveLoad = 20.0))
        assertFalse(r.isSafe)
        assertTrue(r.utilizationBasis!!.endsWith("punching shear"))
        assertTrue(r.codeNotes.any { it.contains("flexure is in the headline because As,req > As,prov") })
    }

    @Test
    fun edgeColumn_basisNamesAMember_andTheNoteCarriesNoRowWithoutANumber() {
        // Punching cannot be formed at an edge column, so it is not one of the members. The note lists the members
        // that exist and the basis names the one that governs; it never carries a row that says a check is missing,
        // and the panel is never a pass in that state.
        val r = engine.design(FlatSlabInput(panelType = PanelType.EDGE))
        assertFalse("an edge panel is never a pass while punching is not formed", r.isSafe)
        assertFalse(r.utilizationBasis!!.startsWith("Largest assessed"))
        assertTrue(r.utilizationBasis!!.startsWith("Governing: "))
        val note = r.codeNotes.first { it.startsWith("Utilisation members:") }
        assertFalse(note.contains("assessed", ignoreCase = true))
        assertTrue(note.contains("deflection") && note.contains("minimum thickness") && note.contains("headline"))
    }
}
