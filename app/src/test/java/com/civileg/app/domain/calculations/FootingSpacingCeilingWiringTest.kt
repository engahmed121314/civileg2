// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.FootingBarSpacingCeiling
import com.civileg.app.domain.entities.CheckDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Wiring guard for the maximum-bar-spacing row and for the ceiling behind it.
 *
 * The numbers live in one place, [FootingBarSpacingCeiling], because they are read from one place in the print. A
 * guard here rather than three assertions in three engine tests, because what went wrong before was not an engine's
 * arithmetic: each engine carried its own expression, they disagreed with each other and with the code, and the page
 * printed only the outcome. So the checks are that every engine reads the shared ceiling, that the dead 750 term is
 * not back in any of them, that the row is on the page as a ceiling rather than as a capacity, and that the row's name
 * exists in both languages.
 */
class FootingSpacingCeilingWiringTest {

    /** The three isolated-footing engines and the code each one designs to. */
    private val engines = listOf(
        "domain/calculations/ecp/ECPFooting.kt" to "ECP",
        "domain/calculations/aci/ACIFooting.kt" to "ACI",
        "domain/calculations/sbc/SBCFooting.kt" to "SBC"
    )

    private fun mainRoot(): File = firstDirectory(
        "src/main/java/com/civileg/app",
        "app/src/main/java/com/civileg/app",
        "../app/src/main/java/com/civileg/app"
    )

    private fun resRoot(): File = firstDirectory(
        "src/main/res",
        "app/src/main/res",
        "../app/src/main/res"
    )

    private fun firstDirectory(vararg candidates: String): File {
        val paths = candidates.map { File(it) }
        return paths.firstOrNull { it.isDirectory }
            ?: throw AssertionError(
                "source tree not found from " + File(".").absolutePath +
                    "; looked in " + paths.joinToString { it.absolutePath }
            )
    }

    @Test
    fun `every footing engine reads its ceiling from the one helper`() {
        engines.forEach { (path, code) ->
            val text = File(mainRoot(), path).readText()
            assertTrue(
                "$path must read its ceiling from FootingBarSpacingCeiling for $code, or the three engines drift apart again",
                text.contains("FootingBarSpacingCeiling.of(DesignCode.$code")
            )
        }
    }

    @Test
    fun `the dead 750 term is in none of the three engines`() {
        // It never governed (200 or 450 binds first for any footing that exists) and no clause carries it, so its
        // reappearance anywhere in these files is a regression, not a number.
        engines.forEach { (path, _) ->
            val text = File(mainRoot(), path).readText()
            assertFalse("$path still carries the 750 that governed nothing", text.contains("750.0"))
        }
    }

    @Test
    fun `the page carries the ceiling as its own row and marks it a maximum`() {
        val engine = File(mainRoot(), "domain/calculations/utils/CalculatorEngine.kt").readText()
        assertTrue(
            "the footing result must carry the ceiling row: a capped spacing with no row is the defect this patch is for",
            engine.contains("FootingBarSpacingCeiling.ROW_NAME")
        )
        assertTrue(
            "the ceiling row must be marked MAXIMUM: its two numbers are a design value and its ceiling, not a demand and a capacity",
            engine.contains("direction = CheckDirection.MAXIMUM")
        )
        assertEquals("the maximum row prints the ceiling direction", "\u2264 ", CheckDirection.MAXIMUM.symbol)
    }

    @Test
    fun `the ceiling row is informational so it stays out of the pass tally`() {
        val helper = File(mainRoot(), "domain/calculations/base/FootingBarSpacingCeiling.kt").readText()
        assertTrue(
            "the helper must name the row predicate",
            helper.contains("fun isCeilingRow(name: String): Boolean")
        )
        // Report path: the row is marked informational where the report's checks are built, and the report prints INFO
        // for such a row rather than PASS, so the banner and the status column never read it as a verdict.
        val vm = File(mainRoot(), "viewmodel/FootingViewModel.kt").readText()
        assertTrue(
            "the report's check list must mark the ceiling row informational",
            vm.contains("informational = FootingBarSpacingCeiling.isCeilingRow(it.name)")
        )
        val report = File(mainRoot(), "utils/exporters/ProfessionalEnglishPdfReporter.kt").readText()
        assertTrue(
            "an informational row must print INFO, not PASS",
            report.contains("if (check.informational) \"INFO\"")
        )
        // Sheet path: the footing summary marks it, and every tally subtracts informational rows. Three sites, so no
        // page can reintroduce "4/4 PASS" over three checks and one restatement.
        val factory = File(mainRoot(), "ui/compose/components/drawings/DrawingSummaryFactory.kt").readText()
        assertTrue("the footing summary must use the footing mapping", factory.contains("asFootingDrawingChecks()"))
        assertTrue(
            "the footing mapping must mark the ceiling row informational",
            factory.contains("FootingBarSpacingCeiling.isCeilingRow(row.name)")
        )
        val tally = "size - summary.notAssessedCheckCount - summary.informationalCheckCount"
        val summary = File(mainRoot(), "ui/compose/components/drawings/DrawingResultSummary.kt").readText()
        assertTrue("the summary must define the informational count", summary.contains("val informationalCheckCount"))
        assertEquals("tally sites in the summary", 1, summary.split(tally).size - 1)
        val utils = File(mainRoot(), "ui/compose/components/drawings/DrawingUtils.kt").readText()
        assertEquals("tally sites on the sheet strip", 2, utils.split(tally).size - 1)
    }

    @Test
    fun `the row name exists in both languages and the Arabic is not the English`() {
        val key = "check_max_bar_spacing"
        val en = File(resRoot(), "values/strings.xml").readText()
        val ar = File(resRoot(), "values-ar/strings.xml").readText()
        val enText = textOf(en, key)
        val arText = textOf(ar, key)
        assertTrue("values is missing $key", enText.isNotBlank())
        assertTrue("values-ar is missing $key", arText.isNotBlank())
        assertTrue("the Arabic string is the English one: $arText", enText != arText)
        // The card reads the localized text through the map, keyed on the engine's own name, so both ends must agree.
        val names = File(mainRoot(), "ui/compose/components/LocalizedCheckNames.kt").readText()
        assertTrue(
            "LocalizedCheckNames has no entry for ${FootingBarSpacingCeiling.ROW_NAME}",
            names.contains("\"${FootingBarSpacingCeiling.ROW_NAME}\" to R.string.$key")
        )
    }

    private fun textOf(xml: String, key: String): String =
        Regex("name=\"" + Regex.escape(key) + "\"\\s*>([^<]*)<")
            .find(xml)?.groupValues?.get(1)?.trim().orEmpty()
}
