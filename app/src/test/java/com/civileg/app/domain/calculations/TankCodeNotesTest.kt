package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACITank
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.sbc.SBCTank
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The notes a tank engine writes reach the result.
 *
 * Every tank engine fills a codeNotes list as it designs - the cover decision, the minimum-steel rule that governed, the
 * bar lines it placed. The result type had no field for it, so the page, the sheet and the report could not show a line
 * of it. These tests fail if that field is dropped again.
 */
class TankCodeNotesTest {

    @Test
    fun `SBC tank result carries the notes its engine wrote`() {
        val r = SBCTank().calculateTank(
            length = 6000.0, width = 4000.0, height = 3000.0, waterDepth = 2800.0,
            fcu = 30.0, fy = 420.0, type = TankType.RECTANGULAR_GROUND
        )
        assertTrue("the engine wrote no notes at all", r.codeNotes.isNotEmpty())
    }

    @Test
    fun `ACI tank result carries the notes its engine wrote`() {
        val r = ACITank().calculateTank(
            length = 6000.0, width = 4000.0, height = 3000.0, waterDepth = 2500.0,
            fcu = 30.0, fy = 420.0, type = TankType.RECTANGULAR_GROUND
        )
        assertTrue("the engine wrote no notes at all", r.codeNotes.isNotEmpty())
    }
}
