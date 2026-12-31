package com.civileg.app.domain.calculations.soilstructure

import com.civileg.app.domain.calculations.base.SoilStructureInteraction
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two footing minimums of ECP 203 6-7-1, as the page applies them.
 *
 * The clause puts a floor under the footing thickness - not less than 300 mm and not less than the smaller column
 * dimension - and a floor under the reinforcement - 0.25 per cent for mild steel, and 0.15 per cent at fcu <= 30
 * rising to 0.18 per cent at fcu >= 40 for high-grade steel. Neither can be formed without the column section, so the
 * page takes it as an input and refuses rather than assuming one.
 *
 * A thickness below the floor is a refusal and not advice: the pressure checks passing does not make a footing the
 * clause does not allow into a safe one, and the row carries the three numbers a reader needs - the floor, the column
 * dimension that set it, and the thickness entered.
 */
class SoilFootingMinimumTest {

    private fun inputs(
        thicknessMm: Double = 400.0,
        columnMm: Double = 400.0,
        fy: Double = 240.0,
        fcu: Double = 25.0
    ) = SoilStructureInteraction.Inputs(
        foundationLengthMm = 3000.0,
        foundationWidthMm = 2000.0,
        foundationThicknessMm = thicknessMm,
        columnLoadKN = 500.0,
        momentKNm = 0.0,
        soilBearingCapacityKpa = 200.0,
        soilUnitWeightKnm3 = 18.0,
        frictionAngleDeg = 30.0,
        fcu = fcu,
        fy = fy,
        embedmentDepthMm = 1000.0,
        columnWidthMm = columnMm,
        columnDepthMm = columnMm
    )

    private val engines = listOf(ECPSoilStructure(), ACISOilStructure(), SBCSoilStructure())

    @Test
    fun aFootingBelowTheClauseMinimumIsRefusedWithItsNumbers() {
        engines.forEach { engine ->
            val res = engine.design(inputs(thicknessMm = 250.0, columnMm = 400.0))
            assertFalse("${engine.javaClass.simpleName}: a footing under the clause minimum is not safe", res.isSafe)
            assertTrue(
                "${engine.javaClass.simpleName}: the verdict refuses on the minimum, and says so: ${res.verdict}",
                res.verdict.contains("أقل من الحد الأدنى")
            )
            val row = res.calculationSteps.firstOrNull { it.contains("6-7-1") && it.contains("سماكة القاعدة") }
            assertTrue("${engine.javaClass.simpleName}: the thickness row is on the page", row != null)
            assertTrue("the row names the minimum 400 mm: $row", row!!.contains("400"))
            assertTrue("the row names the 250 mm entered: $row", row.contains("250"))
            assertTrue("the row says the entered thickness is below the floor: $row", row.contains("أقل من الحد"))
            assertTrue(
                "${engine.javaClass.simpleName}: the warning carries the two numbers: ${res.warnings}",
                res.warnings.any { it.contains("250") && it.contains("400") && it.contains("6-7-1") }
            )
        }
    }

    @Test
    fun aFootingAtTheMinimumIsNotRefusedOnThickness() {
        engines.forEach { engine ->
            val res = engine.design(inputs(thicknessMm = 400.0, columnMm = 400.0))
            assertFalse(
                "${engine.javaClass.simpleName}: 400 mm against a 400 mm floor is not below it: ${res.verdict}",
                res.verdict.contains("أقل من الحد الأدنى")
            )
            assertTrue(
                "${engine.javaClass.simpleName}: no thickness warning at the floor",
                res.warnings.none { it.contains("أقل من الحد الأدنى") }
            )
        }
    }

    @Test
    fun theMinimumReinforcementRowPrintsThePercentageForAMildAndAHighGradeSteel() {
        val mild = engines.first().design(inputs(fy = 240.0, fcu = 25.0))
        val mildRow = mild.calculationSteps.firstOrNull { it.contains("أدنى نسبة تسليح") }
        assertTrue("the minimum reinforcement row is on the page", mildRow != null)
        assertTrue("mild steel prints 0.25 per cent: $mildRow", mildRow!!.contains("0.25%"))
        assertTrue("the row names the fy it used: $mildRow", mildRow.contains("240"))

        val high = engines.first().design(inputs(fy = 400.0, fcu = 45.0))
        val highRow = high.calculationSteps.firstOrNull { it.contains("أدنى نسبة تسليح") }
        assertTrue("the minimum reinforcement row is on the page for high-grade steel", highRow != null)
        assertTrue("high-grade steel at fcu 45 prints 0.18 per cent: $highRow", highRow!!.contains("0.18%"))
        assertTrue("the row names the fy it used: $highRow", highRow.contains("400"))

        val between = engines.first().design(inputs(fy = 300.0, fcu = 35.0))
        val betweenRow = between.calculationSteps.firstOrNull { it.contains("أدنى نسبة تسليح") }
        assertTrue("a grade with no column in the clause takes the larger one: $betweenRow",
            betweenRow != null && betweenRow.contains("0.25%") && betweenRow.contains("فأُخذت النسبة الأكبر"))
    }
}
