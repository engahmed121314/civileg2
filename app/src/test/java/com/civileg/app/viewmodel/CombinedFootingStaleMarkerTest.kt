package com.civileg.app.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The combined footing page keeps its result and says what moved; only the export refuses.
 *
 * The decision is the soft form: a result that vanishes punishes an engineer editing a field to see what happens, so
 * the result stays, a marker names the fields that changed, and the sheet is what refuses. The comparison itself is
 * InputDrift's and is pinned by InputDriftTest - numbers compare by value, so retyping 1500 as 1500.0 is not a change.
 *
 * This reads the wiring: that the fields are captured with the design, that the design code is among them (a result
 * computed to ECP shown while the selector says SBC is the staleness a reader is least likely to notice), and that
 * the export refuses before it builds a sheet.
 */
class CombinedFootingStaleMarkerTest {

    private fun source(): String {
        val rel = "main/java/com/civileg/app/viewmodel/CombinedFootingViewModel.kt"
        val candidates = listOf(File("src/$rel"), File("app/src/$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("CombinedFootingViewModel.kt not found from ${File(".").absolutePath}; tried $candidates")
        return file.readText()
    }

    @Test
    fun `the fields are captured with the design and compared against the page`() {
        val s = source()
        assertTrue("calculate() does not keep the fields it was given", s.contains("solvedFields = inputFields(state)"))
        assertTrue(
            "there is no staleness comparison",
            s.contains("fun staleChanges(): List<InputChange> = InputDrift.changes(solvedFields, inputFields())")
        )
    }

    @Test
    fun `the design code is part of the comparison`() {
        assertTrue(
            "a result computed to one code can be shown while the selector says another",
            source().contains("\"Design code\" to state.designCode")
        )
    }

    @Test
    fun `the export refuses and names what moved, before it builds a sheet`() {
        val s = source()
        val export = s.substring(s.indexOf("fun exportToPdf("))
        val body = export.substring(0, export.indexOf("fun ", 10).coerceAtLeast(export.length))
        val refusal = body.indexOf("if (moved.isNotEmpty())")
        assertTrue("the export does not refuse a stale result", refusal > 0)
        assertTrue("the refusal does not name the fields that moved", body.contains("InputDrift.line(moved)"))
        assertTrue(
            "the refusal comes after the sheet's inputs are read",
            refusal < body.indexOf("val state = solvedInputs")
        )
        assertFalse("the refusal does not stop the export", !body.contains("onComplete(null)"))
    }
}
