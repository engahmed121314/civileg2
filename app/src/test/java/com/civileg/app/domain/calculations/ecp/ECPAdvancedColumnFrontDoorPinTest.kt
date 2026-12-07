package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The same inputs through the two front doors of the column design: CalculatorEngine.designColumn, which is the
 * path the column page runs, and ECPAdvancedColumn.designAdvancedColumn, which is the path the advanced column
 * page runs. Both end in the same steel call, so both must return the same required area, the same provided area
 * and the same bars, and the advanced page must report the design moments the code gives.
 *
 * Why the moments are asserted and not only the steel: on a column slender about one axis only, minimum
 * reinforcement governs the steel at both the gated and the un-gated moment, so a steel-only pin would pass with
 * the per-axis gate reverted. With the gate reverted the advanced page reports 95.0 kN.m about X where the code
 * gives 50.0, and that is what this test catches.
 */
class ECPAdvancedColumnFrontDoorPinTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun page(w: Double, d: Double, pu: Double, mx: Double, my: Double, fcu: Double, lengthM: Double) =
        engine.designColumn(
            width = w, depth = d, pu = pu, mx = mx, my = my, fcu = fcu, fy = 420.0,
            code = DesignCode.ECP, clearHeight = lengthM, autoIncludeSelfWeight = false
        )

    private fun advanced(w: Double, d: Double, pu: Double, mx: Double, my: Double, fcu: Double, lengthM: Double) =
        ECPAdvancedColumn().designAdvancedColumn(
            columnType = ColumnType.Rectangular(w, d), fcu = fcu, fy = 420.0, axialLoad = pu,
            momentX = mx, momentY = my, unsupportedLength = lengthM,
            endConditions = ColumnEndConditions(EndCondition.PINNED, EndCondition.PINNED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
        )

    private fun pin(tag: String, w: Double, d: Double, pu: Double, mx: Double, my: Double, fcu: Double, lengthM: Double) {
        val a = page(w, d, pu, mx, my, fcu, lengthM)
        val b = advanced(w, d, pu, mx, my, fcu, lengthM)
        assertEquals("$tag: required area", a.astRequiredMm2, b.reinforcementResult.astRequired, 1e-6)
        assertEquals("$tag: provided area", a.reinforcementArea, b.reinforcementResult.astProvided, 1e-6)
        assertEquals("$tag: bar count", a.reinforcement.numBars, b.reinforcementResult.numberOfBars)
        assertEquals("$tag: bar diameter", a.reinforcement.diameter.toDouble(), b.reinforcementResult.barDiameter, 1e-6)
    }

    /** Short both ways: no second-order moment about either axis, and both doors carry the same steel. */
    @Test
    fun aShortColumnIsTheSameColumnThroughBothDoors() {
        pin("300 x 300, L = 3.0 m", 300.0, 300.0, 1000.0, 90.0, 0.0, 25.0, 3.0)
        val b = advanced(300.0, 300.0, 1000.0, 90.0, 0.0, 25.0, 3.0)
        assertEquals("a short column gets no added moment about X", 90.0, b.designMomentX!!, 1e-6)
        assertEquals("a short column gets no added moment about Y", 0.0, b.designMomentY!!, 1e-6)
    }

    /**
     * Slender about Y only, 300 x 600 at L = 6 m: lambda_Y = 20.0 against the 15 short limit, lambda_X = 10.0
     * inside it. The added moment belongs about Y alone: 90.0 kN.m from the second-order deflection of 60.0 mm
     * against 1500 kN. The advanced page therefore reports X 50.0 (the entered moment, untouched) and Y 90.0
     * (0.0 entered plus the 90.0 added).
     */
    @Test
    fun aColumnSlenderAboutOneAxisKeepsTheOtherAxisFirstOrderThroughBothDoors() {
        pin("300 x 600, L = 6.0 m", 300.0, 600.0, 1500.0, 50.0, 0.0, 30.0, 6.0)
        val b = advanced(300.0, 600.0, 1500.0, 50.0, 0.0, 30.0, 6.0)
        assertEquals("the short direction keeps its first-order moment", 50.0, b.designMomentX!!, 1e-6)
        assertEquals("the slender direction carries the added moment", 90.0, b.designMomentY!!, 1e-6)
    }
}
