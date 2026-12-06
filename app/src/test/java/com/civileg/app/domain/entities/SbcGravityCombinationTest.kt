package com.civileg.app.domain.entities

import com.civileg.app.domain.calculations.BeamDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-2018 Table 5.3.1, the table the app cited and never checked.
 *
 * (5.3.1a) U = 1.4D and (5.3.1b) U = 1.4D + 1.7L + 0.5(Lr or R) are the gravity combinations. Note [1] on the same page
 * permits reducing the factors of (5.3.1b) to 1.2D and 1.6L when a special inspection professional is employed and
 * approved by the authority having jurisdiction; SBC 301-CR-2018 Eq 2-1 states the same thing from the loading side
 * (2* = 1.4D + 1.7L + 0.5(Lr or R), reduction to 1.2D + 1.6L by exception).
 *
 * The app carried 1.2D + 1.6L for SBC as if it were the combination. It is the reduction, and no input in the app records
 * the approval the reduction depends on, so every SBC beam and slab on this path was designed on a lighter load than the
 * code allows.
 *
 * Test names here carry no dots: the JVM forbids them in method names, and a backticked name with a clause number in it
 * fails the test source compile rather than the test.
 */
class SbcGravityCombinationTest {

    @Test
    fun `SBC gravity factors are the unreduced combination of Table 5-3-1`() {
        assertEquals(1.4, DesignCode.SBC.getDeadLoadFactor(), 1e-12)
        assertEquals(1.7, DesignCode.SBC.getLiveLoadFactor(), 1e-12)
        // One home: the provisions and the enum cannot disagree.
        assertEquals(1.4, CodeProvisions.forCode(DesignCode.SBC).loadFactorDead, 1e-12)
        assertEquals(1.7, CodeProvisions.forCode(DesignCode.SBC).loadFactorLive, 1e-12)
        // ACI 318 5.3.1 prints 1.2D + 1.6L with no condition, so it does not move with this.
        assertEquals(1.2, DesignCode.ACI.getDeadLoadFactor(), 1e-12)
        assertEquals(1.6, DesignCode.ACI.getLiveLoadFactor(), 1e-12)
    }

    @Test
    fun `the reduced combination is always lighter, so it never governs a gravity case`() {
        // 1.4D + 1.7L - (1.2D + 1.6L) = 0.2D + 0.1L, positive for any load at all. There is no dead-to-live ratio at which
        // 1.2D + 1.6L gives the larger effect, so the reduction could only ever lighten a design, never change which
        // combination governs.
        for (dead in listOf(5.0, 10.0, 20.0, 40.0)) {
            for (live in listOf(2.0, 5.0, 10.0, 20.0)) {
                val unreduced = 1.4 * dead + 1.7 * live
                val reduced = 1.2 * dead + 1.6 * live
                assertTrue("D = $dead, L = $live", unreduced > reduced)
                assertEquals(0.2 * dead + 0.1 * live, unreduced - reduced, 1e-12)
            }
        }
    }

    @Test
    fun `a 300 by 600 beam is designed on the unreduced combination`() {
        val r = BeamDesignEngine.designBeam(
            b = 300.0, h = 600.0, span = 6.0,
            deadLoad = 20.0, liveLoad = 10.0,
            fcu = 30.0, fy = 420.0,
            preferredDia = 16, code = DesignCode.SBC, supportType = "SS", cover = 50.0
        )
        // The beam carries its own weight, so the totals are the entered loads plus it; the check is that the factors
        // applied are the printed ones, whatever the totals are.
        assertEquals(1.4 * r.totalDeadLoad + 1.7 * r.totalLiveLoad, r.ultimateLoad, 1e-6)
        val reduced = 1.2 * r.totalDeadLoad + 1.6 * r.totalLiveLoad
        assertTrue("the reduced combination is lighter: $reduced against ${r.ultimateLoad}", r.ultimateLoad > reduced)
        // 1.4 x 24.5 + 1.7 x 10 = 51.3 kN/m against 1.2 x 24.5 + 1.6 x 10 = 45.4 kN/m: 13% more load on the same section.
        assertEquals(51.3, r.ultimateLoad, 0.05)
        assertEquals(45.4, reduced, 0.05)
    }
}
