// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components

import com.civileg.app.R
import com.civileg.app.domain.calculations.sbc.SBCColumn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * SBC 304 and ACI 318 write "> φVc" and "≤ φVc" in the column shear notes. The rules asked for "> Vc" and "≤ Vc", one
 * character apart, so neither engine's line ever reached its Arabic string: the row that tells an engineer whether the
 * column needs stirrups at all printed in English inside an Arabic screen. These read the notes out of a real SBC shear
 * design rather than restating them, so a change to either the engine's sentence or the rule's pattern fails here.
 */
class ColumnShearNotesTest {
    private fun notes(vuKn: Double): List<String> =
        SBCColumn().calculateShearDesign(Vu = vuKn, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0).codeNotes

    private fun ruleFor(note: String) = noteRules.firstOrNull { it.regex.find(note) != null }

    @Test
    fun `the stirrups required note is matched by its rule`() {
        val note = notes(200.0).firstOrNull { it.contains("Stirrups required") }
        assertNotNull("the SBC shear design no longer writes a stirrups note at Vu 200 kN", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the stirrups note the engine writes: $note", rule)
        assertEquals(R.string.note_col_stirrups_required, rule!!.resId)
        assertEquals("200.0", rule.regex.find(note)!!.groupValues[1])
    }

    @Test
    fun `the concrete alone note is matched by its rule`() {
        val note = notes(10.0).firstOrNull { it.contains("Concrete alone sufficient") }
        assertNotNull("the SBC shear design no longer writes a concrete-alone note at Vu 10 kN", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the concrete-alone note the engine writes: $note", rule)
        assertEquals(R.string.note_col_concrete_alone, rule!!.resId)
        assertEquals("10.0", rule.regex.find(note)!!.groupValues[1])
    }
}
