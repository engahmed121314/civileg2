package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-7-1-5 (the thickness bound: 300 mm, and not less than the smaller column dimension) and the sentence
 * the engine writes when it raises a requested thickness to that bound.
 *
 * The engine already sized the thickness; what it also does is say so in words. Those words now travel to the page
 * through CalculatorEngine.FootingResult.notes, which is filled from the engine's own warnings and codeNotes. This test
 * pins the sentence the page will print: it names the clause as 6-7-1-5, the same notation the page row uses, and it
 * names the column dimension that governed.
 */
class ECPFootingNotesChannelTest {

    private val footing = ECPFooting()

    @Test
    fun `a raised thickness writes a note that names 6-7-1-5 and the column dimension`() {
        val r = footing.designIsolatedFooting(
            30.0, 420.0, 400.0, 400.0, 1500.0, 0.0, 0.0, 200.0, 300.0,
            LoadCombination.DEAD_LIVE, serviceAxialLoad = 1000.0
        )
        assertEquals(400.0, r.requiredThickness, 0.01)
        val note = r.warnings.firstOrNull { it.contains("Thickness raised") }
        assertTrue("the raise must be written down, not silent", note != null)
        assertTrue(note!!.contains("6-7-1-5"))
        assertFalse("one clause, one notation", note.contains("item 5"))
        assertTrue(note.contains("400"))
    }

    @Test
    fun `a column under 300 mm keeps the 300 floor and writes no raise note`() {
        val r = footing.designIsolatedFooting(
            30.0, 420.0, 250.0, 250.0, 800.0, 0.0, 0.0, 200.0, 300.0,
            LoadCombination.DEAD_LIVE, serviceAxialLoad = 550.0
        )
        assertEquals(300.0, r.requiredThickness, 0.01)
        assertFalse(r.warnings.any { it.contains("Thickness raised") })
    }
}
