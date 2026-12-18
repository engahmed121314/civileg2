package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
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
            colB = 400.0, colT = 400.0, code = code, ps = 900.0
        )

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
        // The rule lands as a ratchet, the way the edition-year guard does: the rows that already repeat their unit
        // are listed here, the list may only shrink, and a row that is not on it fails the test. Nineteen rows were
        // repeating a unit when this rule was written, all of them single-quantity results whose unit belongs in the
        // `unit` field and not in the string. They are visible on their sheets and each is a one-line fix; the list
        // is here so the rule can hold today without pretending the other nineteen are clean.
        val known = KNOWN_REPEATED_UNIT.toSet()
        val unexpected = offenders.filterNot { o -> known.any { k -> o.contains(k) } }
        val stale = known.filterNot { k -> offenders.any { o -> o.contains(k) } }
        assertTrue("a step repeats the unit its result already ends with, and it is not on the known list: " + unexpected, unexpected.isEmpty())
        assertTrue("a row on the known list no longer repeats its unit, so take it off the list: " + stale, stale.isEmpty())
    }

    /** The file, found by walking up from the test's working directory to the module root. */
    /**
     * The rows that still repeat their unit, by the result expression they print. May only shrink: a row that stops
     * repeating its unit must be taken off this list in the same change, and a row that starts must not be added
     * without a decision.
     */
    private val KNOWN_REPEATED_UNIT = listOf(
        "wu = ${"%.2f".format(wu)} kN/m", "Mu = ${"%.1f".format(mu)} kN·m", "Vu = ${"%.1f".format(vu)} kN",
        "V = ${"%.1f".format(totalShearCapacity)} kN", "wu = ${"%.2f".format(wu)} kN/m²",
        "Mx = ${"%.2f".format(muX)} kN·m/m", "As,prov = ${"%.0f".format(mainProvided)} mm²/m",
        "As,prov = ${"%.0f".format(secondaryProvided)} mm²/m", "Ps = ${"%.0f".format(pService)} kN",
        "format(res.requiredWidth)} × ${"%.0f".format(res.requiredLength)} mm",
        "${"%.1f".format(res.pressure)} kN/m²", "${"%.0f".format(res.wallThickness)} mm",
        "${"%.1f".format(res.stemMoment)} kN·m/m", "Exceeds 200 kPa",
        "${"%.1f".format(res.capacityResult.allowableCapacity)} kN",
        "Qgroup = ${"%.1f".format(res.groupResult.groupCapacity)} kN", "Mo = ${"%.1f".format(moX)} kN·m",
        "M− = ${"%.1f".format(columnStripMomentNeg)} kN·m"
    )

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
