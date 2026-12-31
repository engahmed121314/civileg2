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

    @Test fun anAciRaftIsScheduledAndTheTwoLayersAreCutToDifferentLaps() {
        // The app held a lap rule for ECP alone, so an ACI raft had an empty schedule and the bill lost its steel row. It now
        // has the ACI rule, and the two layers take different laps because psi_t is 1.3 for a top bar with more than 300 mm
        // of concrete below it and 1.0 for the bottom one.
        val i = input(12000.0, DesignCode.ACI)
        val res = RaftFoundationEngine.design(i)
        assertNull(res.stripRefusal)
        val bbs = RaftTakeoff.bbs(i, res)
        assertTrue("the ACI raft has a schedule now", bbs.isNotEmpty())
        val boq = RaftTakeoff.boq(i, res)
        assertEquals("kg", boq[1].unit)
        assertTrue(boq[1].quantity > 0.0)
        assertTrue(boq[1].description.startsWith("Reinforcement steel"))

        // Ø16 at 150 mm in 50 mm cover: clear spacing 134 >= 2db = 32 and clear cover 42 >= db = 16, so the k = 2.1 row.
        // ld = 360 x 1.0 / (2.1 x 5) x 16 = 548.57 mm and Class B is 1.3 of it, 713.14 mm; psi_t 1.3 makes the top 927.09 mm.
        val bottom = RaftTakeoff.barCut(5900.0, 16.0, i, spacingMm = 150.0, coverMm = 50.0, topBar = false)!!
        val top = RaftTakeoff.barCut(5900.0, 16.0, i, spacingMm = 150.0, coverMm = 50.0, topBar = true)!!
        assertEquals(713.142857, bottom.lapMm, 1e-3)
        assertEquals(927.085714, top.lapMm, 1e-3)

        // A bar whose clear spacing falls below 2db takes the other-cases row, and the longer lap says so: k = 1.4 gives
        // ld = 822.86 and Class B 1069.71 mm on the bottom layer.
        val tight = RaftTakeoff.barCut(5900.0, 16.0, i, spacingMm = 40.0, coverMm = 50.0, topBar = false)!!
        assertEquals(1069.714286, tight.lapMm, 1e-3)

        // The rule the schedule was cut to is stated, and it names the row that was taken.
        val basis = RaftTakeoff.lapBasis(i, res)!!
        assertTrue(basis.contains("Table 25.5.2.1"))
        assertTrue(basis.contains("psi_t 1.3 on the top layer and 1.0 on the bottom"))
    }

    @Test fun theEcpTopLayerTakesItsTopBarFactorAndTheBottomLayerDoesNot() {
        // ECP 203 Eq 4-66 carries eta = 1.30 for a bar with more than 300 mm of concrete below it, which in a 600 mm raft is
        // the top layer. The takeoff passed the default 1.00 for both layers, so every ECP raft's top bars were lapped short.
        val i = input(12000.0)
        val bottom = RaftTakeoff.barCut(5900.0, 16.0, i, topBar = false)!!
        val top = RaftTakeoff.barCut(5900.0, 16.0, i, topBar = true)!!
        // ld = 0.75 x (360 / 1.15) / (4 x 0.30 x sqrt(25 / 1.5)) x 16 = 766.80 mm, and Class-of-1.3 gives 996.84 mm. With
        // eta 1.3 on the top bar the development length is 996.84 and the lap 1295.89 mm - 299 mm longer for the same bar.
        assertEquals(996.8358, bottom.lapMm, 0.01)
        assertEquals(1295.8866, top.lapMm, 0.01)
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
        // The row stands and says it is not available rather than reading as a measured zero, and the formwork follows it.
        assertTrue("the steel row is withheld, not printed as zero", boq[1].description.contains("NOT AVAILABLE"))
        assertEquals("n/a", boq[1].unit)
        assertEquals(2.0 * (6.0 + 3.0) * 0.6, boq[2].quantity, 1e-9)
        assertTrue("the result states why", res.notes.any { it.contains("stock length") })
    }
}
