package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every number below is hand arithmetic from the clause, not a value read off the engine.
 *
 * The case the old averaged factor got wrong: D 800 and L 200 kN. The SBC pair is 1.4 x 800 + 1.7 x 200 = 1460 kN, and
 * the averaged factor divided by 1.55 gave 1460 / 1.55 = 941.9 kN as the service load, against the true 1000 kN - the
 * plan 5.8 per cent small and the bearing pressure 5.8 per cent low, in the unsafe direction.
 */
class GoverningGravityLoadTest {

    @Test
    fun ecpFormsTheClauseAndTheServiceLoadIsTheEnteredSum() {
        val r = GoverningGravityLoad.of(DesignCode.ECP, deadKn = 800.0, liveKn = 200.0)
        assertEquals(1.4 * 800.0 + 1.6 * 200.0, r.factoredKn, 1e-9)   // 1440
        assertEquals(1000.0, r.serviceKn, 1e-9)                        // 800 + 200, not 1440 / 1.5 = 960
        assertEquals("1.4D + 1.6L", r.combination)
        assertFalse(r.deadGoverns)
    }

    @Test
    fun sbcFormsItsOwnPairAndNotTheEcpOne() {
        val r = GoverningGravityLoad.of(DesignCode.SBC, deadKn = 800.0, liveKn = 200.0)
        assertEquals(1.4 * 800.0 + 1.7 * 200.0, r.factoredKn, 1e-9)   // 1460
        assertEquals(1000.0, r.serviceKn, 1e-9)
        assertEquals("1.4D + 1.7L", r.combination)
    }

    @Test
    fun aciFormsThePairWhereTheDeadOnlyTermCanGovern() {
        val live = GoverningGravityLoad.of(DesignCode.ACI, deadKn = 800.0, liveKn = 200.0)
        assertEquals(1.2 * 800.0 + 1.6 * 200.0, live.factoredKn, 1e-9)   // 1280
        assertEquals(1000.0, live.serviceKn, 1e-9)
        assertEquals("1.2D + 1.6L", live.combination)

        // Dead-heavy: 1.4D = 1400 against 1.2 x 1000 + 1.6 x 10 = 1216, so the dead-only expression governs.
        val dead = GoverningGravityLoad.of(DesignCode.ACI, deadKn = 1000.0, liveKn = 10.0)
        assertEquals(1400.0, dead.factoredKn, 1e-9)
        assertEquals(1010.0, dead.serviceKn, 1e-9)
        assertEquals(GoverningGravityLoad.DEAD_ONLY, dead.combination)
        assertTrue(dead.deadGoverns)
    }

    @Test
    fun aZeroLiveLoadLeavesTheDeadPlusLiveExpressionStanding() {
        // 1.4D and 1.4D + 1.6L tie at L = 0. The dead-plus-live expression is what is reported, and the load is the same
        // number either way, so the tie cannot move a design; it is pinned here so a later change has to think about it.
        val r = GoverningGravityLoad.of(DesignCode.ECP, deadKn = 500.0, liveKn = 0.0)
        assertEquals(700.0, r.factoredKn, 1e-9)
        assertEquals(500.0, r.serviceKn, 1e-9)
        assertEquals("1.4D + 1.6L", r.combination)
        assertFalse(r.deadGoverns)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aNegativeDeadLoadIsRefused() {
        GoverningGravityLoad.of(DesignCode.ECP, deadKn = -1.0, liveKn = 100.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aPairThatAddsToNothingIsRefused() {
        GoverningGravityLoad.of(DesignCode.SBC, deadKn = 0.0, liveKn = 0.0)
    }
}
