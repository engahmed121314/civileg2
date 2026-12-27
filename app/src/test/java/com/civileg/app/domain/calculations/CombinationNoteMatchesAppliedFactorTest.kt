// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page must not print one load combination and apply another.
 *
 * Three pages did: ACIAdvancedBeam, SBCAdvancedBeam and ACIAdvancedSlab build their factored load as (D + L) times the
 * averaged factor and printed 1.2D + 1.6L over it. These assertions are about that defect and nothing else - not about
 * which factor is right, which is the decided ruling and not a test's business.
 *
 * Per page, two things: the arithmetic the note prints reproduces the total it prints, and the note names the factor
 * the engine applied. The second is read off the engine's own factor rather than typed in, so the test keeps holding
 * if the factor is ever changed deliberately.
 */
class CombinationNoteMatchesAppliedFactorTest {

    private val dead = 20.0
    private val live = 5.0

    private fun combinationNote(notes: List<String>): String {
        val note = notes.firstOrNull { it.contains("D + L") }
        assertTrue("no note states a dead-plus-live combination: $notes", note != null)
        return note!!
    }

    /** The factor the note names, and the total it prints, must agree with each other and with the engine's factor. */
    private fun assertNoteMatchesApplied(note: String, engineFactor: Double) {
        val expectedTotal = engineFactor * (dead + live)
        val totalInNote = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*kN").findAll(note)
            .map { it.groupValues[1].toDouble() }.lastOrNull()
        assertTrue("the note prints no total in kN: $note", totalInNote != null)
        assertEquals(
            "the total the note prints must be the factor it names times the loads it names: $note",
            expectedTotal, totalInNote!!, 0.01
        )
        assertTrue(
            "the note must name the factor the engine applied (${"%.2f".format(engineFactor)}): $note",
            note.contains("%.2f".format(engineFactor))
        )
        assertFalse("the note still names 1.2D: $note", note.contains("1.2D"))
        assertFalse("the note still names 1.6L: $note", note.contains("1.6L"))
    }

    @Test
    fun `the ACI beam note prints the factor it applies`() {
        val result = ACIAdvancedBeam().designBeam(
            BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
            fcu = 30.0, fy = 420.0, deadLoad = dead, liveLoad = live,
            width = 300.0, depth = 600.0, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertNoteMatchesApplied(
            combinationNote(result.codeNotes),
            LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ACI)
        )
    }

    @Test
    fun `the SBC beam note prints the factor it applies`() {
        val result = SBCAdvancedBeam().designBeam(
            BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
            fcu = 30.0, fy = 420.0, deadLoad = dead, liveLoad = live,
            width = 300.0, depth = 600.0, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        assertNoteMatchesApplied(
            combinationNote(result.codeNotes),
            LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.SBC)
        )
    }

    @Test
    fun `the ACI slab note prints the factor it applies`() {
        val result = ACIAdvancedSlab().designSlab(
            slabType = SlabType.Solid(
                thickness = 150.0, shortSpan = 4.0, longSpan = 5.0,
                supportConditions = SlabSupportConditions(
                    edgeA = EdgeCondition.SIMPLY_SUPPORTED,
                    edgeB = EdgeCondition.SIMPLY_SUPPORTED,
                    edgeC = EdgeCondition.SIMPLY_SUPPORTED,
                    edgeD = EdgeCondition.SIMPLY_SUPPORTED
                )
            ),
            fcu = 30.0, fy = 420.0, deadLoad = dead, liveLoad = live,
            inventory = null, loadCombination = LoadCombination.DEAD_LIVE
        )
        // The slab applies the ACI pair itself, 1.2 D + 1.6 L, and not the averaged factor the beams use, so the total
        // the note prints is 1.2 x 20.0 + 1.6 x 5.0 = 24.0 + 8.0 = 32.0 kN/m2 and the note has to name both factors.
        val noteText = result.codeNotes.firstOrNull { it.startsWith("wu = ") }
        assertTrue("the slab prints no factored-load note: ${result.codeNotes}", noteText != null)
        val note = noteText!!
        val (deadFactor, liveFactor) = LoadCombination.DEAD_LIVE.getLoadFactors(DesignCode.ACI)
        val totalInNote = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*kN").findAll(note)
            .map { it.groupValues[1].toDouble() }.lastOrNull()
        assertTrue("the note prints no total in kN: $note", totalInNote != null)
        assertEquals(
            "the total the note prints must be the pair it names times the loads it names: $note",
            deadFactor * dead + liveFactor * live, totalInNote!!, 0.01
        )
        assertTrue(
            "the note must name the dead factor ${"%.2f".format(deadFactor)}: $note",
            note.contains("%.2f".format(deadFactor))
        )
        assertTrue(
            "the note must name the live factor ${"%.2f".format(liveFactor)}: $note",
            note.contains("%.2f".format(liveFactor))
        )
    }
}
