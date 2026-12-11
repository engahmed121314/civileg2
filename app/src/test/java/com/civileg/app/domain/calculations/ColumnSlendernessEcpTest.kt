package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 205 LRFD (2008), Chapter 4 "Compression Members", printed page 4-1:
 *
 *   4.1.1 Effective Length: K shall be determined in accordance with Section 2.2.1.3.
 *   4.1.2 Design by Plastic Analysis: permitted if the column slenderness parameter
 *         lambda_c does not exceed 1.1.
 *   4.2.1: Pn = Ag Fcr (Eq. 4.1), phi_c = 0.80;
 *          for lambda_c <= 1.1: Fcr = Fy (1 - 0.384 lambda_c^2)   (Eq. 4.2)
 *          for lambda_c >  1.1: Fcr = 0.648 Fy / lambda_c^2        (Eq. 4.3)
 *          lambda_c = sqrt(Fy / Fe) (Eq. 4.4), Fe = pi^2 E / (KL/r)^2 (Eq. 4.5)
 *
 * Section 4.1 prints no limit on KL/r. The engine used to flag a column at KL/r > 100,
 * a number this chapter does not contain, and the old flag was grade-blind: the same
 * KL/r gives a different lambda_c in a different grade, because lambda_c carries Fy.
 *
 * The crossings below are computed by hand from the two values the engine itself uses,
 * so a reader can reproduce them without running anything:
 *
 *   E = 205,939 MPa        engine constant E_STEEL, ECP 205 LRFD 1.3.2 (2100 t/cm2)
 *   Fy St37 = 235.36 MPa   ECP 205 LRFD Table 1.1, 2.40 t/cm2, t <= 40 mm (10.7 mm here)
 *   Fy St52 = 353.04 MPa   3.60 t/cm2, same table and thickness band
 *
 * At the boundary lambda_c = 1.1: Fe = Fy / 1.1^2 and KL/r = pi * sqrt(E / Fe).
 *
 *   St37: Fe = 235.36 / 1.21 = 194.51 MPa -> KL/r = pi * sqrt(205939 / 194.51)
 *              = pi * 32.539 = 102.2
 *   St52: Fe = 353.04 / 1.21 = 291.77 MPa -> KL/r = pi * sqrt(205939 / 291.77)
 *              = pi * 26.572 = 83.5
 *
 * So a fixed 100 flagged St52 columns that are still in the inelastic range (Eq. 4.2)
 * and missed St37 columns that are already in the elastic one (Eq. 4.3). The flag now
 * follows Eq. 4.4: lambda_c > 1.1.
 */
class ColumnSlendernessEcpTest {

    /** IPE 300, the section the other ECP steel tests use. */
    private val ipe300 = SteelDesignEngine.SectionProperties(
        name = "IPE 300",
        h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6,
        Zx = 5.571e5, Zy = 8.05e4,
        Sx = 5.571e5, Sy = 8.05e4,
        rx = 124.9, ry = 33.5,
        A = 5380.0, J = 3.09e5
    )

    /** L for a given KL/r on the weak axis (K = 1). */
    private fun lengthFor(lambda: Double) = lambda * ipe300.ry

    private fun column(grade: SteelDesignEngine.SteelGrade, lambda: Double) =
        SteelDesignEngine().checkColumnCompression(
            Pu = 100.0, section = ipe300, grade = grade, K = 1.0, L = lengthFor(lambda)
        )

    @Test
    fun stockyColumnIsNotFlagged() {
        // KL/r = 60 -> lambda_c = 60 * 0.010761 = 0.65, well inside Eq. 4.2
        // (0.010761 = sqrt(Fy / (pi^2 E)) = sqrt(235.36 / 2032841) for St37)
        val r = column(SteelDesignEngine.SteelGrade.ST37, 60.0)
        assertFalse(r.isSlender)
        assertTrue("no warning expected for a stocky column", r.warnings.isEmpty())
    }

    @Test
    fun longColumnIsFlaggedWithTheParameterAndNoLimitClaim() {
        // KL/r = 140 -> lambda_c = 140 * 0.010761 = 1.51 > 1.1, Eq. 4.3
        val r = column(SteelDesignEngine.SteelGrade.ST37, 140.0)
        assertTrue(r.isSlender)
        val text = r.warningsEn.joinToString(" | ")
        assertTrue("warning must print the parameter: $text", text.contains("lambda_c"))
        assertFalse("the elastic-buckling warning is not the place for a limit: $text", text.contains("lambda_max"))
        assertFalse("the invented 100 limit must be gone: $text", text.contains("100"))
    }

    @Test
    fun boundaryFollowsEq44AndMovesWithTheGrade() {
        // KL/r = 90: lambda_c = 0.97 for St37 (Eq. 4.2), 1.19 for St52 (Eq. 4.3).
        // St52: sqrt(Fy / (pi^2 E)) = sqrt(353.04 / 2032841) = 0.013178 -> 90 * 0.013178 = 1.19.
        // A fixed KL/r = 100 flag called both of them stocky.
        assertFalse(column(SteelDesignEngine.SteelGrade.ST37, 90.0).isSlender)
        assertTrue(column(SteelDesignEngine.SteelGrade.ST52, 90.0).isSlender)
    }

    @Test
    fun theSlendernessRatioIsCheckedAgainstTable23() {
        // §2.2.1.2 (printed 2-8): lambda_max = 180 for a compression member, 200 for bracing and
        // secondary compression members, 300 for tension members. KL/r = 190 is over the limit and
        // KL/r = 150 is not, and the sheet prints the limit it compared against either way.
        val over = column(SteelDesignEngine.SteelGrade.ST37, 190.0)
        assertTrue(over.warningsEn.joinToString(" | ").contains("lambda_max = 180"))
        assertTrue(over.codeNotes.joinToString(" | ").contains("λmax = 180"))
        val under = column(SteelDesignEngine.SteelGrade.ST37, 150.0)
        assertFalse(under.warningsEn.joinToString(" | ").contains("lambda_max"))
        assertTrue(under.codeNotes.joinToString(" | ").contains("λmax = 180"))
    }

    @Test
    fun st37BoundarySitsAtKlOverR102() {
        // lambda_c = 1.1 at KL/r = 102.2 for St37 (arithmetic in the class comment);
        // 101 -> 1.087 and 103 -> 1.108 straddle it.
        assertFalse(column(SteelDesignEngine.SteelGrade.ST37, 101.0).isSlender)
        assertTrue(column(SteelDesignEngine.SteelGrade.ST37, 103.0).isSlender)
    }
}
