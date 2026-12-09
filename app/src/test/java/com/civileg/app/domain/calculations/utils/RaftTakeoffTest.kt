package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar schedule, the BOQ steel and the engine's steel estimate must be the same number. */
class RaftTakeoffTest {
    private val input = RaftFoundationEngine.Input(
        6000.0, 3000.0, 600.0,
        listOf(
            RaftFoundationEngine.Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            RaftFoundationEngine.Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        150.0, 25.0, 360.0, DesignCode.ECP, 50.0
    )

    @Test fun bbsHasABottomAndATopRowPerStripAndMatchesTheEngineSteel() {
        val res = RaftFoundationEngine.design(input)
        val bbs = RaftTakeoff.bbs(input, res)
        assertEquals(res.strips.size * 2, bbs.size)
        assertTrue(bbs.all { it.count >= 2 && it.totalWeightKg > 0.0 })
        // Equal only because no stock length is entered: the engine estimate and the schedule are both plan lengths.
        // The equality is not a property of the schedule, it is the no-cut case, so a stock length breaks it by design.
        assertEquals(res.steelWeightKg, bbs.sumOf { it.totalWeightKg }, 1e-6)
        val x1 = bbs.first { it.barMark == "X1-B" }
        assertEquals(6000.0 - 2 * 50.0, x1.totalLengthPerBar, 1e-9)
    }

    @Test fun boqConcreteAndFormworkAreFromTheRaftGeometry() {
        val res = RaftFoundationEngine.design(input)
        val boq = RaftTakeoff.boq(input, res)
        assertEquals(6.0 * 3.0 * 0.6, boq[0].quantity, 1e-9)
        assertEquals(res.steelWeightKg, boq[1].quantity, 1e-6)
        assertEquals(2.0 * (6.0 + 3.0) * 0.6, boq[2].quantity, 1e-9)
    }

    @Test fun barsAreCutToTheStockTheUserEntered() {
        val res = RaftFoundationEngine.design(input)
        val stock = input.copy(stockLengthMm = 2000.0)
        val cut = RaftTakeoff.bbs(stock, res)
        // The raft is 6 m across, so a 5.9 m bar cannot come out of a 2 m stock in one piece.
        assertTrue(cut.all { it.lengthA <= 2000.0 })
        // The laps are steel: the cut schedule weighs more than the plan-length schedule.
        assertTrue(cut.sumOf { it.totalWeightKg } > RaftTakeoff.bbs(input, res).sumOf { it.totalWeightKg })
        // No stock length entered: plan lengths as before, and the schedule says the cut was not calculated.
        assertEquals(6000.0 - 2 * 50.0, RaftTakeoff.bbs(input, res).first { it.barMark == "X1-B" }.totalLengthPerBar, 1e-9)
        assertTrue(RaftTakeoff.cutNotCalculated(input))
        assertTrue(!RaftTakeoff.cutNotCalculated(stock))
    }

    @Test fun theSheetGetsTheSpliceCentresOnlyWhenABarIsCut() {
        val res = RaftFoundationEngine.design(input)
        val len = 6000.0 - 2 * res.coverMm
        // No stock length: nothing is cut, so there is nothing to mark.
        assertTrue(RaftTakeoff.spliceCentres(input, len, 16.0, false).isEmpty())
        // A 2 m stock on a 5.9 m bar: the centres are inside the bar and strictly increasing.
        val centres = RaftTakeoff.spliceCentres(input.copy(stockLengthMm = 2000.0), len, 16.0, false)
        assertTrue(centres.isNotEmpty())
        assertTrue(centres.all { it > 0.0 && it < len })
        assertEquals(centres.sorted(), centres)
    }
}
