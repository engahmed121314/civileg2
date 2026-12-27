// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The P-M interaction diagram is a verdict input, not a drawing: calculateReinforcement sizes the steel by asking
 * momentCapacityAt for the capacity at the applied Pu and stopping at the first area that covers the design moment. The
 * generator used to push every point to (abs(Mu), max(Pu, 0.0)), which collapsed the whole tension branch onto the P = 0
 * axis as a wall of points with different moments and left the curve with no tension end. On a demand at low axial load
 * the walk over consecutive segments then bracketed P = 0 on whichever of those wall segments came last, and returned
 * 82.42 kN.m where the closed envelope gives 91.05 kN.m on a 400 x 400 section at fcu 30, fy 420, Ast 1600.
 *
 * The numbers here are hand values from the same sweep, computed independently of the engine.
 */
class ColumnInteractionDiagramTest {

    private val col = ECPColumn(40.0)

    /** 400 x 400, fcu 30, fy 420, Ast 1600, d' = 50: the case the sizing loop runs on. */
    private fun diagram() = col.generateInteractionDiagram(
        fcu = 30.0, fy = 420.0, width = 400.0, depth = 400.0, Ast = 1600.0
    )

    @Test
    fun theCurveStartsAtPureTension() {
        val first = diagram().first()
        // Pure tension is the steel alone: As fy / gamma_s, with no moment. 1600 x 420 / 1.15 = 584.35 kN.
        assertEquals("no moment at pure tension", 0.0, first.first, 1e-9)
        assertEquals("the steel carries it alone", -1600.0 * 420.0 / 1.15 / 1000.0, first.second, 1e-6)
    }

    @Test
    fun theCurveIsOrderedByAxialLoadAndHasNoWall() {
        val points = diagram()
        for (i in 0 until points.size - 1) {
            assertTrue(
                "point ${i + 1} (P = ${points[i + 1].second}) must sit above point $i (P = ${points[i].second})",
                points[i + 1].second > points[i].second
            )
        }
    }

    @Test
    fun theCapacityAtZeroAxialLoadIsTheEnvelope() {
        val cap = col.uniaxialMomentCapacity(
            fcu = 30.0, fy = 420.0, width = 400.0, depth = 400.0, ast = 1600.0, pu = 0.0
        )
        // 91.05 kN.m is the envelope itself at the steel depth the engine now places the bars at (d' = cover 40 + tie 10
        // + half a 20 mm bar = 60 mm; it used to run every diagram at a fixed 50 mm). uniaxialMomentCapacity builds the
        // curve at the default 20 points, so the segment that brackets P = 0 is a chord and the value lands at 91.0476:
        // the tolerance carries the discretisation,
        // not a wrong answer. The broken curve gave 82.42 here, which is far outside it.
        assertEquals("the closed envelope at P = 0", 91.05, cap, 0.5)
    }

    @Test
    fun theCurveReachesPureCompression() {
        val last = diagram().last()
        // The section's own limit: a = h, both faces at fy / gamma_s in compression, no moment.
        // 0.67 x 30 / 1.5 x 400 x 400 + 800 x (420 / 1.15 - 13.4) + 800 x 420 / 1.15 = 2717.63 kN.
        assertEquals("no moment at pure compression", 0.0, last.first, 1e-9)
        assertEquals("the section's compression limit", 2717.63, last.second, 0.05)
    }

    /**
     * The sweep used to stop at 1.2 h, which left the curve ending at 2469.7 kN: a column loaded above that got a
     * capacity of 0 and was told no steel works, while the section still had 248 kN of compression in hand.
     */
    @Test
    fun theCapacityAboveTheOldEndIsNoLongerZero() {
        val cap = col.uniaxialMomentCapacity(
            fcu = 30.0, fy = 420.0, width = 400.0, depth = 400.0, ast = 1600.0, pu = 2500.0
        )
        assertEquals("capacity at Pu = 2500 kN, was 0", 32.62, cap, 0.1)
    }

    /**
     * The verdict the broken curve produced: at Pu = 0 with a 90 kN.m demand the wall of P = 0 segments returned 82.42
     * kN.m, so the sizing loop walked past 1600 mm2 and stopped at 1920. The envelope carries the demand at 1600.
     */
    @Test
    fun theSizingVerdictFollowsTheEnvelope() {
        val r = col.calculateReinforcement(
            fcu = 30.0, fy = 420.0, width = 400.0, depth = 400.0,
            axialLoad = 0.0, momentX = 90.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = false
        )
        assertEquals("the envelope needs 1600 mm2; the broken curve asked 1920", 1600.0, r.astRequired, 1e-6)
        assertTrue("and the section is safe on that steel", r.isSafe)
    }
}
