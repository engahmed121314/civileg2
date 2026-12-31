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
    fun `an uncoated bar is named, and no factor is claimed for it`() {
        // Uncoated is the page's opening value and the state in which the engines apply no factor, so the sentence
        // names the bar and explains nothing: the length is the code's own formula's.
        val s = BeamAnchorageNote.sentence(
            "ECP", 800.0, 16.0, 25.0, topBar = false,
            coating = com.civileg.app.domain.entities.CoatingType.UNCOATED
        )
        assertTrue("the bar is named as uncoated: $s", s.contains("ribbed uncoated bar"))
        assertFalse("nothing is claimed to have changed the length: $s", s.contains("is what makes this length"))
        assertTrue("the number survives: $s", s.contains("800 mm"))
        assertTrue("the clause survives: $s", s.contains("4-2-5-1"))
    }

    @Test
    fun `an epoxy bar says the coating is what changed the length, with each code's own factor`() {
        // ECPBeam multiplies the length by 1.2 for an epoxy-coated bar and ACIBeam by 1.5. The sentence has to carry
        // the code's factor, not a shared one, or the sheet explains the number with the wrong arithmetic.
        val ecp = BeamAnchorageNote.sentence(
            "ECP", 960.0, 16.0, 25.0, topBar = false,
            coating = com.civileg.app.domain.entities.CoatingType.EPOXY_COATED
        )
        assertTrue("ECP names the epoxy coating: $ecp", ecp.contains("ribbed epoxy-coated bar"))
        assertTrue("ECP says the coating is what changed it: $ecp", ecp.contains("is what makes this length"))
        assertTrue("ECP states its own 1.2: $ecp", ecp.contains("1.2 times the uncoated one"))
        val aci = BeamAnchorageNote.sentence(
            "ACI", 862.0, 16.0, 25.0, topBar = false,
            coating = com.civileg.app.domain.entities.CoatingType.EPOXY_COATED
        )
        assertTrue("ACI states its own 1.5: $aci", aci.contains("1.5 times the uncoated one"))
    }

    @Test
    fun `a galvanized bar says the app applies no factor, rather than implying one`() {
        val s = BeamAnchorageNote.sentence(
            "ECP", 800.0, 16.0, 25.0, topBar = false,
            coating = com.civileg.app.domain.entities.CoatingType.GALVANIZED
        )
        assertTrue("the bar is named as galvanized: $s", s.contains("ribbed galvanized bar"))
        assertTrue("it says no factor was applied: $s", s.contains("no factor for galvanizing"))
        assertFalse("it does not claim a factor moved the length: $s", s.contains("is what makes this length"))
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
