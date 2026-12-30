package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bar schedule and the BOQ steel follow the stock length the user entered: a bar that fits is cut as one piece, a longer
 *  bar is cut into pieces with a lap at each joint, and with no stock length there is no schedule and no steel quantity at all. */
class RaftTakeoffTest {
    private fun input(stock: Double?, code: DesignCode = DesignCode.ECP) = RaftFoundationEngine.Input(
        6000.0, 3000.0, 600.0,
        listOf(
            RaftFoundationEngine.Column(1000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0),
            RaftFoundationEngine.Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        ),
        150.0, 25.0, 360.0, code, 50.0,
        // 6-7-3-2 selects the method before there is a strip design to take off, so the soil modulus is entered:
        // 5 MPa gives Kr 1.467 / 0.733, RIGID by condition (a) (RaftFoundationEngineTest records the hand check).
        esoilMpa = 5.0,
        stockLengthMm = stock
    )

    @Test fun aBillWhoseSteelRowIsNotIssuedHasNoGapInItsNumbers() {
        // No stock length means no bar schedule and no steel figure. The row is not dropped any more: it stands and says why,
        // because a bill that loses a line reads as a raft with no steel rather than a raft whose steel was not taken off.
        val i = input(null)
        val res = RaftFoundationEngine.design(i)
        val boq = RaftTakeoff.boq(i, res)
        // Three rows numbered 1, 2, 3: concrete, the withheld steel row, and the formwork. A bill that read 1 then 3 would
        // tell a reader a line is missing and say nothing about which, which is what the raft's own report did before this.
        assertEquals(3, boq.size)
        assertEquals(listOf("1", "2", "3"), boq.map { it.item })
        assertTrue(boq[1].description.contains("NOT AVAILABLE"))
        assertTrue(boq[1].description.contains("no stock length was entered"))
        assertEquals("n/a", boq[1].unit)
        assertEquals(0.0, boq[1].quantity, 0.0)
        assertEquals("Formwork - raft edges", boq[2].description)
    }

    @Test fun aCodeWithNoLapRuleSaysSoOnTheBillInsteadOfDroppingTheRow() {
        // The app holds a lap rule for ECP only, so on the other two codes a bar cannot be cut to a stated lap and the schedule
        // is empty. Before this the steel row was dropped and the bill said nothing: a reader saw a raft with no steel in it.
        val i = input(12000.0, DesignCode.ACI)
        val res = RaftFoundationEngine.design(i)
        assertNull(res.stripRefusal)
        assertTrue(RaftTakeoff.bbs(i, res).isEmpty())
        val boq = RaftTakeoff.boq(i, res)
        assertEquals(3, boq.size)
        assertTrue(boq[1].description.contains("no lap rule"))
        assertEquals("n/a", boq[1].unit)
        assertEquals(0.0, boq[1].quantity, 0.0)
        // The concrete and the formwork are still issued: the raft exists, only its steel could not be taken off.
        assertTrue(boq[0].quantity > 0.0)
        assertTrue(boq[2].quantity > 0.0)
    }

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
