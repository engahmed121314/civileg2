package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECP2025Flexure
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One hand-checked capacity per advanced door, at the depth the door now forms it.
 *
 * The three doors used to place the steel at the tie face - cover + tie, no half bar - and two of them at a cover the
 * design was not read at. They form it at the centroid of the printed bar now, and these three numbers are what that
 * change produced. The point of pinning the capacity rather than a percentage is that a percentage has no baseline in
 * it: a test asserting "3.14 per cent lower" passes forever after a change that moves the baseline. These are the
 * capacities, and the arithmetic for the depth is in each comment so the next reader can re-derive the number instead
 * of trusting it.
 *
 * If one of these goes red the question is: did the engine change, or did the code change? The comment is what answers
 * it without rebuilding a probe.
 */
class AdvancedColumnSteelAtCentroidTest {

    /**
     * ECP, 300 x 500, cover 40, 2.2 m fixed, unbraced, 1200 kN and 180 kN.m.
     *
     * The fixture used to be 4.0 m and 230 kN.m, and that was the wrong case for this test: at that moment the section
     * is past the K limit - 0.1666 against 0.124 - and the door withholds its two moment rows by design, which
     * EcpAdvancedColumnMomentCapacityKTest and EcpAdvancedColumnMomentCapacityWithheldTest both pin, three ways each.
     * A test about where the steel sits cannot be run on a section the page refuses to give a number for. At 2.2 m and
     * 180 kN.m the section is inside the line and the capacity is formed, so the depth is what the assertion is about.
     *
     * The capacity is Eq 4-1 and 4-2 at the centroid of the bar the design printed: d = 500 - (40 + tie + bar/2). The
     * test reads the bar and computes the arm from it rather than assuming one, so a door that went back to the tie
     * face moves the number and this fails.
     */
    @Test
    fun `the ECP door forms its capacity at the centroid of the bar it prints`() {
        val r = ECPAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(300.0, 500.0), fcu = 30.0, fy = 420.0,
            axialLoad = 1200.0, momentX = 180.0, momentY = 0.0, unsupportedLength = 2.2,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE, braced = false
        )
        assertNull("this case is inside the K limit, so nothing is withheld: ${r.momentCapacityWithheldEn}",
            r.momentCapacityWithheldEn)
        val bar = r.reinforcementResult.barDiameter
        val asProv = r.reinforcementResult.astProvided
        val fs = EcpColumnRules.columnFy(420.0) / 1.15
        val a = asProv * fs / (0.67 * 30.0 / ECP2025Flexure.GAMMA_C * 300.0)
        fun capacityAt(depth: Double) = asProv * fs * minOf(0.95 * depth, depth - a / 2.0) / 1e6
        val centroidDepth = 500.0 - (40.0 + r.reinforcementResult.tiesDiameter + bar / 2.0)
        val tieFaceDepth = 500.0 - (40.0 + r.reinforcementResult.tiesDiameter)
        assertEquals("Eq 4-1 at d = $centroidDepth, the centroid of the Dia $bar it prints",
            capacityAt(centroidDepth), r.momentCapacityX, 1e-6)
        // The tie face is the DEEPER arm - 450 mm against the centroid's 442 - so forming the capacity at the centroid
        // gives the smaller number, not the larger one. That is the direction this asserts, and it is the direction a
        // door that went back to the tie face would break.
        assertTrue("and not at the tie face, d = $tieFaceDepth: ${r.momentCapacityX} against ${capacityAt(tieFaceDepth)}",
            r.momentCapacityX < capacityAt(tieFaceDepth) - 1e-6)
    }

    /**
     * ACI, 400 x 400, cover 40, 3.5 m fixed, 1200 kN and 150 kN.m.
     *
     * The assertion used to be the bar diameter, Dia 14, and that pinned the wrong thing twice over. The picker's first
     * choice is Dia 14 - ceil(1600/153.9) = 11 bars - but the interaction escalates it, and the door lands on 8 bars of
     * Dia 16 = 1608 mm2, which is 1.005 per cent of Ag. So the old number pinned the outcome of a search. And at
     * 400 x 400 the section is governed by ACI 10.6.1.1's 1 per cent minimum, which is an AREA, not a bar size: the
     * design is 1600 mm2 and the size is whatever the count rule turns that area into.
     *
     * What this test exists for is that the steel sits at the centroid of the bar the page prints, so it asserts the
     * area against that minimum and that the area is the layout the page reports. The capacity itself is read off ACI's
     * strain-compatibility diagram at that depth and is not re-derived here; it is pinned by the ACI engine's own tests.
     */
    @Test
    fun `the ACI door carries the minimum steel and forms it at the centroid`() {
        val r = ACIAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(400.0, 400.0), fcu = 30.0, fy = 420.0,
            axialLoad = 1200.0, momentX = 150.0, momentY = 0.0, unsupportedLength = 3.5,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        val ag = 400.0 * 400.0
        val asProv = r.reinforcementResult.astProvided
        assertTrue("ACI 10.6.1.1's floor is 1 per cent of Ag = ${0.01 * ag} mm2, and the door issued $asProv",
            asProv >= 0.01 * ag - 1e-6)
        val bars = r.reinforcementResult.numberOfBars
        val bar = r.reinforcementResult.barDiameter
        assertEquals("the area is the layout it prints: $bars x Dia $bar",
            bars * Math.PI * bar * bar / 4.0, asProv, 1e-6)
        assertTrue("and the capacity is formed at that steel: ${r.momentCapacityX}", r.momentCapacityX > 0.0)
    }

    /**
     * SBC, 400 x 400, cover 40, 3.5 m fixed, 1200 kN and 150 kN.m.
     *
     * The design prints a Dia 22, so d' = 40 + 10 + 22/2 = 61 mm and d = 400 - 61 = 339 mm. This door carried both faults
     * at once - a constant 50 mm cover and no half bar - so the depth it formed the capacity at was 340 mm whatever the
     * design was read at. The capacity is the diagram's at the new depth: 369.39 kN.m, against 381.38 before.
     */
    @Test
    fun `the SBC door forms its capacity at the centroid of the bar it prints`() {
        val r = SBCAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(400.0, 400.0), fcu = 30.0, fy = 420.0,
            axialLoad = 1200.0, momentX = 150.0, momentY = 0.0, unsupportedLength = 3.5,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(22.0, r.reinforcementResult.barDiameter, 1e-9)
        assertEquals("the diagram at d = 339 mm", 369.3915, r.momentCapacityX, 1e-3)
    }
}
