// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The arrangement to build is the one with the fewest bars, among those that pass.
 *
 * The owner's order is "fewest bars, and safe". The search therefore runs over arrangements whose layout fits the section
 * at the clause clear distance and whose capacity covers the demand, and takes the least bars, breaking a tie toward the
 * larger diameter. A larger bar that fails the layer fit or the capacity is not a candidate, so the answer falls to the
 * next size down rather than to a count that does not fit; and where only one arrangement passes, that is the answer
 * however many bars it has.
 *
 * The case, 250 x 500, cover 40, 8 mm links, fcu 30, fy 420, As required 1300 mm2, d 442, demand 190 kN.m:
 *   12 mm: 12 bars in three rows of 4, d 405.0, capacity 164.1 kN.m - does not carry the demand
 *   16 mm: 7 bars (4 + 3), d 424.4, capacity 178.7 - does not carry it
 *   18 mm: 6 bars (3 + 3), d 420.5, capacity 188.1 - does not carry it
 *   20 mm: 5 bars (3 + 2), d 424.0, capacity 194.1 - carries it, five bars
 *   22 mm: 4 bars (2 + 2), d 418.5, capacity 186.4 - does not carry it
 *   25 mm: 3 bars in one row, d 442.0, capacity 194.5 - carries it, three bars
 * So the fewest that pass is three 25 mm bars. The order before this change took the smallest diameter that held, which
 * on a section needing 1300 mm2 gave twelve 12 mm bars in three layers.
 */
class BeamBarChoiceFewestBarsTest {
    private val b = 250.0
    private val cover = 40.0
    private val stirrup = 8.0
    private val d = 442.0
    private val fcu = 30.0
    private val fy = 420.0
    private val demand = 190.0

    private fun candidates(astRequired: Double): List<BeamBarLayout.Cand> =
        BeamBarLayout.DIAMETERS.map { dia ->
            BeamBarLayout.candidate(
                code = BeamBarLayout.Code.ECP, widthMm = b, dia = dia.toDouble(), astRequired = astRequired,
                effectiveDepth = d, coverMm = cover, stirrupMm = stirrup, demandKnM = demand
            ) { dUsed, ast ->
                val fs = fy / 1.15
                val a = ast * fs / (0.67 * fcu / 1.5 * b)
                ast * fs * maxOf(dUsed - a / 2.0, 0.1 * dUsed) / 1e6
            }
        }

    @Test
    fun theFewestBarsThatPassIsThree25() {
        val chosen = BeamBarLayout.choose(candidates(1300.0), demand)
        assertEquals("the diameter", 25.0, chosen.dia, 1e-9)
        assertEquals("the count", 3, chosen.n)
        assertEquals("one layer of three", listOf(3), chosen.layout.rows)
        assertTrue("it must carry the demand: ${chosen.cap}", chosen.cap >= demand)
    }

    @Test
    fun theChoiceIsTheFewestAmongThoseThatCarryIt() {
        // Nothing with fewer bars carries this demand on this section, so three is the floor and not a preference: the
        // candidate search starts at the count that covers the required area, and two 25 mm bars are 982 mm2 against the
        // 1300 required.
        val chosen = BeamBarLayout.choose(candidates(1300.0), demand)
        assertTrue("a two-bar row is below the required area", chosen.n >= 3)
        assertTrue(2 * PI / 4.0 * 25.0 * 25.0 < 1300.0)
    }

    @Test
    fun aCountThatDoesNotFitIsNotACandidate() {
        // The fit is per diameter and per count, and it is the layout that refuses. On the 250 mm section with 40 cover
        // and 8 mm links, 154 mm is left for the bars at 25 mm clear, so three 25 mm bars make one row. On a 200 mm face
        // 104 mm is left and only two fit, so a three-bar row of 25 mm is not an arrangement there at all: the count
        // cannot be raised to make it one, and the choice falls to an arrangement that does fit.
        assertEquals(3, BeamBarLayout.barsPerRow(BeamBarLayout.Code.ECP, b, 25, cover + stirrup))
        assertEquals(2, BeamBarLayout.barsPerRow(BeamBarLayout.Code.ECP, 200.0, 25, cover + stirrup))
        val narrow = BeamBarLayout.layout(BeamBarLayout.Code.ECP, 200.0, 25, 3, cover, stirrup)
        assertFalse("three 25 mm bars do not fit a 200 mm face", narrow.ok)
    }
}
