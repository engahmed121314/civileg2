package com.civileg.app.utils.exporters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The report's drawing section when no image is supplied.
 *
 * A cantilever or spiral stair has no sheet yet: the design is computed and usable, the section through the step does
 * not exist. The report says so, in the page's own sentence, and does not draw a flight in its place - a flight is the
 * member those designs do not have. What is asserted here: the reason is printed whole, the generic line still answers
 * a member that simply arrived without an image, and neither line reads as a failure.
 */
class PdfDrawingNotIssuedTest {

    /** The sentence the stair page carries for a cantilever step, verbatim. */
    private val cantileverReason =
        "the cantilever step has no sheet yet: its section is not the flight section, and drawing a flight for a " +
            "cantilever would show a member the design does not have"

    @Test
    fun aCaseWithNoSheetPrintsItsReasonWhole() {
        val line = ProfessionalEnglishPdfReporter.drawingSectionLine(cantileverReason)
        assertEquals("Drawing not issued: $cantileverReason.", line)
        // The why survives: the sentence is printed as the page carries it, not shortened to "not available".
        assertTrue(line.contains("its section is not the flight section"))
        assertTrue(line.contains("would show a member the design does not have"))
    }

    @Test
    fun theLineDoesNotReadAsAFailure() {
        val line = ProfessionalEnglishPdfReporter.drawingSectionLine(cantileverReason).lowercase()
        listOf("error", "failed", "failure", "invalid", "cannot", "unable").forEach {
            assertFalse("a handled case must not read as a failure: $it in \"$line\"", line.contains(it))
        }
    }

    @Test
    fun aMemberWithNoImageAndNoReasonKeepsTheGenericLine() {
        val generic = ProfessionalEnglishPdfReporter.drawingSectionLine(null)
        assertEquals(
            "No drawing image was supplied for this report. Export from the element screen to include the generated detail drawing.",
            generic
        )
        assertEquals(generic, ProfessionalEnglishPdfReporter.drawingSectionLine("   "))
        assertFalse(generic.contains("not issued"))
    }
}
