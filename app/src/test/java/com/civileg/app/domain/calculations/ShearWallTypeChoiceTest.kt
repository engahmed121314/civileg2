package com.civileg.app.domain.calculations

import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A wall type the page was never told is not Ordinary.
 *
 * The page used to open on Ordinary, which is the least demanding type: the wall was detailed to the ordinary clauses
 * with no boundary element and no end zone, so a special wall designed on a page nobody had touched came out detailed
 * as an ordinary one. Blank now means not told, and the page refuses the design until the type is chosen.
 */
class ShearWallTypeChoiceTest {

    @Test
    fun aBlankChoiceIsNotAType() {
        assertNull("an untouched page has not chosen a type", ShearWallTypeChoice.of(ShearWallTypeChoice.BLANK))
        assertNull("nor has one holding only spaces", ShearWallTypeChoice.of("   "))
        assertNull("and a key the page does not offer is not silently Ordinary",
            ShearWallTypeChoice.of("STANDARD"))
    }

    @Test
    fun everyTypeThePageOffersCanBeChosenAndComesBack() {
        for (type in WallType.entries) {
            assertEquals(type, ShearWallTypeChoice.of(ShearWallTypeChoice.keyOf(type)))
        }
        assertEquals(WallType.SPECIAL, ShearWallTypeChoice.of("special"))
    }
}
