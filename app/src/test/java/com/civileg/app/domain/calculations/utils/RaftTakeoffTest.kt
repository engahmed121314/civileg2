package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar schedule and the BOQ steel follow the stock length the user entered: a bar that fits is cut as one piece, a longer
 *  bar is cut into pieces with a lap at each joint, and with no stock length there is no schedule and no steel quantity at all. */
class RaftTakeoffTest {
    private fun input(stock: Double?) = RaftFoundationEngine.Input(
        6000.0, 3000.0, 600.0,
        listOf(
            RaftFoundationEngine.Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            RaftFoundationEngine.Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        150.0, 25.0, 360.0, DesignCode.ECP, 50.0,
        // 6-7-3-2 selects the method before there is a strip design to take off, so the soil modulus is entered:
        // 5 MPa gives Kr 1.467 / 0.733, RIGID by condition (a) (RaftFoundationEngineTest records the hand check).
        esoilMpa = 5.0,
        stockLengthMm = stock
    )

    @Test fun aBarThatFitsTheStockIsOnePieceAndTheScheduleMatchesTheEngineSteel() {
        val i = input(12000.0)
        val res = RaftFoundationEngine.design(i)
        // The design is produced, not withheld: this test is about the cut, not about 6-7-3-2.
        assertNull(res.stripRefusal)
        val bbs = RaftTakeoff.bbs(i, res)
        assertEquals(res.strips.size * 2, bbs.size)
        assertTrue(bbs.all { it.count >= 2 && it.totalWeightKg > 0.0 })
        // No bar of this raft is longer than 12 m, so no lap is added and the schedule is the engine's own tonnage.
        assertEquals(res.steelWeightKg, bbs.sumOf { it.totalWeightKg }, 1e-6)
        val x1 = bbs.first { it.barMark == "X1-B" }
        assertEquals(6000.0 - 2 * 50.0, x1.totalLengthPerBar, 1e-9)
        assertEquals(6000.0 - 2 * 50.0, x1.lengthA, 1e-9)
    }

    @Test fun aBarLongerThanTheStockIsCutIntoPiecesWithALapAtEachJoint() {
        val i = input(2000.0)
        val res = RaftFoundationEngine.design(i)
        assertNull(res.stripRefusal)
        val bbs = RaftTakeoff.bbs(i, res)
        val x1 = bbs.first { it.barMark == "X1-B" }
        // 5900 mm over a 2000 mm stock is 3 pieces of 2000 and a lap at each of the two joints.
        assertEquals(3 * RaftFoundationEngine.barCount(res.strips.first { it.axis == RaftFoundationEngine.Axis.X && it.index == 1 }.bottom, res.strips.first { it.axis == RaftFoundationEngine.Axis.X && it.index == 1 }.bandWidthMm), x1.count)
        assertEquals(2000.0, x1.lengthA, 1e-9)
        assertTrue("the laps make the cut length longer than the bar", x1.totalLengthPerBar > 6000.0 - 2 * 50.0)
        assertTrue("and the tonnage with it", bbs.sumOf { it.totalWeightKg } > res.steelWeightKg)
        assertTrue("no piece is longer than the stock", bbs.all { it.lengthA <= 2000.0 })
    }

    @Test fun theCutTheSheetDrawsIsTheCutTheSchedulePrices() {
        val i = input(2000.0)
        val res = RaftFoundationEngine.design(i)
        assertNull(res.stripRefusal)
        val barLen = 6000.0 - 2 * 50.0
        val c = RaftTakeoff.cut(i, barLen, 16.0)!!
        // 5900 mm over a 2000 mm stock: pieces of 2000, 2000 and the 1900 remainder, with a joint at the end of each
        // full piece. These two lists are the numbers the sheet draws its breaks at.
        assertEquals(listOf(2000.0, 2000.0, 1900.0), c.segmentsMm)
        assertEquals(listOf(2000.0, 4000.0), c.stationsMm)
        assertEquals(3, c.pieces)
        // The lap at each joint, hand-computed from the clause the takeoff uses rather than read back from it:
        // ld = 0.75 x (fy/1.15) / (4 x 0.30 x sqrt(fcu/1.5)) x db with fy 360, fcu 25, db 16 = 766.8 mm, above the
        // 40 db = 640 mm minimum, and the lap is 1.3 ld = 996.8 mm (ECP 203-2025 4-2-5-4-1, eq. 4-57/4-58).
        assertEquals(996.8, c.lapMm, 0.05)
        assertEquals(5900.0 + 2 * c.lapMm, c.cutLengthMm, 1e-9)
        // The bar the schedule prices is the bar the sheet draws: same piece count, same cut length, no second opinion.
        val x1 = RaftTakeoff.bbs(i, res).first { it.barMark == "X1-B" }
        assertEquals(c.cutLengthMm, x1.totalLengthPerBar, 1e-9)
        assertEquals(c.stockMm, x1.lengthA, 1e-9)
        val x1band = res.strips.first { it.axis == RaftFoundationEngine.Axis.X && it.index == 1 }
        assertEquals(RaftFoundationEngine.barCount(x1band.bottom, x1band.bandWidthMm) * c.pieces, x1.count)
    }

    @Test fun theStockLineStatesTheCutItComesFrom() {
        val i = input(2000.0)
        val c = RaftTakeoff.cut(i, 6000.0 - 2 * 50.0, 16.0)!!
        // The sentence the sheet prints, pinned to the numbers the cut computes: stock, pieces, laps, lap length, members.
        assertEquals(
            "STOCK 2000 mm: 2000 + 2000 + 1900 mm, 2 LAP x 996.8 mm (X1, Y1 BOTTOM D16)",
            RaftTakeoff.stockNote(c, "X1, Y1 BOTTOM D16")
        )
        // The lap is the bar's own: the same pieces over the same stock, a different lap for a different diameter.
        val c12 = RaftTakeoff.cut(i, 6000.0 - 2 * 50.0, 12.0)!!
        assertEquals(
            "STOCK 2000 mm: 2000 + 2000 + 1900 mm, 2 LAP x 747.6 mm (Y2 BOTTOM D12)",
            RaftTakeoff.stockNote(c12, "Y2 BOTTOM D12")
        )
    }

    @Test fun aBarThatFitsTheStockOrHasNoneHasNoJointToDraw() {
        // One piece: nothing to break, and the lap is zero rather than a lap the sheet would draw at no joint.
        val fits = RaftTakeoff.cut(input(12000.0), 5900.0, 16.0)!!
        assertEquals(1, fits.pieces)
        assertEquals(listOf(5900.0), fits.segmentsMm)
        assertTrue(fits.stationsMm.isEmpty())
        assertEquals(0.0, fits.lapMm, 1e-9)
        assertEquals(5900.0, fits.cutLengthMm, 1e-9)
        // No stock length entered: no cut at all, so the sheet draws the bar whole and the schedule withholds it.
        assertNull(RaftTakeoff.cut(input(null), 5900.0, 16.0))
    }

    @Test fun noStockLengthMeansNoScheduleAndNoSteelInTheBoq() {
        val i = input(null)
        val res = RaftFoundationEngine.design(i)
        // Empty because the stock length is missing, not because the method was withheld.
        assertNull(res.stripRefusal)
        assertTrue(RaftTakeoff.bbs(i, res).isEmpty())
        val boq = RaftTakeoff.boq(i, res)
        assertEquals(6.0 * 3.0 * 0.6, boq[0].quantity, 1e-9)
        assertTrue("the steel row is withheld, not printed as zero", boq.none { it.description.contains("Reinforcement steel") })
        assertEquals(2.0 * (6.0 + 3.0) * 0.6, boq[1].quantity, 1e-9)
        assertTrue("the result states why", res.notes.any { it.contains("stock length") })
    }
}
