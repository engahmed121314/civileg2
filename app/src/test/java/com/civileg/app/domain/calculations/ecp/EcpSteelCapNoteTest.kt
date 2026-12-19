package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The note a capped steel area prints, and why it names two numbers.
 *
 * The engine holds the axial capacity's steel to the position's maximum. That cap was silent, so a reader was given a
 * capacity formed at steel he did not ask for with nothing saying so. A note that only says a cap applied is not
 * actionable; this one names what the design wanted and what it was held to, so the reader can change the position or
 * the section.
 */
class EcpSteelCapNoteTest {

    // 300 x 600 = 180,000 mm2. Interior 4 per cent = 7,200 mm2; the design wanted 9,360 mm2 (5.20 per cent).
    private val note = EcpColumnRules.steelCapNote(9360.0, 7200.0, 180000.0, EcpColumnRules.Position.MIDDLE)

    @Test
    fun namesTheSteelWantedAndTheSteelHeld() {
        assertTrue("the number asked for must be printed: $note", note.contains("9,360") || note.contains("9360"))
        assertTrue("the number it was held to must be printed: $note", note.contains("7,200") || note.contains("7200"))
    }

    @Test
    fun namesBothRatiosAndThePositionThatSetTheLimit() {
        assertTrue("the wanted ratio must be printed: $note", note.contains("5.20"))
        assertTrue("the limit ratio must be printed: $note", note.contains("4.00"))
        assertTrue("the reader must be told which position's maximum held it: $note", note.contains("interior column"))
    }

    @Test
    fun saysWhatTheCapacityWasFormedAt() {
        assertTrue("the consequence must be stated, or the note is trivia: $note", note.contains("held steel"))
    }

    @Test
    fun carriesTheArabicSentenceToo() {
        assertTrue("an Arabic page must not print this note in English only", note.contains("\u0627\u0644\u062d\u062f\u064a\u062f"))
    }
}
