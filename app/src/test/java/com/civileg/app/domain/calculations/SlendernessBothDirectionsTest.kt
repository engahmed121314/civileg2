package com.civileg.app.domain.calculations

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
}
