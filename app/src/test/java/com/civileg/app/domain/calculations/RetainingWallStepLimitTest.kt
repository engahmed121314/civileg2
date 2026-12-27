// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.allowableBearingKpa
import com.civileg.app.domain.calculations.utils.overturningLimit
import com.civileg.app.domain.calculations.utils.slidingLimit
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * One number, one verdict. The step card judged overturning and sliding against a hardcoded 1.5 and the bearing step
 * against a literal 200.0 kPa, while the check table used the engine's own limits - so on an ACI wall, whose overturning
 * limit is 2.0, the card could print "FS = 1.62 vs 1.5 OK" over a table row that read FAIL for the same factor. The
 * card now reads the limit off the row it is describing, and a row that is absent leaves the limit unstated rather than
 * falling back to a number nobody chose.
 */
class RetainingWallStepLimitTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun result(code: DesignCode) = engine.designRetainingWall(
        height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 25.0, fy = 400.0, preferredDiameter = 16, code = code
    )

    private fun two(v: Double) = String.format(Locale.US, "%.2f", v)

    @Test
    fun everyStabilityStepJudgesAgainstTheLimitItsRowCarries() {
        listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC).forEach { code ->
            val r = result(code)
            listOf(
                Triple("OT FS", "Overturning Stability", 0),
                Triple("Sliding FS", "Sliding Stability", 1)
            ).forEach { (rowName, stepTitle, _) ->
                val row = r.safetyChecks.first { it.name == rowName }
                val step = r.calculationSteps.first { it.title == stepTitle }
                assertTrue(
                    "$code $rowName: the card must print the row's own limit ${two(row.limit)}: ${step.formulaWithValues}",
                    step.formulaWithValues.contains(two(row.limit))
                )
                assertEquals(
                    "$code $rowName: the card's verdict must be the row's verdict",
                    row.isSafe,
                    step.isPass
                )
            }
        }
    }

    /**
     * The sheet is the same number as the table. The wall page handed its drawing a literal 200.0 kPa for the bearing
     * capacity, so a result whose row was given a different capacity would still be drawn against 200 - and the drawing
     * would print OK over a row that read FAIL. The drawing now takes the capacity off the row.
     */
    @Test
    fun theDrawingIsGivenTheCapacityItsRowCarries() {
        listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC).forEach { code ->
            val r = result(code)
            val row = r.safetyChecks.first { it.name == "Bearing" }
            assertEquals(
                "$code: the drawing must be given the capacity the row was given, not a literal",
                row.limit, r.allowableBearingKpa!!, 1e-9
            )
        }
        // A row given any other capacity must reach the drawing as that capacity: this is what a page that lets the
        // engineer enter one will do, and what the literal could never follow.
        val r = result(DesignCode.ECP)
        val edited = r.copy(
            safetyChecks = r.safetyChecks.map { if (it.name == "Bearing") it.copy(limit = 180.0) else it }
        )
        assertEquals(180.0, edited.allowableBearingKpa!!, 1e-9)
    }

    /**
     * The sheet is the same verdict as the table. The drawing graded overturning and sliding against a literal 1.5, so
     * on a wall whose row limit is 2.00 it printed OK at 1.62 over a row that read FAIL. It now takes both limits off
     * the rows, and a result with no such row gives it no verdict rather than a default.
     */
    @Test
    fun theDrawingGradesAgainstTheRowsOwnLimits() {
        listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC).forEach { code ->
            val r = result(code)
            assertEquals(
                "$code: the drawing must grade overturning at the row's limit",
                r.safetyChecks.first { it.name == "OT FS" }.limit, r.overturningLimit!!, 1e-9
            )
            assertEquals(
                "$code: the drawing must grade sliding at the row's limit",
                r.safetyChecks.first { it.name == "Sliding FS" }.limit, r.slidingLimit!!, 1e-9
            )
        }
        val r = result(DesignCode.ECP)
        val stripped = r.copy(safetyChecks = r.safetyChecks.filter { it.name != "OT FS" && it.name != "Sliding FS" })
        assertNull("no overturning row means no verdict, not 1.5", stripped.overturningLimit)
        assertNull("no sliding row means no verdict, not 1.5", stripped.slidingLimit)
    }

    @Test
    fun aResultWithNoBearingRowGivesTheDrawingNoCapacity() {
        val r = result(DesignCode.ECP)
        val withoutRow = r.copy(safetyChecks = r.safetyChecks.filter { it.name != "Bearing" })
        assertNull("no Bearing row means no capacity to print, not a default of 200", withoutRow.allowableBearingKpa)
    }

    @Test
    fun theBearingStepUsesTheCapacityTheEngineWasGiven() {
        listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC).forEach { code ->
            val r = result(code)
            val row = r.safetyChecks.first { it.name == "Bearing" }
            val step = r.calculationSteps.first { it.title == "Bearing Pressure" }
            assertTrue(
                "$code: the bearing step must print the capacity the row was given: ${step.formulaWithValues}",
                step.formulaWithValues.contains(two(row.limit))
            )
            assertEquals("$code: and reach the row's verdict", row.isSafe, step.isPass)
        }
    }
}
