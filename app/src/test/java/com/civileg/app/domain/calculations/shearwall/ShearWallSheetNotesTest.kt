package com.civileg.app.domain.calculations.shearwall

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sheet must not print a check that passed by construction without saying so.
 *
 * The DXF summary prints every check name and value. On a wall whose vertical bars were searched to cover the
 * moment, the flexure row passes because the bars were chosen to make it pass, and a sheet showing only
 * "Flexure Mu <= Mn ... PASS" tells a reader the row was checked independently when it was not. This holds the
 * line that says so: present when the bars were searched, absent when they were not, and carrying the words that
 * make the distinction.
 *
 * The wiring in ShearWallViewModel (the line added to the summary list) is not compiled in this lane's harness;
 * what is held here is the sentence and the condition it is built on.
 */
class ShearWallSheetNotesTest {

    private fun design(mu: Double, type: WallType = WallType.ORDINARY) =
        ECPShearWall().designWall(
            ShearWallInput(
                wallType = type,
                wallLength = 4000.0, wallThickness = 300.0, numberOfStories = 1,
                axialLoad = 5000.0, bendingMoment = mu, wallHeight = 3000.0
            )
        )

    @Test
    fun `a wall whose bars were searched carries the caveat on its sheet`() {
        val r = design(15000.0)
        assertTrue("this wall was not searched, so the test proves nothing", r.verticalBarsSizedFromDemand == true)
        val caveat = ShearWallSheetNotes.verticalSteelSearchCaveat(r)
        assertNotNull("the sheet would print a flexure row that passed by construction with no caveat", caveat)
        assertTrue("the caveat does not say the row is not independent: $caveat", caveat!!.contains("not an independent check"))
        assertTrue("the caveat does not say what the bars are: $caveat", caveat.contains("least layout"))
        assertTrue("the caveat does not name the demand: $caveat", caveat.contains("covers Mu"))
        assertFalse("the caveat still hedges about a clause: $caveat", caveat.contains("not verified"))
    }

    @Test
    fun `a wall whose bars were not searched carries no caveat`() {
        // A ductile wall with no end-zone bars cannot be searched: the section the flexure runs on is not known.
        val r = design(3000.0, WallType.SPECIAL)
        assertFalse("this wall was searched, so the test proves nothing", r.verticalBarsSizedFromDemand == true)
        assertNull(
            "a sheet with no searched bars printed a caveat about a search",
            ShearWallSheetNotes.verticalSteelSearchCaveat(r)
        )
    }
}
