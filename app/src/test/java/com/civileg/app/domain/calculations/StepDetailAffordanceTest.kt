package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.CalculationStep
import com.civileg.app.domain.entities.CalculationStepList
import com.civileg.app.domain.entities.StepStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step carries its explanation without printing it: the rows stay numbers, and the sentence sits behind the "!"
 * beside the step on the card.
 *
 * The sheet does not print it, and that is the same rule's answer rather than a second condition at the printer. The
 * asymmetry is deliberate and one-directional - a screen holds the sentence where the reader asks for it, a printed
 * calculation block is the numbers - so both surfaces ask [CalculationStepList.detailOf] with their own surface and the
 * sheet gets null back. That is checked here as well as the behaviour, because the failure this guards against is one
 * surface quietly growing its own condition, or the sheet being "fixed" by printing the sentence.
 */
class StepDetailAffordanceTest {

    /** Module-relative in Gradle's working directory, and repo-relative when run from the root. */
    private fun source(path: String): String {
        val roots = listOf("", "app/", "../app/", "../")
        val file = roots.map { File(it + path) }.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
        return file.readText()
    }

    private fun step(detail: String) = CalculationStep(
        stepNumber = 1,
        title = "Design Moment",
        formula = "M = wl^2/8",
        formulaWithValues = "M = 30.0*5.0^2/8 = 93.8",
        result = "93.8",
        unit = "kN\u00b7m",
        codeReference = "ECP 203 6-4-6",
        status = StepStatus.CALCULATION,
        detail = detail
    )

    @Test
    fun `a step with no explanation reports none, and a blank one is no explanation`() {
        assertNull(CalculationStepList.detailOf(step(""), CalculationStepList.Surface.SCREEN))
        assertNull("a space is not a sentence", CalculationStepList.detailOf(step("   "), CalculationStepList.Surface.SCREEN))
        assertNull("a newline is not a sentence", CalculationStepList.detailOf(step("\n\t "), CalculationStepList.Surface.SCREEN))
    }

    @Test
    fun `a step with an explanation reports it trimmed`() {
        assertEquals(
            "the minimum governs",
            CalculationStepList.detailOf(step("  the minimum governs\n"), CalculationStepList.Surface.SCREEN)
        )
    }

    @Test
    fun `the screen shows the explanation and the sheet prints none, from the same rule`() {
        val carried = step("the minimum governs")
        assertEquals("the minimum governs", CalculationStepList.detailOf(carried, CalculationStepList.Surface.SCREEN))
        // Deliberate and one-directional. If this ever returns text, the sheet has started printing prose inside a
        // calculation block, which is the thing the owner ruled out.
        assertNull(
            "the sheet prints the step and no explanation",
            CalculationStepList.detailOf(carried, CalculationStepList.Surface.SHEET)
        )
    }

    @Test
    fun `a step that carries an explanation still prints the same rows`() {
        // The mechanism adds no row: the numbers a step prints are decided by its status, not by whether it has a
        // sentence behind the "!".
        val plain = CalculationStepList.shown(listOf(step("")))
        val explained = CalculationStepList.shown(listOf(step("the minimum governs")))
        assertEquals(plain.map { it.stepNumber }, explained.map { it.stepNumber })
        assertEquals(plain.map { it.result }, explained.map { it.result })
    }

    @Test
    fun `the card and the sheet ask the same rule, each with its own surface`() {
        val card = source("src/main/java/com/civileg/app/ui/compose/components/common/CalculationStepsCard.kt")
        val report = source("src/main/java/com/civileg/app/utils/exporters/ProfessionalEnglishPdfReporter.kt")

        assertTrue(
            "the card asks the rule for the screen",
            card.contains("CalculationStepList.detailOf(step, CalculationStepList.Surface.SCREEN)")
        )
        assertTrue(
            "the sheet asks the same rule for the sheet",
            report.contains("CalculationStepList.detailOf(step, CalculationStepList.Surface.SHEET)")
        )
        for ((name, text) in listOf("the card" to card, "the report" to report)) {
            assertFalse(
                "$name must not decide for itself whether a step has an explanation",
                text.contains("step.detail.isNotBlank()")
            )
            assertFalse("$name must not read the field around the rule", text.contains("step.detail"))
        }

        // The card carries the "!" beside the step and prints the text once it is opened.
        assertTrue("the card carries the toggle", card.contains("contentDescription = detailLabel"))
        assertTrue("the card prints the text once opened", card.contains("if (detailShown && detail != null)"))
    }

    @Test
    fun `the toggle is named in both languages`() {
        for (file in listOf("src/main/res/values/strings.xml", "src/main/res/values-ar/strings.xml")) {
            val xml = source(file)
            assertTrue("$file names the toggle", xml.contains("name=\"step_detail_toggle\""))
        }
    }
}
