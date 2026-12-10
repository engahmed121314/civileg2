package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The shear wall page opens with no numbers in it.
 *
 * A prefilled field is a number the user did not enter, and calculate() designs from whatever the field
 * holds. The page used to open with 4000/300/3.0/10/5000/800/3000/30/400/250/25 in the required fields,
 * so pressing Design without typing anything produced a design for a wall nobody asked for; the fyv of
 * 250 MPa in that set is not even a grade in ECP 6-5-2-2-2 (240 or >= 350), so the untouched page also
 * carried an unverified minimum-steel row.
 */
class ShearWallBlankDefaultsTest {

    private val fresh = ShearWallUiState()

    @Test
    fun requiredInputsStartBlank() {
        assertEquals("wall length", "", fresh.wallLength)
        assertEquals("wall thickness", "", fresh.wallThickness)
        assertEquals("story height", "", fresh.storyHeight)
        assertEquals("number of stories", "", fresh.numberOfStories)
        assertEquals("Pu", "", fresh.axialLoad)
        assertEquals("Vu", "", fresh.shearForce)
        assertEquals("Mu", "", fresh.bendingMoment)
        assertEquals("fcu", "", fresh.fcu)
        assertEquals("fy", "", fresh.fy)
        assertEquals("fyv", "", fresh.fyv)
        assertEquals("clear cover", "", fresh.clearCover)
    }

    @Test
    fun optionalInputsStartBlankToo() {
        assertEquals("hu", "", fresh.clearHeight)
        assertEquals("d for shear", "", fresh.shearDepth)
    }

    @Test
    fun theWallClassStartsUnanswered() {
        // No class, no answer to the two questions it comes from: an unanswered class is not an ordinary wall.
        assertNull(fresh.lateralSystemWall)
        assertNull(fresh.coupledByBeams)
        assertNull(fresh.wallType)
    }

    @Test
    fun nothingIsDesignedBeforeAnythingIsEntered() {
        assertNull(fresh.result)
        assertFalse("an empty page cannot hold a stale result", fresh.inputsChanged())
    }
}
