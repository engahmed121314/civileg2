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
    fun eachPadStatesItsOwnCountInEachDirection() {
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
                assertEquals(
                    "$code $name: barsY is the count across the length at the row's own spacing",
                    PlacedBarCount.across(pad.length, row.spacing, cover), pad.barsY
                )
                assertEquals(
                    "$code $name: the transverse row carries the length's count, not the width's",
                    pad.barsY, pad.transverseBottom?.numBars ?: -1
                )
            }
            // The first pad is not square on this case, so one count cannot be right in both directions.
            assertNotEquals("$code: this case must exercise a rectangular first pad", r.footing1.length, r.footing1.width)
            assertNotEquals("$code pad 1: the two directions cannot carry one count", r.footing1.barsX, r.footing1.barsY)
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
