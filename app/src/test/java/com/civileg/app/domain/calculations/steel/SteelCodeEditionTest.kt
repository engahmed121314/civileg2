// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One steel reference per selection, for every steel report and sheet.
 *
 * The year is deliberately absent: the steel engines do not hold a code copy that settles an edition year, so a
 * string carrying one would be a value with no source. This test fails if a year is added back.
 */
class SteelCodeEditionTest {

    @Test
    fun `each selection maps to the steel reference its engine runs on`() {
        assertEquals("AISC 360", SteelCodeEdition.of(DesignCode.ACI))
        assertEquals("SBC 306", SteelCodeEdition.of(DesignCode.SBC))
        assertEquals("ECP 205", SteelCodeEdition.of(DesignCode.ECP))
    }

    @Test
    fun `no edition string carries a four digit year`() {
        DesignCode.entries.forEach { code ->
            val text = SteelCodeEdition.of(code)
            assertFalse("$text must not carry a year", Regex("\\d{4}").containsMatchIn(text))
            assertFalse("$text must not name a print edition", text.contains("ed.", ignoreCase = true))
        }
    }

    @Test
    fun `no edition string carries a two digit edition suffix`() {
        // The four-digit check above could not fail on the defect it names: AISC prints its edition as a
        // two-digit suffix, so "AISC 360-16" passed it while carrying exactly the year this class says it
        // does not print. This is the assertion that fails on that string.
        DesignCode.entries.forEach { code ->
            val text = SteelCodeEdition.of(code)
            assertFalse("$text must not carry an edition suffix", Regex("-\\d{2,4}").containsMatchIn(text))
        }
    }

    @Test
    fun `the three selections do not share one label`() {
        val labels = DesignCode.entries.map { SteelCodeEdition.of(it) }
        assertEquals(DesignCode.entries.size, labels.toSet().size)
        assertTrue(labels.all { it.isNotBlank() })
    }

    @Test
    fun `the welded basis names the reference the welded card computes on`() {
        // The welded card runs the ECP weld rules only when ECP is selected, so its basis cannot be one string for
        // every selection: SBC prints the AISC form and has to say so.
        assertEquals("AISC 360 J2", SteelCodeEdition.weldedBasisOf(DesignCode.ACI))
        assertTrue(SteelCodeEdition.weldedBasisOf(DesignCode.ECP).contains("ECP 205"))
        assertTrue(SteelCodeEdition.weldedBasisOf(DesignCode.SBC).contains("AISC 360"))
        assertTrue(SteelCodeEdition.weldedBasisOf(DesignCode.SBC).contains("not wired"))
        assertFalse(
            "the welded basis must not be one string for every selection",
            SteelCodeEdition.weldedBasisOf(DesignCode.ECP) == SteelCodeEdition.weldedBasisOf(DesignCode.SBC)
        )
    }

    @Test
    fun `the ECP basis notes carry the two facts a reader compares against an ECP sheet`() {
        val notes = SteelCodeEdition.boltedBasisNotesOf(DesignCode.ECP)
        assertEquals(2, notes.size)
        // Block shear is the one check that can come out either side of this card's value.
        assertTrue(notes[0].contains("higher or lower"))
        assertTrue(notes[0].contains("0.70"))
        // The element rupture factors, where this card applies 0.75.
        assertTrue(notes[1].contains("0.70"))
        assertTrue(notes[1].contains("0.75"))

        val weldNotes = SteelCodeEdition.weldedBasisNotesOf(DesignCode.ECP)
        assertEquals(1, weldNotes.size)
        assertTrue(weldNotes[0].contains("electrode"))
        assertTrue(weldNotes[0].contains("0.4"))
    }

    @Test
    fun `the selection whose basis these numbers already are carries no caveat`() {
        assertTrue(SteelCodeEdition.boltedBasisNotesOf(DesignCode.ACI).isEmpty())
        assertTrue(SteelCodeEdition.weldedBasisNotesOf(DesignCode.ACI).isEmpty())
    }

    @Test
    fun `every basis note has a twin in the other language`() {
        DesignCode.entries.forEach { code ->
            assertEquals(code.name, SteelCodeEdition.boltedBasisNotesOf(code).size, SteelCodeEdition.boltedBasisNotesArOf(code).size)
            assertEquals(code.name, SteelCodeEdition.weldedBasisNotesOf(code).size, SteelCodeEdition.weldedBasisNotesArOf(code).size)
        }
    }

    @Test
    fun `no basis string or note carries an edition year`() {
        // The standing rule the strings above follow: no year, and no clause number that a print in hand has not
        // settled. This fails if a year is added back to any of them.
        DesignCode.entries.forEach { code ->
            val texts = listOf(
                SteelCodeEdition.boltedBasisOf(code),
                SteelCodeEdition.weldedBasisOf(code)
            ) + SteelCodeEdition.boltedBasisNotesOf(code) + SteelCodeEdition.weldedBasisNotesOf(code)
            texts.forEach { text ->
                assertFalse("$text must not carry a year", Regex("\\d{4}").containsMatchIn(text))
            }
        }
    }
}
