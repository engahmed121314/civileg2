package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.SlendernessClassifier
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ECP 203-2025 6-4-5-1: the effective buckling length of a column.
 *
 * Braced: He = Ho [0.7 + 0.05 (a1 + a2)] <= Ho, or He = Ho [0.85 + 0.05 amin] <= Ho, "the smaller of".
 * Unbraced: He = Ho [1.0 + 0.15 (a1 + a2)] >= Ho, or He = Ho [2.0 + 0.3 amin] >= Ho, "the smaller of".
 * a is Eq 6-35 on the same page: at most 10 for a hinged end, at least 1 for a fully fixed one.
 *
 * The expected numbers below come off that page, not out of EcpColumnRules. Each one shows its substitution, so a
 * failure says which constant moved rather than only that the answer changed.
 */
class EcpEffectiveLengthClauseTest {

    @Test
    fun unbracedHingedAtBothEndsIsFourTimesHo() {
        // min(3000 x (1.0 + 0.15 x 20), 3000 x (2.0 + 0.3 x 10)) = min(12000, 15000) = 12000, and 6-34 does not let it
        // fall below Ho.
        assertEquals(12000.0, EcpColumnRules.effectiveLengthUnbraced(3000.0, 10.0, 10.0), 1e-9)
    }

    @Test
    fun unbracedFullyFixedAtBothEndsIsOnePointThreeTimesHo() {
        // min(3000 x (1.0 + 0.15 x 2), 3000 x (2.0 + 0.3 x 1)) = min(3900, 6900) = 3900.
        assertEquals(3900.0, EcpColumnRules.effectiveLengthUnbraced(3000.0, 1.0, 1.0), 1e-9)
    }

    @Test
    fun bracedFullyFixedAtBothEndsIsZeroPointEightTimesHo() {
        // min(3000 x (0.7 + 0.05 x 2), 3000 x (0.85 + 0.05 x 1)) = min(2400, 2700) = 2400, and 6-33 does not let it rise
        // above Ho.
        assertEquals(2400.0, EcpColumnRules.effectiveLengthBraced(3000.0, 1.0, 1.0), 1e-9)
    }

    @Test
    fun bracedHingedAtBothEndsStopsAtHo() {
        // min(3000 x (0.7 + 0.05 x 20), 3000 x (0.85 + 0.05 x 10)) = min(5100, 4050) = 4050, and 6-33 caps it at Ho.
        assertEquals(3000.0, EcpColumnRules.effectiveLengthBraced(3000.0, 10.0, 10.0), 1e-9)
    }

    @Test
    fun aRectangleIsCheckedInBothDirectionsAgainstTheSameTable() {
        // 6-4-4: the slenderness ratio of a rectangular section is computed in both directions and equals
        // He/t. 300 x 1200 at Ho 3.0 m, unbraced, hinged at both ends: in plane He 12000 over the depth 1200, out of
        // plane Ho over the width 300 with k = 1.0. Both are 10.0, the unbraced Table 6-7 limit, so the section is short
        // in each direction - where the old single check, He over min(width, depth) = 40.0, refused it above Table 6-8.
        val inPlane = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 12000.0, tMm = 1200.0, braced = false)
        val outOfPlane = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 3000.0, tMm = 300.0, braced = false)
        assertEquals(10.0, inPlane.lambda, 1e-9)
        assertEquals(10.0, outOfPlane.lambda, 1e-9)
        assertEquals(10.0, inPlane.shortLimit, 1e-9)
    }
}
