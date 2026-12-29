package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.PlacedBarCount
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * A strap footing's pads state a bar count for each direction they are placed in.
 *
 * The adapter copied one number into both: `barsX` and `barsY` both took the pad row's `numberOfBars`, which is the
 * count across the pad's width, so the row along the length printed the width's count. The two agree only on a square
 * pad, and the second pad is square in every fixture in this repo, which is why the copy survived: the ten assertions
 * that pin the pad row (StrapFootingPerCodeHandValuesTest, StrapFootingBarSelectionRegressionTest,
 * StrapFootingBarPlacementTest) all pin the row itself, and none of them pins the second direction.
 *
 * The counts are the pad's own geometry - floor((length - 2 cover) / spacing) + 1, the rule the combined footing's rows
 * take - and the header assumes the 75 mm cover the case enters. On this case (500 and 300 kN, c-c 4.0 m, columns
 * 300x500, soil 150 kPa, fcu 25, fy 360) the first pad is 2550 x 1500 and the second is 1400 x 1400:
 *   ECP pad 1: 23 bars across the 2550 width at 110.87, 13 across the 1500 length;  pad 2: 8 both ways
 *   ACI pad 1: 18 bars across the 2550 width at 141.67, 10 across the 1500 length;  pad 2: 8 both ways
 *   SBC pad 1: 19 bars across the 2550 width at 134.21, 11 across the 1500 length;  pad 2: 8 both ways
 */
class StrapFootingPadDirectionalCountsTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(code: DesignCode) = engine.calculateStrapFooting(
        500.0, 300.0, 4000.0, 300.0, 500.0, 300.0, 500.0, 150.0, 25.0, 360.0, code, 20, 400.0, coverMm = 75.0
    )

    @Test
    // Named for the rule it pins: each direction's count comes from its own design, and re-deriving one from the
    // other direction's spacing is the defect this fixture was written to catch.
    fun eachDirectionCountComesFromItsOwnDesignAndNotTheOtherDirectionsSpacing() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = design(code)
            for ((name, pad) in listOf("pad 1" to r.footing1, "pad 2" to r.footing2)) {
                val row = pad.reinforcementBottom
                // The pad's own cover, which the adapter states on the result; the default is only a fallback for a
                // record saved before the field existed.
                val cover = pad.coverMm ?: FootingCover.defaultMm(code)
                assertEquals(
                    "$code $name: barsX is the count across the width, the row the engine designs",
                    row.numBars, pad.barsX
                )
                // Re-pinned when each direction got its own design. This assertion used to read
                //     PlacedBarCount.across(pad.length, row.spacing, cover) == pad.barsY
                // which was the rule while ONE design fed both rows: the across count was the length row's own steel
                // re-spaced over the length, so deriving it from that row's spacing was the rule. It is now the defect,
                // and pinning that identity again would fail for a second, wrong reason - PlacedBarCount counts what
                // the usable width fits at a pitch, while the design's count is what the required area needs, and the
                // two agree only on a minimum-steel row, which is why the square second pad hides the difference.
                //
                // The count is read from the row that states it: the across direction is designed from its own moment,
                // so its own design is the witness. The pin still fails if anyone copies one count into both
                // directions - and the guard after this loop fails if the two designs ever coincide on the rectangular
                // pad, which is the only world where a copy would pass unnoticed.
                assertEquals(
                    "$code $name: barsY is the across direction's own count, read from its own design",
                    pad.reinforcementAcross?.numBars ?: -1, pad.barsY
                )
                // The guard that makes the two assertions above non-vacuous lives after this loop, on the first pad
                // only. It used to sit here for both pads, which asserted that the square second pad's two directions
                // differ - and they cannot: both of its projections are equal, so both directions are minimum-steel
                // governed at the same rate and the same count is the correct answer. A pin that demands a difference
                // from a fixture that cannot show one fails on a green engine.
                assertEquals(
                    "$code $name: the transverse row carries the length's count, not the width's",
                    pad.barsY, pad.transverseBottom?.numBars ?: -1
                )
            }
            // The first pad is not square on this case, so one count cannot be right in both directions. This is
            // where the difference belongs: it is a statement about a rectangular pad, and the second pad is square.
            assertNotEquals("$code: this case must exercise a rectangular first pad", r.footing1.length, r.footing1.width)
            assertNotEquals("$code pad 1: the two directions cannot carry one count", r.footing1.barsX, r.footing1.barsY)
            assertNotEquals(
                "$code pad 1: the two directions are two designs, or the pins above are vacuous",
                r.footing1.reinforcementBottom.numBars, r.footing1.reinforcementAcross?.numBars ?: -1
            )
        }
    }

    @Test
    fun aSquarePadStatesTheSameCountBothWays() {
        // The control. On the square second pad the two counts coincide, which is exactly why the copy was invisible
        // here; asserting it keeps that case honest instead of letting a coincidence stand in for the rule.
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val pad = design(code).footing2
            val cover = pad.coverMm ?: FootingCover.defaultMm(code)
            assertEquals("$code: the control needs a square pad", pad.width, pad.length, 1e-6)
            assertEquals("$code: a square pad places the same count both ways", pad.barsX, pad.barsY)
            assertEquals(
                "$code: and it is the geometry's count, not the width's copied across",
                PlacedBarCount.across(pad.width, pad.reinforcementBottom.spacing, cover), pad.barsX
            )
        }
    }
}
