package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor

/**
 * The strip states the counts it places, and those counts are the bars between the covers.
 *
 * One strip row used to carry three numbers: the page printed the flexure row's per-metre designation, the schedule
 * scaled that rate by the band width, and the bars actually placed are neither of those. On a 1900 mm strip at 125 mm
 * centres with a 75 mm cover they were 8, 16 and 15. These hold the design to the third one, and hold the schedule to
 * the design.
 *
 * The expectation is derived here from the design's own spacing, width and cover rather than copied from a run, so a
 * count that stops following the geometry fails instead of being re-pinned.
 */
class StripFootingCountSourceTest {

    private val lengthMm = 6000.0
    private val widthMm = 1900.0

    private fun input(code: DesignCode = DesignCode.ECP) = StripFootingEngine.Input(
        lengthMm = lengthMm, widthMm = widthMm, thicknessMm = 500.0,
        columns = listOf(
            StripFootingEngine.Column(xMm = 1500.0, widthMm = 400.0, depthMm = 400.0, puKn = 700.0, psKn = 450.0),
            StripFootingEngine.Column(xMm = 4500.0, widthMm = 400.0, depthMm = 400.0, puKn = 700.0, psKn = 450.0)
        ),
        wall = null, soilAllowableKpa = 200.0, fcu = 30.0, fy = 400.0, code = code, coverMm = 75.0
    )

    /** The bars a row places: the spacings that fit between the covers, plus the bar at the far cover. */
    private fun placed(dimensionMm: Double, spacingMm: Double, coverMm: Double): Int =
        floor((dimensionMm - 2 * coverMm) / spacingMm).toInt() + 1

    @Test
    fun `the stated counts are the bars placed between the covers`() {
        val res = StripFootingEngine.design(input())
        assertEquals(
            "bottom row across the width",
            placed(widthMm, res.longitudinal.bottom.spacing, res.coverMm), res.bottomCount
        )
        assertEquals(
            "top row across the width",
            placed(widthMm, res.longitudinal.top.spacing, res.coverMm), res.topCount
        )
        assertEquals(
            "transverse row along the length",
            placed(lengthMm, res.transverse.bars.spacing, res.coverMm), res.transverseCount
        )
    }

    @Test
    fun `the count is the bars placed, not the per-metre rate`() {
        // This is the failure the row was: the flexure row's numberOfBars is a per-metre design and was printed as if
        // it were the count across the width, so the page said 8 where the strip holds 15.
        val res = StripFootingEngine.design(input())
        val perMetre = res.longitudinal.bottom.numberOfBars
        assertTrue("the fixture has to place a row at all", res.bottomCount > 0)
        assertTrue(
            "the per-metre rate ($perMetre) must not be the count across the width (${res.bottomCount})",
            res.bottomCount != perMetre
        )
        // And the count is what the geometry gives at the spacing the design states.
        assertEquals(placed(widthMm, res.longitudinal.bottom.spacing, res.coverMm), res.bottomCount)
    }

    @Test
    fun `the schedule counts the bars the geometry places`() {
        // Derived here, not read back from the design, so the schedule is held to the geometry rather than to the same
        // field the design writes: a schedule that copied the design's number while both were wrong would pass the
        // comparison and fail this one.
        val inp = input()
        val res = StripFootingEngine.design(inp)
        val rows = StripTakeoff.bbs(inp, res)
        val bottom = placed(widthMm, res.longitudinal.bottom.spacing, res.coverMm)
        val top = placed(widthMm, res.longitudinal.top.spacing, res.coverMm)
        val trans = placed(lengthMm, res.transverse.bars.spacing, res.coverMm)
        assertEquals("bottom row, from the geometry", bottom, rows.first { it.barMark == "L-B" }.count)
        assertEquals("top row, from the geometry", top, rows.first { it.barMark == "L-T" }.count)
        assertEquals("transverse row, from the geometry", trans, rows.first { it.barMark == "TR" }.count)
        // And the design states the same three, so the sheet and the design are one source.
        assertEquals(bottom, res.bottomCount)
        assertEquals(top, res.topCount)
        assertEquals(trans, res.transverseCount)
    }

    @Test
    fun `the priced steel is the schedule's own rows summed`() {
        // A consistency check across two surfaces, NOT a derivation: it compares the design's steelWeightKg with the sum
        // of the schedule's rows, so it catches a missing or doubled row and nothing else. It would pass on a design and
        // a schedule that were wrong together, which is why the three tests above derive their numbers instead.
        val inp = input()
        val res = StripFootingEngine.design(inp)
        val scheduledKg = StripTakeoff.bbs(inp, res).sumOf { it.totalWeightKg }
        // Same bars, two weight conventions (d^2/162 against pi/4 d^2 x 7850/1e6, 0.12% apart), so the two agree to
        // within that and a missing or doubled row is far outside it.
        assertTrue(
            "scheduled $scheduledKg kg against the design's ${res.steelWeightKg} kg",
            kotlin.math.abs(scheduledKg - res.steelWeightKg) <= res.steelWeightKg * 0.01
        )
    }
}
