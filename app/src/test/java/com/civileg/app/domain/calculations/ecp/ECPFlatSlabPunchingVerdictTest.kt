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
    fun noDrop_hasNoOuterSection_andInnerMatchesHandCalc() {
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
        assertTrue(r.codeNotes.any { it.contains("NOT ASSESSED") && it.contains("item 3-b") })
        assertNotNull(r.punchingReinforcement)
        // ECP 203-2025 4-2-2-3 item 3-b (printed p.4-27): with shear reinforcement the critical section is also checked d/2 beyond the end of the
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
}
