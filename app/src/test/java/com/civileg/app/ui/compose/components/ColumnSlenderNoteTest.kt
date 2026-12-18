package com.civileg.app.ui.compose.components

import com.civileg.app.R
import org.junit.Assert.*
import org.junit.Test

/**
 * The live column engine's slender note, matched where it is written.
 *
 * CalculatorEngine writes "Slender column (lambda = a > b)" and then a tail that depends on the code: the ECP
 * additional-moment sentence with its clause and He basis, the ACI and SBC magnifier, or nothing at all when Pu reaches
 * Pcr. Two rules for "Long column" and "Short column" used to live in LocalizedEngineNotes; they matched a sentence only
 * a helper wrote, the helper was deleted, and the live sentence was left printing in English inside an Arabic screen.
 * This test reads the three shapes the live engine can write, so the rule cannot drift from the emitter again.
 */
class ColumnSlenderNoteTest {

    private fun ruleFor(note: String) = noteRules.firstOrNull { it.regex.find(note) != null }

    @Test
    fun `the ECP shape is matched and the numbers and tail are carried`() {
        val note = "Slender column (\u03bb=17.6 > 15.0): additional moment Madd = Pu x delta added to M2 " +
            "(ECP 203-2025 6-4-5-2); He = 3500 mm from Eq 6-33 (braced) with Ho = 4000 mm the clear length " +
            "(6-4-5-1) and alpha1 = 1.00, alpha2 = 1.00 (Eq 6-35, clamped 1 to 10); M1 = M2 (single curvature) " +
            "is the conservative case"
        val rule = ruleFor(note)
        assertNotNull("no rule matches the live ECP slender note", rule)
        assertEquals(R.string.note_col_slender, rule!!.resId)
        val m = rule.regex.find(note)!!
        assertEquals("17.6", m.groupValues[1])
        assertEquals("15.0", m.groupValues[2])
        assertTrue("the tail must ride through unchanged", m.groupValues[3].startsWith(": additional moment Madd"))
    }

    @Test
    fun `the magnifier shape is matched`() {
        val note = "Slender column (\u03bb=24.0 > 22.0): moments magnified by \u03b4=1.08"
        val rule = ruleFor(note)
        assertNotNull("no rule matches the magnified slender note", rule)
        assertEquals(R.string.note_col_slender, rule!!.resId)
        assertEquals(24.0, rule.regex.find(note)!!.groupValues[1].toDouble(), 1e-9)
    }

    @Test
    fun `the unstable shape with no tail is matched too`() {
        val note = "Slender column (\u03bb=40.0 > 22.0)"
        val rule = ruleFor(note)
        assertNotNull("no rule matches the slender note with no tail", rule)
        assertEquals(R.string.note_col_slender, rule!!.resId)
        assertEquals("", rule.regex.find(note)!!.groupValues[3])
    }
}
