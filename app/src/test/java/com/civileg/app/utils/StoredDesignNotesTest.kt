// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The notes stored with a seismic row, and the four answers the stored-design page has to tell apart: no notes were
 * kept with this row, the row cannot be read, the design raised none, or here are the notes.
 *
 * The distinction is the point. A row saved before the notes were stored must not read as a design that raised no
 * warning, and a warning must not be translated after the fact: each line carries the language it was raised in.
 */
@RunWith(RobolectricTestRunner::class)
// Robolectric has no android-all jar past API 35, and the app targets 36; these tests read stored JSON, not the SDK.
@Config(sdk = [35])
class StoredDesignNotesTest {

    @Test
    fun `a row saved before the notes were kept says nothing rather than raising none`() {
        assertEquals(SavedNotes.NotStored, savedNotes("""{"baseShear":180.0,"zone":0.15,"status":"FAIL"}"""))
    }

    @Test
    fun `a row whose note fields are there and empty raised none`() {
        val json = """{"baseShear":180.0,"governingWarnings":[],"governingWarningsEn":[],"warnings":[],"warningsEn":[]}"""
        assertEquals(SavedNotes.NoneRaised, savedNotes(json))
    }

    @Test
    fun `a row that cannot be read is not a row with no notes`() {
        assertEquals(SavedNotes.Unreadable, savedNotes("not json at all"))
        assertEquals(SavedNotes.NotStored, savedNotes(""))
    }

    @Test
    fun `the notes come back governing first, in the language each was raised in`() {
        val json = """
            {"governingWarnings":["القص القاعدي أقل من الحد"],
             "governingWarningsEn":["the base shear is under the floor"],
             "warnings":["الانحراف يتجاوز الحد"],
             "warningsEn":["the drift exceeds the limit"]}
        """.trimIndent()
        val notes = (savedNotes(json) as SavedNotes.Notes).notes
        assertEquals(4, notes.size)
        assertEquals(SavedNote(true, true, "القص القاعدي أقل من الحد"), notes[0])
        assertEquals(SavedNote(true, false, "the base shear is under the floor"), notes[1])
        assertEquals(SavedNote(false, true, "الانحراف يتجاوز الحد"), notes[2])
        assertEquals(SavedNote(false, false, "the drift exceeds the limit"), notes[3])
        assertTrue("a blank line is not a warning", (savedNotes("""{"warnings":[""],"warningsEn":["x"]}""") as SavedNotes.Notes).notes.size == 1)
    }
}
