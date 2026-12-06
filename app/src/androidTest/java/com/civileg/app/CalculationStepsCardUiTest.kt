package com.civileg.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.StepStatus
import com.civileg.app.ui.compose.components.common.CalculationStepsCard
import org.junit.Rule
import org.junit.Test

/**
 * The shared steps card lists every step the engine produced, including one whose own text says the check
 * behind it was not assessed. It used to drop those, so the card read as a complete trace on every page that
 * uses it while the drawing counted the same step in its denominator and read UNVERIFIED.
 *
 * The two formula strings are deliberately unmistakable and appear in exactly one place per row: neither is a
 * key in the step localizer, so what the assertion looks for is what the card renders. QA-FILTER-BETA is the
 * row the old filter removed, so this test fails against that code and passes only when the row is listed.
 */
class CalculationStepsCardUiTest {

    @get:Rule
    val rule = createComposeRule()

    private fun step(number: Int, formula: String, result: String, status: StepStatus) = CalculationStep(
        stepNumber = number,
        title = "Step $number",
        formula = formula,
        formulaWithValues = "values for step $number",
        result = result,
        status = status
    )

    @Test
    fun aStepThatReportsNoAssessmentIsListedWithTheOthers() {
        val computed = step(1, "QA-FILTER-ALPHA", "Mu = 120.0 kN.m", StepStatus.CALCULATION)
        val notAssessed = step(2, "QA-FILTER-BETA", "the shear clause is not defined", StepStatus.WARNING)

        rule.setContent {
            MaterialTheme {
                CalculationStepsCard(steps = listOf(computed, notAssessed))
            }
        }

        rule.onNodeWithText("QA-FILTER-ALPHA", substring = true).assertExists()
        rule.onNodeWithText("QA-FILTER-BETA", substring = true).assertExists()
    }
}
