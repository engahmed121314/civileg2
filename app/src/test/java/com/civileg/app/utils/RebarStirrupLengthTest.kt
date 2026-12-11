package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One stirrup has one length in this app: the quick rebar tool and the bar schedule must agree, because the
 * schedule is what gets cut and the tool is what a user reaches for when he wants a number fast.
 *
 * The expected numbers are hand figures, worked from the geometry and not read back out of the code under test.
 * For a 250 x 500 section at 40 mm cover the stirrup's outside dimensions are 170 x 420, so its centreline
 * perimeter is 2 x (170 - db) + 2 x (420 - db); four 90 degree bends come off at the stirrup bend diameter
 * (4 db up to 16 mm, 6 db from 18 mm, the two rows of SBC 304-CR-18 Table 25.3.2), and two 135 degree hooks go
 * back on, each an arc on that same radius plus the greater of 6 db and 75 mm. The total is rounded up to 10 mm.
 *
 *  - db 10: 1140.000 - 42.920 + 267.810 = 1364.889 -> 1370
 *  - db 16: 1116.000 - 68.673 + 380.496 = 1427.823 -> 1430
 *  - db 18: 1108.000 - 108.159 + 512.881 = 1512.721 -> 1520
 */
class RebarStirrupLengthTest {

    private fun scheduledStirrupMm(stirrupDia: Int): Double {
        val schedule = RebarCalculator.generateBeamSchedule(
            beamWidth = 250.0, beamDepth = 500.0, beamLength = 6000.0, spanCount = 1,
            topBarsDia = 16, topBarsCount = 2, bottomBarsDia = 16, bottomBarsCount = 3,
            stirrupDia = stirrupDia, stirrupSpacing = 200.0, cover = 40.0
        )
        return schedule.items.first { it.shape.startsWith("Stirrup") }.barLength * 1000.0
    }

    @Test
    fun aStirrupOnA250By500BeamCarriesTheScheduledCutLength() {
        assertEquals(1370.0, scheduledStirrupMm(10), 0.01)
    }

    @Test
    fun theCutLengthHoldsAtAndEitherSideOfTheBendRowBoundary() {
        // 16 mm is the last size on the 4 db bend row; 18 mm is the first on 6 db.
        assertEquals(1430.0, scheduledStirrupMm(16), 0.01)
        assertEquals(1520.0, scheduledStirrupMm(18), 0.01)
    }

    @Test
    fun theToolAndTheScheduleReturnTheSameLengthForTheSameStirrup() {
        for (dia in listOf(10, 16, 18)) {
            assertEquals(
                ElementDxfDrawings.Detailing.stirrupCut(170.0, 420.0, dia.toDouble()),
                scheduledStirrupMm(dia), 0.01
            )
        }
    }
}
