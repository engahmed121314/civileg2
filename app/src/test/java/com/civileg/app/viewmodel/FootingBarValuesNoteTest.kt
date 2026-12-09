package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A footing sheet must not cite another code's table for its hook and bend values. */
class FootingBarValuesNoteTest {

    @Test
    fun `an ECP footing does not cite the SBC table and says the values are an app assumption`() {
        val note = footingBarValuesNote(DesignCode.ECP)
        assertFalse(note, note.contains("SBC"))
        assertFalse(note, note.contains("25.3.1"))
        assertTrue(note, note.contains("App assumption, not a code requirement"))
    }

    @Test
    fun `an ACI footing is not given the SBC citation either`() {
        val note = footingBarValuesNote(DesignCode.ACI)
        assertFalse(note, note.contains("SBC"))
        assertTrue(note, note.contains("App assumption"))
    }

    @Test
    fun `an SBC footing keeps its SBC citation`() {
        val note = footingBarValuesNote(DesignCode.SBC)
        assertTrue(note, note.contains("SBC 304-CR-2018 Table 25.3.1"))
    }
}
