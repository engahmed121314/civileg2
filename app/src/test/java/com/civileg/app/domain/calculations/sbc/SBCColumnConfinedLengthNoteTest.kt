package com.civileg.app.domain.calculations.sbc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC column shear design issues the 25.7.2.2 spacing and says nothing about 18.7.5.3.
 *
 * 18.7.5.3 is a special moment frame clause, and nothing on this path can say the frame is special: the frames page
 * cannot say it, so no caller can tell the function. The clause was computed here and printed in a note beside a
 * spacing it did not govern, which told a reader the detailing followed 18.7.5.3 when it did not. The note and the
 * cap arrive together, in the change that gives this path a seismic flag; this test holds the state in between so
 * neither half comes back alone.
 *
 * The section is the one where the two rules disagree: 600 mm square with D20 bars. 25.7.2.2 gives min(150, 120, 150)
 * = 120 mm and the design issues 119.8; 18.7.5.3 gives min(150, 120, 100) = 100 mm because hx is not entered and so
 * sits at its floor. A section where both rules agreed would prove nothing.
 */
class SBCColumnConfinedLengthNoteTest {

    private fun design() = SBCColumn().calculateShearDesign(
        Vu = 427.0,
        width = 600.0,
        depth = 600.0,
        fcu = 30.0,
        fy = 420.0,
        cover = 40.0,
        longitudinalBarDia = 20.0
    )

    @Test
    fun theIssuedSpacingIsTheOrdinaryCapAndIsNotHeldToTheConfinedLength() {
        val r = design()
        assertTrue("the case must need stirrups, or there is no spacing to check", r.needsStirrups)
        assertTrue("the issued spacing must stay the 25.7.2.2 one, about 119.8 mm, not the 100 mm of 18.7.5.3: " +
            "got ${r.stirrupSpacing} mm", r.stirrupSpacing > 100.5 && r.stirrupSpacing < 120.5)
        assertEquals("the reported maximum is the 25.7.2.2 cap on this section", 120.0, r.maxSpacing, 1e-9)
    }

    @Test
    fun noNoteClaimsTheConfinedLengthClause() {
        val notes = design().codeNotes
        val claiming = notes.filter { it.contains("18.7.5.3") }
        assertTrue("a note naming a governing clause the design did not use reads as if the detailing followed it: $claiming",
            claiming.isEmpty())
    }

    @Test
    fun theSharedLimitStillExistsForThePathThatHasTheSeismicFlag() {
        // The advanced column path knows whether the frame is seismic, so it applies 18.7.5.3 there - through the same
        // function, so the two pages cannot drift and the 100 mm floor is written once.
        assertEquals(100.0, SBCColumn.hoopSpacingLimit(600.0, 20.0, null), 1e-9)
        assertEquals(100.0, SBCColumn.hoopSo(null), 1e-9)
        assertEquals("a known hx raises so, and with it the limit", 150.0, SBCColumn.hoopSo(200.0), 1e-9)
        assertEquals(120.0, SBCColumn.hoopSpacingLimit(600.0, 20.0, 200.0), 1e-9)
    }
}
