package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.ReportType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank has no default step list.
 *
 * The fallback list printed a crack-width formula with a 0.2 mm limit and a 40 mm minimum cover. The tank engine
 * controls cracking by service steel stress and computes no width, section 3 of Table 4-12 is 0.15 mm, and its cover is
 * 35 mm from Table 2-21. Nothing printed the list while the engine supplied its own steps, which is exactly why it
 * survived; a report with no steps now says so instead.
 */
class PdfTankDefaultStepsTest {

    @Test
    fun theTankHasNoDefaultSteps() {
        val steps = ProfessionalEnglishPdfReporter.getDefaultCalculationSteps(ReportType.TANK, "ECP 203")
        assertTrue("the tank must not fall back to a generic method: ${steps.map { it.description }}", steps.isEmpty())
    }

    @Test
    fun noDefaultStepForAnyElementStatesATankLimit() {
        // A generic list may not carry the tank's limits: if one of these strings appears in any element's defaults, a
        // report can print a number its engine never applied.
        for (type in ReportType.values()) {
            val text = ProfessionalEnglishPdfReporter.getDefaultCalculationSteps(type, "ECP 203")
                .joinToString(" ") { it.description + " " + it.equation + " " + it.reference }
            listOf("0.2mm", "0.2 mm", "Min. cover = 40").forEach { claim ->
                assertTrue("$type defaults may not state \"$claim\": $text", !text.contains(claim))
            }
        }
    }
}
