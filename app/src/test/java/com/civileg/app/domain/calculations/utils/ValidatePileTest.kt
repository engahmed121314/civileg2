package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.PileReinforcementResult
import com.civileg.app.domain.PileWarningKind
import com.civileg.app.domain.calculations.base.PileCapResult
import com.civileg.app.domain.calculations.base.PileCapacityResult
import com.civileg.app.domain.calculations.base.PileSettlementResult
import com.civileg.app.domain.calculations.base.RebarDetail
import com.civileg.app.domain.calculations.pilegroup.PileGroupResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * validatePile reports the pile result's own consistency, one rule at a time.
 *
 * Every case here starts from a result that is consistent and changes exactly one number, so a test that passes for the
 * wrong reason is visible: if a rule disappears, its case stops failing and the test goes red. None of these cases
 * re-derives the design - they contradict it.
 */
class ValidatePileTest {

    private val bar = RebarDetail(bars = 8, diameter = 16, spacing = 150, area = 1608.0, requiredArea = 1400.0, ratio = 0.0016)

    private fun base() = PileDesignResult(
        pileType = "bored",
        soilType = "clay",
        pileDiameterMm = 800.0,
        pileLengthM = 12.0,
        numberOfPiles = 4,
        pileSpacingMm = 2400.0,
        pilePattern = "2x2",
        fcu = 30.0,
        fy = 420.0,
        capacityResult = PileCapacityResult(
            ultimateCapacity = 3000.0, allowableCapacity = 1500.0,
            shaftResistance = 2000.0, endBearingResistance = 1000.0, fs = 2.0, utilizationRatio = 0.6
        ),
        groupResult = PileGroupResult(
            numberOfPiles = 4, efficiency = 0.85, groupCapacity = 5100.0,
            averagePileLoad = 450.0, maxPileLoad = 600.0, minPileLoad = 300.0, maxPileUtilization = 0.6,
            capMomentX = 100.0, capMomentY = 100.0, interactionFactor = 1.0, groupSettlementFactor = 2.0,
            singlePileSettlement = 5.0, groupSettlement = 10.0, allowableSettlement = 25.0, isSafe = true,
            checks = emptyList(), warnings = emptyList(), notes = emptyList(), pileLoads = emptyList()
        ),
        settlementResult = PileSettlementResult(
            immediateSettlement = 5.0, consolidationSettlement = 0.0, totalSettlement = 10.0,
            allowableSettlement = 25.0, isOk = true
        ),
        capResult = PileCapResult(
            capWidth = 3400.0, capLength = 3400.0, capThickness = 900.0,
            punchingShearOk = true, punchingShearStress = 0.8, punchingShearCapacity = 1.2,
            beamShearOk = true, beamShearStress = 0.5, beamShearCapacity = 0.9,
            flexuralReinforcement = bar, punchingReinforcement = null,
            concreteVolume = 5.0, steelWeight = 620.0
        ),
        lateralCapacity = 200.0,
        lateralUtilizationRatio = 0.5,
        negativeSkinFriction = 0.0,
        pileReinforcement = PileReinforcementResult(
            longitudinalBars = 8, longitudinalDiameter = 16, longitudinalArea = 1608.0,
            requiredLongitudinalArea = 1400.0, tiesDiameter = 10, tiesSpacing = 200,
            isSafe = true, ratio = 0.0016, barString = "8Ø16"
        ),
        isSafe = true,
        utilizationRatio = 0.6
    )

    @Test
    fun `a consistent result reports no error`() {
        val report = CalculationValidator.validatePile(base())
        assertTrue(report.errors.joinToString { it.en }, report.errors.isEmpty())
        assertTrue(report.isConsistent)
    }

    @Test
    fun `rule 1 - a safe verdict over a failing check is an error`() {
        val r = base().copy(capResult = base().capResult.copy(punchingShearOk = false, punchingShearStress = 1.4))
        assertTrue(CalculationValidator.validatePile(r).errors.any { it.en.contains("marked safe while") })
    }

    @Test
    fun `rule 2 - a utilization below its own governing component is an error`() {
        val r = base().copy(utilizationRatio = 0.4)
        assertTrue(CalculationValidator.validatePile(r).errors.any { it.en.contains("below the largest of its components") })
    }

    @Test
    fun `rule 3 - a settlement value where none was computed is an error`() {
        val r = base().copy(settlementResult = PileSettlementResult(
            immediateSettlement = 0.0, consolidationSettlement = 0.0, totalSettlement = 10.0,
            allowableSettlement = 25.0, isOk = true, computed = false, notComputedReason = "Es not entered"
        ))
        assertTrue(CalculationValidator.validatePile(r).errors.any { it.en.contains("settlement was not computed") })
    }

    @Test
    fun `rule 4 - a lateral load with no capacity is reported as a check that did not run`() {
        val r = base().copy(lateralCapacity = 0.0, lateralUtilizationRatio = 0.0)
        val report = CalculationValidator.validatePile(r)
        assertTrue(report.warnings.any { it.en.contains("the check did not run") })
        assertFalse(report.warnings.any { it.en.contains("pass") && !it.en.contains("not a pass") })
    }

    @Test
    fun `rule 5 - a negative drag load is an error`() {
        val r = base().copy(negativeSkinFriction = -50.0)
        assertTrue(CalculationValidator.validatePile(r).errors.any { it.en.contains("negative skin friction") })
    }

    @Test
    fun `rule 6 - a cap that cannot hold the pile layout is an error`() {
        // 2x2 at 2400 mm spacing needs 2400 + 800 = 3200 mm each way; 3000 mm does not hold it.
        val r = base().copy(capResult = base().capResult.copy(capWidth = 3000.0, capLength = 3000.0))
        val errors = CalculationValidator.validatePile(r).errors
        assertTrue(errors.joinToString { it.en }, errors.any { it.en.contains("does not hold the 2x2 layout") })
    }

    @Test
    fun `rule 6 - without a spacing the layout check says it did not run`() {
        val r = base().copy(pileSpacingMm = 0.0, pilePattern = "")
        val report = CalculationValidator.validatePile(r)
        assertTrue(report.warnings.any { it.en.contains("cap-holds-the-pile-layout check did not run") })
    }

    @Test
    fun `rule 7 - a group capacity above the single pile sum is an error`() {
        val r = base().copy(groupResult = base().groupResult.copy(groupCapacity = 7000.0))
        assertTrue(CalculationValidator.validatePile(r).errors.any { it.en.contains("group capacity") })
    }

    @Test
    fun `rule 8 - a punching verdict that contradicts its stresses is an error`() {
        val r = base().copy(capResult = base().capResult.copy(punchingShearOk = true, punchingShearStress = 1.9))
        assertTrue(CalculationValidator.validatePile(r).errors.any { it.en.contains("punching verdict") })
    }

    @Test
    fun `rule 9 - quantities presented as designed while marked as a ratio estimate is a warning`() {
        val r = base().copy(steelIsDesigned = false)
        assertTrue(CalculationValidator.validatePile(r).warnings.any { it.en.contains("ratio estimate") })
    }

    @Test
    fun `rule 10 - the group analysing a different pile count is an error`() {
        val r = base().copy(groupResult = base().groupResult.copy(numberOfPiles = 6))
        assertTrue(CalculationValidator.validatePile(r).errors.any { it.en.contains("group analysis is for") })
    }

    @Test
    fun `rule 11 - warnings without kinds are reported`() {
        val r = base().copy(warnings = listOf("a", "b"), warningKinds = listOf(PileWarningKind.BUILDING))
        assertTrue(CalculationValidator.validatePile(r).warnings.any { it.en.contains("carry no kind") })
    }
}
