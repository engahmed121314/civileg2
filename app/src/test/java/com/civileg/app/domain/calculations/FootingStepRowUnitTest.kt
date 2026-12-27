// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A step row prints its result and then its unit, so a unit is only ever read as the unit of a number that is
 * already there. The footing's flexural step printed "18Ø18 @ 111 mm mm²": the result is a bar arrangement whose own
 * last number is a spacing in mm, and the unit said mm², so the sheet carried a bare area unit with no area in front
 * of it. A reader takes that as a filled-in area, which is worse than a gap.
 *
 * The rule here is general: no step may print a unit immediately after another unit. It is checked over every code
 * lane, because the steps are built per lane and one of them is the sheet the artifact run read.
 */
class FootingStepRowUnitTest {

    /** The page's entry point, with the constructor argument none of these steps reads. */
    private fun footing(code: DesignCode = DesignCode.ECP) =
        CalculatorEngine(io.mockk.mockk(relaxed = true)).calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, fcu = 25.0, fy = 360.0, soil = 150.0,
            colB = 400.0, colT = 400.0, code = code, ps = 900.0,
            // The cover the page enters, on the lane that requires one. An ECP isolated footing refuses without it:
            // the code prints no constant cover for that case, so the engine has none to fall back on and the test
            // states the input the page would have carried. ACI and SBC keep their own per-code default, which is a
            // value their codes do print.
            coverMm = if (code == DesignCode.ECP) 50.0 else null
        )

    /**
     * The first step of a footing sheet says where the cover came from.
     *
     * It has to be a step and not a code note: the page renders the steps and nothing else, so a sentence carried on
     * another field is a sentence no reader ever sees. This is the whole reason the cover line exists, and asserting
     * only that the sentence can be built would pass on a page that never shows it.
     */
    @Test
    fun `the first step of a footing sheet names where its cover came from`() {
        val ecp = footing(DesignCode.ECP).calculationSteps
        assertEquals("the cover step is first", "Cover", ecp.first().title)
        assertEquals("and it is step 1", 1, ecp.first().stepNumber)
        assertEquals("with the design steps renumbered behind it", 2, ecp[1].stepNumber)
        assertTrue(
            "an ECP footing has no exposure class here, so its cover is the app rule and the step says so: '${ecp.first().result}'",
            ecp.first().result.contains("Cover 50 mm") && ecp.first().result.contains("not a table value")
        )

        val aci = footing(DesignCode.ACI).calculationSteps
        assertEquals("Cover", aci.first().title)
        assertTrue(
            "an ACI footing takes the table's cast-against-ground row, and the step names it: '${aci.first().result}'",
            aci.first().result.contains("Cover 75 mm") && aci.first().result.contains("Table 20.6.1.3.1")
        )
    }

    /** Two units in a row: the first one has no number of its own in front of it. */
    private val unitAfterUnit =
        Regex("""\b(mm²|mm2|mm|kN·m|kN|kPa|MPa|N|m)\s+(mm²|mm2|mm|kN·m|kN|kPa|MPa|N|m)\b""")

    private fun row(step: com.civileg.app.domain.entities.CalculationStep) =
        (step.result + " " + step.unit).trim().replace(Regex("\\s+"), " ")

    @Test
    fun `no footing step prints a unit after a number that already carries one`() {
        for (code in DesignCode.entries) {
            val steps = footing(code).calculationSteps
            assertTrue("the ${code.name} footing produced no steps, so this test proves nothing", steps.isNotEmpty())
            for (step in steps) {
                val r = row(step)
                assertFalse(
                    "step ${step.stepNumber} '${step.title}' prints a unit after a unit: '$r'",
                    unitAfterUnit.containsMatchIn(r)
                )
            }
        }
    }

    /**
     * A step whose result is a bar arrangement carries no unit of its own.
     *
     * "8Ø16 mm²", "Top 4Ø16 · Bottom 6Ø20 mm²" and "8Ø16 ties Ø10 @200 mm²" are the same defect as the footing row:
     * a unit attached to a count and a diameter, which are not an area. The rule is checked over the two files that
     * build these steps rather than over their results, because three of the sites sit in builders whose results this
     * test cannot construct without the whole Android graph - and a rule that only covers the one lane I can build is
     * the rule that let the other three through.
     *
     * What a green run here proves, and what it does not: it proves that no step built in these two files pairs a bar
     * arrangement in `result` with a non-empty `unit` today. It does not prove that no step anywhere prints a false
     * unit. A builder in another file, a step that moves the arrangement out of `result` into `formulaWithValues`, or
     * a string assembled in two pieces would all pass this scan. Read a green run as a statement about these two
     * files, never as a statement about every sheet.
     */
    @Test
    fun `no step pairs a bar arrangement with a unit of its own`() {
        val arrangement = Regex("""result\s*=\s*"[^"]*Ø""")
        val barString = Regex("""result\s*=\s*\S*barString""")
        val unit = Regex("""unit\s*=\s*"([^"]*)"""")
        val offenders = mutableListOf<String>()
        for (rel in SCANNED_FILES) {
            repoFile(rel).readLines().forEachIndexed { i, line ->
                val u = unit.find(line)?.groupValues?.get(1) ?: return@forEachIndexed
                if (u.isBlank()) return@forEachIndexed
                if (arrangement.containsMatchIn(line) || barString.containsMatchIn(line)) {
                    offenders += rel.substringAfterLast('/') + ":" + (i + 1) + " unit=" + u + "  " + line.trim().take(110)
                }
            }
        }
        assertTrue(
            "a step gives a bar arrangement a unit of its own, so its row prints a unit with no number in front " +
                "of it: " + offenders,
            offenders.isEmpty()
        )
    }

    /**
     * A step whose result already ends in the unit it declares prints that unit twice.
     *
     * The column sheet printed "0 mm mm", "... Pu = 1059 kN kN" and "... kN·m kN·m" from rows whose result ended in
     * the unit and whose unit field repeated it. Same class as the arrangement rule, opposite direction: there the
     * unit belonged to nothing, here it belongs to a number that already says it.
     *
     * The same limit applies as above: this is a statement about these two files, not about every step in the app.
     */
    @Test
    fun `no step declares a unit its result already ends with`() {
        val repeated = Regex("""result\s*=\s*"[^"]*\b(mm²|mm2|mm|kN·m|kN|kPa|MPa|N)"\s*,\s*unit\s*=\s*"(\1)"""")
        val offenders = mutableListOf<String>()
        for (rel in SCANNED_FILES) {
            repoFile(rel).readLines().forEachIndexed { i, line ->
                if (repeated.containsMatchIn(line)) {
                    offenders += rel.substringAfterLast('/') + ":" + (i + 1) + "  " + line.trim().take(110)
                }
            }
        }
        assertTrue("a step repeats the unit its result already ends with: " + offenders, offenders.isEmpty())
    }

    /** The file, found by walking up from the test's working directory to the module root. */

    private val SCANNED_FILES = listOf(
        "app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt",
        "app/src/main/java/com/civileg/app/domain/calculations/FlatSlabSteps.kt"
    )

    private fun repoFile(relative: String): java.io.File {
        var dir = java.io.File(System.getProperty("user.dir")).absoluteFile
        while (dir.parentFile != null && !java.io.File(dir, "app/src/main/java").isDirectory) dir = dir.parentFile
        val f = java.io.File(dir, relative)
        assertTrue("not found: " + f.path, f.isFile)
        return f
    }

    @Test
    fun `the flexural steel row is the arrangement with the unit the arrangement has`() {
        val step = footing().calculationSteps.first { it.title == "Flexural Steel" }
        val r = row(step)
        assertTrue("the flexural row lost its bar arrangement: '$r'", r.contains("Ø"))
        assertTrue("the row does not end in a spacing in mm: '$r'", Regex("""@ \d+ mm$""").containsMatchIn(r))
        assertFalse("the row still prints a bare area unit: '$r'", r.contains("mm²"))
        // The area the row no longer claims is stated in the substitution line, where a number precedes it.
        assertTrue(
            "the provided area is not stated anywhere in the step: '${step.formulaWithValues}'",
            step.formulaWithValues.contains("As,prov") && step.formulaWithValues.contains("mm²")
        )
    }
}
