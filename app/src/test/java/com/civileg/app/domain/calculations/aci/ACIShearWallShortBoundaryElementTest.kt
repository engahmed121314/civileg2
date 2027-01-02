package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A boundary element whose quarter cap falls under the app's hoop floor is refused, not clamped and not thrown on.
 *
 * The tie spacing was clamped with coerceIn(50.0, maxTieSp). Both numbers are the app's: 50 mm is the tightest pitch
 * this page will state, and maxTieSp is the clause's cap, which is beLength/4 on a special element. The engine floors
 * the entered zone at twice the cover plus 100 mm, so a 150 mm zone is reachable, and 150/4 = 37.5 is below 50: the
 * range is empty and coerceIn threw "Cannot coerce value to an empty range" on an input the page accepts.
 *
 * Clamping to the cap is not the answer either - it prints 37 mm, a pitch the page says it will not go under. The
 * element is refused, with the length that fixes it in the sentence: the cap reaches the floor at four times the
 * pitch, 200 mm.
 */
class ACIShearWallShortBoundaryElementTest {

    private fun input(endZone: Double) = ShearWallInput(
        wallType = WallType.SPECIAL,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 10000.0,
        shearForce = 500.0,
        bendingMoment = 5000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        endZoneLength = endZone
    )

    @Test
    fun `a zone whose quarter cap is under the hoop floor is refused with the length that fixes it`() {
        // 100 mm entered floors to 2 x 25 + 100 = 150 mm, whose quarter cap is 37.5 mm. This is the input that threw.
        val d = ACIShearWall().designBoundaryElements(input(100.0))
        assertNull("a pitch that cannot be formed is not a pitch: the element carries no reinforcement", d.reinforcement)
        val why = d.refusal ?: ""
        assertTrue("the refusal does not name the length that fixes it: $why", why.contains("at least 200 mm"))
        assertTrue("the refusal does not name the cap it collided with: $why", why.contains("37.5 mm"))
        // The engineer's own number, beside the one it became: the zone he entered is the only value he can change,
        // and on the base engine it appeared nowhere at all.
        assertTrue("the refusal does not name the entered length: $why", why.contains("100 mm zone entered"))
        assertTrue("the refusal does not name the designed length: $why", why.contains("designed at 150 mm"))
        // The zone length is known and true even though nothing is sized on it, so it is reported rather than NaN.
        assertEquals(150.0, d.lengthMm, 1e-9)
    }

    @Test
    fun `a zone long enough to meet the floor is still designed, with a pitch between the floor and its cap`() {
        val d = ACIShearWall().designBoundaryElements(input(800.0))
        val rebar = d.reinforcement ?: throw AssertionError("an 800 mm zone was refused: ${d.refusal}")
        assertEquals(800.0, d.lengthMm, 1e-9)
        assertTrue("the pitch ${rebar.spacing} mm is under the app's floor", rebar.spacing >= 50)
        // 800/4 = 200, and the other two terms of the special-element cap are 6db and 100 mm, so 100 mm governs here.
        assertTrue("the pitch ${rebar.spacing} mm is over the clause's cap", rebar.spacing <= 100)
        assertNull("a designed element states no refusal", d.refusal)
    }
}
