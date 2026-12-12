package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A waffle schedule with no rib rows has to say why it has none. The note is the engine's own reason, so the
 * schedule cannot state something the page does not, and a page that does issue the schedule gets no note at all.
 */
class WaffleSlabBbsWithheldTest {

    @Test
    fun `a page that designs no rib carries exactly one schedule note, the engine's reason verbatim`() {
        val r = SBCWaffleSlabDesign().design(WaffleSlabInput(supportCase = SupportCase.ON_BEAMS))
        val reason = r.ribDesignNotComputedReason
        assertNotNull("the SBC waffle page is expected to state why it designs no rib", reason)
        val notes = BbsGenerator.waffleSlabBbsWithheld(r)
        assertEquals("expected exactly one withheld note, got: $notes", 1, notes.size)
        assertEquals("the note must carry the engine's reason unchanged",
            "Rib reinforcement not scheduled: " + reason, notes[0])
        // The rows themselves are still withheld: the note explains an absent schedule, it does not fill it.
        assertTrue(BbsGenerator.generateWaffleSlabBbs("WS1", r, 6000.0, 7500.0, 600.0, 1000.0).isEmpty())
    }

    @Test
    fun `a page whose ribs were designed and assessed carries no schedule note`() {
        // The ECP page runs the rib design and then reports the page as not a full design; copying it to assessed
        // with its own rib is the shape a schedule that IS issued has, and it must produce no note.
        val designed = ECPWaffleSlabDesign().design(WaffleSlabInput(supportCase = SupportCase.ON_BEAMS))
        assertNotNull("this input is expected to produce a rib design", designed.ribDesign)
        val issued = designed.copy(assessed = true)
        assertTrue("the copied result must still carry the rib", issued.ribDesign != null)
        val notes = BbsGenerator.waffleSlabBbsWithheld(issued)
        assertEquals("an issued schedule must not carry a withheld note, got: $notes", 0, notes.size)
    }
}
