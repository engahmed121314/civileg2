package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam report's anchorage sentence names the number and the clause, and never gives a reason the call site
 * contradicts. The length it prints is the design code's engine's own - the sheet does not compute a second one.
 */
class BeamAnchorageNoteTest {

    @Test
    fun `the ECP sentence prints the length with its equation`() {
        // 800 mm is ECPBeam.calculateDevelopmentLength's own answer for fcu 25, fy 360, Dia 16 bottom: that engine's
        // hand check says fbu = 0.30*sqrt(25/1.5) = 1.2247, Ld = 0.75*(360/1.15)/(4*1.2247)*16 = 766.8, the
        // max(40 phi, 300) minimum does not govern, and the length is rounded up to 50 mm.
        val s = BeamAnchorageNote.sentence("ECP", 800.0, 16.0, 25.0, topBar = false)
        assertTrue("the number is printed: $s", s.contains("800 mm"))
        assertTrue("the equation is named: $s", s.contains("4-66"))
        assertTrue("the clause is named: $s", s.contains("ECP 203 4-2-5-1"))
        assertTrue("the bar is named: $s", s.contains("bottom") && s.contains("16"))
    }

    @Test
    fun `the SBC and ACI sentences state the cube-to-cylinder conversion they use`() {
        for (code in listOf("SBC", "ACI")) {
            val s = BeamAnchorageNote.sentence(code, 575.0, 16.0, 25.0, topBar = false)
            assertTrue("$code prints its number: $s", s.contains("575 mm"))
            assertTrue("$code names the conversion: $s", s.contains("0.8 x the entered cube strength"))
            assertTrue("$code names the table: $s", s.contains("25.4.2"))
        }
    }

    @Test
    fun `the ECP sentence does not assert a coating the page never collected`() {
        // Every call site passes CoatingType.UNCOATED because no page collects a coating, so a sentence saying
        // "uncoated bar" claimed a choice the engineer never made. It may say the number is computed as for an
        // uncoated bar - that is a fact about this length - and it must say why, or a reader takes it for the bar.
        val s = BeamAnchorageNote.sentence("ECP", 800.0, 16.0, 25.0, topBar = false)
        assertFalse("the sentence must not call the bar uncoated: $s", s.contains("ribbed uncoated"))
        assertTrue("it says the coating is not entered: $s", s.contains("coating is not entered"))
        assertTrue("it says the length is computed as uncoated: $s", s.contains("computed as for an uncoated bar"))
        assertTrue("and that no coating factor was applied: $s", s.contains("no coating factor applied"))
        // The rest of the sentence still stands.
        assertTrue("the number survives: $s", s.contains("800 mm"))
        assertTrue("the clause survives: $s", s.contains("4-2-5-1"))
    }

    @Test
    fun `no code says the design code is unknown`() {
        for (code in listOf("ECP", "SBC", "ACI")) {
            val s = BeamAnchorageNote.sentence(code, 500.0, 20.0, 30.0, topBar = true)
            assertFalse("$code must not refuse for a reason the call site contradicts: $s", s.contains("not known"))
            assertFalse("$code must not print NOT COMPUTED: $s", s.contains("NOT COMPUTED"))
            assertTrue("$code names a top bar: $s", s.contains("top"))
        }
    }
}
