package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.SafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line under the safety table naming the checks the report did not run. A row with no calculated value shows "---"
 * and leaves its status cell empty; this line is what the page says instead, and where the result carries a page-level
 * reason the line states that reason after the names.
 */
class PdfNotRunLineTest {

    private fun check(
        name: String,
        calculated: Double = 1.0,
        passed: Boolean = true,
        notAssessed: Boolean = false,
        informational: Boolean = false
    ) = SafetyCheck(name, calculated, 1.0, "", passed, null, notAssessed, informational)

    private val reason = "ECP 203-2025 6-2-5-5-a not met: panel aspect ratio"

    @Test
    fun theChecksThatProducedNoValueAreNamed() {
        val line = ProfessionalEnglishPdfReporter.notRunLine(
            listOf(check("Punching Shear", notAssessed = true), check("Deflection", notAssessed = true), check("Flexure"))
        )
        assertEquals("Not run: Punching Shear, Deflection.", line)
    }

    @Test
    fun thePageReasonFollowsTheNames() {
        val line = ProfessionalEnglishPdfReporter.notRunLine(listOf(check("Punching Shear", notAssessed = true)), reason)
        assertEquals("Not run: Punching Shear. $reason", line)
    }

    @Test
    fun aPageReasonAloneStillPrints() {
        assertEquals(reason, ProfessionalEnglishPdfReporter.notRunLine(listOf(check("Flexure")), reason))
    }

    @Test
    fun nothingToSayPrintsNoLine() {
        assertNull(ProfessionalEnglishPdfReporter.notRunLine(listOf(check("Flexure"))))
        assertNull(ProfessionalEnglishPdfReporter.notRunLine(emptyList()))
        assertNull(ProfessionalEnglishPdfReporter.notRunLine(listOf(check("Flexure")), "   "))
    }

    @Test
    fun aRowWithNoNumberIsNamedEvenWhenTheFlagIsMissing() {
        // The table prints "---" for a non-finite value whatever the flag says, so the line names that row too.
        val line = ProfessionalEnglishPdfReporter.notRunLine(
            listOf(check("Deflection", calculated = Double.NaN), check("Crack width", calculated = Double.POSITIVE_INFINITY))
        )
        assertEquals("Not run: Deflection, Crack width.", line)
    }

    @Test
    fun informationalRowsAreNotChecksThatWereSkipped() {
        val line = ProfessionalEnglishPdfReporter.notRunLine(
            listOf(check("Reference only", calculated = Double.NaN, informational = true), check("Punching Shear", notAssessed = true))
        )
        assertEquals("Not run: Punching Shear.", line)
    }

    @Test
    fun aRepeatedCheckNameIsNamedOnce() {
        val line = ProfessionalEnglishPdfReporter.notRunLine(
            listOf(check("Punching Shear", notAssessed = true), check("Punching Shear", notAssessed = true))
        )
        assertEquals("Not run: Punching Shear.", line)
    }

    @Test
    fun theLineNeverSendsTheReaderElsewhere() {
        val line = ProfessionalEnglishPdfReporter.notRunLine(listOf(check("Punching Shear", notAssessed = true)), reason)!!
        assertTrue(line, !line.contains("see the"))
        assertTrue(line, !line.contains("SEE PDF REPORT"))
        assertTrue(line, !line.contains("NOT ASSESSED"))
    }
}
