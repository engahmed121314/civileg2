package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepsBasisNotice
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The edition the engine implements is not verified, and that is a fact about the whole sheet. It used to be printed
 * onto every step row, which is where a reader learns to skip it: forty identical suffixes and the one row with no
 * basis disappears among them.
 *
 * So the qualifier lives in one sentence above the step table, and no row may carry it back. Both halves are checked
 * here, because removing it from the rows without printing it once would leave a sheet that cites clauses from no
 * stated code at all, which is worse than the noise it replaced.
 */
class StepsBasisNoticeTest {

    private val qualifier = "edition not verified"

    /** Module-relative in Gradle's working directory, and repo-relative when run from the root. */
    private fun source(path: String): String {
        val roots = listOf("", "app/", "../app/", "../")
        val file = roots.map { File(it + path) }.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun theNoticeNamesTheCodeFamilyAndNoEditionYear() {
        for (code in DesignCode.entries) {
            val notice = StepsBasisNotice.english(code.version)
            assertTrue("the notice names the family: $notice", notice.contains(code.shortLabel))
            assertTrue("the notice says the edition is unverified: $notice", notice.contains("has not yet been verified"))
            assertFalse("and prints no edition year: $notice", Regex("20\\d\\d").containsMatchIn(notice))
            assertFalse("and does not carry the qualifier it replaces: $notice", notice.contains(qualifier))
        }
    }

    @Test
    fun theNoticeTakesTheFamilyFromTheSheetAndNotAnEdition() {
        // A caller cannot smuggle an edition back in through the label the sheet prints.
        val notice = StepsBasisNotice.english("ECP 203-2025")
        assertEquals("ECP 203", StepsBasisNotice.familyOf("ECP 203-2025"))
        assertFalse("no year survives the family: $notice", Regex("20\\d\\d").containsMatchIn(notice))
    }

    @Test
    fun noStepReferenceBuilderPrefixesTheCodeOrItsQualifier() {
        val engine = source("src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt")
        val stepRef = engine.substringAfter("fun stepRef(").lineSequence().first()
        assertFalse("stepRef no longer prefixes the code: $stepRef", stepRef.contains("code.version"))
        val blockRef = engine.substringAfter("val blockRef = when (code)").substringBefore("}")
        assertFalse("blockRef no longer prefixes the code: $blockRef", blockRef.contains("code.version"))
        // Nothing the engine puts on a step row prints the version string any more, on any lane: the beam rows carried
        // it through their own `ref`, which is why this is counted over the whole file and not at one builder.
        assertEquals("no row reference in the engine prints the code version", 0, Regex("code\\.version").findAll(engine).count())
    }

    @Test
    fun theReportPrintsTheNoticeOnceAboveTheStepTable() {
        val reporter = source("src/main/java/com/civileg/app/utils/exporters/ProfessionalEnglishPdfReporter.kt")
        assertEquals(
            "the notice is printed once in the whole report",
            1,
            Regex("StepsBasisNotice\\.english\\(").findAll(reporter).count()
        )
        val section = reporter.substringAfter("private fun addCalculationMethodology(").substringBefore("\n    private fun ")
        assertTrue("and it is printed inside the methodology section", section.contains("StepsBasisNotice.english("))
        // The section names the family and states the qualifier once: the basis line may not carry the qualifier back.
        assertTrue(
            "the design basis line prints the family, not the version text",
            section.contains("StepsBasisNotice.familyOf(designCode)")
        )
        val basis = section.indexOf("Applicable design basis:")
        val notice = section.indexOf("StepsBasisNotice.english(")
        val firstStep = section.indexOf("addCalculationStep(document, step")
        assertTrue("after the design basis line", basis in 0 until notice)
        assertTrue("and before the first step row", notice < firstStep)
    }

    @Test
    fun theScreenCardShowsATagAndKeepsTheSentenceBehindTheSharedControl() {
        // A design screen carries numbers. The card shows a tag and puts the full sentence behind AppCollapsedNotes,
        // the app's one collapsed-notes control, so the explanation survives intact without a paragraph on the page
        // and without a second affordance of this card's own.
        val card = source("src/main/java/com/civileg/app/ui/compose/components/common/CalculationStepsCard.kt")
        assertTrue("the card uses the shared control", card.contains("AppCollapsedNotes("))
        assertTrue("the tag is the title line", card.contains("R.string.steps_basis_tag"))
        assertTrue("and the full sentence is what it opens", card.contains("R.string.steps_basis_notice"))
        assertFalse("no second affordance of its own", card.contains("Icons.Default.Info"))
        for (file in listOf("src/main/res/values/strings.xml", "src/main/res/values-ar/strings.xml")) {
            val xml = source(file)
            assertTrue("$file defines the tag", xml.contains("name=\"steps_basis_tag\""))
            assertTrue("$file defines the full sentence", xml.contains("name=\"steps_basis_notice\""))
            assertFalse("$file prints no edition year in either", Regex("name=\"steps_basis_(tag|notice)\"[^<]*20\\d\\d").containsMatchIn(xml))
        }
        val tag = Regex("<string name=\"steps_basis_tag\"[^>]*>([^<]+)</string>").find(source("src/main/res/values/strings.xml"))!!.groupValues[1]
        assertTrue("the tag is short enough for a title line: '$tag'", tag.length <= 24)
    }
}
}
