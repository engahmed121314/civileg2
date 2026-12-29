package com.civileg.app.utils.exporters

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel report prints the steps its run executed, and nothing when the run produced none.
 *
 * It used to print a fixed seven-step AISC methodology under every steel result. Three of those formulas were not
 * what the engine computes: Ch. E printed `Fcr = min(Fy, Fe)` where the engine uses E3-2, `Fy * 0.658^(Fy/Fe)`;
 * H1-1 printed the a-branch with the 8/9 dropped; Ch. G printed `Vn = 0.6 Fy Aw Cv` for every section when only the
 * HSS branch carries a `Cv` at all. The list was removed in 11c6eee23 and nothing failed when it went, so nothing
 * fails when it comes back - a removal with no guard is a removal that lasts until the next person who does not know
 * why it was removed. These two assertions are that guard.
 *
 * They read the source rather than the behaviour on purpose: `getDefaultCalculationSteps` is private, and a
 * behaviour test would have to build an iText `Document` to see a heading that must not be written. The branch is
 * the thing that decides it, so the branch is what is asserted.
 */
class SteelMethodologyNotCannedTest {

    /** Module-relative in Gradle's working directory, and repo-relative when run from the root. */
    private fun source(path: String): String {
        val roots = listOf("", "app/", "../app/", "../")
        val file = roots.map { File(it + path) }.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
        return file.readText()
    }

    private val reporter: String by lazy {
        source("src/main/java/com/civileg/app/utils/exporters/ProfessionalEnglishPdfReporter.kt")
    }

    @Test
    fun theSteelBranchOfTheDefaultStepsIsEmpty() {
        // The branch, not the file: this is the line a canned list would have to replace.
        assertTrue(
            "the steel report must have no default steps; the arm that produced the canned seven-step list is " +
                "ReportType.STEEL in getDefaultCalculationSteps",
            reporter.contains("ReportType.STEEL -> emptyList()")
        )
        assertFalse(
            "a canned steel methodology is back: ReportType.STEEL now maps to a list. The steel report prints the " +
                "run's own codeNotes (SteelViewModel), and the three formulas the old list carried were not what the " +
                "engine computes - see 11c6eee23",
            reporter.contains("ReportType.STEEL -> listOf(")
        )
    }

    @Test
    fun theMethodologySectionIsNotWrittenWhenNothingRan() {
        val section = reporter.substringAfter("private fun addCalculationMethodology(")
            .substringBefore("\n    private fun ")
        val guard = Regex(
            "if \\(steps\\.isEmpty\\(\\) && notes\\.isEmpty\\(\\) && defaults\\.isEmpty\\(\\)\\) return"
        )
        val guardAt = guard.find(section)?.range?.first
            ?: throw AssertionError(
                "addCalculationMethodology no longer returns when steps, notes and defaults are all empty: a report " +
                    "whose run produced no steps would print an empty methodology heading, and the section counter " +
                    "would spend a number on it"
            )
        val headingAt = section.indexOf("sectionTitle(")
        assertTrue("the section heading is written by this function", headingAt > 0)
        assertTrue(
            "the early return must come before the heading is written, or the heading is written anyway",
            guardAt < headingAt
        )
        assertEquals(
            "the notice and the basis line are still printed once inside the section, which is what this function " +
                "exists to do when there are steps to print",
            1,
            Regex("StepsBasisNotice\\.english\\(").findAll(section).count()
        )
    }
}
