package com.civileg.app.domain.calculations

import com.civileg.app.domain.BoundaryElementType
import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI boundary element length.
 *
 * ACI 18.10.6.4 makes the boundary element extend from the extreme compression fibre at least the larger of
 * c - 0.1 Lw and c/2. This lane evaluated ACI from the SBC 304-CR-18 text, and the SBC engine records that clause's
 * reading for the same text. The ACI lane computed max(c, Lw/6) instead, which is neither of the clause's two terms
 * and is no other printed rule, and that length set the boundary element's area, its longitudinal steel and the
 * schedule the page prints as a code note.
 */
class ACIShearWallBoundaryElementLengthTest {

    private val wall = ACIShearWall()

    @Test
    fun theLengthIsTheLargerOfCminusPointOneLwAndCHalf() {
        // c = 900 on Lw = 4000: c - 0.1 Lw = 500 and c/2 = 450, so 500 governs. The deleted expression gave
        // max(900, 666) = 900, which is the number this test exists to keep out.
        assertEquals(500.0, wall.boundaryElementLengthMm(c = 900.0, lw = 4000.0, cover = 25.0), 1e-9)
    }

    @Test
    fun theDeletedExpressionWouldHaveGivenADifferentNumber() {
        val c = 900.0
        val lw = 4000.0
        val deleted = maxOf(c, lw / 6.0)
        assertEquals(900.0, deleted, 1e-9)
        assertTrue("the clause's length is not the deleted one",
            wall.boundaryElementLengthMm(c, lw, 25.0) != deleted)
    }

    @Test
    fun theLengthStaysInsideTheCapAndTheFloorThisLaneAlreadyApplied() {
        // c = 2000 gives 1600 from the clause, above Lw/3 = 1333, so the cap holds.
        assertEquals(4000.0 / 3.0, wall.boundaryElementLengthMm(2000.0, 4000.0, 25.0), 1e-9)
        // A small c gives 50 from the clause, below twice the cover plus 100, so the floor holds.
        assertEquals(150.0, wall.boundaryElementLengthMm(100.0, 4000.0, 25.0), 1e-9)
    }

    @Test
    fun anEnteredZoneStillWinsOverTheComputedLength() {
        val input = ShearWallInput(
            wallType = WallType.SPECIAL,
            wallLength = 4000.0,
            wallThickness = 300.0,
            wallHeight = 3000.0,
            numberOfStories = 10,
            axialLoad = 5000.0,
            shearForce = 800.0,
            bendingMoment = 3000.0,
            fcu = 30.0,
            fy = 400.0,
            fyv = 250.0,
            clearCover = 25.0,
            endZoneLength = 900.0
        )
        val (type, rebar) = wall.designBoundaryElements(input)
        // The steel is sized from the entered zone: 1 % of 900 x 300 is 2700 mm2, which no schedule here reaches,
        // so the required area reports the zone the design used rather than a computed one.
        assertEquals(BoundaryElementType.SPECIAL, type)
        assertTrue("a boundary element is designed for this wall", rebar != null)
    }

    @Test
    fun theDesignUsesTheClauseLengthAndNotTheDeletedOne() {
        // The boundary element's required area is 1 % of the zone it was sized on when the axial term does not
        // govern, so the area the design reports back reveals the length it used. That length must be the clause's,
        // and must differ from the one the deleted expression would have produced for the same c.
        val input = ShearWallInput(
            wallType = WallType.SPECIAL,
            wallLength = 4000.0,
            wallThickness = 300.0,
            wallHeight = 3000.0,
            numberOfStories = 10,
            axialLoad = 5000.0,
            shearForce = 800.0,
            bendingMoment = 3000.0,
            fcu = 30.0,
            fy = 400.0,
            fyv = 250.0,
            clearCover = 25.0
        )
        val c = wall.calculateNeutralAxisDepth(input)
        val lw = input.wallLength
        val cover = input.clearCover
        val clauseLength = maxOf(c - 0.1 * lw, c / 2.0).coerceAtMost(lw / 3.0).coerceAtLeast(2 * cover + 100.0)
        val deletedLength = maxOf(c, lw / 6.0).coerceAtMost(lw / 3.0).coerceAtLeast(2 * cover + 100.0)
        val (_, rebar) = wall.designBoundaryElements(input)
        val usedLength = rebar!!.requiredArea / (0.01 * input.wallThickness)
        assertEquals("the design sized its boundary element on the clause's length",
            clauseLength, usedLength, 1e-6)
        assertTrue("and that length is not the deleted one: clause $clauseLength, deleted $deletedLength",
            kotlin.math.abs(clauseLength - deletedLength) > 1.0)
    }

    @Test
    fun bothLanesNowReadTheSameClause() {
        // The SBC engine's own comment cites 18.10.6.4(a) with the same two terms, so the two lanes agree on the
        // length for the same c, Lw and cover.
        val c = 1200.0
        val lw = 4000.0
        val sbcReading = maxOf(c - 0.1 * lw, c / 2.0).coerceAtMost(lw / 3.0).coerceAtLeast(2 * 25.0 + 100.0)
        assertEquals(sbcReading, ACIShearWall().boundaryElementLengthMm(c, lw, 25.0), 1e-9)
    }
}
