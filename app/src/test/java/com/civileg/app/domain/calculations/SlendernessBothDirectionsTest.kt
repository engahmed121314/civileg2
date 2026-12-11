package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.SlendernessClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-4 asks for the slenderness ratio in each direction of a rectangular section, each with its own
 * effective length, and the columns page checked one direction only. These pin the second direction: the numbers are
 * worked out by hand, lambda = He / side, against Table 6-7's braced limit of 15.
 */
class SlendernessBothDirectionsTest {

    @Test
    fun `one length for both directions still checks both and the weak side governs`() {
        val c = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 3000.0, heInPlaneMm = 3000.0, tMm = 300.0,
            heOutOfPlaneMm = 3000.0, bMm = 500.0, braced = true
        )
        assertTrue(c.assessed)
        assertEquals(10.0, c.lambdaInPlane, 1e-9)
        assertEquals(6.0, c.lambdaOutOfPlane, 1e-9)
        assertFalse(c.outOfPlaneGoverns)
        assertEquals(10.0, c.lambda, 1e-9)
        assertEquals(300.0, c.tMm, 1e-9)
        assertEquals(SlendernessClass.Short, c.slendernessClass)
    }

    @Test
    fun `a longer out-of-plane length makes the other direction govern`() {
        val c = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 6000.0, heInPlaneMm = 3000.0, tMm = 300.0,
            heOutOfPlaneMm = 6000.0, bMm = 500.0, braced = true
        )
        assertEquals(10.0, c.lambdaInPlane, 1e-9)
        assertEquals(12.0, c.lambdaOutOfPlane, 1e-9)
        assertTrue(c.outOfPlaneGoverns)
        assertEquals(12.0, c.lambda, 1e-9)
        assertEquals(500.0, c.tMm, 1e-9)
        assertEquals(6000.0, c.heMm, 1e-9)
    }

    /** The case the row was opened for: the column passes in one direction and is slender in the other. */
    @Test
    fun `a column short in plane and slender out of plane is classified slender`() {
        val c = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 5000.0, heInPlaneMm = 4000.0, tMm = 300.0,
            heOutOfPlaneMm = 5000.0, bMm = 300.0, braced = true
        )
        assertEquals(4000.0 / 300.0, c.lambdaInPlane, 1e-9)
        assertEquals(5000.0 / 300.0, c.lambdaOutOfPlane, 1e-9)
        assertTrue(c.outOfPlaneGoverns)
        assertEquals(SlendernessClass.Slender, c.slendernessClass)
        assertEquals(15.0, c.shortLimit, 1e-9)
    }

    @Test
    fun `a circular section has one direction and delegates`() {
        val c = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 3000.0, heInPlaneMm = 3000.0, tMm = 400.0,
            heOutOfPlaneMm = 3000.0, bMm = 400.0, braced = true, circular = true
        )
        assertTrue(c.assessed)
        assertEquals(3000.0 / 400.0, c.lambda, 1e-9)
        assertEquals(0.0, c.lambdaOutOfPlane, 0.0)
        assertFalse(c.outOfPlaneGoverns)
    }

    @Test
    fun `a section with no second side is not assessed`() {
        val c = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 3000.0, heInPlaneMm = 3000.0, tMm = 300.0,
            heOutOfPlaneMm = 3000.0, bMm = 0.0, braced = true
        )
        assertFalse(c.assessed)
        assertNotNull(c.reason)
    }

    /**
     * Invariance: a caller with one length for both directions must get the single-direction entry's answer, which is
     * what keeps every existing caller's numbers unchanged when the engine passes one length twice.
     */
    @Test
    fun `one length for both directions agrees with the single-direction entry`() {
        val one = SlendernessClassifier.classifyStandalone(hoMm = 3000.0, heMm = 3000.0, tMm = 300.0, braced = true)
        val two = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 3000.0, heInPlaneMm = 3000.0, tMm = 300.0,
            heOutOfPlaneMm = 3000.0, bMm = 500.0, braced = true
        )
        assertEquals(one.lambda, two.lambda, 1e-9)
        assertEquals(one.slendernessClass, two.slendernessClass)
        assertEquals(one.shortLimit, two.shortLimit, 1e-9)
        assertEquals(one.tMm, two.tMm, 1e-9)
    }

    /**
     * Hand numbers, worked out on paper from the clause rather than read back from the code: Ho = 3000 mm, alpha1 = alpha2
     * = 10 (fully hinged ends, the clamp of Eq 6-35), braced, so Eq 6-33 gives He = min(3000 x 1.70, 3000 x 1.35) capped at
     * Ho = 3000 mm. On a 300 x 300 section lambda = 3000 / 300 = 10.0, under Table 6-7's braced limit of 15, so Short.
     * A test that only compares the code with itself would pass if both sides were wrong; these numbers are not from it.
     */
    @Test
    fun `a hand-computed column is lambda 10 and short`() {
        assertEquals(3000.0, EcpColumnRules.effectiveLengthBraced(3000.0, 10.0, 10.0), 1e-9)
        val c = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 3000.0, heInPlaneMm = 3000.0, tMm = 300.0,
            heOutOfPlaneMm = 3000.0, bMm = 300.0, braced = true
        )
        assertEquals(10.0, c.lambda, 1e-9)
        assertEquals(15.0, c.shortLimit, 1e-9)
        assertEquals(SlendernessClass.Short, c.slendernessClass)
    }

    /** The same column with a 6000 mm out-of-plane clear length: lambda = 6000 / 300 = 20.0, above 15, so Slender. */
    @Test
    fun `a hand-computed second direction raises the class`() {
        assertEquals(6000.0, EcpColumnRules.effectiveLengthBraced(6000.0, 10.0, 10.0), 1e-9)
        val c = SlendernessClassifier.classifyStandaloneBothDirections(
            hoMm = 6000.0, heInPlaneMm = 3000.0, tMm = 300.0,
            heOutOfPlaneMm = 6000.0, bMm = 300.0, braced = true
        )
        assertEquals(20.0, c.lambdaOutOfPlane, 1e-9)
        assertTrue(c.outOfPlaneGoverns)
        assertEquals(SlendernessClass.Slender, c.slendernessClass)
    }
}
