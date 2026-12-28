package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.floor

/**
 * The raft schedule counts the bars the geometry places.
 *
 * A row spread across a band at a stated spacing holds floor((band - 2 cover) / spacing) + 1 bars: the spacings that fit
 * between the covers, plus the bar at the far cover. That is the rule the strip and the four footing sheets now follow.
 *
 * This test exists because the raft's own takeoff test used to pin the opposite: it asserted `x1.count == 3 * barCount(...)`
 * on this same 6000 x 3000 fixture, where barCount was ceil(numberOfBars * band / 1000) - the flexure row's per-metre rate
 * scaled by the band. A test defending the wrong answer is worse than a missing test, because it looks like coverage. The
 * helper is gone rather than left unreached: it was wrong, it had a plausible name, and two call sites had already found it.
 *
 * The expectation is derived here from the design's own spacing and band, so it fails on the rate and passes on the
 * geometry, and it stays afterwards as the pin.
 */
class RaftBarCountSourceTest {

    private val coverMm = 50.0

    private fun input() = RaftFoundationEngine.Input(
        raftWidthMm = 6000.0, raftLengthMm = 3000.0, thicknessMm = 600.0,
        columns = listOf(
            RaftFoundationEngine.Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            RaftFoundationEngine.Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, coverMm = coverMm,
        stockLengthMm = 12000.0
    )

    @Test
    fun `the schedule counts the bars the geometry places`() {
        val inp = input()
        val res = RaftFoundationEngine.design(inp)
        val rows = RaftTakeoff.bbs(inp, res)
        res.strips.forEach { s ->
            val mark = "${s.axis.name}${s.index}"
            val placedBottom = floor((s.bandWidthMm - 2 * coverMm) / s.bottom.spacing).toInt() + 1
            val placedTop = floor((s.bandWidthMm - 2 * coverMm) / s.top.spacing).toInt() + 1
            assertEquals("$mark bottom row", placedBottom, rows.first { it.barMark == "$mark-B" }.count)
            assertEquals("$mark top row", placedTop, rows.first { it.barMark == "$mark-T" }.count)
        }
    }
}
