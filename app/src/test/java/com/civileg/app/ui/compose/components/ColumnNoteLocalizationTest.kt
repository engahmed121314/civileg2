package com.civileg.app.ui.compose.components

import com.civileg.app.R
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The e_min note is localized by matching the text the engine writes, so the rule and the engine sentence are two
 * halves of one contract. This reads the note out of a real design instead of restating it: change the engine's
 * sentence or the rule's pattern and it fails here. The test that existed before could not do that, because it
 * compared each rule against the string resource the rule itself targets, which passes even when the engine writes
 * something else entirely.
 */
class ColumnNoteLocalizationTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** 300 x 300, Pu 500 kN, Mx 5 kN.m: e = 10 mm, below e_min = max(0.05 x 300, 20) = 20 mm. */
    private fun notes(): List<String> = engine.designColumn(
        width = 300.0, depth = 300.0, pu = 500.0, mx = 5.0, my = 0.0, fcu = 25.0, fy = 420.0,
        code = DesignCode.ECP, clearHeight = 3000.0, preferredDiameter = 16, autoOptimize = false,
        manualNumBars = 8, autoIncludeSelfWeight = false
    ).codeNotes

    @Test
    fun `the e_min note the engine writes is matched by its rule, with both axes and the design moment`() {
        // The sentence changed when the two axes became independent: it used to report one eccentricity against one
        // minimum, and now reports each axis against its own minimum and the design moment that follows. The rule
        // follows the sentence, so this test reads the new shape: e_x, its minimum, e_y, its minimum, the moment.
        val note = notes().firstOrNull { it.contains("e_min =") }
        assertNotNull("the engine no longer writes an e_min note for this case", note)
        val rule = noteRules.firstOrNull { it.regex.find(note!!) != null }
        assertNotNull("no rule matches the e_min note the engine writes: $note", rule)
        assertEquals("the e_min note must be localized by note_col_use_emin", R.string.note_col_use_emin, rule!!.resId)
        val m = rule.regex.find(note!!)!!
        assertEquals("e_x from Mx 5 kN.m at Pu 500 kN", "10.0", m.groupValues[1])
        assertEquals("e_min_x = max(0.05 x 300, 20)", "20.0", m.groupValues[2])
        assertEquals("e_y with no moment entered", "0.0", m.groupValues[3])
        assertEquals("e_min_y = max(0.05 x 300, 20)", "20.0", m.groupValues[4])
        assertEquals("Pu x e_min = 500 kN x 20 mm", "10.0", m.groupValues[5])
    }

    @Test
    fun `a different note that carries an eccentricity does not match the e_min rule`() {
        val other = notes().firstOrNull { it.contains("at e=") }
        assertNotNull("no other note carrying an eccentricity was found", other)
        val rule = noteRules.first { it.resId == R.string.note_col_use_emin }
        assertTrue("the e_min rule must not claim \"$other\"", rule.regex.find(other!!) == null)
    }
}
