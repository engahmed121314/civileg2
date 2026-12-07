package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The one rule every footing engine reads its service actions through. The numbers here are chosen so the two paths
 * cannot agree by accident: 210 / 1.4 = 150, and the entered service moment is 180, so a design that divided the
 * factored moment would print 150 where the engineer entered 180.
 */
class FootingServiceActionsTest {

    @Test
    fun `the entered service triple is used as entered and nothing is divided`() {
        val r = FootingServiceActions.resolve(
            factoredAxialKn = 1400.0, factoredMomentXKnM = 210.0, factoredMomentYKnM = 70.0,
            serviceAxialKn = 1000.0, serviceMomentXKnM = 180.0, serviceMomentYKnM = 44.0,
            combinationFactor = 1.4
        )
        assertEquals(1000.0, r.axialKn, 1e-9)
        assertEquals(180.0, r.momentXKnM, 1e-9)
        assertEquals(44.0, r.momentYKnM, 1e-9)
    }

    @Test
    fun `a service axial load with no moments keeps the legacy conversion`() {
        val r = FootingServiceActions.resolve(1400.0, 0.0, 0.0, 1000.0, null, null, 1.4)
        assertEquals(1000.0, r.axialKn, 1e-9)
        assertEquals(0.0, r.momentXKnM, 1e-9)
        assertEquals(0.0, r.momentYKnM, 1e-9)
    }

    @Test
    fun `no service values at all converts the factored axial load and the factored moments`() {
        val r = FootingServiceActions.resolve(1400.0, 210.0, 70.0, null, null, null, 1.4)
        assertEquals(1000.0, r.axialKn, 1e-9)
        assertEquals(150.0, r.momentXKnM, 1e-9)
        assertEquals(50.0, r.momentYKnM, 1e-9)
    }

    @Test
    fun `a factored moment with an entered service load and no service pair is refused`() {
        try {
            FootingServiceActions.resolve(1400.0, 210.0, 70.0, 1000.0, null, null, 1.4)
            fail("a factored moment with no service pair must not be divided by the factor")
        } catch (e: IllegalArgumentException) {
            assertTrue(
                e.message.orEmpty(),
                e.message.orEmpty().contains("not supported together with an entered service load")
            )
        }
    }

    @Test
    fun `a service moment without its axial load is refused and the missing field is named`() {
        try {
            FootingServiceActions.resolve(1400.0, 210.0, 70.0, null, 180.0, 44.0, 1.4)
            fail("a service moment without a service axial load is not a service state")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("service N"))
        }
    }

    @Test
    fun `one component of the biaxial service pair is refused and named`() {
        try {
            FootingServiceActions.resolve(1400.0, 210.0, 70.0, 1000.0, 180.0, null, 1.4)
            fail("half a biaxial pair is not a service state")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("service My"))
        }
    }
}
