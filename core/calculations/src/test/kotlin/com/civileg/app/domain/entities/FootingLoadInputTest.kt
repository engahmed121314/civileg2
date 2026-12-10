package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The three entry shapes the footings accept, and the refusals that keep a divided load out of the app.
 *
 * Numbers are hand arithmetic: D 800 and L 200 kN is 1440 kN factored by ECP 1.4D + 1.6L and 1000 kN in service.
 */
class FootingLoadInputTest {

    @Test
    fun deadAndLiveAreFormedIntoBothNumbers() {
        val r = FootingLoadInput.resolve(DesignCode.ECP, deadKn = 800.0, liveKn = 200.0)
        assertEquals(1440.0, r.factoredKn, 1e-9)
        assertEquals(1000.0, r.serviceKn, 1e-9)
        assertEquals("1.4D + 1.6L", r.combination)
    }

    @Test
    fun aTypedFactoredLoadWithItsServiceLoadIsTakenAsEntered() {
        val r = FootingLoadInput.resolve(DesignCode.SBC, factoredKn = 1750.0, serviceKn = 1200.0)
        assertEquals(1750.0, r.factoredKn, 1e-9)
        assertEquals(1200.0, r.serviceKn, 1e-9)
        assertEquals(FootingLoadInput.TYPED, r.combination)
    }

    @Test
    fun aTypedFactoredLoadAloneIsRefusedAndSaysWhy() {
        try {
            FootingLoadInput.resolve(DesignCode.ECP, factoredKn = 1460.0)
            fail("a factored load with no service load must not be accepted")
        } catch (e: IllegalArgumentException) {
            assertTrue("the refusal must name the service load", e.message!!.contains("serviceAxialLoad"))
            assertTrue("the refusal must say the division is gone", e.message!!.contains("average load factor"))
        }
    }

    @Test
    fun aDeadLoadWithoutALiveLoadIsRefused() {
        try {
            FootingLoadInput.resolve(DesignCode.ECP, deadKn = 800.0)
            fail("a dead load on its own must not be read as a live load of zero")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("liveLoadKn"))
        }
    }

    @Test
    fun aLiveLoadWithoutADeadLoadIsRefused() {
        try {
            FootingLoadInput.resolve(DesignCode.SBC, liveKn = 200.0)
            fail("a live load on its own must not be read as a dead load of zero")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("deadLoadKn"))
        }
    }

    @Test
    fun aTypedFactoredLoadThatMatchesTheEnteredPairIsAccepted() {
        val r = FootingLoadInput.resolve(DesignCode.ECP, factoredKn = 1440.0, deadKn = 800.0, liveKn = 200.0)
        assertEquals(1440.0, r.factoredKn, 1e-9)
        assertEquals(1000.0, r.serviceKn, 1e-9)
        assertEquals("1.4D + 1.6L", r.combination)
    }

    @Test
    fun aTypedFactoredLoadThatDisagreesWithTheEnteredPairIsRefused() {
        try {
            FootingLoadInput.resolve(DesignCode.ECP, factoredKn = 1600.0, deadKn = 800.0, liveKn = 200.0)
            fail("two different factored loads must not both be accepted")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("1600.0"))
            assertTrue(e.message!!.contains("1440.0"))
        }
    }
}
