package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.FootingDesignResult
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The combined path's twin of [SbcFootingTwoPassDepthTest].
 *
 * The combined footing carried the same stand-in: d = h - cover - 10 mm, half a Dia 20 bar taken before any bar was
 * chosen, with both flexure rows, both transverse strips, the one-way shear sections and capacity, and both punching
 * checks computed on it. One strip width is itself a function of d - `column + d` - so the stand-in reached the steel
 * in that strip twice over. The d-dependent part now runs twice, the second pass at half the bar the first pass placed.
 *
 * These hold the two properties that makes true. The expected depth is derived from the bars the result itself states,
 * which is the property under test rather than a number copied out of the engine: d is the thickness less the cover and
 * half the deepest bar the design places, and where that bar is not Dia 20 the depth has moved off the stand-in by half
 * the difference.
 */
class SbcCombinedFootingTwoPassDepthTest {

    private val depth = 800.0
    private val cover = FootingCover.SBC_DEFAULT_MM
    private val fcu = 30.0
    private val fy = 420.0
    private val sbc = 300.0
    private val distance = 4000.0

    private fun design(load1: Double, load2: Double): FootingDesignResult = SBCFooting().designCombinedFooting(
        fcu = fcu, fy = fy,
        axialLoad1 = load1, axialLoad2 = load2,
        distanceBetweenColumns = distance, soilBearingCapacity = sbc,
        footingDepth = depth, loadCombination = LoadCombination.DEAD_LIVE,
        columnWidth = 400.0, columnDepth = 400.0, col2Width = 400.0, col2Depth = 400.0,
        serviceLoad1Kn = load1 / 1.4, serviceLoad2Kn = load2 / 1.4
    )

    private val sweep = listOf(
        600.0 to 600.0, 900.0 to 900.0, 1200.0 to 1200.0, 1600.0 to 1600.0,
        2000.0 to 2000.0, 2500.0 to 2500.0, 3000.0 to 3000.0,
        1200.0 to 2400.0, 2400.0 to 1200.0, 3000.0 to 900.0
    )

    /** The deepest bar the result states: the governing row, the other direction's row, and each transverse strip. */
    private fun deepestBarMm(r: FootingDesignResult): Double = (
        listOfNotNull(r.reinforcement, r.secondaryReinforcement, r.topReinforcement) + r.transverseReinforcement
        ).maxOf { it.barDiameter }

    @Test
    fun `d is h less the cover and half the deepest bar the design places`() {
        for ((l1, l2) in sweep) {
            val r = design(l1, l2)
            val d = r.effectiveDepthMm
            assertNotNull("the engine states its effective depth at ${l1.toInt()}/${l2.toInt()} kN", d)
            val placed = deepestBarMm(r)
            assertEquals(
                "d follows the deepest placed bar (Dia $placed) at ${l1.toInt()}/${l2.toInt()} kN",
                depth - cover - placed / 2.0, d!!, 1e-6
            )
        }
    }

    @Test
    fun `the depth is the bar placed, not the stand-in`() {
        var corrected = 0
        for ((l1, l2) in sweep) {
            val r = design(l1, l2)
            val d = r.effectiveDepthMm!!
            val placed = deepestBarMm(r)
            val standIn = depth - cover - 10.0
            assertEquals("d is the placed bar's depth", depth - cover - placed / 2.0, d, 1e-6)
            if (placed != 20.0) {
                corrected++
                assertEquals(
                    "and d moves off the stand-in by half the bar difference",
                    (20.0 - placed) / 2.0, d - standIn, 1e-9
                )
            }
        }
        assertTrue("the sweep has to meet a bar that is not Dia 20", corrected > 0)
    }
}
