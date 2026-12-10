package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A ratio printed as a percentage has to be a percentage, at a fixed precision, and a finding that has no basis
 * has to go rather than be reworded.
 *
 * On the exported sheet a 1.15 % beam printed "Steel ratio is very low (0.011540544441758425%)": the engine stores
 * the ratio as a fraction of the section, the finding's limits are stated in percent, and the raw Double went into
 * the text. The same line carried a second finding, "The design is highly efficient (90%+)", which restated the
 * utilisation the table already prints and cited nothing.
 */
class BeamSteelRatioFindingTest {

    @Test
    fun `the ratio finding prints a percent at a fixed precision`() {
        val heavy = CalculationValidator.validateBeam(
            CalculatorEngine.BeamResult(steelRatio = 0.0525, isSafe = true)
        )
        assertTrue("5.25 % of the section is a high ratio and must print as a percent: ${heavy.warningsEn}",
            heavy.warningsEn.any { it.contains("Steel ratio is high (5.25%)") })
    }

    @Test
    fun `an ordinary ratio is not reported as low`() {
        // 0.0115 of the section is 1.15 %: the fraction used to be compared against a percent limit and fired.
        val ordinary = CalculationValidator.validateBeam(
            CalculatorEngine.BeamResult(steelRatio = 0.0115, utilizationRatio = 0.97, isSafe = true)
        )
        assertFalse("a 1.15 % ratio must not be reported as very low: ${ordinary.warningsEn}",
            ordinary.warningsEn.any { it.contains("very low") })
    }

    @Test
    fun `the efficient design line has no basis and does not print`() {
        val ordinary = CalculationValidator.validateBeam(
            CalculatorEngine.BeamResult(steelRatio = 0.0115, utilizationRatio = 0.97, isSafe = true)
        )
        assertFalse("the 90 % utilisation line must not print: ${ordinary.warningsEn}",
            ordinary.warningsEn.any { it.contains("highly efficient") })
    }
}
