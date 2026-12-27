// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components

import com.civileg.app.R
import com.civileg.app.domain.calculations.aci.ACIColumn
import com.civileg.app.domain.calculations.sbc.SBCColumn
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Three rules whose pattern turns on how the engine formats a number or picks a word: the two P-M check notes branch on
 * a conditional inside the string, and the ties line formats an integer. A change to a format string disconnects the
 * rule with nothing failing, so each is asserted here against the text a real design produces.
 */
class ColumnNoteFormatTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun notes(pu: Double, mx: Double): List<String> = engine.designColumn(
        width = 300.0, depth = 300.0, pu = pu, mx = mx, my = 0.0, fcu = 25.0, fy = 420.0,
        code = DesignCode.ECP, clearHeight = 3000.0, preferredDiameter = 16, autoOptimize = false,
        manualNumBars = 8, autoIncludeSelfWeight = false
    ).codeNotes

    private fun ruleFor(note: String) = noteRules.firstOrNull { it.regex.find(note) != null }

    @Test
    fun `the P-M check note inside the diagram is matched by its rule`() {
        val note = notes(500.0, 5.0).firstOrNull { it.contains("within the diagram") }
        assertNotNull("no within-the-diagram note in this design", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the P-M note the engine writes: $note", rule)
        assertEquals(R.string.note_col_pm_within, rule!!.resId)
    }

    @Test
    fun `the P-M check note outside the diagram is matched by its rule`() {
        val note = notes(3000.0, 200.0).firstOrNull { it.contains("outside the diagram") }
        assertNotNull("no outside-the-diagram note in this design", note)
        val rule = ruleFor(note!!)
        assertNotNull("no rule matches the P-M note the engine writes: $note", rule)
        assertEquals(R.string.note_col_pm_outside, rule!!.resId)
    }

    @Test
    fun `the ties line both engines print is matched by its rule`() {
        val engines = listOf(
            "SBC" to SBCColumn().calculateShearDesign(
                Vu = 200.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0
            ).codeNotes,
            "ACI" to ACIColumn().calculateShearDesign(
                Vu = 200.0, width = 300.0, depth = 300.0, fcu = 30.0, fy = 420.0
            ).codeNotes
        )
        for ((name, notes) in engines) {
            val note = notes.firstOrNull { it.contains("ties @") }
            assertNotNull("the $name shear design no longer writes a ties line", note)
            val rule = ruleFor(note!!)
            assertNotNull("no rule matches the $name ties line the engine writes: $note", rule)
            assertEquals(R.string.note_col_ties, rule!!.resId)
        }
    }
}
