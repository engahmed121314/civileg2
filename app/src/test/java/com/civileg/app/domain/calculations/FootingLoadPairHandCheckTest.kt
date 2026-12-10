package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FootingLoadInput
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The resolver path, one case per code: dead and live entered, the pair formed by the clause, and the footing designed
 * from that pair. Every other footing test hands the engine two numbers; this is the one that proves the pair can be
 * formed at all.
 *
 * The case is dead-heavy on purpose: D 800 kN with L 200 kN is 4:1, so the governing factored load is 1.44D-ish while the
 * combination's average factor is 1.5 to 1.55. A footing sized on the division is therefore too small, and the two
 * footings below are not the same footing, which is the whole point of the change.
 *
 * Common inputs: column 400x400, SBC 200 kPa, t 500 mm, fcu 25, fy 360.
 *   netSBC: SBC and ACI 200 - 25*0.5 = 187.5 kPa; ECP the same 187.5 kPa.
 *
 * ECP (U = max(1.4D, 1.4D + 1.6L) = max(1120, 1440) = 1440 kN, service 1000 kN):
 *   A_req = 1000/187.5 = 5.3333 m2; ratio = sqrt(1.2) = 1.0954451; B = sqrt(5.3333/1.0954451) = 2.2065 m -> 2250 mm;
 *   L = 1.0954451*2.2065 = 2.4171 m -> 2450 mm.
 *   The division gave 1440/1.5 = 960 kN: A_req = 5.12 m2, B = 2.1619 -> 2200 mm, L = 2.3682 -> 2400 mm.
 *
 * SBC (U = max(1.4D, 1.4D + 1.7L) = max(1120, 1460) = 1460 kN, service 1000 kN), with the engine's 1.1 area allowance:
 *   A_req = 1000*1.1/187.5 = 5.8667 m2; side = 2.4221 m -> 2450 mm square.
 *   The division gave 1460/1.55 = 941.935 kN: A_req = 5.5260 m2, side = 2.3508 m -> 2400 mm square.
 *
 * ACI (U = max(1.4D, 1.2D + 1.6L) = max(1120, 1280) = 1280 kN, service 1000 kN):
 *   A_req = 1000/187.5 = 5.3333 m2; ratio = sqrt(colD/colW) = 1; B = 2.3094 m -> 2350 mm square.
 *   The division gave 1280/1.4 = 914.286 kN: A_req = 4.8762 m2, side = 2.2082 m -> 2250 mm square.
 */
class FootingLoadPairHandCheckTest {

    private val fcu = 25.0
    private val fy = 360.0
    private val col = 400.0
    private val sbc = 200.0
    private val depth = 500.0
    private val dead = 800.0
    private val live = 200.0
    private val constraints = BoundaryConstraints()

    @Test
    fun ecpFootingFromADeadAndLivePair() {
        val pair = FootingLoadInput.resolve(DesignCode.ECP, deadKn = dead, liveKn = live)
        assertEquals("governing factored load, max(1.4D, 1.4D + 1.6L)", 1440.0, pair.factoredKn, 1e-9)
        assertEquals("service load is the entered sum", 1000.0, pair.serviceKn, 1e-9)

        val engine = ECPFooting()
        val fromPair = engine.designIsolatedFooting(
            fcu, fy, col, col, pair.factoredKn, 0.0, 0.0, sbc, depth,
            LoadCombination.DEAD_LIVE, constraints, pair.serviceKn,
            maxAggregateMm = 20.0
        )
        // The resolver adds no arithmetic of its own: the pair it forms designs the same footing as the pair typed.
        val typed = engine.designIsolatedFooting(
            fcu, fy, col, col, 1440.0, 0.0, 0.0, sbc, depth,
            LoadCombination.DEAD_LIVE, constraints, 1000.0,
            maxAggregateMm = 20.0
        )
        assertEquals(typed.requiredWidth, fromPair.requiredWidth, 1e-9)
        assertEquals(typed.requiredLength, fromPair.requiredLength, 1e-9)

        assertEquals(2250.0, fromPair.requiredWidth, 1e-9)
        assertEquals(2450.0, fromPair.requiredLength, 1e-9)

        // The division the engines used to do: 1440/1.5 = 960 kN in service, and a footing that is too small.
        val divided = engine.designIsolatedFooting(
            fcu, fy, col, col, 1440.0, 0.0, 0.0, sbc, depth,
            LoadCombination.DEAD_LIVE, constraints, 1440.0 / 1.5,
            maxAggregateMm = 20.0
        )
        assertEquals(2200.0, divided.requiredWidth, 1e-9)
        assertTrue(
            "a dead-heavy pair needs more plan than the averaged factor gives: ${fromPair.requiredWidth} vs ${divided.requiredWidth}",
            fromPair.requiredWidth > divided.requiredWidth
        )
    }

    @Test
    fun sbcFootingFromADeadAndLivePair() {
        val pair = FootingLoadInput.resolve(DesignCode.SBC, deadKn = dead, liveKn = live)
        assertEquals("governing factored load, max(1.4D, 1.4D + 1.7L)", 1460.0, pair.factoredKn, 1e-9)
        assertEquals(1000.0, pair.serviceKn, 1e-9)

        val engine = SBCFooting()
        val fromPair = engine.designIsolatedFooting(
            fcu, fy, col, col, pair.factoredKn, 0.0, 0.0, sbc, depth,
            LoadCombination.DEAD_LIVE, constraints, pair.serviceKn,
            maxAggregateMm = 20.0
        )
        assertEquals(2450.0, fromPair.requiredWidth, 1e-9)
        assertEquals(2450.0, fromPair.requiredLength, 1e-9)

        val divided = engine.designIsolatedFooting(
            fcu, fy, col, col, 1460.0, 0.0, 0.0, sbc, depth,
            LoadCombination.DEAD_LIVE, constraints, 1460.0 / 1.55,
            maxAggregateMm = 20.0
        )
        assertEquals(2400.0, divided.requiredWidth, 1e-9)
        assertTrue(
            "941.935 kN in service under-sized the plan against the entered 1000 kN",
            fromPair.requiredWidth > divided.requiredWidth
        )
    }

    @Test
    fun aciFootingFromADeadAndLivePair() {
        val pair = FootingLoadInput.resolve(DesignCode.ACI, deadKn = dead, liveKn = live)
        assertEquals("governing factored load, max(1.4D, 1.2D + 1.6L)", 1280.0, pair.factoredKn, 1e-9)
        assertEquals(1000.0, pair.serviceKn, 1e-9)

        val engine = ACIFooting()
        val fromPair = engine.designIsolatedFooting(
            fcu, fy, col, col, pair.factoredKn, 0.0, 0.0, sbc, depth,
            LoadCombination.DEAD_LIVE, constraints, pair.serviceKn,
            maxAggregateMm = 20.0
        )
        assertEquals(2350.0, fromPair.requiredWidth, 1e-9)
        assertEquals(2350.0, fromPair.requiredLength, 1e-9)

        val divided = engine.designIsolatedFooting(
            fcu, fy, col, col, 1280.0, 0.0, 0.0, sbc, depth,
            LoadCombination.DEAD_LIVE, constraints, 1280.0 / 1.4,
            maxAggregateMm = 20.0
        )
        assertEquals(2250.0, divided.requiredWidth, 1e-9)
        assertTrue(
            "914.286 kN in service under-sized the plan against the entered 1000 kN",
            fromPair.requiredWidth > divided.requiredWidth
        )
    }
}
