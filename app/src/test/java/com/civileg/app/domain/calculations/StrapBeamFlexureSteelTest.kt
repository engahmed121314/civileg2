package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.app.domain.calculations.ecp.ECPStrapFooting
import com.civileg.app.domain.calculations.sbc.SBCStrapFooting
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strap beam's flexure steel is the area for the strap section (flexureSteel is called with b = strap width), so the bars
 * chosen for it must carry that whole area. chooseBars used to scale every area by width/1000 as if it were per metre, so a
 * 400 mm strap received 40% of its requirement: the page printed 7D20 for a 4892 mm2 requirement (2199 mm2 provided, 2.2 times
 * short) and the strap check failed against its own bars.
 *
 * Provided / required is pinned in a narrow band: at least 1.0 (never short) and below 1.35 (not an arbitrary over-bar).
 * Against the old engine these three cases give 0.45, 0.43 and 0.45.
 */
class StrapBeamFlexureSteelTest {

    // (P1, P2) kN: 1500/2000, 900/1200, 2500/3200. c-c 5000, columns 300x300, soil 150, fcu 30, fy 400, fyv 400.
    private val cases = listOf(1500.0 to 2000.0, 900.0 to 1200.0, 2500.0 to 3200.0)

    private fun input(p1: Double, p2: Double) =
        StrapFootingDesignEngine.Inputs(p1, p2, 5000.0, 300.0, 300.0, 300.0, 300.0, 150.0, 30.0, 400.0, 400.0)

    @Test
    fun strapTopBarsCarryTheSectionRequirement() {
        for ((p1, p2) in cases) {
            val r = StrapFootingDesignEngine.design(input(p1, p2))
            val ratio = r.strapBeam.topReinforcement.areaProvided / r.strapAsRequired
            assertTrue("P1=$p1 P2=$p2: provided/required = $ratio, expected 1.0..1.35", ratio >= 1.0 && ratio < 1.35)
            assertTrue("the strap check must compare like with like", r.strapAsProvided >= r.strapAsRequired)
        }
    }

    @Test
    fun strapBottomBarsAreOnTheSameBasis() {
        for ((p1, p2) in cases) {
            val b = StrapFootingDesignEngine.design(input(p1, p2)).strapBeam.bottomReinforcement
            assertTrue("bottom provided ${b.areaProvided} < required ${b.areaRequired}", b.areaProvided + 1e-6 >= b.areaRequired)
            // the requirement is a section area: a 400 mm strap is never asked for a per-metre figure times 0.4 again
            assertTrue("bottom requirement ${b.areaRequired}", b.areaRequired > 0.19 * StrapFootingDesignEngine.design(input(p1, p2)).strapAsRequired)
        }
    }

    @Test
    fun aStrapThatCannotHoldItsSteelSaysWidenItAndIsNotSafe() {
        // 1500/2000: 4892 mm2 needs 16D20, 25 mm apart in 400 mm. No diameter up to D32 fits at 60 mm.
        val r = StrapFootingDesignEngine.design(input(1500.0, 2000.0))
        assertEquals(16, r.strapBeam.topReinforcement.numberOfBars)
        assertFalse(r.strapBeam.topReinforcement.isSafe)
        assertFalse(r.isSafe)
        assertTrue(r.warnings.toString(), r.warnings.any { it.startsWith("Strap beam top") && it.contains("widen the section to at least 1000 mm") })
    }

    @Test
    fun everyCodeLaneUsesTheSameBasis() {
        val lanes = listOf(
            "ECP" to { i: StrapFootingDesignEngine.Inputs -> ECPStrapFooting().design(i) },
            "ACI" to { i: StrapFootingDesignEngine.Inputs -> ACIStrapFooting().design(i) },
            "SBC" to { i: StrapFootingDesignEngine.Inputs -> SBCStrapFooting().design(i) }
        )
        for ((name, design) in lanes) for ((p1, p2) in cases) {
            val r = design(input(p1, p2))
            assertTrue("$name P1=$p1: strap provided ${r.strapAsProvided} < required ${r.strapAsRequired}", r.strapAsProvided + 1e-6 >= r.strapAsRequired)
        }
    }
}
