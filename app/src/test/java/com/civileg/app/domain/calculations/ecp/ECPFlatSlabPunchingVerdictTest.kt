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

    /** Punching d from the designed column-strip top bars: mean of the two layers, h - c - (3 dX + dY) / 4. */
    private fun punchD(r: FlatSlabResult, h: Double = 250.0, c: Double = 25.0) =
        h - c - (3.0 * r.columnStripTopRebar.diameter + r.columnStripTopRebarY!!.diameter) / 4.0
    /** Eq 4-46 concrete capacity in kN, fcu 30 (lambda_s = 1 for d <= 1000), square column side a, perimeter bo. */
    private fun vcEq446(d: Double, bo: Double, alpha: Double = 4.0): Double {
        val rootF = Math.sqrt(30.0 / 1.5)
        val q = minOf(0.8 * (alpha * d / bo + 0.2) * rootF, 0.316 * 1.5 * rootF, 0.316 * rootF, 1.70)
        return q * bo * d / 1000.0
    }

    private fun check(r: FlatSlabResult, name: String) = r.safetyChecks.first { it.name == name }
    /** The governing punching row: the studs row when studs are designed, else the plain row. */
    private fun governingPunching(r: FlatSlabResult) =
        r.safetyChecks.firstOrNull { it.name == "Punching shear with studs (Eq 4-47)" } ?: check(r, "Punching Shear")

    @Test
    fun dropCase_outerSection_matchesHandCalc() {
        // 6 x 6 m panel, 400 mm column, 2000 x 2000 x 100 drop.
        // d is the mean of the two layers of the designed column-strip top bars (punchD), not a fixed 219.
        // Q = 16.35 x 36 = 588.6 kN; load inside (2000 + d)^2 x 16.35; Vu = 1.15 (Q - inside); bo = 4 (2000 + d);
        // Vc = min(Eq 4-46 a/b/c, 1.70) x bo x d, evaluated by vcEq446 from that d.
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 6000.0, slabThickness = 250.0,
            dropThickness = 100.0, dropSizeX = 2000.0, dropSizeY = 2000.0))
        val c = check(r, "Punching outside drop panel")
        val d = punchD(r)
        val vu = 1.15 * (588.6 - 16.35 * (2000.0 + d) * (2000.0 + d) / 1e6)
        assertEquals(vu, c.calculated, 0.5)
        assertEquals(vcEq446(d, 4.0 * (2000.0 + d)), c.limit, 0.5)
        assertTrue(c.passed)
    }

    @Test
    fun noDrop_hasNoOuterSection_andInnerMatchesHandCalc() {
        // 6 x 7.5 m, 400 column, no drop: Q = 735.75 kN, Vu = 846.1 kN; d = punchD (mean of the two layers of the designed top bars), bo = 4 (400 + d)
        // qc(c) = 0.316 x 4.4721 = 1.413 governs; Vc = vcEq446(d, bo) < Vu.
        // Concrete alone fails, but qu = 846.1e3 / (bo x d) <= 0.45 sqrt(fcu/1.5) = 2.01 (Eq 4-47-c) and h = 250 >= 250,
        // so the section is saved with punching shear reinforcement (Eq 4-47): the check passes and studs are designed.
        val r = engine.design(FlatSlabInput())
        assertTrue(r.safetyChecks.none { it.name == "Punching outside drop panel" })
        assertTrue(r.safetyChecks.none { it.name == "Punching Shear" })
        // Concrete only: Vu 846.1 > Vc = vcEq446 (fails alone). The comparison is an informational row (never a verdict);
        // the verdict row is the with-studs one below.
        val conc = check(r, "Punching, concrete only (Eq 4-46): studs required")
        assertEquals(846.1, conc.calculated, 846.1 * 0.01)
        val d = punchD(r)
        assertEquals(vcEq446(d, 4.0 * (400.0 + d)), conc.limit, 0.5)
        assertFalse(conc.passed)
        assertTrue(conc.informational)
        // with studs (Eq 4-47): the capacity must cover Vu and is capped by Eq 4-47-c (0.45 sqrt(fcu/1.5) = 2.012 N/mm2)
        val c = check(r, "Punching shear with studs (Eq 4-47)")
        assertEquals(846.1, c.calculated, 846.1 * 0.01)
        assertTrue(c.limit >= 846.1)
        assertTrue(c.passed)
        assertTrue(r.codeNotes.any { it.contains("NOT ASSESSED") && it.contains("item 3-b") })
        assertNotNull(r.punchingReinforcement)
        // ECP 203-2025 4-2-2-3 item 3-b: with shear reinforcement the critical section is also checked d/2 beyond the end of the
        // reinforced zone (Fig 4-14). That section is not implemented, so the verdict stays INCOMPLETE (never SAFE) while nothing else fails.
        assertNotNull(r.notAssessedReason)
        assertTrue(r.notAssessedReason!!.startsWith("Not assessed:"))
        assertTrue(r.notAssessedReason!!.contains("item 3-b"))
        assertFalse(r.isSafe)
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
     * d = 250 - 25 - 6 = 219, s = floor(219/2/5)*5 = 105, column 400 x 400, fcu 30: rootF = sqrt(30/1.5) = 4.4721, lambdaS = 1.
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
