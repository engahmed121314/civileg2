package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.BeamResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page's steel-ratio sentences, and the number they print.
 *
 * [BeamResult.steelRatio] is the ratio itself, As/(b d). The sentences are written in percentages, so a ratio read
 * against a percentage threshold put every ordinary beam in the "very low" branch, and printed the ratio with a
 * percent sign on it, 100 times smaller than the ratio it stood for. Both are checked here.
 */
class BeamSteelRatioWarningTest {

    private fun warningsFor(ratio: Double): List<String> =
        CalculationValidator.validateBeam(BeamResult(steelRatio = ratio, fcu = 30.0, fy = 400.0)).warningsEn

    @Test
    fun `an ordinary ratio is not a low-ratio warning`() {
        // 0.0074 is 0.74 percent, an ordinary beam section.
        assertTrue(
            "no low-ratio warning for a normal section",
            warningsFor(0.0074).none { it.contains("very low") }
        )
    }

    @Test
    fun `a low ratio prints the percentage to two decimals`() {
        // 0.0005 is 0.05 percent.
        val line = warningsFor(0.0005).first { it.contains("very low") }
        assertTrue("0.05% must appear: $line", line.contains("(0.05%)"))
        assertFalse(
            "no floating-point tail: $line",
            Regex("\\d\\.\\d{5,}").containsMatchIn(line)
        )
    }

    @Test
    fun `the high-ratio sentence fires at four percent, not at a ratio of four`() {
        assertTrue("3.5 percent is not high", warningsFor(0.035).none { it.contains("is high") })
        assertTrue("4.5 percent is high", warningsFor(0.045).any { it.contains("is high") })
    }
}
