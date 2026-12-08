package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Independent hand calculations (ECP 203-2025 4-2-2-3, Eq 4-44, 4-46-a/b/c, Eq 6-25 beta = 1.15 interior).
 * wu = 1.4 (25 x 0.25 + 2.0) + 1.6 x 3.0 = 16.35 kN/m2, fcu = 30, gamma_c = 1.5, cover 25. The strips choose a
 * phi 12 in X and a phi 14 in Y, and the two directions sit in two layers, so the two-way depth is their average:
 * d = 250 - 25 - 0.75 x 12 - 0.25 x 14 = 212.5 mm (ECP 4-2-2-3 defines d only as the effective slab depth).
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
        // Q = 16.35 x 36 = 588.6 kN; the slab-only depth is 250 - 25 - 12 = 213 mm here (both directions phi 12),
        // load inside (2.213 m)^2 = 4.897 m2 -> 80.07 kN; Vu = 1.15 (588.6 - 80.07) = 584.8 kN
        // bo = 4 (2000 + 213) = 8852 mm; qc(a) = 0.8 (4 x 213 / 8852 + 0.2) x 4.4721 = 1.060 N/mm2 governs;
        // Vc = 1.060 x 8852 x 213 = 1998 kN
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 6000.0, slabThickness = 250.0,
            dropThickness = 100.0, dropSizeX = 2000.0, dropSizeY = 2000.0))
        val c = check(r, "Punching outside drop panel")
        assertEquals(584.8, c.calculated, 584.8 * 0.01)
        assertEquals(1998.4, c.limit, 1998.4 * 0.01)
        assertTrue(c.passed)
    }

    @Test
    fun noDrop_hasNoOuterSection_andInnerMatchesHandCalc() {
        // 6 x 7.5 m, 400 column, no drop: Q = 735.75 kN, Vu = 846.1 kN; d = 212.5 mm (X phi 12, Y phi 14),
        // bo = 4 (400 + 212.5) = 2450 mm; qc(a) = 1.98, (b) = 2.12, (c) = 0.316 x 4.4721 = 1.413 governs;
        // Vc = 1.413 x 2450 x 212.5 = 735.7 kN < Vu.
        // Concrete alone fails, but qu = 846.1e3 / (2450 x 212.5) = 1.63 N/mm2 <= 0.45 sqrt(fcu/1.5) = 2.01 (Eq 4-47-c) and h = 250 >= 250,
        // so the section is saved with punching shear reinforcement (Eq 4-47): the check passes and studs are designed.
        val r = engine.design(FlatSlabInput())
        assertTrue(r.safetyChecks.none { it.name == "Punching outside drop panel" })
        assertTrue(r.safetyChecks.none { it.name == "Punching Shear" })
        // Concrete only: Vu 846.1 > Vc 766.3 (fails alone). The comparison is an informational row (never a verdict);
        // the verdict row is the with-studs one below.
        val conc = check(r, "Punching, concrete only (Eq 4-46): studs required")
        assertEquals(846.1, conc.calculated, 846.1 * 0.01)
        assertEquals(735.7, conc.limit, 735.7 * 0.01)
        assertFalse(conc.passed)
        assertTrue(conc.informational)
        // with studs (Eq 4-47): qsup = 1206 x 350 / (105 x 2450 x 1.15) = 1.427; min(0.537 + 1.427, 2.012) x 2450 x 212.5 = 1022 kN
        val c = check(r, "Punching shear with studs (Eq 4-47)")
        assertEquals(846.1, c.calculated, 846.1 * 0.01)
        assertEquals(1022.5, c.limit, 1022.5 * 0.01)
        assertTrue(c.passed)
        assertNotNull(r.punchingReinforcement)
        // ECP 203-2025 4-2-2-3 item 3-b: with shear reinforcement the critical section d/2 beyond the end of the
        // reinforced zone is also checked (Fig 4-14). It used to be unbuilt, which held this panel at INCOMPLETE;
        // it is built now, so the panel reads SAFE.
        // The row count is set by item 6, not by the outer section alone: the reinforcement must reach
        // L/6 of the larger bay from the column axis, 7500/6 = 1250 mm, so with s = 105 and c/2 = 200 it is 10 rows
        // (200 + 10 x 105 = 1250 mm), not the 2 the outer section alone needed. bo_out = 4 sqrt2 (1250 + 109.5) =
        // 4 sqrt2 (1250 + 106.25) = 7672 mm, qc(a) = 0.8 (4 x 212.5 / 7672 + 0.2) x 4.4721 = 1.112 governs,
        // Vc = 1.112 x 7672 x 212.5 = 1813 kN.
        val outer = r.safetyChecks.first { it.name == "Punching d/2 beyond the studs (Eq 4-46)" }
        assertEquals(846.1, outer.calculated, 846.1 * 0.01)
        assertEquals(1812.8, outer.limit, 1812.8 * 0.01)
        assertTrue(outer.passed)
        assertNull(r.notAssessedReason)
        assertTrue(r.isSafe)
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
     * Outer section outside the stud zone (4-2-2-3 item 6, Fig 4-14), hand calculation.
     * The helper is driven here with d = 219 mm explicitly, s = floor(219/2/5)*5 = 105, column 400 x 400, fcu 30:
     * rootF = sqrt(30/1.5) = 4.4721, lambdaS = 1. (The page itself now forms d = 212.5 mm for this panel.)
     * Vu = 1500 kN. qcup(bo) = min(0.8(4d/bo + 0.2)rootF, 0.316(0.5+1)rootF = 2.12, 0.316 rootF = 1.4132, 1.70).
     * Eq 4-46-a governs at the outer section: bo >= (Vu x 1000/(0.8 rootF d) - 4d)/0.2 = (1914.5 - 876)/0.2 = 5192.5 mm.
     * Outline bo = 4 sqrt(Vx^2 + Vy^2) = 4 sqrt(2) V, V = 200 + La + 109.5. n = 5: La = 525, bo = 4720 (fails); n = 6: La = 630, bo = 5314 (passes).
     * The previous offset-growth estimate gave 3 rows.
     */
    @Test
    fun `outerSection_interior_needsSixRowsFor1500kN`() {
        val rows = ECPFlatSlab().outerSectionLines(1500.0, 219.0, 105.0, 400.0, 400.0, 1.0, Math.sqrt(20.0), 400.0, 400.0)
        assertEquals(6, rows)
    }

    @Test
    fun `outerSection_lowShear_keepsTwoRowMinimum`() {
        assertEquals(2, ECPFlatSlab().outerSectionLines(846.0, 219.0, 105.0, 400.0, 400.0, 1.0, Math.sqrt(20.0), 400.0, 400.0))
    }
}
