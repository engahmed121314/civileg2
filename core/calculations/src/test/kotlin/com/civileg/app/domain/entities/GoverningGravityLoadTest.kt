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

    // --- the combination the user selected, which the twelve advanced beam and slab sites now read -------------------
    //
    // Those sites applied one averaged factor to dead plus live (LoadCombination.getFactorForCode: 1.5 ECP, 1.4 ACI,
    // 1.55 SBC). Every number below is hand arithmetic from the clause.

    @Test
    fun ecpDeadPlusLiveFormsTheClausePair() {
        val r = GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ECP, deadKn = 10.0, liveKn = 20.0)
        assertEquals(14.0 + 32.0, r.factoredKn, 1e-9)   // 46.0, against 30 x 1.5 = 45.0
        assertEquals(30.0, r.serviceKn, 1e-9)
        assertEquals("1.4D + 1.6L", r.combination)
        assertFalse(r.deadGoverns)
    }

    @Test
    fun aciDeadPlusLiveFormsTheClausePair() {
        val r = GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ACI, deadKn = 10.0, liveKn = 20.0)
        assertEquals(12.0 + 32.0, r.factoredKn, 1e-9)   // 44.0, against 30 x 1.4 = 42.0
        assertEquals("1.2D + 1.6L", r.combination)
    }

    @Test
    fun sbcDeadPlusLiveFormsItsOwnPairAndNotTheEcpOne() {
        val r = GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.SBC, deadKn = 10.0, liveKn = 20.0)
        assertEquals(14.0 + 34.0, r.factoredKn, 1e-9)   // 48.0, against 30 x 1.55 = 46.5
        assertEquals("1.4D + 1.7L", r.combination)
    }

    /**
     * The averaged factor was exact only where dead equals live, for all three codes. On a live-heavy member it
     * under-factored the live side and the section gets heavier; on a dead-heavy member it over-factored dead and the
     * section gets lighter. Both are the clause's pair, not a tuning.
     */
    @Test
    fun theAveragedFactorWasExactOnlyWhereDeadEqualsLive() {
        assertEquals(20.0 * 1.5, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ECP, 10.0, 10.0).factoredKn, 1e-9)
        assertEquals(20.0 * 1.4, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ACI, 10.0, 10.0).factoredKn, 1e-9)
        assertEquals(20.0 * 1.55, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.SBC, 10.0, 10.0).factoredKn, 1e-9)
    }

    @Test
    fun aLiveHeavyMemberIsHeavierThanTheAveragedFactor() {
        // D 5, L 10: the twelve sites printed 22.5, 21.0 and 23.25 kN/m; they now print 23.0, 22.0 and 24.0.
        assertEquals(23.0, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ECP, 5.0, 10.0).factoredKn, 1e-9)
        assertEquals(22.0, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ACI, 5.0, 10.0).factoredKn, 1e-9)
        assertEquals(24.0, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.SBC, 5.0, 10.0).factoredKn, 1e-9)
    }

    @Test
    fun aDeadHeavyMemberIsLighterThanTheAveragedFactor() {
        // D 10, L 5: 22.5, 21.0 and 23.25 kN/m before; 22.0, 20.0 and 22.5 now.
        assertEquals(22.0, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ECP, 10.0, 5.0).factoredKn, 1e-9)
        assertEquals(20.0, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.ACI, 10.0, 5.0).factoredKn, 1e-9)
        assertEquals(22.5, GoverningGravityLoad.of(LoadCombination.DEAD_LIVE, DesignCode.SBC, 10.0, 5.0).factoredKn, 1e-9)
    }

    @Test
    fun deadOnlyFormsOnePointFourDeadForEveryCode() {
        for (code in DesignCode.entries) {
            val r = GoverningGravityLoad.of(LoadCombination.DEAD_ONLY, code, deadKn = 10.0, liveKn = 0.0)
            assertEquals(14.0, r.factoredKn, 1e-9)
            assertEquals(GoverningGravityLoad.DEAD_ONLY, r.combination)
            assertEquals(10.0, r.serviceKn, 1e-9)
            assertTrue(r.deadGoverns)
        }
    }

    @Test
    fun aLiveLoadUnderDeadOnlyIsRefusedRatherThanDropped() {
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            GoverningGravityLoad.of(LoadCombination.DEAD_ONLY, DesignCode.ECP, deadKn = 10.0, liveKn = 5.0)
        }
        assertTrue(e.message!!.startsWith("liveLoad:"))
    }

    @Test
    fun aWindCombinationIsRefusedRatherThanDesignedAsGravity() {
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            GoverningGravityLoad.of(LoadCombination.DEAD_LIVE_WIND, DesignCode.ECP, deadKn = 10.0, liveKn = 5.0)
        }
        assertTrue(e.message!!.startsWith("loadCombination:"))
    }

    @Test
    fun aZeroDeadLoadUnderDeadOnlyIsRefused() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            GoverningGravityLoad.of(LoadCombination.DEAD_ONLY, DesignCode.ECP, deadKn = 0.0, liveKn = 0.0)
        }
    }
}
