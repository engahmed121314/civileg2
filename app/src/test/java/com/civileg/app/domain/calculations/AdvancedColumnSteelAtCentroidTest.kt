package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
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
     * ECP, 300 x 500, cover 40, 4.0 m fixed, braced, 1200 kN and 230 kN.m.
     *
     * The design prints a Dia 16, so d' = 40 + 10 + 16/2 = 58 mm and d = 500 - 58 = 442 mm. The capacity is Eq 4-1 and
     * 4-2 at the steel the design provided, 2412.74 mm2:
     *   fs = 420 / 1.15 = 365.217
     *   a  = 2412.74 x 365.217 / (0.67 x 30 / 1.5 x 300) = 218.8 mm
     *   z  = min(0.95 x 442, 442 - 218.8/2) = min(419.9, 332.6) = 332.6 mm
     *   Mu = 2412.74 x 365.217 x 332.6 / 1e6 = 292.90 kN.m
     * The same section at the tie face was 299.95, on d = 450.
     */
    @Test
    fun `the ECP door forms its capacity at the centroid of the bar it prints`() {
        val r = ECPAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(300.0, 500.0), fcu = 30.0, fy = 420.0,
            axialLoad = 1200.0, momentX = 230.0, momentY = 0.0, unsupportedLength = 4.0,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE, braced = true
        )
        assertEquals(16.0, r.reinforcementResult.barDiameter, 1e-9)
        assertEquals("Eq 4-1 and 4-2 at d = 442 mm", 292.9037261732815, r.momentCapacityX, 1e-6)
    }

    /**
     * ACI, 400 x 400, cover 40, 3.5 m fixed, 1200 kN and 150 kN.m.
     *
     * The design prints a Dia 14, so d' = 40 + 10 + 14/2 = 57 mm and d = 400 - 57 = 343 mm. The capacity is read off the
     * strain-compatibility diagram at that depth rather than from a closed form, so the depth is what is re-derivable
     * here and the number is the diagram's: 137.58 kN.m. At the tie face, d = 350, it was 139.72.
     */
    @Test
    fun `the ACI door forms its capacity at the centroid of the bar it prints`() {
        val r = ACIAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Rectangular(400.0, 400.0), fcu = 30.0, fy = 420.0,
            axialLoad = 1200.0, momentX = 150.0, momentY = 0.0, unsupportedLength = 3.5,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertEquals(14.0, r.reinforcementResult.barDiameter, 1e-9)
        assertEquals("the diagram at d = 343 mm", 137.5796, r.momentCapacityX, 1e-3)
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
