package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Independent hand calculations (ECP 203-2025 4-2-2-3, Eq 4-44, 4-46-a/b/c, Eq 6-25 beta = 1.15 interior).
 * wu = 1.4 (25 x 0.25 + 2.0) + 1.6 x 3.0 = 16.35 kN/m2, fcu = 30, gamma_c = 1.5, cover 25, phi12 -> d = 250 - 25 - 6 = 219 mm.
 * sqrt(fcu/gamma_c) = 4.4721.
 */
class ECPFlatSlabPunchingVerdictTest {
    private val engine = ECPFlatSlab()

    private fun check(r: FlatSlabResult, name: String) = r.safetyChecks.first { it.name == name }
    /** The governing punching row: the studs row when studs are designed, else the plain row. */
    private fun governingPunching(r: FlatSlabResult) =
        r.safetyChecks.firstOrNull { it.name == "Punching shear with studs (Eq 4-47)" } ?: check(r, "Punching Shear")

    @Test
    fun dropCase_outerSection_matchesHandCalc() {
        // 6 x 6 m panel, 400 mm column, 2000 x 2000 x 100 drop.
        // Q = 16.35 x 36 = 588.6 kN; load inside (2.219 m)^2 = 4.924 m2 -> 80.51 kN
        // Vu = 1.15 (588.6 - 80.51) = 584.3 kN; bo = 4 (2000 + 219) = 8876 mm
        // qc(a) = 0.8 (4 x 219 / 8876 + 0.2) x 4.4721 = 1.069 N/mm2 governs; Vc = 1.069 x 8876 x 219 = 2077 kN
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 6000.0, slabThickness = 250.0,
            dropThickness = 100.0, dropSizeX = 2000.0, dropSizeY = 2000.0))
        val c = check(r, "Punching outside drop panel")
        assertEquals(584.3, c.calculated, 584.3 * 0.01)
        assertEquals(2077.0, c.limit, 2077.0 * 0.01)
        assertTrue(c.passed)
    }

    @Test
    fun noDrop_studdedPanel_outerSectionIsAComputedRow() {
        // 6 x 7.5 m, 400 column, no drop: Q = 735.75 kN, Vu = 846.1 kN; bo = 4 (400 + 219) = 2476 mm
        // qc(a) = 1.981, (b) = 2.121, (c) = 0.316 x 4.4721 = 1.413 governs; Vc = 1.413 x 2476 x 219 = 766 kN < Vu.
        // Concrete alone fails, but qu = 846.1e3 / (2476 x 219) = 1.56 N/mm2 <= 0.45 sqrt(fcu/1.5) = 2.01 (Eq 4-47-c) and h = 250 >= 250,
        // so the section is saved with punching shear reinforcement (Eq 4-47): the check passes and studs are designed.
        val r = engine.design(FlatSlabInput())
        assertTrue(r.safetyChecks.none { it.name == "Punching outside drop panel" })
        assertTrue(r.safetyChecks.none { it.name == "Punching Shear" })
        // Concrete only: Vu 846.1 > Vc 766.3 (fails alone). The comparison is an informational row (never a verdict);
        // the verdict row is the with-studs one below.
        val conc = check(r, "Punching, concrete only (Eq 4-46): studs required")
        assertEquals(846.1, conc.calculated, 846.1 * 0.01)
        assertEquals(766.3, conc.limit, 766.3 * 0.01)
        assertFalse(conc.passed)
        assertTrue(conc.informational)
        // with studs (Eq 4-47): qsup = 1206 x 350 / (105 x 2476 x 1.15) = 1.412; min(0.537 + 1.412, 2.012) x 2476 x 219 = 1057 kN
        val c = check(r, "Punching shear with studs (Eq 4-47)")
        assertEquals(846.1, c.calculated, 846.1 * 0.01)
        assertEquals(1057.0, c.limit, 1057.0 * 0.01)
        assertTrue(c.passed)
        assertTrue(r.codeNotes.none { it.contains("NOT ASSESSED") })
        assertNotNull(r.punchingReinforcement)
        // The section d/2 beyond the last stud line (4-2-2-3, Fig 4-14) is a computed row, not a note.
        // Hand calc: s = 105, two rows -> La = 210, V = 200 + 210 + 109.5 = 519.5, bo_out = 4 sqrt(2) x 519.5 = 2938.7 mm.
        // qcup = min(0.8 (4 x 219/2938.7 + 0.2) 4.4721 = 1.782, 2.120, 0.316 x 4.4721 = 1.413, 1.70) = 1.413;
        // Vc = 1.413 x 2938.7 x 219 = 909.5 kN >= Vu 846.1 kN, so the outer section passes on concrete alone.
        val outerRow = check(r, "Punching, outer section d/2 beyond the stud zone (ECP 203-2025 4-2-2-3)")
        assertEquals(846.1, outerRow.calculated, 846.1 * 0.01)
        assertEquals(909.5, outerRow.limit, 909.5 * 0.01)
        assertTrue(outerRow.passed)
        assertNull(r.notAssessedReason)
    }

    @Test
    fun knownFailure_outranksNotAssessed() {
        // aspect ratio 1.5 > 1.3 (empirical method not applicable) AND punching fails -> FAIL, never "not assessed"
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 9000.0, slabThickness = 150.0, columnWidth = 300.0, columnDepth = 300.0))
        assertFalse(check(r, "Punching Shear").passed)
        assertFalse(r.isSafe)
        assertNull(r.notAssessedReason)
    }

    @Test
    fun notAssessed_isNeverReportedSafe_andNeverHidesKnownFailures() {
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 9000.0, slabThickness = 450.0, columnWidth = 700.0, columnDepth = 700.0))
        if (r.notAssessedReason != null) {
            assertFalse(r.isSafe)
            assertTrue(governingPunching(r).passed)
        }
        assertFalse(r.isSafe) // aspect ratio > 1.3: never a PASS from the empirical method
    }

    /**
     * Outer section outside the stud zone (4-2-2-3, Fig 4-14), hand calculation.
     * d = 250 - 25 - 6 = 219, s = floor(219/2/5)*5 = 105, column 400 x 400, fcu 30: rootF = sqrt(30/1.5) = 4.4721, lambdaS = 1.
     * Vu = 1500 kN. qcup(bo) = min(0.8(4d/bo + 0.2)rootF, 0.316(0.5+1)rootF = 2.12, 0.316 rootF = 1.4132, 1.70).
     * Eq 4-46-a governs at the outer section: bo >= (Vu x 1000/(0.8 rootF d) - 4d)/0.2 = (1914.5 - 876)/0.2 = 5192.5 mm.
     * Outline bo = 4 sqrt(Vx^2 + Vy^2) = 4 sqrt(2) V, V = 200 + La + 109.5. n = 5: La = 525, bo = 4720 (fails); n = 6: La = 630, bo = 5314 (passes).
     * The previous offset-growth estimate gave 3 rows.
     */
    @Test
    fun `outerSection_interior_needsSixRowsFor1500kN`() {
        val outer = ECPFlatSlab().outerSection(1500.0, 219.0, 105.0, 400.0, 400.0, 1.0, Math.sqrt(20.0), 400.0, 400.0)
        assertEquals(6, outer.lines)
        assertTrue(outer.ok)
    }

    @Test
    fun `outerSection_lowShear_keepsTwoRowMinimum`() {
        val outer = ECPFlatSlab().outerSection(846.0, 219.0, 105.0, 400.0, 400.0, 1.0, Math.sqrt(20.0), 400.0, 400.0)
        assertEquals(2, outer.lines)
        assertTrue(outer.ok)
    }

    @Test
    fun `outerSection_exhaustion_isNotReportedAsReached`() {
        // 1e7 kN: no layout inside the search range reaches the section. ok must be false and the section reported is the
        // last one actually computed, never a perimeter that was not reached.
        val outer = ECPFlatSlab().outerSection(1e7, 219.0, 105.0, 400.0, 400.0, 1.0, Math.sqrt(20.0), 400.0, 400.0)
        assertFalse(outer.ok)
        assertEquals(60, outer.lines)
        assertTrue(outer.bo > 0.0)
    }

    @Test
    fun `edgePanel_noStudLayout_theOuterSectionPerimeterNeedsTheColumnPosition`() {
        // Edge: bo = 2 b1 + b2 = 2 x 619 + 619 = 1857 mm, qcup = 1.4132, Vc = 574.7 kN < Vu 700 kN, qu = 1.72 <= qMax 2.012.
        // The outer section is drawn in Fig 4-14 for a column flush with the slab edge; the column position is not an input,
        // so no stud layout is produced and the punching row reports the concrete failure.
        val e = engine.punchingCheck(vu = 700.0, fcu = 30.0, fy = 350.0, slabThickness = 250.0, dropThickness = 0.0,
            columnWidth = 400.0, columnDepth = 400.0, cover = 25.0, panelType = PanelType.EDGE)
        assertFalse(e.isSafe)
        assertFalse(e.needsReinforcement)
        assertEquals(0.0, e.studDia, 0.0)
        assertTrue(e.outerBo.isNaN())
        // The same demand on an interior column does produce a layout, and the outer section is computed and reached.
        val i = engine.punchingCheck(vu = 846.0, fcu = 30.0, fy = 350.0, slabThickness = 250.0, dropThickness = 0.0,
            columnWidth = 400.0, columnDepth = 400.0, cover = 25.0, panelType = PanelType.INTERIOR)
        assertTrue(i.needsReinforcement)
        assertTrue(i.studDia > 0.0)
        assertTrue(i.outerBo > 0.0)
        assertTrue(i.outerOk)
    }
}
