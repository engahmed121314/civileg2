package com.civileg.app.ui.compose.components

import com.civileg.app.R
import com.civileg.app.domain.calculations.sbc.SBCColumn
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Four rules whose subject is still printed but whose sentence had moved on. Each test reads the text out of a real
 * design, so a change to either the engine's wording or the rule's pattern fails here rather than on a device showing
 * English inside an Arabic screen.
 */
class ColumnNoteRulesSubjectTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(pu: Double, mx: Double, dia: Int) = engine.designColumn(
        width = 300.0, depth = 300.0, pu = pu, mx = mx, my = 0.0, fcu = 25.0, fy = 420.0,
        code = DesignCode.ECP, clearHeight = 3000.0, preferredDiameter = dia, autoOptimize = false,
        manualNumBars = 8, autoIncludeSelfWeight = false
    )

    private fun ruleFor(text: String) = noteRules.firstOrNull { it.regex.find(text) != null }

    @Test
    fun `the minimum reinforcement warning is matched by its rule`() {
        // Was `design(200.0, 5.0, 16).warnings.firstOrNull { it.contains("Minimum reinforcement governs") }`: the engine
        // now composes the warning as a pair, so the English sentence lives in warningsEn and warnings is the Arabic
        // display side the card prints.
        val result = design(200.0, 5.0, 16)
        val note = result.warningsEn?.firstOrNull { it.contains("Minimum reinforcement governs") }
        assertNotNull("the engine no longer writes the minimum-reinforcement warning for this case", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the warning the engine writes: $note", rule)
        assertEquals(R.string.note_col_section_exceeds, rule!!.resId)
    }

    @Test
    fun `the provided steel warning is matched by its rule, with both numbers`() {
        // 8 D25 is 3927 mm2 against a 4% limit of 3600 mm2 on 300 x 300.
        val note = design(1200.0, 100.0, 25).warnings.firstOrNull { it.contains("exceeds the") }
        assertNotNull("the engine no longer writes the provided-steel warning for this case", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the warning the engine writes: $note", rule)
        assertEquals(R.string.note_reinf_exceeds_max, rule!!.resId)
        val m = rule.regex.find(note)!!
        assertEquals("provided steel", "3927", m.groupValues[1])
        assertEquals("4% limit", "4.0", m.groupValues[2])
    }

    @Test
    fun `the shear title SBC prints is matched by its rule, and carries the code name`() {
        val notes = SBCColumn().calculateShearDesign(
            Vu = 200.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0,
            longitudinalBarDia = 16.0, tieDiaMm = 10.0
        ).codeNotes
        val note = notes.firstOrNull { it.contains("Column Shear Design") }
        assertNotNull("the SBC shear design no longer writes a title", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the shear title the engine writes: $note", rule)
        assertEquals(R.string.note_col_shear_title, rule!!.resId)
        assertEquals("the code name is the capture", "SBC 304", rule.regex.find(note)!!.groupValues[1])
    }

    @Test
    fun `the Vc line carries its clause and its axial factor when one is supplied`() {
        // The line the page prints when the axial is known: the clause the factor came from, the factor itself, and the
        // capacity. Two rules rather than one optional group, because the string resources take a different number of
        // values in each shape and a three-argument format fed two arguments fails at the format call.
        val notes = SBCColumn().calculateShearDesign(
            Vu = 200.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0,
            longitudinalBarDia = 16.0, tieDiaMm = 10.0, axialKn = -150.0
        ).codeNotes
        val note = notes.firstOrNull { it.contains("Vc = 0.17 x") }
        assertNotNull("the SBC shear design no longer writes an axial Vc line", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the axial Vc line the engine writes: $note", rule)
        assertEquals(R.string.note_col_vc_axial, rule!!.resId)
        val m = rule.regex.find(note)!!
        assertEquals("the clause the factor came from", "SBC 304 22.5.7.1", m.groupValues[1])
        assertEquals("the factor, 1 - 0.3 x 1.667", "0.524", m.groupValues[2])
        assertTrue("and the capacity", m.groupValues[3].toDouble() > 0.0)
    }

    @Test
    fun `a missing axial force is a line of its own, not a factor of 1`() {
        val notes = SBCColumn().calculateShearDesign(
            Vu = 200.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0,
            longitudinalBarDia = 16.0, tieDiaMm = 10.0
        ).codeNotes
        val note = notes.firstOrNull { it.contains("no axial force supplied") }
        assertNotNull("the SBC shear design has to say the axial was not supplied", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the no-axial line the engine writes: $note", rule)
        assertEquals(R.string.note_col_vc_no_axial, rule!!.resId)
        assertEquals("the clause the no-axial equation comes from", "SBC 304 22.5.5.1", rule.regex.find(note)!!.groupValues[1])
    }

    @Test
    fun `the Vc line SBC prints is matched by its rule, and names the code`() {
        val notes = SBCColumn().calculateShearDesign(
            Vu = 200.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0,
            longitudinalBarDia = 16.0, tieDiaMm = 10.0
        ).codeNotes
        val note = notes.firstOrNull { it.contains("Vc = 0.17") }
        assertNotNull("the SBC shear design no longer writes a Vc line", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the Vc line the engine writes: $note", rule)
        assertEquals(R.string.note_col_vc, rule!!.resId)
        assertEquals("the code name is the capture", "SBC 304", rule.regex.find(note)!!.groupValues[1])
    }
}
